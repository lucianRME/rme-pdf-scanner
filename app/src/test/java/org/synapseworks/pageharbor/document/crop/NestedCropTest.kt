package org.synapseworks.pageharbor.document.crop

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NestedCropTest {
    private val w = 283
    private val h = 339

    @Test fun abstainsWhenAnUnmarkedInsetSheetCompetesWithItsSurround() {
        for (inset in listOf(14, 25, 38)) {
            val mat = IntArray(w * h) { i ->
                val x = i % w
                val y = i / w
                when {
                    x !in 24..258 || y !in 36..302 -> 0xff252529.toInt()
                    x in (24 + inset)..(258 - inset) && y in (36 + inset)..(302 - inset) -> 0xfff0f3f6.toInt()
                    else -> 0xff929498.toInt()
                }
            }
            assertNull(ImportCropDetector.detect(w, h, mat))
        }
    }

    @Test fun singleBlankSheetsAndDirectionalShadowsKeepTheirEdges() {
        for (shadedSides in 0..2) {
            val paper = IntArray(w * h) { i ->
                val x = i % w
                val y = i / w
                when {
                    x !in 24..258 || y !in 36..302 -> 0xff252529.toInt()
                    shadedSides >= 1 && x < 86 || shadedSides >= 2 && y > 255 -> 0xff929498.toInt()
                    else -> 0xfff0f3f6.toInt()
                }
            }
            assertNotNull(ImportCropDetector.detect(w, h, paper))
        }
    }

    @Test fun aPrintedFrameOnAnOtherwiseBlankPageDoesNotCreateAMat() {
        val sheet = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            when {
                x !in 24..258 || y !in 36..302 -> 0xff252529.toInt()
                x in 38..244 && y in 52..286 && (x !in 41..241 || y !in 55..283) -> 0xff929498.toInt()
                else -> 0xfff0f3f6.toInt()
            }
        }
        assertNotNull(ImportCropDetector.detect(w, h, sheet))
    }
}
