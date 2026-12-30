package org.synapseworks.pageharbor.image

import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Original local document cleanup: estimate paper illumination, normalize restrained shadows,
 * then apply a small, bounded luminance sharpening pass. It does not create detail or resize.
 *
 * A maximum 16 x 16 histogram grid uses at most 256 KiB. Processing then needs four width-sized
 * ARGB scanlines, three byte-wide luminance rows and a small gain grid, in addition to caller storage.
 * Large bitmap exports can additionally stage four overlapping 40-row bands (under 3 MiB).
 * Preview and full-resolution export use the same algorithm; preview sampling can change the
 * estimates slightly. Alpha is preserved and fully transparent pixels are left unchanged.
 */
internal object LocalDocumentCleanupFilter {
    private const val MaximumGridAxis = 16
    private const val MinimumCellEdge = 32
    private const val WhitePercentile = 0.90
    private const val PaperWhite = 245f
    private const val MaximumGain = 1.6f
    private const val ShadeFloor = 120
    private const val ContrastBlackPoint = 12f
    private const val InkKnee = 32f
    private const val SharpeningAmount = 0.45f
    private const val MaximumSharpeningDelta = 12

    private const val BandRows = 40
    private const val MaxWorkers = 4
    private val parallelSlot = Semaphore(1)

    internal fun workerCount(
        width: Int,
        height: Int,
        processors: Int = Runtime.getRuntime().availableProcessors(),
        heapMiB: Long = Runtime.getRuntime().maxMemory() shr 20,
    ): Int = if (processors >= 6 && heapMiB >= 256 && width <= 4096 && width.toLong() * height >= 1_000_000) {
        MaxWorkers
    } else {
        1
    }

    fun apply(source: ArgbImage): ArgbImage {
        val output = IntArray(source.pixels.size)
        process(
            width = source.width,
            height = source.height,
            readRow = { y, row ->
                source.pixels.copyInto(
                    row,
                    startIndex = y * source.width,
                    endIndex = (y + 1) * source.width,
                )
            },
            writeRow = { y, row -> row.copyInto(output, destinationOffset = y * source.width) },
        )
        return ArgbImage(source.width, source.height, output)
    }

