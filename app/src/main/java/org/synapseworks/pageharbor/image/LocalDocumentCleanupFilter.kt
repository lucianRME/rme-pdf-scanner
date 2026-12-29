package org.synapseworks.pageharbor.image

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Original local document cleanup: estimate paper illumination, normalize restrained shadows,
 * then apply a small, bounded luminance sharpening pass. It does not create detail or resize.
 *
 * A maximum 16 x 16 histogram grid uses at most 256 KiB. Processing then needs four width-sized
 * ARGB scanlines, three byte-wide luminance rows and a small gain grid, in addition to caller storage.
 * Preview and full-resolution export use the same algorithm; preview sampling can change the
 * estimates slightly. Alpha is preserved and fully transparent pixels are left unchanged.
 */
internal object LocalDocumentCleanupFilter {
    private const val MaximumGridAxis = 16
    private const val MinimumCellEdge = 32
    private const val WhitePercentile = 0.90
    private const val PaperWhite = 245f
    private const val MaximumGain = 1.6f
    private const val ContrastBlackPoint = 12f
    private const val SharpeningAmount = 0.45f
    private const val MaximumSharpeningDelta = 12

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
    ) {
        require(ArgbImage.isSupportedDimensions(width, height))
        val columns = (width / MinimumCellEdge).coerceIn(1, MaximumGridAxis)
        val rows = (height / MinimumCellEdge).coerceIn(1, MaximumGridAxis)
        val histograms = IntArray(columns * rows * 256)
        val counts = IntArray(columns * rows)
        var previous = IntArray(width)
        repeat(height) { y ->
            ensureActive()
            readRow(y, previous)
            val gridY = (y.toLong() * rows / height).toInt()
            previous.forEachIndexed { x, pixel ->
                if (pixel ushr 24 != 0) {
                    val gridX = (x.toLong() * columns / width).toInt()
                    val cell = gridY * columns + gridX
                    histograms[cell * 256 + luminance(pixel)]++
                    counts[cell]++
                }
            }
        }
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
                (PaperWhite / max(1, paper)).coerceIn(1f, MaximumGain)
            }
        }
        // A solid printed block can occupy a whole cell. Its brightness says nothing
        // about the paper. Use surrounding paper only when enclosed on both axes,
        // keeping the original estimate for broad shadows and the edges of the sheet.
        val gains = estimates.copyOf()
        for (cell in estimates.indices) {
            if (estimates[cell] != MaximumGain) continue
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
        var current = IntArray(width)
        var next = IntArray(width)
        val output = IntArray(width)
        // Each normalized pixel contributes to up to five sharpening kernels. Keep
        // its exact rounded luminance for the lifetime of the corresponding row.
        var previousLuma = ByteArray(width)
        var currentLuma = ByteArray(width)
        var nextLuma = ByteArray(width)
        fun readNormalizedRow(y: Int, row: IntArray, luma: ByteArray) {
            ensureActive()
            readRow(y, row)
            val gridY = ((y + 0.5f) * rows / height - 0.5f).coerceIn(0f, rows - 1f)
            val top = gridY.toInt()
            val bottom = min(top + 1, rows - 1)
            val fy = gridY - top
            row.forEachIndexed { x, pixel ->
                if (pixel ushr 24 == 0) return@forEachIndexed
                val gridX = ((x + 0.5f) * columns / width - 0.5f).coerceIn(0f, columns - 1f)
                val left = gridX.toInt()
                val right = min(left + 1, columns - 1)
                val fx = gridX - left
                val upper = interpolate(gains[top * columns + left], gains[top * columns + right], fx)
                val lower = interpolate(gains[bottom * columns + left], gains[bottom * columns + right], fx)
                val gain = interpolate(upper, lower, fy)
                row[x] = pixel and -0x1000000 or
                    (normalize(pixel ushr 16 and 255, gain) shl 16) or
                    (normalize(pixel ushr 8 and 255, gain) shl 8) or
                    normalize(pixel and 255, gain)
                luma[x] = luminance(row[x]).toByte()
            }
        }
        readNormalizedRow(0, current, currentLuma)
        current.copyInto(previous)
        currentLuma.copyInto(previousLuma)
        if (height > 1) {
            readNormalizedRow(1, next, nextLuma)
        } else {
            current.copyInto(next)
            currentLuma.copyInto(nextLuma)
        }
        repeat(height) { y ->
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
                    val delta = ((center - localMean) * SharpeningAmount).roundToInt()
                        .coerceIn(max(-MaximumSharpeningDelta, low - center),
                            min(MaximumSharpeningDelta, high - center))
                    output[x] = pixel and -0x1000000 or
                        (((pixel ushr 16 and 255) + delta).coerceIn(0, 255) shl 16) or
                        (((pixel ushr 8 and 255) + delta).coerceIn(0, 255) shl 8) or
                        ((pixel and 255) + delta).coerceIn(0, 255)
                }
            }
            writeRow(y, output)
            if (y + 1 < height) {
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

    private fun normalize(channel: Int, gain: Float): Int =
        ((channel * gain - ContrastBlackPoint) * 255f / (255f - ContrastBlackPoint))
            .roundToInt().coerceIn(0, 255)

    private fun interpolate(a: Float, b: Float, weight: Float): Float = a + (b - a) * weight

    private fun neighbor(row: IntArray, luma: ByteArray, x: Int, alpha: Int, fallback: Int): Int =
        if (row[x] ushr 24 == alpha) luma[x].toInt() and 255 else fallback

    private fun luminance(pixel: Int): Int =
        ((pixel ushr 16 and 255) * 0.2126f + (pixel ushr 8 and 255) * 0.7152f +
            (pixel and 255) * 0.0722f).roundToInt().coerceIn(0, 255)
}
