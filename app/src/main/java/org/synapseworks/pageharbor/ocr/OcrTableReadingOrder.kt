package org.synapseworks.pageharbor.ocr

import kotlin.math.abs
import kotlin.math.tan

internal data class OrderedOcrBlock(val geometry: OcrTextBlock, val tableText: String? = null)

/**
 * Reorders a grid only when several consecutive horizontal bands agree on column boundaries,
 * row spacing and a numeric column. The output still contains the original positioned fragments.
 * Plain text joins those fragments one row at a time, including gaps for empty columns.
 */
internal object OcrTableReadingOrder {
    private class Fragment(val block: Int, val line: OcrTextLine, val bounds: OcrTextBounds, val y: Float)
    private data class Table(val lastY: Float, val rows: List<List<Fragment?>>) {
        val members = rows.flatten().filterNotNull()
        fun asBlock(recovery: OcrTableCellRecovery?, slope: Float): OrderedOcrBlock {
            val lines = rows.map { row -> row.map { it?.line } }
            val recovered = recovery?.recover(lines, slope) ?: lines
            return OrderedOcrBlock(
                geometry = OcrTextBlock(recovered.flatten().filterNotNull()),
                tableText = recovered.joinToString("\n") { row -> row.joinToString("\t") { it?.text.orEmpty() } },
            )
        }
    }

    private val numeric = Regex("""[+−-]?(?:\p{Sc}\s*)?\p{Nd}+(?:[.,:/\s]\p{Nd}+)*(?:\s*(?:\p{Sc}|%|[A-Z]{3}))?""")

    fun order(
        blocks: List<OcrTextBlock>,
        angleDegrees: Float,
        recovery: OcrTableCellRecovery?,
    ): List<OrderedOcrBlock>? {
        val count = blocks.sumOf { it.lines.size }
        if (count !in 6..256 || !angleDegrees.isFinite() || abs(angleDegrees) > 15f) return null

        val slope = tan(Math.toRadians(angleDegrees.toDouble())).toFloat()
        val fragments = blocks.flatMapIndexed { index, block ->
            block.lines.map { line ->
                val box = line.bounds?.takeIf { it.right > it.left && it.bottom > it.top } ?: return null
                Fragment(index, line, box, (box.top + box.bottom - slope * (box.left + box.right)) / 2)
            }
        }
        val heights = fragments.map { it.bounds.bottom - it.bounds.top }.sorted()
        val height = heights[heights.size / 2]
        val bands = rowBands(fragments, maxOf(3f, height * .55f))
        val tables = mutableListOf<Table>()
        var index = 0
        while (index + 2 < bands.size) {
            val table = tableAt(bands, index, height)
            if (table == null) index++
            else {
                tables += table
                index += table.rows.size
            }
        }
        if (tables.isEmpty()) {
            return amountRows(fragments, height)
                ?: if (abs(angleDegrees) <= 3f) labelledRows(fragments, bands, height) else null
        }

        val tableMembers = tables.flatMap(Table::members).toHashSet()
        val plainRegions = fragments.filterNot { it in tableMembers }.groupBy { fragment ->
            tables.count { it.lastY < fragment.y }
        }
        return buildList {
            tables.forEachIndexed { i, table ->
                addAll(proseBlocks(plainRegions[i].orEmpty(), height))
                add(table.asBlock(recovery, slope))
            }
            addAll(proseBlocks(plainRegions[tables.size].orEmpty(), height))
        }
    }

    private val amount = Regex("""[+−-]?(?:[0-9]{1,10}[.,]|[0-9]{1,3}(?:[.][0-9]{3},|,[0-9]{3}[.]))[0-9]{2}""")