    /** Borrowed row buffers must be filled/read synchronously and must not be retained. */
    fun process(
        width: Int,
        height: Int,
        readRow: (Int, IntArray) -> Unit,
        writeRow: (Int, IntArray) -> Unit,
        ensureActive: () -> Unit = {},
        workers: Int = 1,
    ) {
        require(ArgbImage.isSupportedDimensions(width, height))
        require(workers in 1..MaxWorkers)
        val columns = (width / MinimumCellEdge).coerceIn(1, MaximumGridAxis)
        val rows = (height / MinimumCellEdge).coerceIn(1, MaximumGridAxis)
        val histograms = IntArray(columns * rows * 256)
        val counts = IntArray(columns * rows)
        val previous = IntArray(width)
        val cellX = IntArray(width) { (it.toLong() * columns / width).toInt() }
        repeat(height) { y ->
            ensureActive()
            readRow(y, previous)
            val gridY = (y.toLong() * rows / height).toInt()
            previous.forEachIndexed { x, pixel ->
                if (pixel ushr 24 != 0) {
                    val gridX = cellX[x]
                    val cell = gridY * columns + gridX
                    histograms[cell * 256 + luminance(pixel)]++
                    counts[cell]++
                }
            }
        }
        var paperSamples = 0
        var hasDarkRegion = false
        val shadedGain = FloatArray(counts.size)
        val estimates = FloatArray(counts.size) { cell ->
            ensureActive()
            if (counts[cell] == 0) {
                1f
            } else {
                val target = (counts[cell] * WhitePercentile).toInt().coerceAtMost(counts[cell] - 1)
                var cumulative = 0
                var paper = 255
                for (value in 0..255) {
                    cumulative += histograms[cell * 256 + value]
                    if (cumulative > target) {
                        paper = value
                        break
                    }
                }
                // Sparse dark strokes on clean white paper benefit from the existing
                // black point. A broad region near black can contain tonal detail.
                if (!hasDarkRegion) {
                    var dark = 0
                    for (level in 0 until InkKnee.toInt()) dark += histograms[cell * 256 + level]
                    hasDarkRegion = dark * 4 >= counts[cell]
                }
                // A light, fairly uniform region is evidence of paper. Use the existing
                // tile histogram so we need no new bitmap reads or per-pixel mask.
                if (paper > ShadeFloor) {
                    var close = 0
                    for (level in paper - 12..min(255, paper + 12)) {
                        close += histograms[cell * 256 + level]
                    }
                    if (paper >= PaperWhite / MaximumGain) {
                        paperSamples += close
                    } else if (close > counts[cell] / 2) {
                        // Only lift fairly uniform shade. Taper back to the normal
                        // limit toward dark ink and take half the extra gain at most.
                        val lift = min(1.8f, MaximumGain + (paper - ShadeFloor) / 80f)
                        shadedGain[cell] = (MaximumGain + min(lift, PaperWhite / paper)) / 2f
                    }
                }
                (PaperWhite / max(1, paper)).coerceIn(1f, MaximumGain)
            }
        }
        // Avoid retuning photos and graphics without substantial paper coverage.
        val needsPaperLift = estimates.any { it > 1f && it < MaximumGain }
        val preserveTones = paperSamples > counts.sum() / 3 && (needsPaperLift || hasDarkRegion)
        // A solid printed block can occupy a whole cell. Its brightness says nothing
        // about the paper. Use surrounding paper only when enclosed on both axes,
        // keeping the original estimate for broad shadows and the edges of the sheet.
        val gains = estimates.copyOf()
        for (cell in estimates.indices) {
            if (estimates[cell] != MaximumGain) continue
            // The enclosed-print check below still takes precedence.
            if (preserveTones && shadedGain[cell] > 0f) gains[cell] = shadedGain[cell]
            fun across(step: Int, position: Int, size: Int): Float? {
                fun paper(offset: Int): Boolean {
                    val index = cell + offset * step
                    return counts[index] > 0 && estimates[index] < MaximumGain
                }
                val before = (1..position).firstOrNull { paper(-it) } ?: return null
                val after = (1 until size - position).firstOrNull { paper(it) } ?: return null
                return interpolate(estimates[cell - before * step], estimates[cell + after * step],
                    before.toFloat() / (before + after))
            }
            val horizontal = across(1, cell % columns, columns) ?: continue
            val vertical = across(columns, cell / columns, rows) ?: continue
            gains[cell] = (horizontal + vertical) / 2f
        }
        val coords = FloatArray(width) { x ->
            ((x + 0.5f) * columns / width - 0.5f).coerceIn(0f, columns - 1f)
        }
        // Only bitmap callers opt in. General row providers keep the two sequential reads.
        if (workers == 1 || !parallelSlot.tryAcquire()) {
            render(width, height, columns, rows, gains, coords, preserveTones, 0, height, Scratch(width, previous),
                readRow, writeRow, ensureActive)
            return
        }
        try {
            processBands(width, height, workers, readRow, writeRow, ensureActive) { first, end, band ->
                render(width, height, columns, rows, gains, coords, preserveTones, first, end, band.scratch,
                    { y, row -> band.lines[y - first + 1].copyInto(row) },
                    { y, row -> row.copyInto(band.lines[y - first + 1]) }, {})
            }
        } finally {
            parallelSlot.release()
        }
    }

    private class Scratch(width: Int, val a: IntArray = IntArray(width)) {
        val b = IntArray(width)
        val c = IntArray(width)
        val output = IntArray(width)
        val lumaA = ByteArray(width)
        val lumaB = ByteArray(width)
        val lumaC = ByteArray(width)
    }

