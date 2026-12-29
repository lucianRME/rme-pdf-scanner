package org.synapseworks.pageharbor.viewer

import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

internal fun Context.viewerUri(intent: Intent?): Uri? {
    if (intent?.action != Intent.ACTION_VIEW || intent.type != "application/pdf") return null
    val uri = intent.data ?: return null
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank() ||
        uri.encodedAuthority?.contains('@') == true || !canReadViewerUri(uri)) return null
    @Suppress("DEPRECATION")
    val local = packageManager.getPackageInfo(packageName, PackageManager.GET_PROVIDERS).providers.orEmpty()
    if (local.any { uri.authority in it.authority.orEmpty().split(';') }) return null
    return uri
}

internal fun Context.canReadViewerUri(uri: Uri): Boolean =
    checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Pipe input is staged in an unlinked file; process death closes the last descriptor. */
private suspend fun seekable(context: Context, uri: Uri): ParcelFileDescriptor {
    if (!context.canReadViewerUri(uri)) throw IOException()
    val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException()
    var returned = false
    try {
        val stat = Os.fstat(fd.fileDescriptor)
        if (OsConstants.S_ISREG(stat.st_mode)) {
            if (stat.st_size !in 1..MAX_VIEW_BYTES) throw IOException()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                returned = true
                return fd
            }
            // Older SDKs cannot inspect the provider's open flags through a public API.
            // Supply our own read-only descriptor, just as for non-seekable streams.
        } else if (!OsConstants.S_ISFIFO(stat.st_mode)) throw IOException()
        val path = File.createTempFile("pdf-view-", ".tmp", context.cacheDir)
        try {
            RandomAccessFile(path, "rw").use { staging ->
                val readOnly = ParcelFileDescriptor.open(path, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    if (!path.delete()) throw IOException()
                    val buffer = ByteArray(32 * 1024)
                    val poll = StructPollfd().apply { this.fd = fd.fileDescriptor; events = OsConstants.POLLIN.toShort() }
                    val deadline = SystemClock.elapsedRealtime() + 30000
                    var bytes = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        if (SystemClock.elapsedRealtime() >= deadline) throw IOException()
                        if (Os.poll(arrayOf(poll), 200) == 0) continue
                        val count = Os.read(fd.fileDescriptor, buffer, 0, buffer.size)
                        if (count == 0) break
                        bytes += count
                        if (bytes > MAX_VIEW_BYTES) throw IOException()
                        staging.write(buffer, 0, count)
                    }
                    if (bytes == 0L) throw IOException()
                    return readOnly
                } catch (e: Throwable) { readOnly.close(); throw e }
            }
        } finally { path.delete() }
    } finally { if (!returned) fd.close() }
}

private inline fun <T> IBinder.call(code: Int, write: (Parcel) -> Unit = {}, read: (Parcel) -> T): T {
    val request = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
        request.writeInterfaceToken(VIEW_PROTOCOL)
        write(request)
        if (!transact(code, request, reply, 0)) throw IOException()
        return read(reply)
    } finally { reply.recycle(); request.recycle() }
}

internal class PdfDisplayClient private constructor(
    private val context: Context, private val uri: Uri, private val connection: ServiceConnection,
    private val remote: IBinder, val count: Int, private val source: ParcelFileDescriptor,
) : Closeable {
    private val guard = Mutex()
    @Volatile private var closed = false

    suspend fun render(index: Int): Bitmap = guard.withLock {
        if (closed || !context.canReadViewerUri(uri)) throw IOException()
        val (w, h) = remote.call(1, { it.writeInt(index) }) { it.readInt() to it.readInt() }
        if (w !in 1..VIEW_EDGE || h !in 1..VIEW_EDGE) throw IOException()
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val rows = PixelRows()
            val strip = rowsPerCall(w)
            for (row in 0 until h step strip) {
                coroutineContext.ensureActive()
                val height = minOf(strip, h - row)
                val pixels = rows.acquire(w, height)
                remote.call(2, { it.writeInt(row) }) { it.readIntArray(pixels) }
                image.setPixels(pixels, 0, w, 0, row, w, height)
            }
            return image
        } catch (e: Throwable) { image.recycle(); throw e }
    }

    suspend fun copyOriginal(file: File) = guard.withLock {
        if (closed || !context.canReadViewerUri(uri)) throw IOException()
        val length = source.statSize
        if (length !in 1..MAX_VIEW_BYTES) throw IOException()
        val buf = ByteArray(32768)
        file.outputStream().use { output ->
            var offset = 0L
            while (offset < length) {
                coroutineContext.ensureActive()
                val got = Os.pread(source.fileDescriptor, buf, 0, minOf(buf.size.toLong(), length - offset).toInt(), offset)
                if (got <= 0) throw IOException()
                output.write(buf, 0, got)
                offset += got
            }
        }
        if (source.statSize != length) throw IOException()
    }

    override fun close() {
        if (closed) return
        closed = true
        // Unbinding releases the isolated process. Never wait for a busy renderer on the UI thread.
        source.close()
        context.unbindService(connection)
        Thread { runCatching { remote.call(3) { } } }.start()
    }

    companion object {
        suspend fun open(context: Context, uri: Uri): PdfDisplayClient {
            val connected = CompletableDeferred<IBinder>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) { connected.complete(binder) }
                override fun onServiceDisconnected(name: ComponentName) { connected.completeExceptionally(IOException()) }
                override fun onNullBinding(name: ComponentName) { connected.completeExceptionally(IOException()) }
            }
            seekable(context, uri).use { input ->
                if (!context.bindService(Intent(context, PdfDisplayService::class.java), connection, Context.BIND_AUTO_CREATE)) throw IOException()
                try {
                    val binder = withTimeout(10000) { connected.await() }
                    return binder.call(1, { it.writeFileDescriptor(input.fileDescriptor) }) {
                        val count = it.readInt()
                        require(count in 1..MAX_VIEW_PAGES)
                        PdfDisplayClient(context, uri, connection, it.readStrongBinder() ?: throw IOException(), count, ParcelFileDescriptor.dup(input.fileDescriptor))
                    }
                } catch (e: Throwable) { context.unbindService(connection); throw e }
            }
        }
    }
}