    // Loose receipt layouts can exceed the normal grid's row spacing. Infer the
    // tilt independently from the label column. Require one aligned decimal per
    // label, a consistent pitch and a common gutter across the entire body.
    private fun amountRows(source: List<Fragment>, height: Float): List<OrderedOcrBlock>? {
        val (amounts, rest) = source.partition { it.line.text.length <= 18 && amount.matches(it.line.text) }
        if (amounts.size < 4 || rest.size < amounts.size) return null
        val labels = rest.takeLast(amounts.size)
        val headings = rest.dropLast(amounts.size)
        if (source.take(headings.size) != headings) return null
        for (label in labels) {
            val text = label.line.text
            if (text.length > 40 || text.none(Char::isLetter) || text.any(Char::isDigit)) return null
            if (text.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) {
                return null
            }
        }

        fun Fragment.centreY() = (bounds.top + bounds.bottom) / 2
        val span = labels.last().centreY() - labels.first().centreY()
        val pitch = span / (labels.size - 1)
        if (pitch < height * 3f) return null
        val slope = (labels.first().bounds.left - labels.last().bounds.left) / span
        if (abs(slope) > .08f) return null
        fun Fragment.baselineY() = centreY() - slope * (bounds.left + bounds.right) / 2
        fun aligned(cells: List<Fragment>, edge: (OcrTextBounds) -> Float): Boolean {
            val x = cells.map { edge(it.bounds) + slope * it.centreY() }
            return x.max() - x.min() <= height
        }
        if (!aligned(labels, OcrTextBounds::left) ||
            !(aligned(amounts, OcrTextBounds::left) || aligned(amounts, OcrTextBounds::right)) ||
            labels.maxOf { it.bounds.right } + height > amounts.minOf { it.bounds.left } ||
            headings.any { it.baselineY() >= labels.first().baselineY() - height }
        ) return null
        val rows = labels.mapIndexed { i, label ->
            val value = amounts[i]
            if (abs(label.baselineY() - value.baselineY()) > height * .65f) return null
            if (i > 0 && abs(label.baselineY() - labels[i - 1].baselineY() - pitch) > pitch * .25f) return null
            listOf(label, value)
        }
        val table = Table(labels.last().baselineY(), rows)
        return headings.groupBy { it.block }.values.map { group ->
            OrderedOcrBlock(OcrTextBlock(group.map(Fragment::line)))
        } + table.asBlock(null, slope)
    }

    private val measurement = Regex(
        """[+−-]?[0-9]{1,8}(?:[.,][0-9]{1,6})?\s*(?:mm|cm|m|km|pt|px|ft|in|µm|mg|g|kg|ml|l|ms|s|hz|khz|°[cf]?|%)?""",
        RegexOption.IGNORE_CASE,
    )

    // Scales and labelled lists have repeated horizontal anchors but often lack the
    // regular cell grid of a table. Require evidence across the page before changing
    // recognizer order. An ordinary multi-column paragraph vetoes this fallback.
    private fun labelledRows(
        source: List<Fragment>,
        bands: List<List<Fragment>>,
        height: Float,
    ): List<OrderedOcrBlock>? {
        if (bands.size < 3) return null
        val rows = bands.filter { it.size > 1 }
        if (rows.size < 3 || rows.any { !hasGutters(it, height) }) return null
        fun shortLabel(cell: Fragment): Boolean {
            val text = cell.line.text
            return text.length <= 16 && text.any(Char::isDigit) && text.count(Char::isWhitespace) <= 2
        }
        val scales = mutableListOf<Float>()
        var numericScales = 0
        val labels = mutableListOf<List<Fragment>>()
        for ((i, row) in bands.withIndex()) {
            if (row.size == 1) continue
            if (row.size >= 3 && row.all(::shortLabel)) {
                if (row.count { measurement.matches(it.line.text) } * 4 >= row.size * 3) numericScales++
                scales += row.baseline
                continue
            }
            // Running titles and folios can also have distant page numbers.
            if ((i == 0 || i == bands.lastIndex) && row.size <= 3 &&
                row.all { it.line.text.length <= 32 } && row.drop(1).all(::shortLabel)) continue
            val key = row.first()
            val body = row.last()
            val indent = body.bounds.left - key.bounds.left
            val next = bands.getOrNull(i + 1)?.singleOrNull() ?: return null
            if (row.size != 2 || !measurement.matches(key.line.text) || key.line.text.none(Char::isLetter) ||
                key.bounds.right - key.bounds.left > indent * .7f ||
                body.bounds.right - body.bounds.left < indent ||
                abs(next.bounds.left - body.bounds.left) > height ||
                next.y - body.y > 4f * height) return null
            labels.add(row)
        }
        // Allow a row of short codes only among multiple numerical scales.
        if (numericScales * 3 < scales.size * 2) return null
        if (labels.isNotEmpty()) {
            if (labels.size < 3 || labels.zipWithNext().any { (a, b) ->
                    b.baseline - a.baseline < 3f * height ||
                        abs(a.first().bounds.left - b.first().bounds.left) > height ||
                        abs(a.last().bounds.left - b.last().bounds.left) > height
                }) return null
        } else if (scales.size < 3 || scales.zipWithNext().any { (a, b) -> b - a < 3f * height }) return null

        // A legend can share a page with two staggered columns of prose. The
        // text outside multi-cell rows must keep its original relative order.
        val singles = bands.mapNotNull { it.singleOrNull() }
        val singleSet = singles.toHashSet()
        if (source.filter { it in singleSet } != singles) return null

        // Do not infer the reading direction of mixed-script or vertical material.
        if (bands.any { band -> band.any { f -> f.line.text.any { it.isLetter() && it.code > 0x024f } } }) return null
        return bands.map { row -> OrderedOcrBlock(OcrTextBlock(row.map(Fragment::line))) }
    }

