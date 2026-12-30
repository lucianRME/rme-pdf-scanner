package org.synapseworks.pageharbor.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrBitmapDecodePolicyTest {
    @Test fun smallTypeOnLargeJpegsKeepsDetailWithoutExceedingTheLivePixelBudget() {
        val heap = 128L * 1024 * 1024
        fun target(w: Int, h: Int) = OcrBitmapDecodePolicy.regionalTarget(w, h, 512_000L, heap)
        assertEquals(1800 to 2400, target(2400, 3200))
        assertEquals(2400 to 1800, target(3200, 2400))
        assertNull(target(2000, 2800))
        assertNull(target(3024, 4032))
        assertNull(target(3900, 3900))
        assertNull(target(3100, 512))
        assertNull(target(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(OcrBitmapDecodePolicy.regionalTarget(2400, 3200, null, heap))
        assertNull(OcrBitmapDecodePolicy.regionalTarget(2400, 3200, 9_000_000L, heap))
        assertNull(OcrBitmapDecodePolicy.regionalTarget(2400, 3200, 512_000L, heap / 2))
        for (edge in 2801..3999 step 31) {
            val (w, h) = requireNotNull(target(edge, edge * 3 / 4))
            assertTrue(w * h + edge * OcrBitmapDecodePolicy.STRIP_HEIGHT <= OcrBitmapDecodePolicy.MAX_DECODED_PIXEL_COUNT)
        }
    }

    @Test
    fun imageBelowBoundsUsesNoDownsampling() {
        assertEquals(1, OcrBitmapDecodePolicy.calculateInSampleSize(2_000, 1_500))
    }

    @Test
    fun veryWideImageIsSampled() {
        assertEquals(2, OcrBitmapDecodePolicy.calculateInSampleSize(5_600, 1_000))
    }

    @Test
    fun veryTallImageIsSampled() {
        assertEquals(2, OcrBitmapDecodePolicy.calculateInSampleSize(1_000, 5_600))
    }

    @Test
    fun highPixelImageIsSampledEvenWhenItsEdgesFit() {
        assertEquals(2, OcrBitmapDecodePolicy.calculateInSampleSize(2_700, 2_700))
    }

    @Test
    fun invalidDimensionsHaveNoDecodePolicy() {
        assertNull(OcrBitmapDecodePolicy.calculateInSampleSize(0, 1_000))
        assertNull(OcrBitmapDecodePolicy.calculateInSampleSize(1_000, 0))
        assertNull(OcrBitmapDecodePolicy.calculateInSampleSize(-1, 1_000))
    }

    @Test
    fun samplingIsAlwaysPositivePowerOfTwo() {
        val sampleSize = OcrBitmapDecodePolicy.calculateInSampleSize(64_000, 48_000)!!

        assertTrue(sampleSize > 0)
        assertEquals(0, sampleSize and (sampleSize - 1))
    }
}
