package org.synapseworks.pageharbor.ocr

/**
 * Memory bounds for one OCR page bitmap.
 *
 * Keep a bound on both the page bitmap and simultaneous region scratch space.
 * Power-of-two sampling remains the fallback for every input.
 */
internal object OcrBitmapDecodePolicy {
    const val MAX_DECODED_LONG_EDGE = 2_800
    const val MAX_DECODED_PIXEL_COUNT = 7_000_000L

    /** Returns a power-of-two sample size, or null when the decoded dimensions are invalid. */
    fun calculateInSampleSize(width: Int, height: Int): Int? {
        if (width <= 0 || height <= 0) return null

        var sampleSize = 1
        while (exceedsBounds(width, height, sampleSize)) {
            if (sampleSize > Int.MAX_VALUE / 2) return null
            sampleSize *= 2
        }
        return sampleSize
    }

    const val STRIP_HEIGHT = 512

    // A JPEG just over the edge limit can otherwise drop to 1,401 px.
    // Avoid reprocessing already detailed pages or buffering unknown-size inputs.
    fun regionalTarget(width: Int, height: Int, bytes: Long?, heapBytes: Long): Pair<Int, Int>? {
        if (heapBytes < 128L * 1024 * 1024 || bytes == null || bytes !in 1..8L * 1024 * 1024) return null
        val edge = maxOf(width, height)
        if (edge !in MAX_DECODED_LONG_EDGE + 1 until 4_000 || minOf(width, height) < edge / 2) return null
        val targetWidth = width * 2_400 / edge
        val targetHeight = height * 2_400 / edge
        if (targetWidth * targetHeight + width * STRIP_HEIGHT > MAX_DECODED_PIXEL_COUNT) return null
        return targetWidth to targetHeight
    }

    private fun exceedsBounds(width: Int, height: Int, sampleSize: Int): Boolean {
        val sampledWidth = ceilDivide(width, sampleSize)
        val sampledHeight = ceilDivide(height, sampleSize)
        val sampledLongEdge = maxOf(sampledWidth, sampledHeight)
        val sampledPixelCount = sampledWidth.toLong() * sampledHeight.toLong()

        return sampledLongEdge > MAX_DECODED_LONG_EDGE ||
            sampledPixelCount > MAX_DECODED_PIXEL_COUNT
    }

    private fun ceilDivide(value: Int, divisor: Int): Int =
        ((value.toLong() + divisor - 1) / divisor).toInt()
}
