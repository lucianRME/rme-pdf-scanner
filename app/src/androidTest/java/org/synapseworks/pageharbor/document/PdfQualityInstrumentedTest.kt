package org.synapseworks.pageharbor.document

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.DocumentFilter

class PdfQualityInstrumentedTest {
    @Test fun profilesPreserveSourcesPageOrderAndReadableQr() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(ctx.cacheDir, "quality-test").apply { mkdirs() }
        val trace = File(ctx.cacheDir, "quality-measurements.tsv")
        val photo = if (InstrumentationRegistry.getArguments().getString("m89Photo") == "true")
            requireNotNull(BitmapFactory.decodeFile(File(ctx.cacheDir, "m89-test-photo.jpg").path)) else null
        val sources = List(2) { index -> File(folder, "$index.jpg").also { createPage(it, index, photo) } }
        photo?.recycle()
        fun hash(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
        val before = sources.map(::hash)
        val evidence = if (InstrumentationRegistry.getArguments().getString("m89Samples") == "true")
            File(ctx.cacheDir, "m89-synthetic-results").apply { mkdirs() } else null
        val pages = sources.mapIndexed { i, file ->
            NormalPdfPage(i.toLong(), DocumentResource(Uri.fromFile(file).toString(), DocumentResourceOwnership.USER_OR_EXTERNAL),
                DocumentFilter.ORIGINAL, rotation = if (i == 0) DocumentPageRotation.DEGREES_0 else DocumentPageRotation.DEGREES_90)
        }
        try {
            val ordinary = (recomposeNormalPdf(ctx, pages) as NormalPdfRecompositionResult.Ready).file
            try {
                trace.writeText("profile\tbytes\tordinary_bytes\tprepare_ms\tpss_kib_after\tpages\tqr\n")
                for (quality in PdfQuality.entries) {
                    val start = SystemClock.elapsedRealtime()
                    val file = smallerScanPdf(ctx, Uri.fromFile(ordinary), pages, 2, quality)
                    try {
                        if (quality == PdfQuality.ORIGINAL) assertNull(file) else assertNotNull(quality.name, file)
                        val selected = file ?: ordinary
                        val elapsed = SystemClock.elapsedRealtime() - start
                        evidence?.let { selected.copyTo(File(it, quality.name + ".pdf"), overwrite = true) }
                        verifyPages(selected)
                        trace.appendText("${quality.name}\t${selected.length()}\t${ordinary.length()}\t$elapsed\t${android.os.Debug.getPss()}\t2\tdecoded\n")
                    } finally { file?.delete() }
                }
                if (evidence != null) {
                    val compact = File(evidence, "VERY_SMALL.pdf")
                    val retry = smallerScanPdf(ctx, Uri.fromFile(compact), null, 2, PdfQuality.BALANCED)
                    try {
                        val kept = retry ?: compact
                        assertTrue(kept.length() <= compact.length())
                        verifyPages(kept)
                        File(evidence, "already-compact.tsv").writeText(
                            "input_bytes\tselected_bytes\tretained_ordinary\n" +
                                "${compact.length()}\t${kept.length()}\t${retry == null}\n")
                    } finally { retry?.delete() }
                }
                val direct = smallerScanPdf(ctx, Uri.fromFile(ordinary), null, 2, PdfQuality.SMALL)
                assertNotNull(direct)
                try { verifyPages(requireNotNull(direct)) } finally { direct?.delete() }
                val unavailable = File(folder, "not-a-directory").apply { writeText("synthetic obstruction") }
                val storageFailure = object : android.content.ContextWrapper(ctx) {
                    override fun getCacheDir(): File = unavailable
                }
                assertNull(smallerScanPdf(storageFailure, Uri.fromFile(ordinary), pages, 2, PdfQuality.SMALL))
                val workspace = File(ctx.cacheDir, "normal-pdfs")
                val existing = workspace.list().orEmpty().toSet()
                val cancelled = launch(Dispatchers.IO) {
                    smallerScanPdf(ctx, Uri.fromFile(ordinary), pages, 2, PdfQuality.SMALL)?.delete()
                }
                cancelled.cancelAndJoin()
                assertEquals(existing, workspace.list().orEmpty().toSet())
                assertEquals(before, sources.map(::hash))
            } finally { ordinary.delete() }
        } finally { folder.deleteRecursively() }
        Unit
    }

