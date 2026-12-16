package org.synapseworks.pageharbor.document.sharesafe

import java.text.Normalizer
import org.synapseworks.pageharbor.document.redaction.RedactionBounds
import org.synapseworks.pageharbor.document.redaction.RedactionCoordinateMapper
import org.synapseworks.pageharbor.document.session.DocumentPageRotation
import org.synapseworks.pageharbor.ocr.OcrPageLayout
import org.synapseworks.pageharbor.ocr.OcrTextBounds
import org.synapseworks.pageharbor.ocr.OcrTextPlacementMode
import org.synapseworks.pageharbor.ocr.OCR_DOCUMENT_MATCH_LIMIT

/** Offsets address the normalized page text, never the formatted OCR reader or a PDF text run. */
internal data class Occurrence(val page: Int, val range: IntRange)
internal data class RedactionHit(val occurrence: Occurrence, val boxes: List<RedactionBounds>, val snippet: String)
internal data class RedactionMatches(val hits: List<RedactionHit> = emptyList(), val truncated: Boolean = false)

private val whitespace = Regex("[\\p{Z}\\s]+")

internal fun literalText(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFC)
    .trim().replace(whitespace, " ")

internal class RedactionIndex private constructor(
    private val text: String,
    private val words: List<Word>,
) {
    private class Word(val start: Int, val end: Int, val box: RedactionBounds?)

    val incomplete = text.isEmpty() || words.isEmpty() || words.any { it.box == null }

    private fun snippet(range: IntRange): String {
        val start = (range.first - 14).coerceAtLeast(0)
        val end = minOf(text.length, range.last + 15, start + 80)
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }

    private fun coverage(range: IntRange): List<RedactionBounds> {
        val result = mutableListOf<RedactionBounds>()
        var cursor = range.first
        for (word in words) {
            if (word.end <= cursor) continue
            if (word.start > range.last) break
            while (cursor < word.start && text[cursor] == ' ') cursor++
            if (word.start > cursor) return emptyList()
            result += word.box ?: return emptyList()
            cursor = word.end
        }
        return if (cursor > range.last) result else emptyList()
    }

    companion object {
        fun manual(value: String) = RedactionIndex(literalText(value), emptyList())

        /** Called only with OCR made from the verified visual page. Never interpolate glyphs. */
        fun recognized(value: String, layout: OcrPageLayout, rotation: DocumentPageRotation): RedactionIndex {
            val text = literalText(value)
            if (layout.rotationDegrees != 0 || layout.placementMode != OcrTextPlacementMode.POSITIONED_LINES ||
                text != literalText(layout.lines.joinToString(" ") { it.text })
            ) return manual(text)
            val words = mutableListOf<Word>()
            val duplicates = layout.lines.flatMap { it.elements }.mapNotNull { it.bounds }
                .groupingBy { it }.eachCount()
            var at = 0
            for (line in layout.lines) {
                val lineText = literalText(line.text)
                if (lineText.isEmpty()) continue
                while (text.getOrNull(at) == ' ') at++
                val end = at + lineText.length
                val first = words.size
                val boxes = line.elements.mapNotNull { it.bounds }
                // Refuse conflicting order for repeated identical words, even if the line string matches.
                val ordered = boxes.zipWithNext().all { (a, b) ->
                    b.left > a.left && b.right > a.right && minOf(a.right, b.right) - b.left <
                        minOf(a.right - a.left, b.right - b.left) / 2f
                }
                val lineBox = line.bounds
                var valid = ordered && lineBox != null && line.elements.isNotEmpty()
                for (element in line.elements) {
                    val token = literalText(element.text)
                    while (at < end && text[at] == ' ') at++
                    if (token.isEmpty() || at + token.length > end || !text.startsWith(token, at)) {
                        valid = false
                        break
                    }
                    val box = element.bounds?.takeIf { b ->
                        lineBox != null && duplicates[b] == 1 &&
                            b.left >= 0 && b.top >= 0 && b.right <= layout.imageWidthPx &&
                            b.bottom <= layout.imageHeightPx && b.left < b.right && b.top < b.bottom &&
                            b.left >= lineBox.left - 2 && b.right <= lineBox.right + 2 &&
                            b.top >= lineBox.top - 2 && b.bottom <= lineBox.bottom + 2
                    }?.expanded(layout, rotation)
                    words += Word(at, at + token.length, box)
                    at += token.length
                }
                if (!valid || at != end) {
                    words.subList(first, words.size).clear()
                    words += Word(end - lineText.length, end, null)
                }
                at = end
            }
            return RedactionIndex(text, words)
        }

        private fun OcrTextBounds.expanded(layout: OcrPageLayout, rotation: DocumentPageRotation): RedactionBounds {
            val w = layout.imageWidthPx
            val h = layout.imageHeightPx
            // Sideways OCR can clip the first or last glyph even on an otherwise exact match.
            // Expand in display pixels before undoing page rotation. Keep the same minimum
            // mask for preview, editing and export, independent of the JPEG block guard.
            val width = right - left
            val height = bottom - top
            val shortEdge = minOf(width, height)
            val endGuard = maxOf(4f, shortEdge * 0.65f)
            val sideGuard = maxOf(2f, shortEdge * 0.25f)
            val horizontal = if (width >= height) endGuard else sideGuard
            val vertical = if (height >= width) endGuard else sideGuard
            return RedactionCoordinateMapper.inverseRotate(
                RedactionBounds(
                    ((left - horizontal) / w).coerceAtLeast(0f),
                    ((top - vertical) / h).coerceAtLeast(0f),
                    ((right + horizontal) / w).coerceAtMost(1f),
                    ((bottom + vertical) / h).coerceAtMost(1f),
                ), rotation,
            )
        }

        fun search(pages: List<RedactionIndex>, queries: List<String>, check: () -> Unit = {}): RedactionMatches {
            val terms = queries.map(::literalText).filter(String::isNotEmpty).distinct()
            val found = linkedMapOf<Occurrence, RedactionHit>()
            for ((page, index) in pages.withIndex()) {
                check()
                for (term in terms) {
                    var from = 0
                    while (from <= index.text.length - term.length) {
                        check()
                        val offset = index.text.indexOf(term, from, ignoreCase = true)
                        if (offset < 0) break
                        val match = Occurrence(page, offset until offset + term.length)
                        found[match] = RedactionHit(match, index.coverage(match.range), index.snippet(match.range))
                        if (found.size > OCR_DOCUMENT_MATCH_LIMIT) {
                            return RedactionMatches(found.values.take(OCR_DOCUMENT_MATCH_LIMIT), true)
                        }
                        from = offset + 1
                    }
                }
            }
            return RedactionMatches(found.values.sortedWith(compareBy({ it.occurrence.page }, { it.occurrence.range.first })))
        }
    }
}
