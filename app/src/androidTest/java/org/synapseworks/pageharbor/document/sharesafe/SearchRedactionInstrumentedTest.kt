package org.synapseworks.pageharbor.document.sharesafe

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.security.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.document.redaction.*
import org.synapseworks.pageharbor.document.session.DocumentImageMetadata
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.ocr.OcrPageResult

class SearchRedactionInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val output = File(context.cacheDir, "m55-synthetic")
    private val retain get() = InstrumentationRegistry.getArguments().getString("m55Evidence") == "true"

    private fun fixture(index: Int, noisy: Boolean = false): ShareSafeDocumentPage {
        val width = if (noisy) 1200 else 680
        val height = if (noisy) 960 else 420
        val original = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.WHITE)
        val canvas = Canvas(original)
        if (noisy) {
            val random = Random(index)
            val row = IntArray(width)
            for (y in 420 until height) {
                for (x in row.indices) {
                    val v = random.nextInt(90, 256)
                    row[x] = Color.rgb(v, v, v)
                }
                original.setPixels(row, 0, width, 0, y, width, 1)
            }
        }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f; color = Color.BLACK }
        canvas.drawText("ORCHID", 80f, 110f, ink)
        canvas.drawText("ORCHID", 80f, 230f, ink)
        canvas.drawText("PUBLIC $index", 80f, 350f, ink)
        val rotation = DocumentPageRotation.entries[index % 4]
        val image = Bitmap.createBitmap(original, 0, 0, width, height, Matrix().apply {
            postRotate(-90f * (index % 4))
        }, false)
        val bytes = ByteArrayOutputStream().use {
            assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 95, it))
            it.toByteArray()
        }
        val metadata = DocumentImageMetadata(bytes.size.toLong(), image.width, image.height)
        image.recycle()
        if (original !== image) original.recycle()
        val open = { bytes.inputStream() }
        return ShareSafeDocumentPage(
            SecureRedactedPdfPage("sheet-$index", open, metadata, requireNotNull(secureRedactionSha256(open)),
                emptyList(), rotation = rotation, effectiveOcr = OcrPageResult(index, "ORCHID")),
            Uri.EMPTY,
        )
    }

    private fun document(n: Int, noisy: Boolean = false) =
        ShareSafeDocumentInput("Synthetic", List(n) { fixture(n - 1 - it, noisy) }, 1)

    private suspend fun RedactionSearch.settle() {
        withTimeout(240_000) { while (busy) delay(15) }
    }

    @Test fun correctionsMissingGeometryOverflowAndCancellation() = runBlocking {
        val raw = fixture(0)
        val corrected = raw.copy(corrected = true, source = raw.source.copy(
            effectiveOcr = OcrPageResult(0, "CORRECTED ".repeat(1001)),
        ))
        val editor = RedactionSearch(ShareSafeDocumentInput("Test", listOf(corrected), 0), this) {}
        editor.start("corrected")
        editor.settle()
        assertTrue(editor.results.truncated)
        assertTrue(editor.results.hits.all { it.boxes.isEmpty() })
        assertFalse(editor.canRefresh)
        editor.select(true)
        assertTrue(editor.selected.isEmpty())
        editor.addManual()
        assertFalse(editor.canPreview)
        editor.edit("new")
        editor.settle()
        assertTrue(editor.canPreview)
        editor.close()
        val second = RedactionSearch(document(4), this) {}
        second.start("orchid")
        second.settle()
        assertTrue(second.results.hits.all { it.boxes.isEmpty() })
        second.load(true)
        yield()
        second.cancelRecognition()
        second.settle()
        assertFalse(second.refreshed)
        assertTrue(second.selected.isEmpty())
        second.close()
        assertEquals("", second.query)
    }

    @Test fun revisionChangeBackAndInterruptionInvalidatePreparedOutput() = runBlocking {
        var current = true
        val handle = SavedStateHandle()
        val model = ShareSafeCopyWorkflowViewModel(context, handle)
        val input = document(2)
        withContext(Dispatchers.Main) {
            model.open(input) { current }
            model.startSearch("ORCHID")
            val editor = requireNotNull(model.search)
            editor.settle()
            editor.load(true)
            editor.settle()
            assertEquals(4, editor.results.hits.size)
            editor.select(true)
            editor.review(true)
            editor.goToPage(1)
            model.back()
            assertEquals(2, editor.position)
            assertEquals(1, editor.current?.occurrence?.page)
            assertFalse(editor.reviewing)
            editor.goToPage(0)
            assertEquals(0, editor.position)
            editor.addTerm()
            editor.edit("PUBLIC")
            editor.settle()
            assertEquals(6, editor.results.hits.size)
            assertEquals(4, editor.selected.size)
            editor.clear()
            editor.select(false)
            editor.adjust(RedactionBounds(.7f, .8f, .8f, .9f))
            val region = editor.regions.single()
            val minimum = requireNotNull(editor.current).boxes.single()
            assertTrue(region.bounds.left <= minimum.left && region.bounds.right >= minimum.right)
            editor.addManual()
            assertEquals(1, editor.manual)
            model.prepare()
            assertTrue(model.state is ShareSafeCopyWorkflowState.Configure)
            editor.review(true)
            assertNull(editor.confirmedInput(input.copy(pages = input.pages.reversed())))
            model.prepare()
            model.back()
            assertTrue(model.state is ShareSafeCopyWorkflowState.Configure)
            assertTrue(handle.keys().all { handle.get<Any>(it) is Boolean })
            model.prepare()
            withTimeout(30_000) { while (model.state is ShareSafeCopyWorkflowState.Preparing) delay(50) }
            val prepared = (model.state as ShareSafeCopyWorkflowState.Prepared).prepared
            val file = prepared.artifact.file
            assertTrue(file.exists())
            assertNotNull(model.verifiedShareUri())
            model.back()
            assertFalse(file.exists())
            assertNull(model.verifiedShareUri())
            model.back()
            assertEquals(1, editor.selected.size)
            assertFalse(editor.reviewing)
            current = false
            assertFalse(model.checkDocument())
            assertNull(model.search)
            assertTrue(editor.terms.isEmpty())
            assertEquals(ShareSafeCopyWorkflowState.Hidden, model.state)
        }
    }

    @Test fun lockDropsTransientSearchAndCannotResumePreparedOutput() {
        val input = document(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var editor: RedactionSearch
            scenario.onActivity { activity ->
                val models = ViewModelProvider(activity)
                val model = models[ShareSafeCopyWorkflowViewModel::class.java]
                model.open(input)
                model.startSearch("SYNTHETIC")
                editor = requireNotNull(model.search)
                val lock = models[AppLockViewModel::class.java]
                lock.setup(AutoLockTimeout.IMMEDIATELY, AppLockAuthenticationAvailability.AVAILABLE)
                lock.lockNow()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val models = ViewModelProvider(activity)
                val model = models[ShareSafeCopyWorkflowViewModel::class.java]
                val lock = models[AppLockViewModel::class.java]
                try {
                    assertEquals(AppLockPhase.LOCKED, lock.state.value.phase)
                    assertTrue(editor.query.isEmpty())
                    assertNull(model.search)
                    assertTrue(model.state is ShareSafeCopyWorkflowState.Hidden)
                    assertFalse(model.markSavePickerOpen())
                } finally {
                    val request = requireNotNull(lock.beginAuthentication(AppLockAuthenticationAvailability.AVAILABLE))
                    lock.onAuthenticationResult(request.id, AppLockAuthenticationResult.Success)
                    lock.disableAfterAuthentication()
                }
                assertNull(model.search)
            }
        }
    }

    @Test fun multiLineAndManualMasksShareOneVerifiedOutput() = runBlocking {
        val input = document(1)
        val editor = RedactionSearch(input, this) {}
        editor.start("orchid   ORCHID")
        editor.settle()
        editor.load(true)
        editor.settle()
        assertEquals(2, editor.results.hits.single().boxes.size)
        editor.select(false)
        editor.addManual()
        editor.adjust(RedactionBounds(.76f, .8f, .92f, .91f))
        editor.review(true)
        val plan = requireNotNull(editor.confirmedInput(input))
        assertEquals(3, plan.pages.single().redactions.size)
        assertTrue(input.pages.single().redactions.isEmpty())
        val engine = ShareSafeCopyEngine(context)
        val result = engine.prepareDocument(plan, ShareSafeRecipe.ARCHIVE_DOCUMENT,
            ShareSafeWatermarkConfig(), ShareSafeTargetSizeConfig(), 1)
        val verified = (result as ShareSafePrepareResult.Success).prepared
        try {
            assertTrue(engine.revalidateFinal(verified, 1))
            assertEquals(3, verified.artifact.policy.pages.single().requiredOpaqueBlackRegions.size)
            if (retain) {
                output.mkdirs()
                verified.artifact.file.copyTo(File(output, "mixed.pdf"), overwrite = true)
            }
        } finally {
            engine.discard(verified)
            editor.close()
        }
    }

    @Test fun rotatedReorderedImageCopyAndRecompression() = runBlocking {
        verify(4, true)
    }

    @Test fun measureSyntheticScans() = runBlocking {
        if (retain) for (count in listOf(1, 10, 100, 500)) verify(count, false)
    }

    private suspend fun verify(n: Int, noisy: Boolean) = coroutineScope {
        val input = document(n, noisy)
        val pss = AtomicLong()
        val sample = launch(Dispatchers.IO) {
            while (isActive) {
                pss.set(maxOf(pss.get(), Debug.getPss()))
                delay(120)
            }
        }
        val clock = SystemClock::elapsedRealtimeNanos
        val editor = RedactionSearch(input, this) {}
        editor.start("")
        editor.settle()
        val began = clock()
        editor.load(true)
        editor.settle()
        val ocr = clock()
        editor.edit("rch")
        editor.settle()
        val matched = clock()
        val hits = editor.results.hits
        assertEquals(n * 2, hits.size)
        assertFalse(editor.results.truncated)
        assertTrue(hits.none { it.boxes.isEmpty() })
        val navStart = clock()
        repeat(1000) { editor.goToMatch(1) }
        val navEnd = clock()
        editor.goToMatch(0)
        repeat(n) {
            editor.select(false)
            editor.goToMatch(2)
        }
        assertEquals(n, editor.selected.size)
        editor.review(true)
        val copy = requireNotNull(editor.confirmedInput(input))
        val planned = clock()
        val engine = ShareSafeCopyEngine(context)
        val result = engine.prepareDocument(
            copy, ShareSafeRecipe.ARCHIVE_DOCUMENT, ShareSafeWatermarkConfig(),
            ShareSafeTargetSizeConfig(noisy, 1_250_000L), 1,
        )
        val built = clock()
        assertTrue("pipeline $n $result", result is ShareSafePrepareResult.Success)
        val pdf = (result as ShareSafePrepareResult.Success).prepared
        val dest = File.createTempFile("verified", ".pdf", context.cacheDir)
        try {
            assertEquals(ShareSafeSearchableTextStatus.NOT_PRESENT, pdf.searchableTextStatus)
            assertEquals(n, pdf.pageCount)
            if (noisy) assertTrue(pdf.performance.compressionMillis > 0)
            val saved = ShareSafeDestinationWriter(context).write(pdf, 1, Uri.fromFile(dest))
            assertTrue("destination $saved", saved is ShareSafeDestinationResult.Success)
            val exported = clock()
            val uri = requireNotNull(shareSafeShareUri(context, pdf, 1))
            val digest = secureRedactionSha256 { context.contentResolver.openInputStream(uri) }
            assertEquals(pdf.sha256, digest)
            assertEquals(pdf.sha256, secureRedactionSha256(dest::inputStream))
            val shared = clock()
            input.pages.forEach { assertEquals(it.source.expectedSourceSha256, secureRedactionSha256(it.source.openSource)) }
            val perf = pdf.performance
            if (retain) {
                output.mkdirs()
                dest.copyTo(File(output, "$n.pdf"), overwrite = true)
                val report = JSONObject().apply {
                    put("pages", n)
                    put("inputBytes", input.pages.sumOf { it.source.imageMetadata.sourceByteCount ?: 0L })
                    put("ocrMs", (ocr - began) / 1e6)
                    put("liveSearchMs", (matched - ocr) / 1e6)
                    put("meanNavigationUs", (navEnd - navStart) / 1e6)
                    put("selectionAndPlanMs", (planned - navEnd) / 1e6)
                    put("prepareAndVerifyMs", (built - planned) / 1e6)
                    put("sanitizationMs", perf.sanitizationMillis)
                    put("compressionMs", perf.compressionMillis)
                    put("finalVerifyMs", perf.finalVerificationMillis)
                    put("saveAndReverifyMs", (exported - built) / 1e6)
                    put("shareAndDigestMs", (shared - exported) / 1e6)
                    put("peakPssKiB", pss.get())
                    put("sha256", digest)
                    put("bytes", pdf.bytes)
                }
                File(output, "$n.json").writeText(report.toString())
            }
            pdf.artifact.file.appendBytes(byteArrayOf(1))
            assertNull(shareSafeShareUri(context, pdf, 1))
            assertTrue(ShareSafeDestinationWriter(context).write(pdf, 1, Uri.fromFile(dest)) is ShareSafeDestinationResult.Failure)
        } finally {
            sample.cancelAndJoin()
            editor.close()
            engine.discard(pdf)
            dest.delete()
        }
    }
}