    private fun rowBands(fragments: List<Fragment>, tolerance: Float): List<List<Fragment>> {
        val bands = mutableListOf<MutableList<Fragment>>()
        for (fragment in fragments.sortedBy(Fragment::y)) {
            val band = bands.lastOrNull()
            if (band == null || fragment.y - band.first().y > tolerance) bands += mutableListOf(fragment)
            else band += fragment
        }
        return bands.map { row -> row.sortedBy { it.bounds.left } }
    }

    private fun tableAt(bands: List<List<Fragment>>, start: Int, height: Float): Table? {
        val first = bands[start]
        val second = bands[start + 1]
        val columns = first.size
        if (columns !in 2..8 || second.size != columns) return null
        if (!hasGutters(first, height) || !hasGutters(second, height)) return null
        val spacing = second.baseline - first.baseline
        if (spacing !in (height * 1.15f)..(height * 7f)) return null

        val tolerance = maxOf(5f, height * .80f)
        if (second.mapIndexed { index, cell -> alignment(cell, first[index]) }.any { it > tolerance }) return null
        val rows = mutableListOf<List<Fragment?>>(first, second)
        var previousY = second.baseline
        var fullRows = 2
        for (index in start + 2 until bands.size) {
            val band = bands[index]
            val step = band.baseline - previousY
            if (band.size !in 2..columns || step !in (spacing * .67f)..(spacing * 1.45f) || !hasGutters(band, height)) break
            val slots = place(band, first, second, tolerance) ?: break
            rows += slots
            if (band.size == columns) fullRows++
            previousY = band.baseline
        }
        if (fullRows < 3) return null
        if ((0 until columns).none { column ->
            rows.count { row -> row[column]?.line?.text?.let { it.length <= 64 && numeric.matches(it) } == true } >= 2
        }) return null
        // Keep the recognizer's order for bidirectional regions.
        if (rows.flatten().filterNotNull().any { fragment ->
            fragment.line.text.any { ch ->
                val direction = Character.getDirectionality(ch)
                direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                    direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
            }
        }) return null
        return Table(previousY, rows)
    }

    private fun place(
        band: List<Fragment>,
        first: List<Fragment>,
        second: List<Fragment>,
        tolerance: Float,
    ): List<Fragment?>? {
        val cells = MutableList<Fragment?>(first.size) { null }
        var previous = -1
        for (fragment in band) {
            val matching = first.indices.filter { column ->
                minOf(alignment(fragment, first[column]), alignment(fragment, second[column])) <= tolerance
            }
            val slot = matching.singleOrNull() ?: return null
            if (slot <= previous) return null
            cells[slot] = fragment
            previous = slot
        }
        return cells
    }

    private fun hasGutters(row: List<Fragment>, height: Float) =
        row.zipWithNext().all { (a, b) -> b.bounds.left - a.bounds.right >= height * .35f }

    private fun alignment(a: Fragment, b: Fragment) =
        minOf(abs(a.bounds.left - b.bounds.left), abs(a.bounds.right - b.bounds.right))

    private val List<Fragment>.baseline get() = map(Fragment::y).average().toFloat()

    private fun proseBlocks(fragments: List<Fragment>, height: Float): List<OrderedOcrBlock> {
        val groups = fragments.groupBy(Fragment::block).values.toList()
        // If separate multi-line blocks overlap vertically, there may be prose columns. Keep
        // their hierarchy. A single shared baseline (e.g. two stamps) can read left to right.
        val envelopes = groups.map { lines ->
            lines.minOf(Fragment::y) to lines.maxOf(Fragment::y)
        }
        val multiColumn = envelopes.indices.any { i ->
            (i + 1 until envelopes.size).any { j ->
                (groups[i].size > 1 || groups[j].size > 1) &&
                    maxOf(envelopes[i].first, envelopes[j].first) <= minOf(envelopes[i].second, envelopes[j].second)
            }
        }
        val representatives = groups.map { it.minBy(Fragment::y) }
        val bands = rowBands(representatives, height * .5f)
        val ordered = if (multiColumn || bands.count { it.size > 1 } > 1) groups else {
            val byBlock = groups.associateBy { it.first().block }
            bands.flatten().map { byBlock.getValue(it.block) }
        }
        return ordered.map { OrderedOcrBlock(OcrTextBlock(it.map(Fragment::line))) }
    }
}
