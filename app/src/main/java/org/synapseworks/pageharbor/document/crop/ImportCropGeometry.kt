package org.synapseworks.pageharbor.document.crop

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class CropPoint(val x: Float, val y: Float)

internal data class PageCrop(val corners: List<CropPoint>) {
    init {
        require(corners.size == 4 && corners.all { it.x in 0f..1f && it.y in 0f..1f })
        // Ordered clockwise, beginning at the upper-left corner. Reject crossing edges and slivers.
        require(corners.indices.all { index ->
            val a = corners[index]
            val b = corners[(index + 1) % 4]
            val c = corners[(index + 2) % 4]
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) >= .01f
        })
    }

    fun moveCorner(index: Int, dx: Float, dy: Float): PageCrop = moveHandle(index, dx, dy)

    // Handles 0–3 are vertices, 4–7 are the sides starting at each vertex.
    // Clamp a side as a unit so reaching the image boundary never changes its slope.
    fun moveHandle(index: Int, dx: Float, dy: Float): PageCrop {
        if (index !in 0..7 || !dx.isFinite() || !dy.isFinite()) return this
        val first = index % 4
        val last = if (index < 4) first else (first + 1) % 4
        val a = corners[first]
        val b = corners[last]
        val x = if (index == 4 || index == 6) 0f else dx.coerceIn(-minOf(a.x, b.x), 1f - maxOf(a.x, b.x))
        val y = if (index == 5 || index == 7) 0f else dy.coerceIn(-minOf(a.y, b.y), 1f - maxOf(a.y, b.y))
        if (x == 0f && y == 0f) return this
        val moved = corners.mapIndexed { i, p ->
            if (i == first || i == last) CropPoint(p.x + x, p.y + y) else p
        }
        // An invalid move leaves the last safe preview intact.
        return try { PageCrop(moved) } catch (_: IllegalArgumentException) { this }
    }

    fun outputSize(width: Int, height: Int): Pair<Int, Int> {
        fun edge(a: Int, b: Int): Float = hypot(
            (corners[a].x - corners[b].x) * width,
            (corners[a].y - corners[b].y) * height,
        )
        val w = (edge(0, 1) + edge(2, 3)) / 2
        val h = (edge(1, 2) + edge(3, 0)) / 2
        val scale = minOf(1f, 4096f / maxOf(w, h), sqrt(12_000_000f / (w * h)))
        return (w * scale).roundToInt().coerceAtLeast(2) to (h * scale).roundToInt().coerceAtLeast(2)
    }

    val boundsCoverFrame: Boolean
        get() = corners.zip(FULL.corners).all { (a, b) -> abs(a.x - b.x) < .003f && abs(a.y - b.y) < .003f }

    companion object {
        val FULL = PageCrop(listOf(CropPoint(0f, 0f), CropPoint(1f, 0f), CropPoint(1f, 1f), CropPoint(0f, 1f)))
    }
}

/** Conservative light-paper proposal. The largest bright region must outline four straight,
 * visible edges. The reviewed manual tool also works when this detector abstains.
 */