    @Test fun mixedCompressionKeepsTheAlreadySmallerJpegIntact() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(ctx.cacheDir, "mixed-quality").apply { mkdirs() }
        val sources = List(2) { File(folder, "$it.jpg") }
        val pages = sources.mapIndexed { i, file ->
            NormalPdfPage(i.toLong(), DocumentResource(Uri.fromFile(file).toString(),
                DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentFilter.ORIGINAL)
        }
        fun firstImage(pdf: File) = PDDocument.load(pdf).use { doc ->
            val resources = doc.getPage(0).resources
            val image = resources.getXObject(resources.xObjectNames.single()) as PDImageXObject
            image.cosObject.createRawInputStream().use { it.readBytes() }
        }
        try {
            createPage(sources[0], 0, null, quality = 42)
            createPage(sources[1], 1, null)
            val ordinary = (recomposeNormalPdf(ctx, pages) as NormalPdfRecompositionResult.Ready).file
            try {
                val compact = requireNotNull(smallerScanPdf(ctx, Uri.fromFile(ordinary), pages, 2, PdfQuality.BALANCED))
                try {
                    assertTrue(compact.length() < ordinary.length())
                    assertEquals(2, PDDocument.load(compact).use { it.numberOfPages })
                    val before = firstImage(ordinary)
                    val after = firstImage(compact)
                    InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                        putString("mixed_bytes", listOf(ordinary.length(), compact.length(), before.size, after.size).joinToString())
                    })
                    assertArrayEquals(before, after)
                } finally { compact.delete() }
            } finally { ordinary.delete() }
        } finally { folder.deleteRecursively() }
        Unit
    }

    private fun createPage(file: File, index: Int, photo: Bitmap?, quality: Int = 98) {
        val bitmap = Bitmap.createBitmap(1600, 2100, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.textSize = 36f
            canvas.drawText("Synthetic page ${index + 1}", 60f, 90f, paint)
            paint.textSize = 16f
            repeat(40) { canvas.drawText("Small type, sample 0189 ABCDEF", 60f, 160f + it * 40, paint) }
            val qr = QRCodeWriter().encode("RME-191-$index", BarcodeFormat.QR_CODE, 400, 400)
            for (y in 0 until qr.height) for (x in 0 until qr.width) {
                if (qr[x, y]) bitmap.setPixel(700 + x, 360 + y, Color.BLACK)
            }
            val random = java.util.Random(index.toLong())
            val row = IntArray(1200)
            for (y in 1150 until 2050) {
                for (x in row.indices) row[x] = Color.rgb(x / 8 + random.nextInt(45), y / 16, random.nextInt(256))
                bitmap.setPixels(row, 0, row.size, 80, y, row.size, 1)
            }
            photo?.let { canvas.drawBitmap(it, null, Rect(780, 1340, 1490, 1940), Paint(Paint.FILTER_BITMAP_FLAG)) }
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it)) }
        } finally { bitmap.recycle() }
    }

    private fun verifyPages(file: File) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                assertEquals(2, pdf.pageCount)
                repeat(2) { index -> pdf.openPage(index).use { page ->
                    val width = if (index == 0) 800 else 1050
                    val height = if (index == 0) 1050 else 800
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val pixels = IntArray(width * height)
                        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                        val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels))))
                        assertEquals("RME-191-$index", decoded.text)
                    } finally { bitmap.recycle() }
                } }
            }
        }
    }
}
