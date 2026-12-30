package org.synapseworks.pageharbor.document

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.IOException
import java.io.InputStream

/** Only this exact chain is reversible by [openPdfJpeg]. Check masks and decode parameters separately. */
internal fun PDImageXObject.hasPackedPdfJpeg(): Boolean {
    val filters = cosObject.getDictionaryObject(COSName.FILTER) as? COSArray ?: return false
    return filters.size() == 2 && filters.getObject(0) == COSName.FLATE_DECODE &&
        filters.getObject(1) == COSName.DCT_DECODE && cosObject.length in 1..MAX_PACKED_JPEG_BYTES.toLong()
}

internal fun PDImageXObject.openPdfJpeg(): InputStream =
    if (hasPackedPdfJpeg()) openPackedPdfJpeg(cosObject.createRawInputStream())
    else cosObject.createRawInputStream()

/**
 * Owns only fresh JPEGFactory images in one ordinary export. Keep the entire JPEG, including
 * colour and orientation markers. A standard PDF Flate wrapper can compress recurring regions
 * even after JPEG coding. Both streams use the document's bounded scratch storage.
 */
internal class PdfJpegResources(
    private val document: PDDocument,
    private val checkActive: () -> Unit,
) {
    // Length is a lookup hint only. Sharing requires byte equality, never just equal size.
    private val byLength = mutableMapOf<Long, PDImageXObject>()

    fun select(image: PDImageXObject): PDImageXObject {
        val raw = image.cosObject
        val length = raw.length
        if (length !in 1..MAX_PACKED_JPEG_BYTES.toLong() ||
            raw.getDictionaryObject(COSName.FILTER) != COSName.DCT_DECODE ||
            raw.getDictionaryObject(COSName.COLORSPACE) !in listOf(COSName.DEVICERGB, COSName.DEVICEGRAY) ||
            raw.containsKey(COSName.DECODE_PARMS)
        ) return image

        val previous = byLength[length]
        val result = try {
            when {
                previous != null && sameJpeg(image, previous) -> previous
                length >= 8192 -> packIfSmaller(image)
                else -> image
            }
        } catch (_: IOException) {
            // A failed optional scratch write must not damage the original stream.
            image
        }
        if (result !== image) raw.close()
        if (byLength.size < 64) byLength[length] = result
        return result
    }

    private fun sameJpeg(original: PDImageXObject, candidate: PDImageXObject): Boolean =
        original.cosObject.createRawInputStream().use { source ->
            candidate.openPdfJpeg().use { restored -> samePdfBytes(source, restored, checkActive) }
        }

    private fun packIfSmaller(image: PDImageXObject): PDImageXObject {
        val packed = PDImageXObject(document)
        val stream = packed.cosObject
        var keep = false
        try {
            stream.addAll(image.cosObject)
            image.cosObject.createRawInputStream().use { input ->
                stream.createRawOutputStream().use { deflatePdfJpeg(input, it, checkActive) }
            }
            if (!worthPackingPdfJpeg(image.cosObject.length, stream.length)) return image
            stream.setItem(COSName.FILTER, COSArray().apply {
                add(COSName.FLATE_DECODE)
                add(COSName.DCT_DECODE)
            })
            if (!sameJpeg(image, packed)) return image
            keep = true
            return packed
        } finally {
            if (!keep) stream.close()
        }
    }
}
