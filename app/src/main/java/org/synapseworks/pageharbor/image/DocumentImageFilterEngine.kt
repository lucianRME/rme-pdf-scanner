package org.synapseworks.pageharbor.image

import kotlin.math.roundToInt

/**
 * A synchronous, Android-independent ARGB filter engine. The caller owns [ArgbImage.pixels].
 * [DocumentFilter.ORIGINAL] at neutral manual settings returns the same instance; other selections create a new array and
 * never mutates the source image. Callers choose the appropriate background dispatcher later.
 */
object DocumentImageFilterEngine {
    private const val RedLuminanceWeight = 0.2126f
    private const val GreenLuminanceWeight = 0.7152f
    private const val BlueLuminanceWeight = 0.0722f
    private const val HighContrastFactor = 1.55f
    private const val AutoBlackPointPercentile = 0.04f
    private const val AutoWhitePointPercentile = 0.96f
    private const val AutoTail = 24

    fun apply(source: ArgbImage, filter: DocumentFilter, adjustments: ManualImageAdjustments = ManualImageAdjustments(), ensureActive: () -> Unit = {}): ArgbImage {
        if (filter == DocumentFilter.ORIGINAL && adjustments.isNeutral) return source
        if (requiresSpatialContext(filter)) {
            ensureActive()
            val output = IntArray(source.pixels.size)
            val manualPlan = createRowFilterPlan(DocumentFilter.ORIGINAL, null, source.pixels.size)
            processSpatialRows(filter, source.width, source.height,
                readRow = { y, row -> source.pixels.copyInto(row, 0, y * source.width, (y + 1) * source.width) },
                writeRow = { y, row ->
                    applyRowFilterInPlace(row, manualPlan, adjustments, ensureActive)
                    row.copyInto(output, y * source.width)
                }, ensureActive = ensureActive)
            return ArgbImage(source.width, source.height, output)
        }
        val output = source.pixels.copyOf()
        val histogram = if (requiresHistogram(filter)) {
            IntArray(256).also { accumulateLuminanceHistogram(source.pixels, it) }
        } else {
            null
        }
        applyRowFilterInPlace(
            pixels = output,
            plan = createRowFilterPlan(filter, histogram, source.pixels.size),
            adjustments = adjustments, ensureActive = ensureActive,
        )
        return ArgbImage(source.width, source.height, output)
    }

    internal fun requiresHistogram(filter: DocumentFilter): Boolean =
        filter == DocumentFilter.AUTO_ENHANCE || filter == DocumentFilter.BLACK_AND_WHITE

    internal fun processSpatialRows(filter: DocumentFilter, width: Int, height: Int,
        readRow: (Int, IntArray) -> Unit, writeRow: (Int, IntArray) -> Unit, ensureActive: () -> Unit = {},
        bitmapSource: Boolean = false) {
        if (filter == DocumentFilter.DOCUMENT_CLEANUP) {
            val workers = if (bitmapSource) LocalDocumentCleanupFilter.workerCount(width, height) else 1
            LocalDocumentCleanupFilter.process(width, height, readRow, writeRow, ensureActive, workers)
        } else if (filter.moireAmount != null) {
            MoireFilter.process(width,height,requireNotNull(filter.moireAmount),readRow,writeRow,ensureActive)
        } else if (filter.creaseStainAmount != null) {
            CreaseStainFilter.process(width,height,requireNotNull(filter.creaseStainAmount),readRow,writeRow,ensureActive)
        } else if (filter.bleedThroughAmount != null) {
            BleedThroughFilter.process(width,height,requireNotNull(filter.bleedThroughAmount),readRow,writeRow,ensureActive)
        } else if (filter.whiteningRecipe != null) {
            BackgroundWhiteningFilter.process(width,height,requireNotNull(filter.whiteningRecipe),readRow,writeRow,ensureActive)
        } else {
            ShadowGlareFilter.process(width,height,requireNotNull(filter.shadowGlareIntensity),readRow,writeRow,ensureActive)
        }
    }

    internal fun requiresSpatialContext(filter: DocumentFilter): Boolean =
        filter == DocumentFilter.DOCUMENT_CLEANUP || filter.shadowGlareIntensity != null || filter.whiteningRecipe != null || filter.bleedThroughAmount != null || filter.creaseStainAmount != null || filter.moireAmount != null

