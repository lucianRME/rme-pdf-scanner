package org.synapseworks.pageharbor.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LabelledReadingOrderTest {
    private fun line(text: String, x: Int, y: Int, width: Int, height: Int = 16) = OcrTextLine(
        text, OcrTextBounds(x.toFloat(), y.toFloat(), x + width.toFloat(), y + height.toFloat()),
    )

    private fun layout(groups: List<List<OcrTextLine>>) = OcrPageLayout(
        900, 1200, lines = groups.flatten(), blocks = groups.map { OcrTextBlock(it) },
    )

    @Test fun sideLabelsBelongToTheirOwnTextGroup() {
        val tags = (1..4).map { line("${it * 5} kg", 50, it * 180, 51) }
        val sections = (1..4).map { i ->
            listOf(line("Load description", 156, i * 180, 360), line("Second line", 156, i * 180 + 37, 290))
        }
        val input = layout(listOf(tags, sections.flatten()))
        val resolved = OcrReadingOrderResolver.resolve(input)
        val expected = tags.indices.flatMap { listOf(tags[it]) + sections[it] }
        assertEquals(expected, resolved.layout.lines)
        expected.indices.forEach { assertSame(expected[it].bounds, resolved.layout.lines[it].bounds) }
        assertEquals(expected.map { it.text }, resolved.canonicalText.lines().filter(String::isNotBlank))
        assertEquals(resolved.canonicalText, OcrReadingOrderResolver.resolve(resolved.layout).canonicalText)
    }

    @Test fun widelySeparatedScalesFollowTheirOwnBaselines() {
        val groups = (0..4).map { col ->
            (1..3).map { row -> line("${col * row} cm", col * 156 + 30, row * 260, 50) }
        }
        val result = OcrReadingOrderResolver.resolve(layout(groups))
        assertEquals((0..2).flatMap { row -> groups.map { it[row] } }, result.layout.lines)
    }

    @Test fun preserveSeparateProseColumnsAlsoWhenEachContainsNumbers() {
        val columns = (0..2).map { col ->
            (1..5).map { row -> line("Chapter $row. Read the next line.", col * 300 + 5, row * 160, 272) }
        }
        val source = layout(columns)
        assertEquals(source.lines, OcrReadingOrderResolver.resolve(source).layout.lines)
    }

    @Test fun preserveAmbiguousAndBidirectionalLayouts() {
        val groups = (0..4).map { col ->
            (1..3).map { row -> line("${col * row} cm", col * 156 + 30, row * 260, 50) }
        }
        val source = layout(groups)
        val rtl = layout(groups + listOf(listOf(line("قيمة", 40, 100, 110))))
        val partial = layout(groups + listOf(listOf(OcrTextLine("detached"))))
        listOf(rtl, partial, source.copy(rotationDegrees = 90),
            source.copy(placementMode = OcrTextPlacementMode.FREEFORM_PAGE_REGION)).forEach {
            assertEquals(it.lines, OcrReadingOrderResolver.resolve(it).layout.lines)
        }
    }

    @Test fun independentNumberedHeadingsAndCodesDoNotTurnIntoMeasurements() {
        for (prefix in listOf("Day ", "ID ", "X")) {
            val groups = (0..3).map { col ->
                (1..4).map { row -> line(prefix + (col * 10 + row), 30 + col * 180, row * 210, 82) }
            }
            val page = layout(groups)
            assertEquals(page.lines, OcrReadingOrderResolver.resolve(page).layout.lines)
        }
    }

    @Test fun scalesAboveStaggeredParagraphsMustNotInterleaveIndependentColumns() {
        val scales = (1..3).map { row ->
            (0..4).map { col -> line("${col * row} cm", col * 156 + 30, row * 260, 50) }
        }
        val left = listOf(line("Left opening", 40, 870, 240), line("Left continuation", 40, 910, 290))
        val right = listOf(line("Right opening", 470, 890, 240), line("Right continuation", 470, 930, 290))
        val input = layout(scales + listOf(left, right))
        assertEquals(input.lines, OcrReadingOrderResolver.resolve(input).layout.lines)
    }
}
