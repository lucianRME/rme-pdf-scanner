package org.synapseworks.pageharbor.ocr

import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveOcrTest {
    private fun line(text: String, y: Int, x: Int = 20) =
        OcrTextLine(text, OcrTextBounds(x.toFloat(), y.toFloat(), x + 120f, y + 20f))

    private val title = line("Fișă 012", 15)
    private val total = line("TOTAL 341,98 lei", 710)
    private val page = OcrPageLayout(600, 800, lines = listOf(title, total))
    private val rows = listOf("Avans", "Sold", "Preț").zip(listOf("120,50", "118,13", "103,35"))
        .flatMapIndexed { i, (label, amount) ->
            listOf(line(label, 100 + 70 * i), line(amount, 100 + 70 * i, 400))
        }
    private val recovered = page.copy(lines = listOf(title) + rows + total)

    @Test
    fun keepsCompleteOriginalForAChangedNumberSeparatorSignAccentOrLocation() {
        assertTrue(AdaptiveOcr.accept(page, recovered))
        for (line in listOf(
            total.copy(text = "TOTAL 34198 lei"), total.copy(text = "TOTAL 341.98 lei"),
            total.copy(text = "TOTAL -341,98 lei"), total.copy(text = "TOTAL 341,99 lei"),
            line(total.text, 500), line(total.text, 710, 240), total.copy(bounds = null),
        )) {
            assertFalse(AdaptiveOcr.accept(page, recovered.copy(lines = listOf(title) + rows + line)))
        }
        assertFalse(AdaptiveOcr.accept(page, recovered.copy(lines = listOf(title.copy(text = "Fisa 012")) + rows + total)))
        assertFalse(AdaptiveOcr.accept(page, recovered.copy(lines = listOf(title) + rows)))
    }

    @Test
    fun rejectsDetachedColumnsReversedRowsAndMoreDigitsAlone() {
        val columns = rows.partition { it.text.first().isDigit() }
        val invalid = listOf(
            columns.second + columns.first,
            columns.first,
            rows.reversed(),
            rows + rows,
            rows + line("Out of range", 500, 530),
        )
        invalid.forEach { assertFalse(AdaptiveOcr.accept(page, recovered.copy(lines = listOf(title) + it + total))) }
        assertFalse(AdaptiveOcr.accept(page, recovered.copy(imageHeightPx = 600)))
    }

    @Test
    fun noAdditionalImageReadForDenseRecognitionUnknownGeometryOrRotatedPages() {
        val unsupported = listOf(recovered, page.copy(rotationDegrees = 90), page.copy(lines = listOf(OcrTextLine("Note"))))
        for (layout in unsupported) {
            assertFalse(AdaptiveOcr.hasMissingInk(layout) { _, _ -> error("Unnecessary read") })
        }
    }

    @Test
    fun looksForRepeatedInkOutsideRecognizedRowsAndIgnoresSolidRulesAndShading() {
        fun detect(extraRows: List<Int>): Boolean = AdaptiveOcr.hasMissingInk(page) { y, row ->
            for (x in row.indices) {
                val paper = 180 + x / 10
                val ink = (y in 15..35 || y in 710..730 || extraRows.any { y in it..it + 6 }) &&
                    x in 20..140 && x % 6 < 2
                val level = if (ink) paper - 24 else if (y % 50 < 3) paper - 50 else paper
                row[x] = 0xff000000.toInt() or (level * 0x010101)
            }
        }
        assertFalse(detect(emptyList()))
        assertFalse(detect(listOf(130)))
        assertTrue(detect(listOf(130, 280, 390, 600)))
    }

    @Test
    fun avoidsSecondPageAllocationUnderPressureOrOnSmallHeaps() {
        val mib = 1024L * 1024
        val pixels = OcrBitmapDecodePolicy.MAX_DECODED_PIXEL_COUNT
        assertTrue(AdaptiveOcr.canRetry(256 * mib, 128 * mib, pixels))
        assertFalse(AdaptiveOcr.canRetry(128 * mib, 128 * mib, pixels))
        assertFalse(AdaptiveOcr.canRetry(512 * mib, 32 * mib, pixels))
        assertFalse(AdaptiveOcr.canRetry(512 * mib, 512 * mib, pixels + 1))
    }

    @Test
    fun highResolutionRetryIncludesTheLiveJpegStripInItsPixelBudget() {
        for (w in 2880..7200 step 41) {
            for ((width, height) in listOf(w to w * 3 / 4, w * 3 / 4 to w)) {
                val target = requireNotNull(AdaptiveOcr.target(width, height, 2_000_000))
                val strip = requireNotNull(AdaptiveOcr.stripWidth(width, target))
                assertEquals(2_800, maxOf(target.first, target.second))
                assertTrue(strip in 1..width)
                assertTrue((width + strip - 1) / strip <= 4)
                val total = target.first * target.second + strip * OcrBitmapDecodePolicy.STRIP_HEIGHT
                assertTrue(total <= OcrBitmapDecodePolicy.MAX_DECODED_PIXEL_COUNT)
            }
        }
        assertNull(AdaptiveOcr.target(3600, 3600, 1_000_000))
        assertNull(AdaptiveOcr.target(1600, 2100, 1_000_000))
        assertNull(AdaptiveOcr.target(3100, 4400, 0))
        assertNull(AdaptiveOcr.target(3100, 4400, null))
        assertNull(AdaptiveOcr.target(3100, 4400, 9_000_000))
        assertNull(AdaptiveOcr.target(Int.MAX_VALUE, Int.MAX_VALUE - 1, 200_000))
    }

    @Test
    fun anchorsFollowProportionalResamplingButRejectAReassignedAmount() {
        val lines = recovered.lines.map { line ->
            val box = requireNotNull(line.bounds)
            line.copy(bounds = OcrTextBounds(box.left * 2, box.top * 2, box.right * 2, box.bottom * 2))
        }
        val larger = recovered.copy(imageWidthPx = 1200, imageHeightPx = 1600, lines = lines)
        assertTrue(AdaptiveOcr.accept(page, larger))
        val moved = lines.dropLast(1) + line(total.text, 1400, 600)
        assertFalse(AdaptiveOcr.accept(page, larger.copy(lines = moved)))
    }

    @Test
    fun stopsSamplingOnCancellation() {
        var reads = 0
        try {
            AdaptiveOcr.hasMissingInk(page) { _, _ ->
                if (++reads == 3) throw CancellationException()
            }
            error("Cancellation swallowed")
        } catch (_: CancellationException) {
            assertEquals(3, reads)
        }
    }
}