    internal fun accumulateLuminanceHistogram(pixels: IntArray, histogram: IntArray) {
        require(histogram.size == 256)
        pixels.forEach { pixel ->
            histogram[luminance(red(pixel), green(pixel), blue(pixel))]++
        }
    }

    internal fun createRowFilterPlan(
        filter: DocumentFilter,
        histogram: IntArray?,
        totalPixelCount: Int,
    ): DocumentRowFilterPlan {
        require(!requiresSpatialContext(filter)) { "This filter requires spatial row context." }
        if (!requiresHistogram(filter)) return DocumentRowFilterPlan(filter)
        require(histogram?.size == 256)
        require(totalPixelCount > 0)
        return when (filter) {
            DocumentFilter.AUTO_ENHANCE -> {
                val blackPoint = percentile(histogram, totalPixelCount, AutoBlackPointPercentile)
                val whitePoint = percentile(histogram, totalPixelCount, AutoWhitePointPercentile)
                // If sparse ink occupies less than 4%, both anchors can fall on
                // shaded paper. Stretching just that narrow band exaggerates noise.
                val ink = if (blackPoint in 128 until 255 - AutoTail && whitePoint - blackPoint in 1..AutoTail) {
                    val shadow = percentile(histogram, totalPixelCount, 0.01f)
                    if (shadow * 2 < blackPoint) (blackPoint + shadow) / 2 else blackPoint
                } else blackPoint
                DocumentRowFilterPlan(filter, toneOffsets = autoToneOffsets(ink, whitePoint))
            }

            DocumentFilter.BLACK_AND_WHITE -> DocumentRowFilterPlan(
                filter = filter,
                threshold = otsuThreshold(histogram, totalPixelCount),
            )

            else -> error("Histogram is not required for this filter.")
        }
    }

    internal fun applyRowFilterInPlace(pixels: IntArray, plan: DocumentRowFilterPlan, adjustments: ManualImageAdjustments = ManualImageAdjustments(), ensureActive: () -> Unit = {}) {
        val neutral = adjustments.isNeutral
        val offsets = plan.toneOffsets
        val filter = plan.filter
        pixels.indices.forEach { index ->
            if (index and 0x3fff == 0) ensureActive()
            val value = pixels[index]
            val alpha = alpha(value)
            val red = red(value)
            val green = green(value)
            val blue = blue(value)
            pixels[index] = when (filter) {
                DocumentFilter.ORIGINAL -> value
                DocumentFilter.GRAYSCALE -> {
                    val luminance = luminance(red, green, blue)
                    argb(alpha, luminance, luminance, luminance)
                }

                DocumentFilter.HIGH_CONTRAST -> argb(
                    alpha,
                    contrast(red),
                    contrast(green),
                    contrast(blue),
                )

                DocumentFilter.AUTO_ENHANCE -> {
                    // A shared shift preserves ink colour. Avoid driving any channel into saturation.
                    val shift = checkNotNull(offsets)[luminance(red, green, blue)]
                    val delta = limitToneShift(shift, red, green, blue)
                    argb(alpha, red + delta, green + delta, blue + delta)
                }

                DocumentFilter.BLACK_AND_WHITE -> {
                    val channel = if (luminance(red, green, blue) <= plan.threshold) 0 else 255
                    argb(alpha, channel, channel, channel)
                }

                DocumentFilter.DOCUMENT_CLEANUP,
                DocumentFilter.SHADOW_GLARE_LOW_V1,
                DocumentFilter.SHADOW_GLARE_BALANCED_V1,
                DocumentFilter.SHADOW_GLARE_STRONG_V1,
                DocumentFilter.PAPER_WHITE_NEUTRAL_LOW_V1,
                DocumentFilter.PAPER_WHITE_NEUTRAL_BALANCED_V1,
                DocumentFilter.PAPER_WHITE_NEUTRAL_STRONG_V1,
                DocumentFilter.PAPER_WHITE_COLOUR_LOW_V1,
                DocumentFilter.PAPER_WHITE_COLOUR_BALANCED_V1,
                DocumentFilter.PAPER_WHITE_COLOUR_STRONG_V1,
                DocumentFilter.BLEED_THROUGH_LOW_V1,
                DocumentFilter.BLEED_THROUGH_BALANCED_V1,
                DocumentFilter.BLEED_THROUGH_STRONG_V1,
                DocumentFilter.MOIRE_LOW_V1,
                DocumentFilter.MOIRE_BALANCED_V1,
                DocumentFilter.MOIRE_STRONG_V1,
                DocumentFilter.CREASE_STAIN_LOW_V1,
                DocumentFilter.CREASE_STAIN_BALANCED_V1,
                DocumentFilter.CREASE_STAIN_STRONG_V1 -> error("This filter requires spatial row context.")
            }
            if (!neutral) pixels[index] = adjustments.apply(pixels[index])
        }
    }

