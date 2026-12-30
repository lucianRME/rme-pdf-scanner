package org.synapseworks.pageharbor.document.crop

import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class PrintedSpreadCropTest {
    private val w = 401
    private val h = 311

    private fun spread(gap: Int = 6, rightDrop: Int = 0, print: Boolean = true, clipped: Boolean = false): IntArray =
        IntArray(w * h) { i ->
            val x = i % w
            val y = i / w - x / 15
            val start = if (clipped) 0 else 34
            val leaf = x in start..191 && y in 40..236 ||
                x in 192+gap..353 && y - rightDrop in 40..236
            val ink = print && (x in 44..172 || x in 238..341) && y in 50..230 && y % 17 < 3
            if (leaf && !ink) 0xffe6e3df.toInt() else 0xff313337.toInt()
        }

    @Test fun narrowBindingPreservesBothPrintedLeavesOfTiltedSpread() {
        for (gap in listOf(3, 6, 8)) {
            val image = spread(gap)
            val snapshot = image.copyOf()
            val crop = requireNotNull(ImportCropDetector.detect(w, h, image)) { "No spread for gap $gap" }
            for ((i, c) in crop.corners.withIndex()) {
                val x = if (i == 0 || i == 3) 34 else 353
                val y = if (i < 2) 40 else 236
                assertEquals(x.toFloat(), c.x * (w - 1), 1.5f)
                assertEquals((y + x / 15).toFloat(), c.y * (h - 1), 1.5f)
            }
            assertArrayEquals(snapshot, image)
        }
    }

    @Test fun separatedBlankMisalignedAndClippedLeavesStayUncertain() {
        for (image in listOf(spread(gap = 22), spread(print = false), spread(rightDrop = 26), spread(clipped = true))) {
            assertNull(ImportCropDetector.detect(w, h, image))
        }
    }

    @Test fun aThirdCompetingLeafMakesTheLayoutAmbiguous() {
        val pages = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val paper = y in 55..257 && x in 24..377 && (x - 24) % 120 < 114
            val print = y in 75..230 && y % 14 < 2 && (x - 24) % 120 in 9..106
            if (paper && !print) -1 else 0xff303030.toInt()
        }
        assertNull(ImportCropDetector.detect(w, h, pages))
    }

    @Test fun interveningHighlightsStayOutOfBothLeaves() {
        val pages = spread()
        val expected = requireNotNull(ImportCropDetector.detect(w, h, pages))
        // In raster order these flecks appear between the starts of the two leaves.
        for (x in 364..392 step 4) pages[47 * w + x] = -1
        assertEquals(expected, ImportCropDetector.detect(w, h, pages))
    }

    @Test fun smallBowedMarginsKeepAllPrintedLinesInsideTheEnvelope() {
        for (amplitude in listOf(-11, 8, 12)) {
            val ink = mutableListOf<Int>()
            val pixels = IntArray(w * h) { i ->
                val y = i / w
                val distance = (y - 155) / 126.0
                val x = i % w - (amplitude * distance * distance).roundToInt()
                val printed = y in 35..275 && y % 13 < 2 && x in 96..300
                if (printed) ink.add(i)
                if (y in 29..281 && x in 91..305 && !printed) -1 else 0xff303030.toInt()
            }
            val crop = requireNotNull(ImportCropDetector.detect(w, h, pixels)) { "No envelope for bow $amplitude" }
            for (i in ink) {
                val x = (i % w).toFloat() / (w - 1)
                val y = (i / w).toFloat() / (h - 1)
                for ((j, a) in crop.corners.withIndex()) {
                    val b = crop.corners[(j + 1) % 4]
                    assertTrue((b.x - a.x) * (y - a.y) >= (b.y - a.y) * (x - a.x))
                }
            }
            assertTrue(crop.corners[1].x - crop.corners[0].x < .59f)
        }
    }

    @Test fun straightFitCannotCutTheLastLineOnAPageWithAFlattenedLowerCorner() {
        val width = 380
        val height = 500
        val image = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val right = 340 - (.065 * minOf(y, 315)).roundToInt()
            val print = y in 103..409 && y % 17 < 2 && x in 79..right - 4
            if (y in 85..414 && x in 60..right && !print) -1 else 0xff303030.toInt()
        }
        val crop = requireNotNull(ImportCropDetector.detect(width, height, image))
        val top = crop.corners[1]
        val bottom = crop.corners[2]
        val fraction = (409f / (height - 1) - top.y) / (bottom.y - top.y)
        val rightEdge = (top.x + (bottom.x - top.x) * fraction) * (width - 1)
        assertTrue(rightEdge >= 315f)
    }

    @Test fun narrowPrintedFlapCannotBeOmittedFromAFoldout() {
        val pages = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val paper = y in 55..257 && x in 24..377 && x !in 176..179 && x !in 322..325
            val print = y in 75..230 && y % 14 < 2 &&
                (x in 32..167 || x in 188..313 || x in 334..369)
            if (paper && !print) -1 else 0xff303030.toInt()
        }
        assertNull(ImportCropDetector.detect(w, h, pages))
    }
}
