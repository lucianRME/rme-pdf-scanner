package org.synapseworks.pageharbor.document.recovery

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.PageHarborSessionViewModel
import org.synapseworks.pageharbor.ScanSyncCopies
import org.synapseworks.pageharbor.document.annotation.*
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.library.*
import org.synapseworks.pageharbor.ocr.*
import org.synapseworks.pageharbor.scanner.createScannerResultSummary

/** Opt-in stages driven across real AM force-stops. Only generated inputs in the phase2 package. */
class RecoveryProcessJourneyTest {
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var activity: MainActivity
    @Before fun launch() {
        directory()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity = it }
    }
    @After fun close() { if (::scenario.isInitialized) scenario.close() }
    private fun main(action: () -> Unit) { scenario.onActivity { action() } }
    private fun await(timeout: Long, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < end) {
            var satisfied = false
            main { satisfied = condition() }
            if (satisfied) return
            SystemClock.sleep(80)
        }
        fail("Editor did not reach expected state within the deadline")
    }
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val vm get() = ViewModelProvider(activity)[PageHarborSessionViewModel::class.java]
    private val store get() = DraftCheckpointStore(File(app.noBackupFilesDir, "editor-draft"))
    private val args get() = InstrumentationRegistry.getArguments()
    private fun directory(): File {
        val run = args.getString("m52Run")
        assumeTrue(run != null && run.matches(Regex("[a-z0-9]{6,24}")))
        check(app.packageName == "org.synapseworks.pageharbor.phase2test")
        return File(app.cacheDir, "m52-qualification-$run").also { check(it.isDirectory || it.mkdir()) }
    }
    private fun ready() = await(30_000) { vm.historyReady() && vm.recovery?.prompt == DraftPrompt.NONE }
    private fun checkpointMatches(condition: (EditorDraft) -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 30_000
        while (SystemClock.elapsedRealtime() < end) {
            // The live store owns staging cleanup. A separate observer must never sweep its files.
            val live = File(app.noBackupFilesDir, "editor-draft")
            val snapshot = java.nio.file.Files.createTempDirectory(directory().toPath(), "snapshot-").toFile()
            try {
                val pointer = File(live, "CURRENT")
                if (pointer.isFile) {
                    val generation = java.util.UUID.fromString(pointer.readText()).toString()
                    val copied = File(live, generation).copyRecursively(File(snapshot, generation),
                        onError = { _, _ -> kotlin.io.OnErrorAction.TERMINATE })
                    if (copied) {
                        File(snapshot, "CURRENT").writeText(generation)
                        val result = runBlocking {
                            DraftCheckpointStore(snapshot).read { metadata, assets ->
                                condition(DraftSessionCodec.decode(metadata) { i, _ ->
                                    DocumentResource(Uri.fromFile(assets[i]).toString(), DocumentResourceOwnership.USER_OR_EXTERNAL)
                                })
                            }
                        }
                        if (result is DraftReadResult.Available && result.value) return
                    }
                }
            } finally { snapshot.deleteRecursively() }
            SystemClock.sleep(60)
        }
        fail("No matching completed synthetic checkpoint")
    }
    private fun waitForHost(root: File) {
        check(File(root, "checkpoint-ready").createNewFile())
        // Host force-stops while the checkpointed editor is still alive.
        SystemClock.sleep(120_000)
        fail("Host did not stop the checkpointed process")
    }
    private fun sheet(root: File, word: String): Uri {
        val file = File(root, "$word.jpg")
        val image = Bitmap.createBitmap(1000, 1300, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.rgb(32, 155, 215)
            canvas.drawRect(100f, 920f, 530f, 1100f, paint)
            paint.color = Color.BLACK
            paint.textSize = 84f
            canvas.drawText(word, 100f, 280f, paint)
            paint.textSize = 44f
            canvas.drawText("Synthetic recovery sheet", 100f, 440f, paint)
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally { image.recycle() }
        return Uri.fromFile(file)
    }
    private fun marker() = AnnotationLayer.of(listOf(AnnotationMark.create(
        "m52-outline", AnnotationTool.RECTANGLE, AnnotationBounds(.12f,.52f,.82f,.72f),
        AnnotationStyle(rgb = 0xff0000, stroke = .018f),
    )))

    @Test fun prepareCaptureIntentDraft() {
        val root = directory()
        ready()
        main { if (!vm.recovery!!.enabled) vm.recovery!!.toggle() }
        val uri = sheet(root, "ALPHA")
        main {
            check(vm.beginScannerRequest() == org.synapseworks.pageharbor.ScannerRequestMode.INITIAL_SCAN)
            vm.completeScannerRequest(createScannerResultSummary(1, null), null, listOf(uri))
        }
        ready()
        main { assertTrue(vm.rotatePageClockwise(vm.documentPages.single().id.value)) }
        checkpointMatches { it.session.pages.single().rotation == DocumentPageRotation.DEGREES_90 }
        File(root, "alpha-sha").writeText(digest(uri))
        waitForHost(root)
    }

    @Test fun recoveredScanKeepsItsDestinationAcrossRotationAndExplicitAdd() {
        val root = directory()
        await(20_000) { vm.recovery?.prompt == DraftPrompt.OFFER }
        main {
            assertNull(vm.beginScannerRequest())
            assertNull(vm.beginContinuousRequest())
            vm.recovery!!.resume()
        }
        ready()
        scenario.recreate()
        scenario.onActivity { activity = it }
        ready()
        main {
            val original = vm.documentSession
            assertEquals(DocumentPageRotation.DEGREES_90, original.pages.single().rotation)
            assertEquals(File(root, "alpha-sha").readText(), digest(original.pages.single().source))
            assertNull(vm.beginScannerRequest())
            assertNull(vm.beginContinuousRequest())
            val token = requireNotNull(vm.beginContinuousRequest(DocumentAcquisitionMode.APPEND))
            vm.cancelContinuousRequest(token)
            assertSame(original, vm.documentSession)
            assertEquals(org.synapseworks.pageharbor.ScannerRequestMode.ADD_PAGES,
                vm.beginScannerRequest(org.synapseworks.pageharbor.ScannerRequestMode.ADD_PAGES))
            vm.completeScannerRequest(createScannerResultSummary(1, null), null, listOf(sheet(root, "BRAVO")))
            assertEquals(2, vm.documentPages.size)
            assertEquals(original.pages.single(), vm.documentPages.first())
            vm.clearScan()
        }
        ready()
        main { if (vm.recovery!!.enabled) vm.recovery!!.toggle() }
    }

    @Test fun prepareEditedScan() {
        val root = directory()
        ready()
        main { check(vm.documentPages.isEmpty() && vm.recovery!!.enabled) }
        val uris = listOf("ALPHA", "BRAVO", "CHARLIE").map { sheet(root, it) }
        main { vm.replaceScan(createScannerResultSummary(3, null), null, uris) }
        ready()
        main {
            val ids = vm.documentPages.map { it.id.value }
            check(vm.reorderPages(listOf(ids[2], ids[0], ids[1])))
            check(vm.rotatePageClockwise(ids[0]))
            check(vm.setPageFilter(ids[2], DocumentFilter.GRAYSCALE))
            val first = vm.documentPages.first()
            check(vm.applyAnnotations(first, vm.documentRevision, vm.documentOwnerToken, marker()))
            activity.recognizeTextForTest(OcrScript.LATIN)
        }
        await(90_000) { vm.ocrUiState is OcrUiState.Success }
        checkpointMatches { it.ocr?.pages?.map { p -> p.text.substringBefore('\n').trim() } ==
            listOf("CHARLIE", "ALPHA", "BRAVO") && it.session.pages.first().annotations == marker() }
        waitForHost(root)
    }

    @Test fun resumeEditedScanAndExport() {
        val root = directory()
        resumeAtPrompt(root)
        main {
            val pages = vm.documentPages
            assertEquals(3, pages.size)
            assertEquals(DocumentFilter.GRAYSCALE, pages[0].filter)
            assertEquals(marker(), pages[0].annotations)
            assertEquals(DocumentPageRotation.DEGREES_90, pages[1].rotation)
            assertEquals(listOf("CHARLIE","ALPHA","BRAVO"), (vm.ocrUiState as OcrUiState.Success).result.pages.map { it.text.substringBefore('\n').trim() })
            assertTrue(pages.all { it.source.ownership == DocumentResourceOwnership.RME_OWNED_TEMPORARY })
            activity.saveSearchablePdfForTest()
        }
        // The host completes the real Android CreateDocument picker.
        await(120_000) { vm.searchablePdfSaveState is org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfSaveState.Saved }
        File(root, "export-complete").writeText("ok")
    }
    private fun resumeAtPrompt(root: File) {
        await(20_000) { vm.recovery?.prompt == DraftPrompt.OFFER }
        File(root, "offer-ready").writeText("ok")
        ready()
        check(vm.documentPages.isNotEmpty())
    }

    private fun digest(source: DocumentResource) = digest(source.toAndroidUri())

    private fun digest(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        java.security.DigestInputStream(app.contentResolver.openInputStream(uri)!!, digest).use {
            val buffer = ByteArray(64 * 1024)
            while (it.read(buffer) != -1) Unit
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test fun sharedCopyOutlivesRecoveredPdf() {
        resumeAtPrompt(directory())
        val source = requireNotNull(vm.documentSession.directPdfSource)
        val expected = requireNotNull(args.getString("m52PdfSha"))
        check(vm.documentSession.canUseDirectPdf && digest(source) == expected)
        val handoff = AtomicReference<Uri>()
        main {
            activity.replaceNormalOperationsForTest(onPdfShareRequested = handoff::set)
            activity.sharePdfForTest()
        }
        await(20_000) { handoff.get() != null }
        val uri = handoff.get()
        assertTrue("Share must not grant access to the recovered working file", uri != source.toAndroidUri())
        assertEquals("shared_pdfs", uri.pathSegments.first())
        try {
            main { vm.clearScan() }
            ready()
            assertFalse(runBlocking { store.hasCheckpoint() })
            app.contentResolver.openFileDescriptor(uri, "r")!!.use { descriptor ->
                PdfRenderer(descriptor).use { assertEquals(2, it.pageCount) }
            }
            assertEquals(expected, digest(uri))
        } finally {
            app.contentResolver.delete(uri, null, null)
        }
    }

    @Test fun resumeImportedPdfAndPrepareLibraryEdit() {
        val root = directory()
        resumeAtPrompt(root)
        val session = vm.documentSession
        assertEquals(2, session.pages.size)
        assertTrue(session.canUseDirectPdf)
        assertEquals(session.directPdfSource, session.originalPdfSources.single())
        assertTrue(session.pages.all { it.sourceCategory == DocumentSourceCategory.RENDERED_PDF_PAGE })
        assertEquals(args.getString("m52PdfSha"), digest(session.originalPdfSources.single()))
        val originalUri = Uri.parse(requireNotNull(args.getString("m52SourceUri")))
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkUriPermission(
            originalUri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION))
        val denied = runCatching { app.contentResolver.openInputStream(originalUri)?.use { it.read() } }.exceptionOrNull()
        assertTrue("The original provider grant must be unavailable", denied is SecurityException)
        val repo = LibraryRepository(app)
        val title = "Synthetic M52 " + args.getString("m52Run")
        val saved = runBlocking { repo.saveSession(session, title) } as LibraryResult.Success
        val id = saved.value.id
        val original = runBlocking { repo.openDocument(id) } as LibraryResult.Success
        main { check(vm.openLibraryDocument(original.value.session)) }
        ready()
        main { check(vm.rotatePageClockwise(vm.documentPages.first().id.value)) }
        checkpointMatches { it.session.libraryDocument?.documentId == id &&
            it.session.pages.first().rotation == DocumentPageRotation.DEGREES_90 }
        val untouched = runBlocking { repo.openDocument(id) } as LibraryResult.Success
        assertEquals(DocumentPageRotation.DEGREES_0, untouched.value.session.pages.first().rotation)
        assertEquals(args.getString("m52PdfSha"), digest(untouched.value.session.originalPdfSources.single()))
        File(root, "synthetic-library-id").writeText(id)
        waitForHost(root)
    }

    @Test fun resumeLibraryEditAndSave() {
        val root = directory()
        resumeAtPrompt(root)
        val repo = LibraryRepository(app)
        val id = File(root, "synthetic-library-id").readText()
        val title = "Synthetic M52 " + args.getString("m52Run")
        val restored = vm.documentSession
        assertEquals(id, restored.libraryDocument?.documentId)
        assertEquals(title, restored.libraryDocument?.title)
        assertEquals(DocumentPageRotation.DEGREES_90, restored.pages.first().rotation)
        assertFalse(restored.canUseDirectPdf)
        val prior = runBlocking { repo.openDocument(id) } as LibraryResult.Success
        assertEquals(DocumentPageRotation.DEGREES_0, prior.value.session.pages.first().rotation)
        val saved = runBlocking { repo.saveSession(restored, title) } as LibraryResult.Success
        assertEquals(id, saved.value.id)
        val updated = runBlocking { repo.openDocument(id) } as LibraryResult.Success
        assertEquals(DocumentPageRotation.DEGREES_90, updated.value.session.pages.first().rotation)
        assertEquals(args.getString("m52PdfSha"), digest(updated.value.session.originalPdfSources.single()))
        main { check(vm.openLibraryDocument(updated.value.session)) }
        ready()
        assertFalse(runBlocking { store.hasCheckpoint() })
    }

    @Test fun failedCheckpointThenExplicitSaveAndSync() {
        val root = directory()
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val run = requireNotNull(args.getString("m52Run"))
        val folder = "Download/M52-$run/"
        val previous = ScanSyncCopies.folder(app)
        fun tree(path: String) = DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents", "primary:" + path.trimEnd('/'))
        fun published(): List<Long> = app.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf("_id"), "relative_path = ?", arrayOf(folder), null)!!.use { rows ->
                buildList { while (rows.moveToNext()) add(rows.getLong(0)) }
            }
        val recoveryDirectory = File(app.noBackupFilesDir, "editor-draft")
        ready()
        main { check(vm.documentPages.isEmpty() && vm.recovery!!.enabled) }
        check(!File(recoveryDirectory, "CURRENT").exists() && published().isEmpty())
        var writeProtected = false
        try {
            check(ScanSyncCopies.enableAfterConsent(app, tree(folder)))
            val source = sheet(root, "SAVE")
            main { vm.replaceScan(createScannerResultSummary(1, null), null, listOf(source)) }
            checkpointMatches { it.session.pages.single().rotation == DocumentPageRotation.DEGREES_0 }
            assertTrue(published().isEmpty())
            val before = File(recoveryDirectory, "CURRENT").readText()
            check(recoveryDirectory.setWritable(false, true))
            writeProtected = true
            main { check(vm.rotatePageClockwise(vm.documentPages.single().id.value)) }
            await(20_000) { vm.recovery!!.writeFailed }
            assertEquals(before, File(recoveryDirectory, "CURRENT").readText())
            assertTrue(published().isEmpty())
            File(root, "await-save").writeText("ok")
            // The driver enters the synthetic title and taps the real Save to RME button.
            await(90_000) { vm.documentSession.libraryDocument?.title == "M52$run" }
            val saved = vm.documentSession.libraryDocument!!
            val reopened = runBlocking { LibraryRepository(app).openDocument(saved.documentId) } as LibraryResult.Success
            assertEquals(DocumentPageRotation.DEGREES_90, reopened.value.session.pages.single().rotation)
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (published().isEmpty() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(80)
            val uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, published().single())
            app.contentResolver.openFileDescriptor(uri, "r")!!.use { descriptor ->
                PdfRenderer(descriptor).use { assertEquals(1, it.pageCount) }
            }
            check(recoveryDirectory.setWritable(true, true))
            writeProtected = false
            await(10_000) { vm.recovery!!.prompt == DraftPrompt.REMOVE_FAILED }
            main { vm.recovery!!.discardFromPrompt() }
            ready()
            assertFalse(runBlocking { store.hasCheckpoint() })
        } finally {
            if (writeProtected) check(recoveryDirectory.setWritable(true, true))
            if (previous == null) ScanSyncCopies.disable(app) else check(ScanSyncCopies.enableAfterConsent(app, tree(previous)))
        }
    }
}