    private fun percentile(histogram: IntArray, total: Int, percentile: Float): Int {
        val target = (total * percentile).roundToInt().coerceIn(0, total - 1)
        var count = 0
        histogram.forEachIndexed { value, frequency ->
            count += frequency
            if (count > target) return value
        }
        return 255
    }

    private fun otsuThreshold(histogram: IntArray, total: Int): Int {
        var totalLuminance = 0L
        histogram.forEachIndexed { luminance, count -> totalLuminance += luminance.toLong() * count }
        var backgroundCount = 0
        var backgroundLuminance = 0L
        var bestThreshold = 127
        var bestVariance = -1.0
        histogram.forEachIndexed { value, count ->
            backgroundCount += count
            if (backgroundCount == 0) return@forEachIndexed
            val foregroundCount = total - backgroundCount
            if (foregroundCount == 0) return@forEachIndexed
            backgroundLuminance += value.toLong() * count
            val backgroundMean = backgroundLuminance.toDouble() / backgroundCount
            val foregroundMean = (totalLuminance - backgroundLuminance).toDouble() / foregroundCount
            val variance = backgroundCount.toDouble() * foregroundCount *
                (backgroundMean - foregroundMean) * (backgroundMean - foregroundMean)
            if (variance > bestVariance) {
                bestVariance = variance
                bestThreshold = value
            }
        }
        return bestThreshold
    }

    // Keep detail outside the percentile anchors. Reserve up to 24 levels at each end
    // while leaving at least 207 levels for low-contrast text. Build once per image.
    private fun autoToneOffsets(low: Int, high: Int): IntArray {
        val tail = AutoTail
        if (high <= low || low >= 255 - tail || high <= tail) return IntArray(256)
        val floor = minOf(low, tail)
        val ceiling = maxOf(high, 255 - tail)
        return IntArray(256) { value ->
            val mapped = when {
                value < low -> value * floor.toFloat() / low
                value > high -> 255f - (255 - value) * (255 - ceiling).toFloat() / (255 - high)
                else -> floor + (value - low) * (ceiling - floor).toFloat() / (high - low)
            }
            mapped.roundToInt() - value
        }
    }

    private fun contrast(value: Int): Int =
        ((value - 128) * HighContrastFactor + 128).roundToInt().coerceIn(0, 255)

    private fun luminance(red: Int, green: Int, blue: Int): Int =
        (red * RedLuminanceWeight + green * GreenLuminanceWeight + blue * BlueLuminanceWeight)
            .roundToInt()
            .coerceIn(0, 255)

    internal fun pixelLuminance(pixel: Int): Int = luminance(red(pixel), green(pixel), blue(pixel))

    private fun alpha(pixel: Int): Int = pixel ushr 24 and 0xff
    private fun red(pixel: Int): Int = pixel ushr 16 and 0xff
    private fun green(pixel: Int): Int = pixel ushr 8 and 0xff
    private fun blue(pixel: Int): Int = pixel and 0xff
    private fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        alpha shl 24 or (red shl 16) or (green shl 8) or blue
}

internal fun limitToneShift(shift: Int, red: Int, green: Int, blue: Int): Int = when {
    shift < 0 -> maxOf(shift, minOf(0, 1 - minOf(red, green, blue)))
    shift > 0 -> minOf(shift, maxOf(0, 254 - maxOf(red, green, blue)))
    else -> 0
}

internal class DocumentRowFilterPlan(
    val filter: DocumentFilter,
    val toneOffsets: IntArray? = null,
    val threshold: Int = 127,
)

data class ArgbImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
) {
    init {
        require(isSupportedDimensions(width, height))
        require(pixels.size.toLong() == width.toLong() * height)
    }

    companion object {
        fun isSupportedDimensions(width: Int, height: Int): Boolean =
            width > 0 && height > 0 && width.toLong() * height <= Int.MAX_VALUE
    }
}
