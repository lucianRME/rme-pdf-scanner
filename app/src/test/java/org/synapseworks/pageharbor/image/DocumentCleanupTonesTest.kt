package org.synapseworks.pageharbor.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentCleanupTonesTest {
    @Test fun cleanupKeepsDeepInkStepsSeparateFromBlack() {
        val shades = listOf(0, 5, 12, 24, 32, 64, 128, 245, 255)
        val width = 32 * shades.size
        val source = ArgbImage(width, 96, IntArray(width * 96) { i ->
            gray(if (i / width in 38..52) shades[(i % width) / 32] else 245)
        })
        val result = LocalDocumentCleanupFilter.apply(source)
        val samples = shades.indices.map { result.pixels[45 * width + it * 32 + 16] and 255 }
        assertEquals(0, samples.first())
        assertEquals(255, samples.last())
        assertTrue(samples.zipWithNext().all { (a, b) -> a < b })
        // Ordinary midtones and the local white reference retain the original mapping.
        assertEquals(listOf(55, 122, 245), samples.subList(5, 8))
    }

    @Test fun paleLineInsideSunlitStripSurvivesShadowCorrectionWithoutBrightEdges() {
        for (paper in listOf(165, 190, 210, 222)) {
            val width = 128
            val source = ArgbImage(width, 96, IntArray(width * 96) { i ->
                gray(when (i / width) {
                    41, 43 -> 252
                    42 -> 240
                    else -> paper
                })
            })
            val result = LocalDocumentCleanupFilter.apply(source)
            fun sample(y: Int) = result.pixels[y * width + 60] and 255
            assertEquals(245, sample(35))
            assertEquals(sample(35), sample(40))
            assertEquals(sample(41), sample(43))
            assertTrue("Lost pale line on paper $paper", sample(41) > sample(42))
            assertTrue(sample(42) >= sample(35))
        }
    }

    @Test fun smallDarkPrintOnAlreadyWhitePaperKeepsItsOriginalContrast() {
        // A near-black stroke is not a continuous shadow to be lifted.
        val w = 512
        val image = ArgbImage(w, 256, IntArray(w * 256) { i ->
            gray(if (i / w % 31 == 10 && i % w in 28..476) 12 else 255)
        })
        val result = LocalDocumentCleanupFilter.apply(image)
        assertEquals(0, result.pixels[10 * w + 230] and 255)
        assertEquals(255, result.pixels[11 * w + 230] and 255)
    }

    private fun gray(value: Int) = -0x1000000 or (value * 0x010101)
}
