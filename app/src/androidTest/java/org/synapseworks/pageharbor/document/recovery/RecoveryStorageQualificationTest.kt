package org.synapseworks.pageharbor.document.recovery

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Random
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.synapseworks.pageharbor.PageHarborSessionViewModel
import org.synapseworks.pageharbor.backup.engine.*
import org.synapseworks.pageharbor.backup.format.BackupProducer
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.library.*

class RecoveryStorageQualificationTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun page(file: File, number: Int) = DocumentPage(DocumentPageId(number.toLong()),
        DocumentResource(Uri.fromFile(file).toString(), DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentSourceCategory.SCAN)

    @Test fun failedCheckpointAllowsExplicitSaveAndDisableRemovesTheDraft() = runBlocking {
        val id = "m52-" + UUID.randomUUID()
        val parent = File(app.noBackupFilesDir, id).also { check(it.mkdir()) }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = parent
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(id, mode)
        }
        val database = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        val library = LibraryFileStore(app, File(app.filesDir, "document-library/$id"))
        val repo = LibraryRepository(app, database.libraryDao(), library)
        val editor = PageHarborSessionViewModel()
        val root = File(parent, "editor-draft")
        val store = DraftCheckpointStore(root)
        val image = File(parent, "source.jpg")
        val work = File(parent, "backup")
        try {
            val bitmap = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
            try { bitmap.eraseColor(Color.WHITE); image.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) } }
            finally { bitmap.recycle() }
            withContext(Dispatchers.Main) {
                editor.configureDraftRecovery(context) { true }
                editor.recovery!!.toggle()
                editor.installDocumentSessionForTest(DocumentSession(listOf(page(image, 1))))
            }
            withTimeout(10_000) { while (!File(root, "CURRENT").isFile) delay(20) }
            val old = File(root, "CURRENT").readText()
            check(root.setWritable(false, true))
            withContext(Dispatchers.Main) { check(editor.rotatePageClockwise(1L)) }
            withTimeout(10_000) { while (!withContext(Dispatchers.Main) { editor.recovery!!.writeFailed }) delay(20) }
            assertEquals(old, File(root, "CURRENT").readText())
            val staged = store.read { metadata, files ->
                assertThrows(IllegalArgumentException::class.java) {
                    FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", files.single())
                }
                DraftSessionCodec.decode(metadata) { _, _ -> page(image, 1).source }.session.pages.single().rotation
            }
            assertTrue(staged is DraftReadResult.Available && staged.value == DocumentPageRotation.DEGREES_0)
            val edited = withContext(Dispatchers.Main) { editor.documentSession }
            val saved = repo.saveSession(edited, "Synthetic saved document") as LibraryResult.Success
            val opened = repo.openDocument(saved.value.id) as LibraryResult.Success
            assertEquals(DocumentPageRotation.DEGREES_90, opened.value.session.pages.single().rotation)
            val backup = LibraryBackupEngine(RoomLibraryBackupSnapshotSource(database.libraryDao(), library),
                FileLibraryBackupWorkspace(work), operationGate = LibraryOperationGate(),
                storagePreflight = LibraryBackupStoragePreflight { true }).create(BackupProducer(app.packageName, "1.9.0", 24))
            (backup as LibraryBackupCreationResult.Verified).artifact.use { artifact ->
                assertEquals(1, artifact.manifest.summary.documentCount)
                ZipFile(artifact.file).use { zip ->
                    val names = zip.entries().asSequence().map { it.name }.toList()
                    assertTrue(names.isNotEmpty())
                    assertFalse(names.any { it.contains(old) || "editor-draft" in it || "CURRENT" in it || "manifest.bin" in it || "asset-0.bin" in it })
                }
            }
            check(root.setWritable(true, true))
            withContext(Dispatchers.Main) { editor.recovery!!.toggle() }
            withTimeout(10_000) { while (withContext(Dispatchers.Main) { editor.recovery!!.enabled }) delay(20) }
            assertFalse(store.hasCheckpoint())
            assertFalse(context.getSharedPreferences("editor-recovery", 0).getBoolean("enabled", true))
            assertEquals(emptyList<String>(), root.list()!!.toList())
        } finally {
            root.setWritable(true, true)
            withContext(Dispatchers.Main) { editor.disposeHistoryForTest() }
            database.close()
            library.root.deleteRecursively()
            parent.deleteRecursively()
            app.deleteSharedPreferences(id)
        }
        Unit
    }

    /** Opt-in physical storage benchmark with 24 distinct synthetic A4 page sources. */
    @Test fun largeScanCheckpointTiming() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("m52Benchmark") == "true")
        val work = File(app.noBackupFilesDir, "m52-measure-" + UUID.randomUUID()).also { check(it.mkdir()) }
        try {
            val bitmap = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888)
            val files = try {
                val random = Random(52)
                val row = IntArray(bitmap.width)
                for (y in 0 until bitmap.height) {
                    for (x in row.indices) {
                        val luma = 228 + random.nextInt(28)
                        row[x] = Color.rgb(luma, luma, luma)
                    }
                    bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
                }
                val canvas = Canvas(bitmap)
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 46f }
                repeat(54) { canvas.drawText("Synthetic RME document 0123456789", 175f, 290f + 54f * it, ink) }
                List(24) { i ->
                    canvas.drawRect(140f, 55f, 560f, 180f, Paint().apply { color = Color.WHITE })
                    canvas.drawText("Page ${i + 1}", 175f, 140f, ink)
                    File(work, "page-$i.jpg").also { f -> f.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) } }
                }
            } finally { bitmap.recycle() }
            val root = File(work, "draft")
            val store = DraftCheckpointStore(root)
            val session = DocumentSession(files.mapIndexed { i, file -> page(file, i + 1) })
            suspend fun checkpoint(s: DocumentSession): Long {
                val start = SystemClock.elapsedRealtimeNanos()
                val encoded = DraftSessionCodec.encode(EditorDraft(s, null, null))
                val sources = encoded.sources.map { resource -> { File(Uri.parse(resource.reference).path!!).inputStream() } }
                assertEquals(DraftWriteResult.SAVED, store.write(store.nextRevision(), encoded.metadata, sources))
                return (SystemClock.elapsedRealtimeNanos() - start) / 1000
            }
            val first = checkpoint(session)
            val oldBytes = root.walk().filter(File::isFile).sumOf(File::length)
            val updated = session.copy(pages = session.pages.reversed())
            val peak = java.util.concurrent.atomic.AtomicLong(oldBytes)
            val sampler = launch(Dispatchers.IO) {
                while (isActive) {
                    peak.accumulateAndGet(root.walk().filter(File::isFile).sumOf(File::length), ::maxOf)
                    delay(1)
                }
            }
            val replacement = try { checkpoint(updated) } finally { sampler.cancelAndJoin() }
            val newBytes = root.walk().filter(File::isFile).sumOf(File::length)
            // Both complete generations and both 36-byte pointers coexist immediately before atomic move.
            val report = """{"pages":24,"width":2480,"height":3508,"inputBytes":${files.sumOf(File::length)},"firstUs":$first,"replacementUs":$replacement,"sampledPeakBytes":${peak.get()},"logicalPeakBytes":${oldBytes + newBytes},"retainedBytes":$newBytes}"""
            InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply { putString("m52Benchmark", report) })
        } finally { work.deleteRecursively() }
        Unit
    }
}
