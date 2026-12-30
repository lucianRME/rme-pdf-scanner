package org.synapseworks.pageharbor.document.crop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OffsetSpreadCropTest {
    private val width = 300
    private val height = 220

    private fun scan(gap: Int, reverse: Boolean): PageCrop? {
        val divider = 101
        val spread = IntArray(width * height) { index ->
            val x = if (reverse) width - 1 - index % width else index % width
            val y = index / width
            val paper = y in 38..182 && x in 30..269 && x !in divider until (divider + gap)
            val print = y in 43..177 && y % 13 < 2 && (x in 37..(divider - 7) || x in (divider + gap + 7)..262)
            if (paper && !print) -1 else 0xff303030.toInt()
        }
        return ImportCropDetector.detect(width, height, spread)
    }

    @Test fun closeUnequalPrintedLeavesStayTogether() {
        for (reverse in listOf(true, false)) {
            val crop = requireNotNull(scan(4, reverse))
            assertEquals(30f, crop.corners[0].x * (width - 1), 1f)
            assertEquals(269f, crop.corners[1].x * (width - 1), 1f)
        }
    }

    @Test fun separatedPlausibleSheetsStayUncertainEvenWhenTheirWidthsDiffer() {
        for (reverse in listOf(true, false)) assertNull(scan(24, reverse))
    }

    @Test fun unrelatedLightStripAbovePageDoesNotBlockTheProposal() {
        val image = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            val strip = x in 10..289 && y in 4..27
            val page = x in 34..265 && y in 44..199
            val ink = y % 12 < 2 && x in 44..245 && y in 63..187
            if (strip || page && !ink) -1 else 0xff303030.toInt()
        }
        val crop = requireNotNull(ImportCropDetector.detect(width, height, image))
        assertEquals(44f, crop.corners[0].y * (height - 1), 1f)
    }
}
