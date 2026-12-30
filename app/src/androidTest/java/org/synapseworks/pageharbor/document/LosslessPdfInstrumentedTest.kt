package org.synapseworks.pageharbor.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.document.searchablepdf.PdfBoxSearchablePdfGenerator
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfGenerationResult
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfPage
import org.synapseworks.pageharbor.document.searchablepdf.SearchablePdfRequest
import org.synapseworks.pageharbor.ocr.OcrPageLayout
import org.synapseworks.pageharbor.ocr.OcrPageResult
import org.synapseworks.pageharbor.ocr.OcrTextBounds
import org.synapseworks.pageharbor.ocr.OcrTextLine

class LosslessPdfInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val generator = PdfBoxSearchablePdfGenerator(context)

    @Test fun packedImagesPreservePixelsTextAndIndependentPageGeometry() = runBlocking {
        val jpeg = repeatedRows()
        verify(listOf(jpeg, jpeg), searchable = true)
        verify(listOf(jpeg), searchable = false)
        if (InstrumentationRegistry.getArguments().getString("m27Codec") == "yes") {
            for (id in listOf("01", "06", "09")) {
                verify(listOf(File(context.cacheDir, "m27-codec/dev$id.jpg").readBytes()), searchable = false)
            }
        }
    }

    private suspend fun verify(images: List<ByteArray>, searchable: Boolean) {
        val pages = images.mapIndexed { index, bytes ->
            val text = "Știință 173,92 EUR $index"
            val line = OcrTextLine(text, OcrTextBounds(20f, 20f, 360f, 48f))
            val ocr = OcrPageResult(index, text, layout = OcrPageLayout(800, 1200, lines = listOf(line)))
            SearchablePdfPage({ bytes.inputStream() }, ocr.takeIf { searchable })
        }
        val original = File.createTempFile("jpeg-baseline-", ".pdf", context.cacheDir)
        val candidate = File.createTempFile("jpeg-packed-", ".pdf", context.cacheDir)
        try {
            for (output in listOf(original, candidate)) {
                val request = SearchablePdfRequest(pages, output)
                val result = generator.generate(
                    if (output == original) request else request.copy(packJpegResources = true),
                )
                assertTrue(result is SearchablePdfGenerationResult.Success)
            }
            assertTrue(candidate.length() < original.length())
            PDDocument.load(original).use { first ->
                PDDocument.load(candidate).use { second ->
                    assertEquals(images.size, second.numberOfPages)
                    val text = PDFTextStripper().getText(first)
                    assertEquals(text, PDFTextStripper().getText(second))
                    if (searchable) assertTrue(text.isNotBlank())
                    var shared: PDImageXObject? = null
                    for (i in images.indices) {
                        fun image(doc: PDDocument): PDImageXObject {
                            val resources = doc.getPage(i).resources
                            return resources.getXObject(resources.xObjectNames.single()) as PDImageXObject
                        }
                        val old = image(first)
                        val selected = image(second)
                        assertEquals(COSName.DCT_DECODE, old.cosObject.getDictionaryObject(COSName.FILTER))
                        assertTrue(selected.hasPackedPdfJpeg())
                        assertEquals(old.width, selected.width)
                        assertEquals(old.height, selected.height)
                        assertArrayEquals(images[i], selected.openPdfJpeg().use { it.readBytes() })
                        if (i > 0) assertSame(shared?.cosObject, selected.cosObject)
                        shared = selected
                        assertArrayEquals(first.getPage(i).contents.use { it.readBytes() },
                            second.getPage(i).contents.use { it.readBytes() })
                    }
                }
            }
            for (i in images.indices) {
                val before = render(original, i)
                try {
                    val after = render(candidate, i)
                    try { assertTrue(before.sameAs(after)) } finally { after.recycle() }
                } finally { before.recycle() }
            }
            instrumentation.sendStatus(0, Bundle().apply {
                putString("lossless_bytes", listOf(images.size, original.length(), candidate.length()).joinToString())
            })
        } finally {
            original.delete()
            candidate.delete()
        }
    }

    private fun render(file: File, index: Int): Bitmap {
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return PdfRenderer(fd).use { renderer ->
            renderer.openPage(index).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    private fun repeatedRows(): ByteArray {
        val bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f }
            repeat(30) {
                canvas.drawText("123,45 EUR   |   Știință    |   synthetic invoice", 24f, 40f + 32 * it, paint)
            }
            ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it))
                it.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
