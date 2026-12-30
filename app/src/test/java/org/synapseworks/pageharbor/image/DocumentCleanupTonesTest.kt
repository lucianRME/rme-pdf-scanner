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

    @Test fun brightAndDarkChannelStepsSurviveSharpeningOnShadedPaper() {
        val width = 256
        val image = ArgbImage(width, 256, IntArray(width * 256) { i ->
            when (i / width) {
                15 -> 0xfffefdfc.toInt()
                77 -> 0xfffd84a1.toInt()
                135 -> 0xff020447.toInt()
                136 -> gray(0)
                else -> gray(165)
            }
        })
        val result = LocalDocumentCleanupFilter.apply(image)
        image.pixels.indices.forEach { index ->
            for (shift in listOf(0, 8, 16)) {
                if ((image.pixels[index] ushr shift and 255) in 1..254) {
                    assertTrue((result.pixels[index] ushr shift and 255) in 1..254)
                }
            }
        }
    }

    @Test fun sunlitNeutralDetailKeepsTheWholeRoundedRange() {
        val width = 512
        val image = ArgbImage(width, 96, IntArray(width * 96) { i ->
            gray(when (i / width) {
                15, 17 -> 253
                16 -> 244
                else -> 191
            })
        })
        val output = LocalDocumentCleanupFilter.apply(image)
        val bright = output.pixels[15 * width + 64] and 255
        val lightInk = output.pixels[16 * width + 64] and 255
        assertTrue(bright - lightInk >= 2)
    }

    @Test fun broadShadingCanLiftWithoutTurningIsolatedPrintIntoPaper() {
        val width = 512
        val image = ArgbImage(width, 256, IntArray(width * 256) { i ->
            val x = i % width
            val y = i / width
            gray(when {
                x in 260..359 && y in 55..168 -> 136
                x < 128 -> 136
                else -> 228
            })
        })
        val output = LocalDocumentCleanupFilter.apply(image)
        val lifted = output.pixels[width * 96 + 32] and 255
        assertTrue(lifted in 222..244)
        assertTrue((output.pixels[width * 96 + 300] and 255) in 135..152)
    }
}
