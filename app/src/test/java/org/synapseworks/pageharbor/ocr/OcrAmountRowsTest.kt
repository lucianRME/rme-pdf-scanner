package org.synapseworks.pageharbor.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class OcrAmountRowsTest {
    private val labels = listOf("Rechizite", "Legătorie", "Reducere", "Sumă", "Plată", "Rest")
    private val amounts = listOf("8,47", "35,08", "-3,74", "39,81", "40,00", "0,19")

    private fun cell(text: String, x: Float, y: Float, slope: Float): OcrTextLine {
        val left = x - slope * y
        val top = y + slope * x
        return OcrTextLine(text, OcrTextBounds(left, top, left + text.length * 9f, top + 18f))
    }

    private fun ledger(slope: Float): OcrPageLayout {
        val header = listOf(cell("Bon fiscal 147", 70f, 60f, slope))
        val left = labels.mapIndexed { i, label -> cell(label, 70f, 230f + i * 195f, slope) }
        val right = amounts.mapIndexed { i, amount -> cell(amount, 980f, 230f + i * 195f, slope) }
        val blocks = listOf(header, left, right).map { OcrTextBlock(it) }
        return OcrPageLayout(1400, 1700, lines = blocks.flatMap { it.lines }, blocks = blocks)
    }

    @Test
    fun keepsEachDecimalBesideItsOwnLabelWhenThePageIsTilted() {
        for (slope in listOf(0f, .025f, -.035f)) {
            val input = ledger(slope)
            val actual = OcrReadingOrderResolver.resolve(input)
            val expected = listOf("Bon fiscal 147") + labels.zip(amounts) { item, amount -> "$item\t$amount" }
            assertEquals(expected, actual.canonicalText.lines().filter(String::isNotBlank))
            val cells = input.blocks[1].lines.zip(input.blocks[2].lines).flatMap { listOf(it.first, it.second) }
            cells.forEachIndexed { index, cell -> assertSame(cell.bounds, actual.layout.lines[index + 1].bounds) }
            assertEquals(actual.canonicalText, OcrReadingOrderResolver.resolve(actual.layout).canonicalText)
        }
    }

    @Test
    fun extendedLatinLettersArePreservedWithoutFolding() {
        val page = ledger(0f)
        val lines = page.lines.map { if (it.text == "Sumă") it.copy(text = "Tổng") else it }
        val layout = page.copy(lines = lines, blocks = lines.map { OcrTextBlock(listOf(it)) })
        val canonical = OcrReadingOrderResolver.resolve(layout).canonicalText
        assertEquals("Tổng\t39,81", canonical.lineSequence().single { it.startsWith("Tổng") })
    }

    @Test
    fun keepsUncertainColumnsInRecognizerOrder() {
        val input = ledger(.025f)
        val lines = input.lines
        val displaced = cell("0,19", 980f, 1260f, .025f)
        for (cells in listOf(
            lines.dropLast(1),
            lines.dropLast(1) + displaced,
            lines.dropLast(1) + lines.last().copy(text = "019"),
            lines.dropLast(1) + lines.last().copy(text = "2,319,17"),
            lines.dropLast(1) + lines.last().copy(text = "0,19-"),
            lines.map { if (it.text == "Sumă") it.copy(text = "Article 3") else it },
            lines.map { if (it.text == "Sumă") it.copy(text = "مجموع") else it },
        )) {
            val layout = input.copy(lines = cells, blocks = cells.map { OcrTextBlock(listOf(it)) })
            assertEquals(cells, OcrReadingOrderResolver.resolve(layout).layout.lines)
        }
    }
}
