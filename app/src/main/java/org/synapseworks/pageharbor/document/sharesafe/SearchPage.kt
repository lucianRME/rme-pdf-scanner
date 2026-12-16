package org.synapseworks.pageharbor.document.sharesafe

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import org.synapseworks.pageharbor.document.PageExportResult
import org.synapseworks.pageharbor.document.SizedJpegEncoding
import org.synapseworks.pageharbor.document.readImageBounds
import org.synapseworks.pageharbor.document.readOrientation
import org.synapseworks.pageharbor.document.redaction.SecureRedactedPdfPage
import org.synapseworks.pageharbor.document.redaction.effectiveDimensions
import org.synapseworks.pageharbor.document.redaction.secureRedactionSha256
import org.synapseworks.pageharbor.document.session.documentWorkingSampleSize
import org.synapseworks.pageharbor.document.writeSizedJpegToDestination
import org.synapseworks.pageharbor.ocr.OcrEngine
import org.synapseworks.pageharbor.ocr.OcrPage

/** Bound by object identity to one immutable session snapshot. Never cache across edits. */
internal class SearchPage(val source: SecureRedactedPdfPage) {
    private val dimensions by lazy {
        val raw = requireNotNull(readImageBounds(source.openSource))
        val sample = requireNotNull(documentWorkingSampleSize(raw.first, raw.second))
        effectiveDimensions(
            (raw.first + sample - 1) / sample to (raw.second + sample - 1) / sample,
            readOrientation(source.openSource), source.rotation,
        )
    }

    val width get() = dimensions.first
    val height get() = dimensions.second

    private fun render(cancelled: () -> Boolean): ByteArray {
        check(secureRedactionSha256(source.openSource) == source.expectedSourceSha256)
        val output = ByteArrayOutputStream()
        val written = writeSizedJpegToDestination(
            openSource = source.openSource, destination = output,
            filter = source.filter, rotation = source.rotation, imageMetadata = source.imageMetadata,
            adjustments = source.adjustments, annotations = source.annotations,
            encoding = SizedJpegEncoding(2048, 2048, 96), isCancellationRequested = cancelled,
        )
        check(written == PageExportResult.Success)
        check(secureRedactionSha256(source.openSource) == source.expectedSourceSha256)
        return output.toByteArray()
    }

    fun preview(): Bitmap? = try {
        val bytes = render { false }
        dimensions // Resolve on the decode worker, before composing the raster overlay.
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }

    fun recognize(engine: OcrEngine, cancelled: () -> Boolean = { false }): RedactionIndex {
        val bytes = render(cancelled)
        val size = requireNotNull(readImageBounds { bytes.inputStream() })
        // A right-angle rotation has already been applied in the same writer used by export.
        val result = engine.recognize(listOf(OcrPage { bytes.inputStream() })).pages.single()
        val layout = result.layout
        if (result.error != null || result.pageIndex != 0 || layout == null ||
            layout.imageWidthPx != size.first || layout.imageHeightPx != size.second ||
            abs(size.first.toLong() * height - size.second.toLong() * width) > 2L * maxOf(width, height)
        ) return RedactionIndex.manual(result.text)
        if (cancelled()) throw CancellationException()
        return RedactionIndex.recognized(result.text, layout, source.rotation)
    }
}