internal object ImportCropDetector {
    fun detect(width: Int, height: Int, pixels: IntArray, checkActive: () -> Unit = {}): PageCrop? {
        require(width in 1..1024 && height in 1..1024 && pixels.size == width * height)
        if (minOf(width, height) < 64) return null
        val perimeter = IntArray(256)
        val center = IntArray(256)
        val light = ByteArray(pixels.size)
        for (y in 0 until height) {
            checkActive()
            val row = y * width
            for (index in row until row + width) {
                val pixel = pixels[index]
                val gray = ((pixel shr 16 and 255) * 77 + (pixel shr 8 and 255) * 150 + (pixel and 255) * 29) shr 8
                light[index] = gray.toByte()
            }
            // Count each perimeter pixel once, including at the four corners.
            if (y < 2 || y >= height - 2) {
                for (i in row until row + width) perimeter[light[i].toInt() and 255]++
            } else {
                for (i in row until row + 2) perimeter[light[i].toInt() and 255]++
                for (i in row + width - 2 until row + width) perimeter[light[i].toInt() and 255]++
            }
            if (y in height / 3 until height * 2 / 3) {
                for (i in row + width / 3 until row + width * 2 / 3) center[light[i].toInt() and 255]++
            }
        }
        val background = percentile(perimeter, .75f)
        val paper = percentile(center, .65f)
        val contrast = paper - background
        if (contrast < 16) return null
        val weak = contrast < 26
        // A faint edge needs a quiet surround as well as print inside the outline.
        if (weak && background - percentile(perimeter, .25f) > contrast / 3) return null
        val threshold = background + if (weak) contrast / 2 else maxOf(14, contrast / 3)
        val lower = background + maxOf(12, contrast / 6)
        val component = largestRegion(light, width, height, threshold, checkActive, bridge = false)
        val primary = component?.let { outline(it, width, height, strict = weak, light, minOf(paper - 45, threshold)) }
        if (primary != null && (weak || !hasShadedEdge(primary, light, width, height, lower))) {
            if (!weak && (0 until threshold).all { center[it] == 0 } &&
                hasCompetingInnerEdges(primary, light, width, height, threshold)
            ) return null
            return primary
        }

        // Retry only for printed sheets. A shallow shadow can separate part of the sheet
        // from the bright mask. Full-width receipt rules can split it into many regions.
        val expanded = largestRegion(light, width, height, minOf(lower, threshold), checkActive, bridge = true)
            ?: return null
        return outline(expanded, width, height, strict = true, light, minOf(paper - 45, lower))
    }

