package org.synapseworks.pageharbor.document.crop

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportCropGeometryTest {
    private val width = 240
    private val height = 320
    private val paper = PageCrop(listOf(
        CropPoint(.19f, .085f), CropPoint(.83f, .13f),
        CropPoint(.91f, .93f), CropPoint(.07f, .89f),
    ))

    @Test
    fun fitsAnIlluminatedTrapezoidWithoutCroppingTheContent() {
        val proposal = requireNotNull(ImportCropDetector.detect(width, height, scene(paper)))
        paper.corners.zip(proposal.corners).forEach { (expected, actual) ->
            assertTrue(abs(expected.x - actual.x) < .012f)
            assertTrue(abs(expected.y - actual.y) < .012f)
        }
    }

    @Test
    fun abstainsOnAFullBleedScanAndLowContrastPaper() {
        assertNull(ImportCropDetector.detect(width, height, scene(PageCrop.FULL)))
        assertNull(ImportCropDetector.detect(width, height, scene(paper, weakContrast = true)))
    }

    @Test
    fun abstainsWhenTwoPaperEdgesAreOutsideTheFrame() {
        val clipped = PageCrop(listOf(
            CropPoint(0f, 0f), CropPoint(.82f, 0f), CropPoint(.88f, .91f), CropPoint(0f, .91f),
        ))
        assertNull(ImportCropDetector.detect(width, height, scene(clipped)))
    }

    @Test
    fun boundsManualCornersAndOutputSize() {
        val valid = paper.moveCorner(0, .04f, .03f)
        assertTrue(valid != paper)
        assertEquals(paper, paper.moveCorner(0, .95f, .95f))
        val (w, h) = valid.outputSize(16_000, 21_000)
        assertTrue(w <= 4096 && h <= 4096 && w.toLong() * h <= 12_000_000)
    }

    @Test
    fun checksForCancellationDuringAnalysis() {
        var checks = 0
        val cancelled = runCatching {
            ImportCropDetector.detect(width, height, scene(paper)) {
                if (++checks == 12) error("Stop")
            }
        }.exceptionOrNull()
        assertEquals("Stop", cancelled?.message)
    }

    @Test
    fun completePageWithPrintedInkDoesNotNeedAQuarterFrameOfBlankPaper() {
        // The outside area is 26%. Printed rules remove interior pixels, not page area.
        val expected = PageCrop(listOf(CropPoint(.25f,.24f), CropPoint(.75f,.24f),
            CropPoint(.75f,.76f), CropPoint(.25f,.76f)))
        val pixels = scene(expected)
        for (y in 90..226 step 10) for (x in 69..171) {
            for (dy in 0..2) pixels[(y + dy) * width + x] = 0xff161616.toInt()
        }
        val found = requireNotNull(ImportCropDetector.detect(width, height, pixels))
        expected.corners.zip(found.corners).forEach { (e, actual) ->
            assertEquals(e.x, actual.x, .006f)
            assertEquals(e.y, actual.y, .006f)
        }
    }

    @Test
    fun smallBrightIslandAndHollowFrameAreNotPages() {
        for (halfWidth in listOf(46, 80)) {
            val pixels = IntArray(width * height) { i ->
                val x = abs(i % width - width / 2)
                val y = abs(i / width - height / 2)
                val bright = x <= halfWidth && y <= 83 && (halfWidth == 46 || x > 66 || y > 69)
                if (bright) -1 else 0xff303030.toInt()
            }
            assertNull(ImportCropDetector.detect(width, height, pixels))
        }
    }

    @Test fun supportedNarrowAndShadedPaperRetainsEveryEdge() {
        for ((dx,dy,shade) in listOf(Triple(36,138,0), Triple(90,41,0), Triple(97,67,0),
            Triple(84,127,18), Triple(83,131,45))) {
            val pixels = IntArray(width * height) { i ->
                val x = i % width - width / 2
                val y = i / width - height / 2
                val value = when {
                    abs(x) > dx || abs(y) > dy -> 70
                    abs(x) < dx * .65 && abs(y) < dy * .77 && i / width % 11 < 2 -> 30
                    shade == 18 -> 88
                    shade == 45 && x < -20 -> 115
                    else -> 228
                }
                0xff000000.toInt() or (value * 0x010101)
            }
            val crop = requireNotNull(ImportCropDetector.detect(width, height, pixels)) { "missing $dx $dy $shade" }
            for ((i, c) in crop.corners.withIndex()) {
                assertEquals((width/2 + if (i == 0 || i == 3) -dx else dx).toFloat(), c.x * (width-1), 1.2f)
                assertEquals((height/2 + if (i < 2) -dy else dy).toFloat(), c.y * (height-1), 1.2f)
            }
        }
    }

    @Test fun evenlySpacedPrintCannotHideTheShadedThirdOfAPage() {
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val value = when {
                x !in 24..216 || y !in 30..290 -> 70
                (x in 35..87 || x in 96..205) && y in 40..280 && (y - 29) % 26 < 3 -> 30
                x < 90 -> 113
                else -> 240
            }
            0xff000000.toInt() or (value * 0x010101)
        }
        val crop = requireNotNull(ImportCropDetector.detect(width, height, pixels))
        assertEquals(24f, crop.corners.first().x * (width - 1), 1f)
    }

    @Test fun faintBlankAndClippedNarrowPaperStayUncertain() {
        for (edge in listOf(0, 60)) {
            val pixels = IntArray(width*height) { i ->
                val y = i / width
                val x = i % width
                if (y in edge..290 && x in 80..160) 0xffededed.toInt() else 0xffebebeb.toInt()
            }
            assertNull(ImportCropDetector.detect(width, height, pixels))
        }
    }

    @Test fun neverProposesOnlyOneHalfOfAnOpenBook() {
        val spread = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val print = y % 12 < 2 && (x in 32..106 || x in 135..206)
            if (x in 20..220 && y in 90..230 && x !in 118..121 && !print) -1 else 0xff303030.toInt()
        }
        val crop = ImportCropDetector.detect(width, height, spread)
        assertTrue(crop == null || crop.corners[0].x < .1f && crop.corners[1].x > .90f)
    }

    @Test fun aStraightMiddleCannotJustifyCuttingOffCurvedEnds() {
        val bent = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val shift = ((abs(y - 160) - 80).coerceAtLeast(0) / 3)
            if (y in 25..295 && x in 32+shift..190+shift &&
                !(y%14<2 && x in 42+shift..184+shift)) -1 else 0xff303030.toInt()
        }
        val crop = ImportCropDetector.detect(width, height, bent)
        assertTrue(crop == null || crop.corners[1].x * (width-1) >= 205)
    }

    @Test fun smallBrightAttachmentDoesNotHideAnOtherwiseStraightEdge() {
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val paper = y in 41..278 && x in 38..199
            val patch = y in 82..90 && x in 200..210
            if (paper || patch) -1 else 0xff303030.toInt()
        }
        val crop = requireNotNull(ImportCropDetector.detect(width, height, pixels))
        assertEquals(199f, crop.corners[1].x * (width-1), 1f)
    }

    @Test fun oddDimensionsCountPerimeterCornersOnlyOnceAtTheContrastThreshold() {
        val w = 121
        val h = 151
        val pixels = IntArray(w * h) { 0xff202020.toInt() }
        val white = 0xffeeeeee.toInt()
        for (y in 20..130) pixels.fill(white, y * w + 16, y * w + 105)
        // The two-pixel perimeter contains 1,072 pixels. With 267 bright samples
        // the 75th percentile is dark. One more raises it to the paper level.
        pixels.fill(white, 0, 2 * w)
        for (y in 2..13) pixels.fill(white, y * w, y * w + 2)
        pixels[14 * w] = white
        assertTrue(ImportCropDetector.detect(w, h, pixels) != null)
        pixels[14 * w + 1] = white
        assertNull(ImportCropDetector.detect(w, h, pixels))
    }

    @Test fun disconnectedSpecksBeforeAndAfterThePageStayOutOfItsOutline() {
        val pixels = scene(paper)
        val expected = requireNotNull(ImportCropDetector.detect(width, height, pixels))
        for (y in listOf(4, 9, height - 10, height - 5)) {
            for (x in 5 until width - 5 step 3) pixels[y * width + x] = -1
        }
        assertEquals(expected, ImportCropDetector.detect(width, height, pixels))
    }

    private fun scene(page: PageCrop, weakContrast: Boolean = false): IntArray =
        IntArray(width * height) { index ->
            val px = (index % width).toFloat() / (width - 1)
            val py = (index / width).toFloat() / (height - 1)
            val inside = page.corners.indices.all { i ->
                val a = page.corners[i]
                val b = page.corners[(i + 1) % page.corners.size]
                (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x) >= 0
            }
            val value = when {
                !inside -> if (weakContrast) 193 else 69 + (px * 16).toInt()
                weakContrast -> 208
                px in .33f.. .68f && py in .26f.. .61f && (index / width) % 27 in 0..2 -> 38
                else -> 173 + (px * 63).toInt()
            }
            0xff000000.toInt() or (value * 0x010101)
        }
}
