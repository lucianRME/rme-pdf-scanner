package org.synapseworks.pageharbor.viewer

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.*
import android.system.Os
import android.system.OsConstants
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal const val VIEW_PROTOCOL = "org.synapseworks.pageharbor.pdf.display.1"
internal const val MAX_VIEW_BYTES = 96L * 1024 * 1024
internal const val MAX_VIEW_PAGES = 1500
internal const val VIEW_EDGE = 1440
internal const val ROWS_PER_CALL = 8
private const val MAX_STRIP_PIXELS = VIEW_EDGE * ROWS_PER_CALL

/** Pack more rows of narrow pages without increasing the 46,080-byte IPC pixel budget. */
internal fun rowsPerCall(width: Int): Int {
    require(width in 1..VIEW_EDGE)
    return minOf(VIEW_EDGE, MAX_STRIP_PIXELS / width)
}

/** Owned by one render or synchronized document. Each IPC payload is exactly sized,
 * including the last partial strip. The caller overwrites every pixel before use. */
internal class PixelRows {
    private var data = IntArray(0)

    fun acquire(width: Int, rows: Int): IntArray {
        require(rows in 1..rowsPerCall(width))
        val size = width * rows
        if (data.size != size) data = IntArray(size)
        return data
    }
}

/** The UI grants this isolated UID only a read-only regular descriptor. Only bounded raw pixels cross back. */
class PdfDisplayService : Service() {
    private val timer = Executors.newSingleThreadScheduledExecutor()
    private val documents = mutableSetOf<Document>()

    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != 1 || reply == null || Binder.getCallingUid() != applicationInfo.uid) return false
            data.enforceInterface(VIEW_PROTOCOL)
            val fd = data.readFileDescriptor() ?: return false
            var transferred = false
            try {
                val stat = Os.fstat(fd.fileDescriptor)
                if (data.dataAvail() != 0 || !OsConstants.S_ISREG(stat.st_mode) || stat.st_size !in 1..MAX_VIEW_BYTES ||
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    Os.fcntlInt(fd.fileDescriptor, OsConstants.F_GETFL, 0) and OsConstants.O_ACCMODE != OsConstants.O_RDONLY) return false
                synchronized(documents) {
                    if (documents.size >= 3) return false
                    val pdf = bounded { PdfRenderer(fd) }
                    transferred = true
                    if (pdf.pageCount !in 1..MAX_VIEW_PAGES) { pdf.close(); return false }
                    val doc = Document(pdf)
                    documents.add(doc)
                    reply.writeInt(pdf.pageCount)
                    reply.writeStrongBinder(doc)
                }
                return true
            } catch (_: Exception) { return false }
            finally { if (!transferred) fd.close() }
        }
    }

    private fun <T> bounded(action: () -> T): T {
        val deadline = timer.schedule({ android.os.Process.killProcess(android.os.Process.myPid()) }, 10, TimeUnit.SECONDS)
        try { return action() } finally { deadline.cancel(false) }
    }

    private inner class Document(private val pdf: PdfRenderer) : Binder() {
        private var closed = false
        private var image: Bitmap? = null
        private val rows = PixelRows()

        @Synchronized override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (reply == null || Binder.getCallingUid() != applicationInfo.uid || closed) return false
            data.enforceInterface(VIEW_PROTOCOL)
            try {
                when (code) {
                    1 -> {
                        val index = data.readInt()
                        if (index !in 0 until pdf.pageCount) return false
                        image?.recycle(); image = null
                        bounded { pdf.openPage(index).use { page ->
                            require(page.width in 1..14400 && page.height in 1..14400)
                            val scale = VIEW_EDGE.toDouble() / maxOf(page.width, page.height)
                            val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                            val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            image = bitmap
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            reply.writeInt(width); reply.writeInt(height)
                        } }
                    }
                    2 -> {
                        val bitmap = image ?: return false
                        val y = data.readInt()
                        if (y !in 0 until bitmap.height) return false
                        val count = minOf(rowsPerCall(bitmap.width), bitmap.height - y)
                        val pixels = rows.acquire(bitmap.width, count)
                        bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, count)
                        reply.writeIntArray(pixels)
                    }
                    3 -> close()
                    else -> return false
                }
                return true
            } catch (_: Exception) { return false }
        }

        @Synchronized fun close() {
            if (closed) return
            closed = true
            image?.recycle(); image = null
            pdf.close()
            synchronized(documents) { documents.remove(this) }
        }
    }

    override fun onDestroy() {
        synchronized(documents) { documents.toList() }.forEach { it.close() }
        timer.shutdownNow()
        super.onDestroy()
    }
}
