package org.synapseworks.pageharbor.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import org.synapseworks.pageharbor.document.session.DocumentImageMetadata
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.document.session.toAndroidUri
import org.synapseworks.pageharbor.image.DocumentFilter

/** Returns a verified, smaller private copy. The caller retains ownership of its ordinary output. */
internal suspend fun smallerScanPdf(
    context: Context,
    original: Uri,
    pages: List<NormalPdfPage>?,
    pageCount: Int,
    quality: PdfQuality,
): File? {
    if (quality == PdfQuality.ORIGINAL || pageCount !in 1..100) return null
    val job = currentCoroutineContext()
    val root = File(context.cacheDir, "normal-pdfs")
    if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) return null
    var candidate: File? = null
    var jpeg: File? = null
    try {
        val bytes = context.contentResolver.openAssetFileDescriptor(original, "r")?.use { it.length } ?: return null
        if (bytes !in 1L..96L * 1024 * 1024 || android.os.StatFs(root.path).availableBytes < 3 * bytes + 8L * 1024 * 1024) return null
        PDFBoxResourceLoader.init(context.applicationContext)
        val memory = MemoryUsageSetting.setupMixed(4L * 1024 * 1024, 192L * 1024 * 1024).setTempDir(root)
        val output = File.createTempFile("normal-", ".pdf", root).also { candidate = it }
        val scratch = File.createTempFile("normal-visual-", ".jpg", root).also { jpeg = it }
        val input = context.contentResolver.openInputStream(original) ?: return null
        input.use { stream -> PDDocument.load(stream, memory).use { pdf ->
            if (pdf.isEncrypted || pdf.numberOfPages != pageCount || pdf.documentCatalog.acroForm != null ||
                pdf.signatureDictionaries.isNotEmpty()) return null
            val images = PdfJpegResources(pdf) { job.ensureActive() }
            var replaced = false
            for ((index, page) in pdf.pages.withIndex()) {
                job.ensureActive()
                val resources = page.resources ?: return null
                val name = resources.xObjectNames.singleOrNull() ?: return null
                val image = resources.getXObject(name) as? PDImageXObject ?: return null
                // Replacing a mask, color transform or non-JPEG image would change its meaning.
                val directJpeg = image.cosObject.getDictionaryObject(COSName.FILTER) == COSName.DCT_DECODE
                if ((!directJpeg && !image.hasPackedPdfJpeg()) ||
                    image.cosObject.getDictionaryObject(COSName.COLORSPACE) !in setOf(COSName.DEVICERGB, COSName.DEVICEGRAY) ||
                    listOf(COSName.MASK, COSName.SMASK, COSName.DECODE, COSName.DECODE_PARMS).any { image.cosObject.containsKey(it) }
                ) return null
                val source = pages?.get(index)
                val open = if (source != null) {
                    { context.contentResolver.openInputStream(source.source.toAndroidUri()) }
                } else {
                    { image.openPdfJpeg() }
                }
                // PDF image placement ignores JPEG EXIF; decline ambiguous direct-scanner input.
                if (source == null && readOrientation(open) != androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL) return null
                val result = scratch.outputStream().use { out ->
                    writeSizedJpegToDestination(open, out, source?.filter ?: DocumentFilter.ORIGINAL,
                        source?.rotation ?: DocumentPageRotation.DEGREES_0, source?.imageMetadata ?: DocumentImageMetadata(),
                        SizedJpegEncoding(quality.longestEdge, quality.longestEdge, quality.jpegQuality),
                        isCancellationRequested = { !job.isActive },
                        adjustments = source?.adjustments ?: org.synapseworks.pageharbor.image.ManualImageAdjustments(),
                        annotations = source?.annotations ?: org.synapseworks.pageharbor.document.annotation.AnnotationLayer.EMPTY)
                }
                if (result != PageExportResult.Success) return null
                // A smaller overall file can hide individual JPEGs that grew and lost detail.
                // Keep the existing visual exactly as embedded when re-encoding cannot help.
                val originalLength = image.cosObject.length
                if (originalLength > 0 && scratch.length() >= originalLength) continue
                val encoded = scratch.inputStream().use { JPEGFactory.createFromStream(pdf, it) }
                resources.put(name, images.select(encoded))
                replaced = true
            }
            if (!replaced) return null
            pdf.save(output)
        } }
        if (output.length() !in 1 until bytes) return null
        ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount != pageCount) return null
                val probe = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                try {
                    repeat(pageCount) { index ->
                        job.ensureActive()
                        renderer.openPage(index).use { it.render(probe, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                    }
                } finally { probe.recycle() }
            }
        }
        candidate = null
        return output
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return null
    } finally {
        jpeg?.delete()
        candidate?.delete()
    }
}
