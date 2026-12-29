package org.synapseworks.pageharbor.quality

import android.app.Application
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.synapseworks.pageharbor.PageHarborSessionViewModel
import org.synapseworks.pageharbor.document.*
import org.synapseworks.pageharbor.document.capture.ContinuousCaptureViewModel
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Test
import org.synapseworks.pageharbor.document.crop.ImportCropProcessor
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.ocr.MlKitOcrEngine
import org.synapseworks.pageharbor.ocr.OcrPage

/** Replay only the two known synthetic chart photographs. Neither the gallery nor camera is opened. */
class PhotographedPageTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val charts = listOf(
        "26" to "d0589673e04c521da4c781e32d19a64fe3a7ffcb91170d844d4f7e48b2c1c7d1",
        "27" to "3f288321428a4fde28d7f73b20f80fa5e37453344d95e1a6b010529d34e835ea",
    )

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val block = ByteArray(65536)
            while (true) {
                val n = input.read(block)
                if (n < 0) break
                digest.update(block, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    private fun uri(file: File) = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)

    @Test fun replay() = runBlocking {
        Assume.assumeTrue(args.getString("physicalCharts") == "yes")
        check(app.packageName.endsWith(".phase2test"))
        val processor = ImportCropProcessor(app)
        for ((key, expected) in charts) {
            val file = File(app.cacheDir, "shared-pdfs/chart-$key.jpg")
            check(hash(file) == expected)
            val page = DocumentPage(DocumentPageId(1), DocumentResource(uri(file).toString(),
                DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentSourceCategory.SCAN,
                imageMetadata = DocumentImageMetadata(file.length(), 3024, 4032))
            val dir = processor.begin()
            try {
                val start = SystemClock.elapsedRealtime()
                val source = processor.analyze(dir, page)
                val crop = requireNotNull(source.proposal)
                check(requireNotNull(source.initialPreview).file.isFile)
                val shown = SystemClock.elapsedRealtime()
                val corrected = processor.prepare(dir, page, source, crop)
                val end = SystemClock.elapsedRealtime()
                val result = File(requireNotNull(corrected.source.ownedTemporaryFile).path)
                val (width, height) = crop.outputSize(3024, 4032)
                val stats = Bundle()
                stats.putLong("review_$key", shown - start)
                stats.putLong("apply_$key", end - shown)
                if (args.getString("inspect") == "yes") {
                    for (filter in listOf(DocumentFilter.ORIGINAL, DocumentFilter.AUTO_ENHANCE, DocumentFilter.DOCUMENT_CLEANUP)) {
                        val dest = File(app.cacheDir, "chart-$key-$filter.jpg")
                        val begin = SystemClock.elapsedRealtime()
                        if (filter == DocumentFilter.ORIGINAL) result.copyTo(dest, overwrite = true)
                        else check(writeFilteredJpegToDestination({ result.inputStream() }, dest.outputStream(),
                            filter, imageMetadata = DocumentImageMetadata(result.length(), width, height)) == PageExportResult.Success)
                        stats.putLong("ms_${key}_$filter", SystemClock.elapsedRealtime() - begin)
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(dest.path, bounds)
                        check(bounds.outWidth == width && bounds.outHeight == height)
                        val ocr = MlKitOcrEngine().recognize(listOf(OcrPage { dest.inputStream() })).pages.single()
                        check(ocr.error == null)
                        val words = ocr.text.split(Regex("\\s+"))
                        stats.putInt("tokens_${key}_$filter", listOf("RME","192","SYNTHETIC","PAGE","ALPHA","1234").count { it in words })
                    }
                }
                inst.sendStatus(0, stats)
            } finally { processor.finish(dir, emptySet()) }
            check(!dir.exists() && hash(file) == expected)
        }
    }

    /** Starts at JPEG delivery. No sensor, user interaction, UI latency or recipient handoff. */
    @Test fun deliveredJpegToStandalonePdf() = runBlocking {
        Assume.assumeTrue(args.getString("physicalCharts") == "yes")
        check(app.packageName.endsWith(".phase2test"))
        val factory = ViewModelProvider.AndroidViewModelFactory(app.applicationContext as Application)
        for ((key, expected) in charts) {
            val file = File(app.cacheDir, "shared-pdfs/chart-$key.jpg")
            check(hash(file) == expected)
            val store = ViewModelStore()
            val owner = PageHarborSessionViewModel()
            val model = ViewModelProvider(store, factory)[ContinuousCaptureViewModel::class.java]
            val ready = CountDownLatch(1)
            lateinit var target: File
            lateinit var complete: (Boolean) -> Unit
            try {
                inst.runOnMainSync {
                    check(model.open(requireNotNull(owner.beginContinuousRequest()), owner.documentRevision, singlePage = true))
                    model.capture { output, callback ->
                        target = output
                        complete = callback
                        ready.countDown()
                    }
                }
                check(ready.await(10, TimeUnit.SECONDS))
                file.copyTo(target, overwrite = true)
                val start = SystemClock.elapsedRealtimeNanos()
                complete(true)
                withTimeout(10000) { while (model.state?.busy != false) delay(1) }
                val accepted = SystemClock.elapsedRealtimeNanos()
                val captured = requireNotNull(model.state).pages.single().file
                val input = requireNotNull(model.input())
                inst.runOnMainSync {
                    check(owner.completeContinuousRequest(model.request!!, model.state!!.revision, input))
                    model.transferred()
                }
                val pages = (normalPdfExportPlan(owner.documentSession) as NormalPdfExportPlan.RecomposeFromPages).pages
                val writing = SystemClock.elapsedRealtimeNanos()
                val pdf = recomposeNormalPdf(app, pages) as NormalPdfRecompositionResult.Ready
                try {
                    val end = SystemClock.elapsedRealtimeNanos()
                    PdfRenderer(ParcelFileDescriptor.open(pdf.file, ParcelFileDescriptor.MODE_READ_ONLY)).use {
                        check(it.pageCount == 1)
                        it.openPage(0).use { page -> check(page.width > 0 && page.height > page.width) }
                    }
                    check(hash(captured) == expected)
                    inst.sendStatus(0, Bundle().apply {
                        putLong("accepted_us_$key", (accepted - start) / 1000)
                        putLong("write_us_$key", (end - writing) / 1000)
                        putLong("total_us_$key", (end - start) / 1000)
                        putLong("bytes_$key", pdf.file.length())
                    })
                } finally { deleteNormalPdfRecomposition(pdf.file) }
                inst.runOnMainSync { owner.clearScan() }
                check(!captured.exists() && !pdf.file.exists())
            } finally {
                inst.runOnMainSync {
                    model.request?.let(owner::cancelContinuousRequest)
                    model.cancel()
                    store.clear()
                    owner.clearScan()
                }
            }
            check(hash(file) == expected)
        }
    }
}