    private class Band(width: Int) {
        val scratch = Scratch(width)
        val lines = Array(BandRows + 2) { IntArray(width) }
    }

    // One source row on either side keeps the sharpening neighbourhood intact.
    // The calling thread owns all bitmap I/O, cancellation checks and ordered writes.
    private fun processBands(
        width: Int, height: Int, workers: Int,
        readRow: (Int, IntArray) -> Unit, writeRow: (Int, IntArray) -> Unit,
        ensureActive: () -> Unit, process: (Int, Int, Band) -> Unit,
    ) {
        val bands = Array(workers) { Band(width) }
        val pool = Executors.newFixedThreadPool(workers)
        try {
            for (base in 0 until height step workers * BandRows) {
                val count = min(workers, (height - base + BandRows - 1) / BandRows)
                val tasks = List(count) { index ->
                    val first = base + index * BandRows
                    val end = min(first + BandRows, height)
                    val band = bands[index]
                    for (y in max(0, first - 1) until min(end + 1, height)) {
                        ensureActive()
                        readRow(y, band.lines[y - first + 1])
                    }
                    Callable { process(first, end, band) }
                }
                pool.invokeAll(tasks).forEach { it.get() }
                for (index in 0 until count) {
                    val first = base + index * BandRows
                    for (y in first until min(first + BandRows, height)) {
                        ensureActive()
                        writeRow(y, bands[index].lines[y - first + 1])
                    }
                }
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw CancellationException("Cleanup interrupted").apply { initCause(e) }
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            pool.shutdownNow()
        }
    }

    private fun render(
        width: Int, height: Int, columns: Int, rows: Int, gains: FloatArray, coords: FloatArray, preserveTones: Boolean,
        first: Int, end: Int, scratch: Scratch,
        readRow: (Int, IntArray) -> Unit, writeRow: (Int, IntArray) -> Unit, ensureActive: () -> Unit,
    ) {
        var previous = scratch.a
        var current = scratch.b
        var next = scratch.c
        val output = scratch.output
        var previousLuma = scratch.lumaA
        var currentLuma = scratch.lumaB
        var nextLuma = scratch.lumaC
        fun readNormalizedRow(y: Int, row: IntArray, luma: ByteArray) {
            ensureActive()
            readRow(y, row)
            val gridY = ((y + 0.5f) * rows / height - 0.5f).coerceIn(0f, rows - 1f)
            val top = gridY.toInt()
            val bottom = min(top + 1, rows - 1)
            val fy = gridY - top
            row.forEachIndexed { x, pixel ->
                if (pixel ushr 24 == 0) return@forEachIndexed
                val gridX = coords[x]
                val left = gridX.toInt()
                val right = min(left + 1, columns - 1)
                val fx = gridX - left
                val upper = interpolate(gains[top * columns + left], gains[top * columns + right], fx)
                val lower = interpolate(gains[bottom * columns + left], gains[bottom * columns + right], fx)
                val gain = interpolate(upper, lower, fy)
                val red = pixel ushr 16 and 255
                val green = pixel ushr 8 and 255
                val blue = pixel and 255
                val headroom = if (preserveTones) 255f * gain - PaperWhite else 0f
                val neutral = red == green && green == blue
                val r = normalize(red, gain, headroom, neutral)
                if (neutral) {
                    row[x] = pixel and -0x1000000 or (r * 0x010101)
                    luma[x] = r.toByte()
                } else {
                    row[x] = pixel and -0x1000000 or (r shl 16) or
                        (normalize(green, gain, headroom) shl 8) or normalize(blue, gain, headroom)
                    luma[x] = luminance(row[x]).toByte()
                }
            }
        }
        readNormalizedRow(first, current, currentLuma)
        if (first == 0) {
            current.copyInto(previous)
            currentLuma.copyInto(previousLuma)
        } else {
            readNormalizedRow(first - 1, previous, previousLuma)
        }
        if (first + 1 < height) {
            readNormalizedRow(first + 1, next, nextLuma)
        } else {
            current.copyInto(next)
            currentLuma.copyInto(nextLuma)
        }
        for (y in first until end) {
            ensureActive()
            current.forEachIndexed { x, pixel ->
                if (pixel ushr 24 == 0) {
                    output[x] = pixel
                } else {
                    val center = currentLuma[x].toInt() and 255
                    val alpha = pixel ushr 24
                    val up = neighbor(previous, previousLuma, x, alpha, center)
                    val down = neighbor(next, nextLuma, x, alpha, center)
                    val left = neighbor(current, currentLuma, max(0, x - 1), alpha, center)
                    val right = neighbor(current, currentLuma, min(width - 1, x + 1), alpha, center)
                    val localMean = (4 * center + up + down + left + right) / 8f
                    // Do not create a bright rim or a dark trough at a step edge.
                    val low = min(center, min(min(up, down), min(left, right)))
                    val high = max(center, max(max(up, down), max(left, right)))
                    val step = ((center - localMean) * SharpeningAmount).roundToInt()
                        .coerceIn(max(-MaximumSharpeningDelta, low - center),
                            min(MaximumSharpeningDelta, high - center))
                    output[x] = when {
                        step == 0 -> pixel
                        preserveTones -> {
                            // A luma-safe step can still saturate one channel of a coloured mark.
                            val delta = limitToneShift(step, pixel ushr 16 and 255, pixel ushr 8 and 255, pixel and 255)
                            // The shared limit precludes a carry or borrow between channels.
                            pixel + delta * 0x010101
                        }
                        else -> pixel and -0x1000000 or
                            (((pixel ushr 16 and 255) + step).coerceIn(0, 255) shl 16) or
                            (((pixel ushr 8 and 255) + step).coerceIn(0, 255) shl 8) or
                            ((pixel and 255) + step).coerceIn(0, 255)
                    }
                }
            }
            writeRow(y, output)
            if (y + 1 < end) {
                val reusable = previous
                previous = current
                current = next
                next = reusable
                val reusableLuma = previousLuma
                previousLuma = currentLuma
                currentLuma = nextLuma
                nextLuma = reusableLuma
                if (y + 2 < height) {
                    readNormalizedRow(y + 2, next, nextLuma)
                } else {
                    current.copyInto(next)
                    currentLuma.copyInto(nextLuma)
                }
            }
        }
    }

    private fun normalize(channel: Int, gain: Float, headroom: Float, neutral: Boolean = false): Int {
        val lit = channel * gain
        val middle = contrast(lit)
        if (headroom == 0f) return middle.roundToInt().coerceIn(0, 255)
        // The middle segment meets a gentler slope near black and near the paper white.
        // Clamping to those lines preserves detail and avoids clipping in corrected shadows.
        val ink = min(InkKnee, lit) * inkSlope
        val highlight = 255f - (255 - channel) / headroom * gain * whiteHeadroom
        val value = max(ink, min(middle, highlight)).roundToInt()
        // Prevent clipping one colour channel. For neutral paper keep the full
        // range so rounding does not flatten very light strokes against white.
        return if (!neutral && value == 255 && channel < 255) 254 else value
    }

    private fun contrast(lit: Float) = (lit - ContrastBlackPoint) * 255f / (255f - ContrastBlackPoint)
    private val inkSlope = contrast(InkKnee) / InkKnee
    private val whiteHeadroom = 255f - contrast(PaperWhite)

    private fun interpolate(a: Float, b: Float, weight: Float): Float = a + (b - a) * weight

    private fun neighbor(row: IntArray, luma: ByteArray, x: Int, alpha: Int, fallback: Int): Int =
        if (row[x] ushr 24 == alpha) luma[x].toInt() and 255 else fallback

    private fun luminance(pixel: Int): Int =
        ((pixel ushr 16 and 255) * 0.2126f + (pixel ushr 8 and 255) * 0.7152f +
            (pixel and 255) * 0.0722f).roundToInt().coerceIn(0, 255)
}
