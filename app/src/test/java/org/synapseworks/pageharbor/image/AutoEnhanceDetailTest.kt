package org.synapseworks.pageharbor.image

import org.junit.Assert.*
import org.junit.Test

class AutoEnhanceDetailTest {
    private fun grey(n: Int) = -0x1000000 or (n * 0x010101)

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
}
