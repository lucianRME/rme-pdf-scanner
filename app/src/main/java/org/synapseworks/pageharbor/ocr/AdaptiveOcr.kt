package org.synapseworks.pageharbor.ocr

import kotlin.math.abs

/** Select one whole engine result. No text repair, token merging or guessed digits. */
internal object AdaptiveOcr {
    private const val MIB = 1024L * 1024

    // Only retry downsampled JPEGs with known, bounded sources. Use the existing
    // maximum OCR resolution and split wide strips to keep the live pixel cap.
    fun target(width: Int, height: Int, bytes: Long?): Pair<Int, Int>? {
        val edge = maxOf(width, height)
        val limit = OcrBitmapDecodePolicy.MAX_DECODED_LONG_EDGE
        if (edge <= limit || minOf(width, height) < edge / 2 || bytes == null || bytes !in 1..8 * MIB) return null
        val target = (width.toLong() * limit / edge).toInt() to (height.toLong() * limit / edge).toInt()
        return target.takeIf { stripWidth(width, it) != null }
    }

    fun stripWidth(width: Int, target: Pair<Int, Int>): Int? {
        if (width <= 0 || target.first <= 0 || target.second <= 0) return null
        val remaining = OcrBitmapDecodePolicy.MAX_DECODED_PIXEL_COUNT - target.first.toLong() * target.second
        // A shorter strip changes the vertical rounding of every row of small
        // text. Keep the existing 512-row sampling and divide across columns.
        val capacity = remaining / OcrBitmapDecodePolicy.STRIP_HEIGHT
        if (capacity < 1) return null
        val columns = (width + capacity - 1) / capacity
        if (columns > 4) return null
        return ((width + columns - 1) / columns).toInt()
    }

    fun canRetry(maxHeap: Long, availableHeap: Long, pixels: Long): Boolean =
        maxHeap > 128 * MIB && pixels in 1..OcrBitmapDecodePolicy.MAX_DECODED_PIXEL_COUNT &&
            availableHeap >= pixels * 4 + 32 * MIB

    /**
     * A blank or a title alone is legitimate. Look for several separated bands of narrow
     * dark strokes outside the original lines. Sampling one row buffer avoids scaling away
     * thin print. Ignore gradients, continuous rules and dense texture.
     */
    fun hasMissingInk(page: OcrPageLayout, read: (Int, IntArray) -> Unit): Boolean {
        val width = page.imageWidthPx
        val height = page.imageHeightPx
        if (page.rotationDegrees != 0 || page.lines.size > 2 || minOf(width, height) < 128) return false
        val known = page.lines.map { it.bounds ?: return false }
        val step = (height / 320).coerceAtLeast(1)
        val radius = (width / 300).coerceIn(2, 8)
        val row = IntArray(width)
        var last = -height
        var bands = 0
        for (y in step / 2 until height step step) {
            if (known.any { y >= it.top - step && y <= it.bottom + step }) continue
            read(y, row)
            var strokes = 0
            var previous = -radius
            for (x in radius until width - radius) {
                val centre = (row[x] ushr 8) and 255
                val left = (row[x - radius] ushr 8) and 255
                val right = (row[x + radius] ushr 8) and 255
                if (centre + 16 <= minOf(left, right) && x - previous >= radius) {
                    previous = x
                    strokes++
                }
            }
            if (strokes !in 4..width / (4 * radius)) continue
            if (y - last > 2 * step) bands++
            last = y
        }
        return bands >= 3
    }

    /** Anchor every original line verbatim at the same place and in the same relative order. */
    fun accept(original: OcrPageLayout, retry: OcrPageLayout, canonical: String = ""): Boolean {
        val lines = retry.lines
        val sx = retry.imageWidthPx.toFloat() / original.imageWidthPx
        val sy = retry.imageHeightPx.toFloat() / original.imageHeightPx
        if (sx < 1f || sy < 1f || abs(sx - sy) > .005f ||
            original.rotationDegrees != 0 || retry.rotationDegrees != 0 ||
            original.lines.size > 2 || lines.size !in (original.lines.size + 3)..256
        ) return false
        val boxes = lines.map { line ->
            line.bounds?.takeIf {
                it.left >= 0 && it.top >= 0 && it.right <= retry.imageWidthPx && it.bottom <= retry.imageHeightPx &&
                    it.right > it.left && it.bottom > it.top
            } ?: return false
        }
        // The resolver has already validated skew before inserting table separators.
        val pairs = canonical.lineSequence().filter { it.count { c -> c == '\t' } == 1 }.toSet()
        var anchor = 0
        var newWords = 0
        for ((i, line) in lines.withIndex()) {
            val box = boxes[i]
            val previous = original.lines.getOrNull(anchor)
            if (previous != null && previous.text == line.text && samePosition(previous.bounds, box, sx, sy)) {
                anchor++
            } else if (line.text.count(Char::isLetter) >= 2) {
                newWords++
            }
            // Never replace a sparse page with detached numeric columns or reversed rows.
            if (i > 0) {
                val before = boxes[i - 1]
                val tolerance = minOf(before.height, box.height) * .6f
                if (box.midY < before.midY - tolerance &&
                    (box.left < before.right || "${lines[i - 1].text}\t${line.text}" !in pairs)
                ) return false
                if (abs(box.midY - before.midY) <= tolerance && box.left < before.right) return false
            }
        }
        return anchor == original.lines.size && newWords >= 3
    }

    private val OcrTextBounds.height get() = bottom - top
    private val OcrTextBounds.midY get() = (bottom + top) / 2

    private fun samePosition(old: OcrTextBounds?, box: OcrTextBounds, sx: Float, sy: Float): Boolean {
        if (old == null) return false
        val tolerance = maxOf(2f, minOf(old.height * sy, box.height) * .5f)
        return abs(old.midY * sy - box.midY) <= tolerance &&
            abs(old.left * sx - box.left) <= tolerance && abs(old.right * sx - box.right) <= tolerance
    }
}
