package org.synapseworks.pageharbor.handoff

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.synapseworks.pageharbor.BuildConfig
import org.synapseworks.pageharbor.backup.engine.AndroidLibraryBackupWorkspace
import org.synapseworks.pageharbor.backup.engine.LibraryBackupCreationResult
import org.synapseworks.pageharbor.backup.engine.LibraryBackupEngine
import org.synapseworks.pageharbor.backup.engine.RoomLibraryBackupSnapshotSource
import org.synapseworks.pageharbor.backup.format.BackupFormatLimits
import org.synapseworks.pageharbor.backup.format.BackupProducer
import org.synapseworks.pageharbor.library.LibraryDao
import org.synapseworks.pageharbor.library.LibraryDatabase
import org.synapseworks.pageharbor.library.LibraryFileStore
import org.synapseworks.pageharbor.library.LibraryOperationCoordinator
import org.synapseworks.pageharbor.portability.export.RoomPortableExportPdfSource
import org.synapseworks.pageharbor.portability.export.PortableExportPdfWriteResult

internal object DesktopHandoff {
    private const val LIMIT = 16 * 1024 * 1024

    suspend fun write(context: Context, dao: LibraryDao, store: LibraryFileStore, id: String, output: OutputStream) =
        LibraryOperationCoordinator.gate.withStableSnapshot {
            val limits = BackupFormatLimits(maximumDocumentCount = 1, maximumPageCount = 100,
                maximumSingleAssetBytes = LIMIT.toLong(), maximumTotalUncompressedBytes = LIMIT * 4L)
            val engine = LibraryBackupEngine(RoomLibraryBackupSnapshotSource(dao, store, limits, onlyDocument = id),
                AndroidLibraryBackupWorkspace(context), limits = limits)
            val result = engine.create(BackupProducer(BuildConfig.APPLICATION_ID, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
            check(result is LibraryBackupCreationResult.Verified)
            result.artifact.use { archive ->
                require(archive.manifest.summary.documentCount == 1 && archive.sizeBytes in 1..LIMIT.toLong())
                val preview = object : ByteArrayOutputStream() {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        require(len <= LIMIT - size())
                        super.write(b, off, len)
                    }
                    override fun write(b: Int) {
                        require(size() < LIMIT)
                        super.write(b)
                    }
                }
                val writer = RoomPortableExportPdfSource(context, dao, store)
                check(writer.writePdf(id, preview) == PortableExportPdfWriteResult.WRITTEN)
                val pdf = preview.toByteArray()
                val backup = archive.file.readBytes()
                val framed = DataOutputStream(output)
                framed.writeBytes("RMEHAND1")
                framed.writeInt(pdf.size)
                framed.writeInt(backup.size)
                for (part in listOf(pdf, backup)) framed.write(MessageDigest.getInstance("SHA-256").digest(part))
                for (part in listOf(pdf, backup)) {
                    var pos = 0
                    while (pos < part.size) {
                        currentCoroutineContext().ensureActive()
                        val size = minOf(65536, part.size - pos)
                        framed.write(part, pos, size)
                        pos += size
                    }
                }
                framed.flush()
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun save(context: Context, id: String): String = publish(context) { output ->
        write(context, LibraryDatabase.get(context).libraryDao(), LibraryFileStore(context), id, output)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    internal suspend fun publish(context: Context, writeSnapshot: suspend (OutputStream) -> Unit): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = "RME-${UUID.randomUUID()}.rmedoc"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/RME/")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        var published = false
        try {
            checkNotNull(resolver.openFileDescriptor(uri, "w")).let { fd ->
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd).use { stream ->
                    writeSnapshot(stream)
                    stream.fd.sync()
                }
            }
            currentCoroutineContext().ensureActive()
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            published = true
            name
        } finally {
            if (!published) resolver.delete(uri, null, null)
        }
    }
}
