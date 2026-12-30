package org.synapseworks.pageharbor.image

import org.junit.Assert.*
import org.junit.Test

class AutoEnhanceDetailTest {
    private fun grey(n: Int) = -0x1000000 or (n * 0x010101)

    @Test fun directionalLimitMatchesTwoSidedClampWithAndWithoutManualAdjustments() {
        val random = kotlin.random.Random(91)
        val inputs = IntArray(8192) { random.nextInt() } +
            intArrayOf(0, -1, 0x7f00ff02, 0x1001feff, 0x00ff2040)
        for (shift in listOf(-255, -19, -1, 0, 1, 19, 255)) {
            val plan = DocumentRowFilterPlan(DocumentFilter.AUTO_ENHANCE, IntArray(256) { shift })
            for (manual in listOf(ManualImageAdjustments(), ManualImageAdjustments(-8, 24))) {
                val expected = IntArray(inputs.size) { i ->
                    val pixel = inputs[i]
                    val r = pixel ushr 16 and 255
                    val g = pixel ushr 8 and 255
                    val b = pixel and 255
                    val delta = shift.coerceIn(
                        minOf(0, 1 - minOf(r, g, b)),
                        maxOf(0, 254 - maxOf(r, g, b)),
                    )
                    manual.apply(pixel + delta * 0x010101)
                }
                val result = inputs.copyOf()
                DocumentImageFilterEngine.applyRowFilterInPlace(result, plan, manual)
                assertArrayEquals(expected, result)
            }
        }
    }

    @Test fun weakSignatureInTheTopFourPercentSurvives() {
        val pixels = IntArray(1000) { i ->
            grey(when {
                i < 100 -> 51
                i < 970 -> 238
                else -> 245 + i % 10
            })
        }
        val original = pixels.copyOf()
        val out = DocumentImageFilterEngine.apply(ArgbImage(100, 10, pixels), DocumentFilter.AUTO_ENHANCE)
        val tones = out.pixels.takeLast(10).map { it and 255 }
        assertEquals((245..254).toList(), tones)
        assertArrayEquals(original, pixels)
    }

    @Test fun washedOutInkRetainsItsHueOnUniformPaper() {
        val pixels = IntArray(1000) { grey(247) }
        pixels[0] = 0xffe6eef7.toInt()
        pixels[1] = grey(242)
        val result = DocumentImageFilterEngine.apply(ArgbImage(100, 10, pixels), DocumentFilter.AUTO_ENHANCE)
        assertArrayEquals(pixels, result.pixels)
    }

    @Test fun nearBlankPaperIsNotStretchedIntoAHighContrastPattern() {
        for (start in listOf(3, 240)) {
            val pixels = IntArray(100) { grey(start + it % 9) }
            val result = DocumentImageFilterEngine.apply(ArgbImage(10, 10, pixels), DocumentFilter.AUTO_ENHANCE)
            assertArrayEquals(pixels, result.pixels)
        }
    }

    @Test fun shadedColourAndHighlightStepsKeepChannelSeparation() {
        val pixels = IntArray(256) { i -> when {
            i < 94 -> grey(70)
            i < 180 -> grey(196)
            i == 180 -> 0x80e4eff7.toInt()
            else -> grey(i)
        } }
        val image = ArgbImage(16, 16, pixels)
        val out = DocumentImageFilterEngine.apply(image, DocumentFilter.AUTO_ENHANCE)
        val stamp = out.pixels[180]
        assertEquals(128, stamp ushr 24)
        assertEquals(19, (stamp and 255) - (stamp ushr 16 and 255))
        val ramp = out.pixels.takeLast(75).map { it and 255 }
        assertTrue(ramp.zipWithNext().all { it.first <= it.second })
        assertEquals(1, ramp.count { it == 255 })
        assertTrue(ramp.distinct().size >= 60)
    }

    @Test fun sparseInkOnDimPaperDoesNotTurnPaperNoiseIntoBlackSpeckles() {
        val width = 512
        val source = IntArray(width * 120) { i ->
            val y = i / width
            grey(when (y) {
                47, 48, 49 -> 24
                65 -> 169
                else -> 180 + (i % 7)
            })
        }
        val result = DocumentImageFilterEngine.apply(ArgbImage(width, 120, source), DocumentFilter.AUTO_ENHANCE)
        fun grayAt(x: Int, y: Int) = result.pixels[y * width + x] and 255
        val paper = (0..6).map { grayAt(it, 38) }
        assertTrue(paper.min() >= 200)
        assertTrue(paper.max() - paper.min() <= 20)
        assertTrue(grayAt(0, 65) - grayAt(0, 48) > 140)
        assertTrue(paper.min() - grayAt(0, 65) >= 12)
    }
}