    private fun outline(
        component: Region, width: Int, height: Int, strict: Boolean, light: ByteArray, inkLevel: Int,
    ): PageCrop? {
        val left = IntArray(height) { width }
        val right = IntArray(height) { -1 }
        val top = IntArray(width) { height }
        val bottom = IntArray(width) { -1 }
        for (i in component.start until component.start + component.size) {
            val index = component.queue[i]
            val y = index / width
            val x = index % width
            left[y] = minOf(left[y], x)
            right[y] = maxOf(right[y], x)
            top[x] = minOf(top[x], y)
            bottom[x] = maxOf(bottom[x], y)
        }
        val xRange = supportedMiddle(top, bottom, height, strict) ?: return null
        val yRange = supportedMiddle(left, right, width, strict) ?: return null
        val topEdge = fit(top, xRange, height) ?: return null
        val bottomEdge = fit(bottom, xRange, height) ?: return null
        var leftEdge = fit(left, yRange, width) ?: return null
        var rightEdge = fit(right, yRange, width) ?: return null
        // A straight fit through the middle can cut across curved ends. Reject a
        // sustained outward deviation. A short bright patch touching a straight
        // side is not enough evidence of curvature.
        fun extendsPast(edge: IntArray, line: Line, depth: Int, direction: Int): Boolean {
            val tolerance = maxOf(2f, depth * .012f)
            val vertical = edge === left || edge === right
            val supported = maxOf(3, (yRange.last - yRange.first + 1) / 12)
            var run = 0
            var crossesInk = false
            for (i in edge.indices) {
                val fitted = line.at(i.toFloat())
                if (direction * (edge[i] - fitted) <= tolerance) {
                    run = 0
                    crossesInk = false
                    continue
                }
                if (++run >= maxOf(3, edge.size / 20)) return true
                // A gentle bend near an end can clip the last printed line.
                // With ink just outside the fitted side, measure persistence
                // against the sheet (the middle 60% / 12 is 5% of its height).
                if (vertical) {
                    val x = if (direction < 0) kotlin.math.ceil(fitted).toInt() - 1 else fitted.toInt() + 1
                    if (x in 0 until width) {
                        val paper = light[i * width + edge[i]].toInt() and 255
                        val sample = light[i * width + x].toInt() and 255
                        if (sample < paper - 45) crossesInk = true
                    }
                    if (crossesInk && run >= supported) return true
                }
            }
            return false
        }
        if (extendsPast(top, topEdge, height, -1) || extendsPast(bottom, bottomEdge, height, 1)) return null
        val bowed = extendsPast(left, leftEdge, width, -1) || extendsPast(right, rightEdge, width, 1)
        if (bowed) {
            if (!strict) return null
            // Retain a little surround for a mildly bowed printed sheet. A
            // quadrilateral cannot straighten the bow, but it can enclose it.
            val span = left.indices.maxOf { right[it] - left[it] }
            val first = left.indices.first { right[it] - left[it] >= span * 4 / 5 }
            val last = left.indices.last { right[it] - left[it] >= span * 4 / 5 }
            val trim = (last - first) / 12
            val start = first + trim
            val end = last - trim
            if (end - start < height / 5) return null
            fun outside(edge: IntArray, direction: Int): Line? {
                val slope = (edge[end] - edge[start]).toFloat() / (end - start)
                if (abs(slope) > .6f) return null
                var outer = Float.NEGATIVE_INFINITY
                var inner = Float.POSITIVE_INFINITY
                for (y in edge.indices) {
                    if (edge[y] !in 0 until width) continue
                    val distance = direction * (edge[y] - slope * y)
                    outer = maxOf(outer, distance)
                    if (y in start..end) inner = minOf(inner, distance)
                }
                if (outer - inner > .075f * span) return null
                return Line(slope, outer * direction)
            }
            leftEdge = outside(left, -1) ?: return null
            rightEdge = outside(right, 1) ?: return null
        }

        fun corner(vertical: Line, horizontal: Line): CropPoint {
            val x = (vertical.offset + vertical.slope * horizontal.offset) / (1 - vertical.slope * horizontal.slope)
            return CropPoint(x / (width - 1), horizontal.at(x) / (height - 1))
        }
        val corners = listOf(
            corner(leftEdge, topEdge), corner(rightEdge, topEdge),
            corner(rightEdge, bottomEdge), corner(leftEdge, bottomEdge),
        )
        if (corners.any { it.x !in .004f.. .996f || it.y !in .004f.. .996f }) return null
        val crop = runCatching { PageCrop(corners) }.getOrNull() ?: return null
        if (!strict && component.size >= width * height / 4) return crop
        val area = corners.indices.sumOf { i ->
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            (a.x * b.y - a.y * b.x).toDouble()
        } / 2
        if (area < (if (strict) .12 else .25) || component.size < area * width * height * .75) return null
        if (strict) {
            // Require support near all corners, not merely a fit through the middle.
            val tolerance = maxOf(2f, width * if (bowed) .05f else .025f)
            if (corners.any { corner ->
                val y = corner.y * (height - 1)
                val x = corner.x * (width - 1)
                val margin = maxOf(2, height / 40)
                (maxOf(0, y.roundToInt() - margin)..minOf(height - 1, y.roundToInt() + margin)).none {
                    abs(left[it] - x) <= tolerance || abs(right[it] - x) <= tolerance
                }
            }) return null
            var lines = 0
            var ink = false
            for (y in yRange) {
                val inset = (right[y] - left[y]) / 10
                var count = 0
                for (x in left[y]+inset..right[y]-inset) {
                    if ((light[y*width+x].toInt() and 255) < inkLevel) count++
                }
                val printed = count >= maxOf(3, inset / 2)
                if (printed && !ink) lines++
                ink = printed
            }
            if (lines < 2) return null
        }
        return crop
    }

    // A broad light mat and a brighter inset can merge into one component.
    // With no dark print in the centre, prefer review over choosing the mat.
    // Require a second rise on at least three sides to allow directional shade.
    private fun hasCompetingInnerEdges(crop: PageCrop, light: ByteArray, width: Int, height: Int, threshold: Int): Boolean {
        val cx = crop.corners.sumOf { it.x.toDouble() }.toFloat() / 4
        val cy = crop.corners.sumOf { it.y.toDouble() }.toFloat() / 4
        fun secondRise(x: Float, y: Float): Boolean {
            var previous = -1
            for (step in 1..8) {
                val px = ((x + (cx - x) * step / 16) * (width - 1)).roundToInt()
                val py = ((y + (cy - y) * step / 16) * (height - 1)).roundToInt()
                val value = light[py * width + px].toInt() and 255
                // A dark stroke inside the page can also have a bright trailing edge.
                if (value < threshold || value < previous - 45) return false
                if (previous >= 0 && value > previous + 45) return true
                previous = value
            }
            return false
        }
        return crop.corners.indices.count { i ->
            val a = crop.corners[i]
            val b = crop.corners[(i + 1) % 4]
            (1..3).count { part ->
                secondRise(a.x + (b.x - a.x) * part / 4, a.y + (b.y - a.y) * part / 4)
            } >= 2
        } >= 3
    }

