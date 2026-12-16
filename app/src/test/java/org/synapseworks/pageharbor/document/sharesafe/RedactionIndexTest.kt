package org.synapseworks.pageharbor.document.sharesafe

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.document.redaction.RedactionCoordinateMapper
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.ocr.*

class RedactionIndexTest {
    private val first = OcrTextBounds(20f, 20f, 100f, 50f)
    private val second = OcrTextBounds(120f, 20f, 210f, 50f)
    private val final = OcrTextBounds(10f, 90f, 180f, 120f)
    private val lines = listOf(
        OcrTextLine("Mara Mara", OcrTextBounds(20f, 20f, 210f, 50f), elements = listOf(
            OcrTextElement("Mara", first), OcrTextElement("Mara", second),
        )),
        OcrTextLine("Brașov", final, elements = listOf(OcrTextElement("Brașov", final))),
    )
    private val layout = OcrPageLayout(300, 240, lines = lines)
    private val text = "Mara Mara\nBrașov"
    private fun page(l: OcrPageLayout = layout) =
        RedactionIndex.recognized(text, l, DocumentPageRotation.DEGREES_0)

    @Test fun literalIdentifiersAreNotPatterns() {
        val values = listOf("ana+test@example.test", "+40 (123) 456-7", "RO49 AAAA 1B31 0075 9384 0000",
            "14/12/2026", "REF.908[7]", "Șoseaua Țesătorilor 8")
        val p = RedactionIndex.manual(values.joinToString("\n"))
        assertEquals(values.size, RedactionIndex.search(listOf(p), values.map { it.uppercase() }).hits.size)
        assertTrue(RedactionIndex.search(listOf(p), listOf("REFx9087")).hits.isEmpty())
    }

    @Test fun uniqueRepeatedOccurrencesAndWholeWordCoverage() {
        val pages = listOf(page(), page())
        val result = RedactionIndex.search(pages, listOf("ar", "AR"))
        assertEquals(4, result.hits.size)
        assertEquals(4, result.hits.map { it.occurrence }.distinct().size)
        assertTrue(result.hits.first().boxes.single().left < 20f / 300)
        assertTrue(result.hits.first().boxes.single().right > 100f / 300)
        assertEquals(result.hits.map { it.boxes }, RedactionIndex.search(pages, listOf("Mara")).hits.map { it.boxes })
    }

    @Test fun phraseCrossesLinesAndNormalizesCombiningComma() {
        val result = RedactionIndex.search(listOf(page()), listOf("ara \t   braS\u0326OV"))
        assertEquals(2, result.hits.single().boxes.size)
        assertTrue(result.hits.single().boxes[0].top < result.hits.single().boxes[1].top)
        assertTrue(RedactionIndex.search(listOf(page(), page()), listOf("Brașov Mara")).hits.isEmpty())
    }

    @Test fun unverifiedOrInconsistentLayoutNeverPlacesAutomatically() {
        val pages = listOf(
            RedactionIndex.manual(text),
            page(layout.copy(placementMode = OcrTextPlacementMode.FREEFORM_PAGE_REGION)),
            page(layout.copy(rotationDegrees = 90)),
            page(layout.copy(lines = lines.reversed())),
            page(layout.copy(lines = listOf(lines[0].copy(elements = emptyList()), lines[1]))),
            page(layout.copy(lines = listOf(lines[0].copy(elements = List(2) { OcrTextElement("Mara", first) }), lines[1]))),
            page(layout.copy(imageWidthPx = 10)),
            page(layout.copy(lines = listOf(lines[0].copy(elements = lines[0].elements.reversed()), lines[1]))),
        )
        val found = RedactionIndex.search(pages, listOf("Mara"))
        assertEquals(2 * pages.size, found.hits.size)
        assertTrue(found.hits.all { it.boxes.isEmpty() })
    }

    @Test fun rotationRoundTripsToUprightPreview() {
        for (rotation in DocumentPageRotation.entries) {
            val p = RedactionIndex.recognized(text, layout, rotation)
            val actual = RedactionIndex.search(listOf(p), listOf("brașov")).hits.single().boxes.single()
            val display = RedactionCoordinateMapper.rotate(actual, rotation)
            assertTrue(display.left < 10f / 300 && display.right > 180f / 300)
            assertTrue(display.top < 90f / 240 && display.bottom > 120f / 240)
        }
    }

    @Test fun sidewaysAndUprightWordsCoverUnderestimatedEndGlyphsBeforeJpegEncoding() {
        for (rotation in DocumentPageRotation.entries) {
            for (vertical in listOf(false, true)) {
                val box = if (vertical) OcrTextBounds(464f, 910f, 496f, 1090f)
                          else OcrTextBounds(110f, 464f, 290f, 496f)
                val word = "ORCHID"
                val line = OcrTextLine(word, box, elements = listOf(OcrTextElement(word, box)))
                val measured = OcrPageLayout(1520, 1200, lines = listOf(line))
                val index = RedactionIndex.recognized(word, measured, rotation)
                val hit = RedactionIndex.search(listOf(index), listOf(word)).hits.single()
                val mask = RedactionCoordinateMapper.rotate(hit.boxes.single(), rotation)
                // Include ink 18 pixels beyond either end of the detected word.
                if (vertical) {
                    assertTrue(mask.top * 1200 < 892f && mask.bottom * 1200 > 1108f)
                    assertTrue(mask.left * 1520 <= 457f && mask.right * 1520 >= 503f)
                } else {
                    assertTrue(mask.left * 1520 < 92f && mask.right * 1520 > 308f)
                    assertTrue(mask.top * 1200 <= 457f && mask.bottom * 1200 >= 503f)
                }
            }
        }
    }

    @Test fun expandedMaskAtPageEdgeRemainsInsideThePage() {
        val box = OcrTextBounds(0f, 0f, 20f, 20f)
        val line = OcrTextLine("A", box, elements = listOf(OcrTextElement("A", box)))
        val index = RedactionIndex.recognized("A", OcrPageLayout(24, 24, lines = listOf(line)),
            DocumentPageRotation.DEGREES_0)
        val mask = RedactionIndex.search(listOf(index), listOf("A")).hits.single().boxes.single()
        assertEquals(0f, mask.left, 0f)
        assertEquals(0f, mask.top, 0f)
        assertEquals(1f, mask.right, 0f)
        assertEquals(1f, mask.bottom, 0f)
    }

    @Test fun limitDetectsTheExtraMatchAndSearchCanBeCancelled() {
        fun find(n: Int, check: () -> Unit = {}) =
            RedactionIndex.search(listOf(RedactionIndex.manual("A ".repeat(n))), listOf("a"), check)
        assertFalse(find(1000).truncated)
        assertTrue(find(1001).truncated)
        assertEquals(1000, find(1001).hits.size)
        var calls = 0
        try {
            find(1001) { if (++calls == 5) throw CancellationException() }
            fail()
        } catch (_: CancellationException) {
            assertEquals(5, calls)
        }
    }
}