    private fun hasShadedEdge(crop: PageCrop, light: ByteArray, width: Int, height: Int, lower: Int): Boolean {
        // Probe just outside fitted sides. A continuous lighter band may be the shaded
        // part of this page, so do not crop it off at an internal illumination boundary.
        return crop.corners.indices.any { i ->
            val a = crop.corners[i]
            val b = crop.corners[(i + 1) % 4]
            // Sample each pixel along the central span. Sparse probes can all land
            // on periodic receipt rules, hiding a shaded column outside this fit.
            val length = maxOf(abs(b.x - a.x) * (width - 1), abs(b.y - a.y) * (height - 1))
            val steps = maxOf(1, (length * .6f).roundToInt())
            (0..steps).count { step ->
                val f = .2f + .6f * step / steps
                val x = ((a.x + (b.x-a.x)*f) * (width-1) + (b.y-a.y)*6).roundToInt()
                val y = ((a.y + (b.y-a.y)*f) * (height-1) - (b.x-a.x)*6).roundToInt()
                x in 0 until width && y in 0 until height && (light[y*width+x].toInt() and 255) >= lower
            } * 7 >= (steps + 1) * 5
        }
    }

    private fun percentile(histogram: IntArray, fraction: Float): Int {
        val target = (histogram.sum() * fraction).toInt()
        var seen = 0
        return histogram.indexOfFirst { count -> seen += count; seen > target }.coerceAtLeast(0)
    }

    private class Region(val queue: IntArray, val start: Int, val size: Int)

    private fun largestRegion(
        light: ByteArray,
        width: Int,
        height: Int,
        threshold: Int,
        checkActive: () -> Unit,
        bridge: Boolean,
    ): Region? {
        val bright = BooleanArray(light.size) { (light[it].toInt() and 255) >= threshold }
        if (bridge) {
            val maxGap = maxOf(2, height / 80)
            for (x in 0 until width) {
                if (x % 32 == 0) checkActive()
                var last = -height
                for (y in 0 until height) {
                    if (!bright[y * width + x]) continue
                    if (y - last in 2..maxGap + 1) {
                        for (row in last + 1 until y) bright[row * width + x] = true
                    }
                    last = y
                }
            }
        }
        val queue = IntArray(light.size)
        // Every bright pixel enters the queue once. Keep disjoint regions in
        // traversal order so the largest one needs no additional pixel copy.
        var tail = 0
        var largest: Region? = null
        var runnerUp = 0
        var runnerStart = 0
        var third = 0
        // Dark print is absent from the flood fill. Require at least 75% bright
        // coverage of the minimum page, then check its actual outline after fitting.
        val printedMinimumArea = width * height * 9 / 100
        val minimumArea = if (bridge) printedMinimumArea else width * height * 3 / 16
        val minimumLeaf = if (bridge) minimumArea / 2 else minimumArea
        for (start in bright.indices) {
            if (start % 8192 == 0) checkActive()
            if (!bright[start]) continue
            val first = tail
            var head = first
            fun add(index: Int) {
                if (bright[index]) {
                    bright[index] = false
                    queue[tail++] = index
                }
            }
            add(start)
            while (head < tail) {
                if ((head - first) % 8192 == 0) checkActive()
                val index = queue[head++]
                val x = index % width
                if (x > 0) add(index - 1)
                if (x < width - 1) add(index + 1)
                if (index >= width) add(index - width)
                if (index < light.size - width) add(index + width)
            }
            val previous = largest
            val size = tail - first
            if (size >= minimumLeaf && (previous == null || size > previous.size)) {
                if (previous != null) {
                    third = runnerUp
                    runnerUp = previous.size
                    runnerStart = previous.start
                }
                largest = Region(queue, first, size)
            } else if (size > runnerUp) {
                third = runnerUp
                runnerUp = size
                runnerStart = first
            } else if (size > third) {
                third = size
            }
        }
        val page = largest ?: return null
        val dominant = runnerUp * 2 < page.size
        // A narrower leaf can still be a complete printed page. Ignore small
        // islands and unrelated highlights outside the dominant page's rows.
        if (dominant && runnerUp < printedMinimumArea) return page.takeIf { it.size >= minimumArea }
        if (!dominant && !bridge) return null
        val other = Region(queue, runnerStart, runnerUp)
        val binding = bindingBetween(page, other, width, height, checkActive)
        if (dominant && binding == Binding.UNRELATED) return page.takeIf { it.size >= minimumArea }
        // Never select just one of two plausible leaves. On the strict retry
        // only, check for a narrow, continuous binding before fitting both.
        // The third panel of a foldout can be much smaller than the other
        // two. Ignore isolated specks only, up to a single line of pixels.
        if (!bridge || binding != Binding.NARROW || third >= minOf(width, height) ||
            page.size + runnerUp < minimumArea
        ) return null
        val first = if (page.start < other.start) page else other
        val last = if (first === page) other else page
        // Compact across intervening specks. Only this queue is modified.
        if (first.start + first.size != last.start) {
            queue.copyInto(queue, first.start + first.size, last.start, last.start + last.size)
        }
        return Region(queue, first.start, first.size + last.size)
    }

    private enum class Binding { UNRELATED, SEPARATED, NARROW }

    private fun bindingBetween(a: Region, b: Region, width: Int, height: Int, checkActive: () -> Unit): Binding {
        fun spans(r: Region): Pair<IntArray, IntArray> {
            val left = IntArray(height) { width }
            val right = IntArray(height) { -1 }
            for (i in r.start until r.start + r.size) {
                if (i % 8192 == 0) checkActive()
                val y = r.queue[i] / width
                val x = r.queue[i] % width
                left[y] = minOf(left[y], x)
                right[y] = maxOf(right[y], x)
            }
            return left to right
        }
        val (al, ar) = spans(a)
        val (bl, br) = spans(b)
        var covered = 0
        var sideBySide = 0
        var adjacent = 0
        for (y in 0 until height) {
            if (ar[y] < 0 && br[y] < 0) continue
            covered++
            if (ar[y] < 0 || br[y] < 0) continue
            val span = maxOf(ar[y], br[y]) - minOf(al[y], bl[y]) + 1
            val gap = maxOf(al[y] - br[y], bl[y] - ar[y]) - 1
            if (gap > 0) sideBySide++
            if (gap in 1..maxOf(2, span / 30)) adjacent++
        }
        return when {
            adjacent * 5 >= covered * 4 -> Binding.NARROW
            sideBySide * 5 >= covered * 4 -> Binding.SEPARATED
            else -> Binding.UNRELATED
        }
    }

    private fun supportedMiddle(first: IntArray, last: IntArray, depth: Int, strict: Boolean): IntRange? {
        // On a rotated ticket, short spans at either end trace the side, not the top.
        val span = if (strict) maxOf(depth / 5, first.indices.maxOf { last[it] - first[it] } * 2 / 3)
            else depth / 3
        val start = first.indices.firstOrNull { last[it] - first[it] >= span } ?: return null
        val end = first.indices.last { last[it] - first[it] >= span }
        if (end - start < first.size * (if (strict) .15f else .42f)) return null
        val trim = ((end - start) * .2f).toInt()
        return (start + trim)..(end - trim)
    }

    private data class Line(val slope: Float, val offset: Float) {
        fun at(x: Float): Float = offset + slope * x
    }

    private fun fit(edges: IntArray, middle: IntRange, depth: Int): Line? {
        val samples = middle.filter { edges[it] in 0 until depth }
        if (samples.size < middle.count() * .90f) return null

        fun regression(indices: List<Int>): Line? {
            val x = indices.average().toFloat()
            val y = indices.map { edges[it] }.average().toFloat()
            var variance = 0f
            var covariance = 0f
            for (i in indices) {
                variance += (i - x) * (i - x)
                covariance += (i - x) * (edges[i] - y)
            }
            if (variance <= 0f) return null
            return Line(covariance / variance, y - covariance / variance * x)
        }

        val initial = regression(samples) ?: return null
        val tolerance = maxOf(2f, depth * .012f)
        val inliers = samples.filter { abs(edges[it] - initial.at(it.toFloat())) <= tolerance }
        if (inliers.size < samples.size * .85f) return null
        return regression(inliers)?.takeIf { abs(it.slope) <= .6f }
    }
}
