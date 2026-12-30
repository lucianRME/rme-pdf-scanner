package org.synapseworks.pageharbor.document.crop

import org.junit.Assert.*
import org.junit.Test

class CropHandleTest {
    private val page = PageCrop(listOf(CropPoint(.1f,.2f), CropPoint(.9f,.1f), CropPoint(.83f,.8f), CropPoint(.2f,.9f)))

    @Test fun sidesMoveTogetherWithoutChangingSlopeOrOppositeVertices() {
        for (i in 0..3) {
            val result = page.moveHandle(4 + i, .04f, .05f)
            page.corners.forEachIndexed { index, p ->
                val affected = index == i || index == (i + 1) % 4
                assertEquals(p.x + if (affected && i % 2 == 1) .04f else 0f, result.corners[index].x, .00001f)
                assertEquals(p.y + if (affected && i % 2 == 0) .05f else 0f, result.corners[index].y, .00001f)
            }
        }
    }

    @Test fun clampAtFirstBoundaryAndRejectInvalidInput() {
        val top = page.moveHandle(4, 0f, -2f)
        assertEquals(0f, top.corners[1].y, .00001f)
        assertEquals(.1f, top.corners[0].y, .00001f)
        assertEquals(page, page.moveHandle(4, 0f, Float.NaN))
        for (i in 0..7) for (delta in listOf(-2f, 2f)) {
            PageCrop(page.moveHandle(i, delta, delta).corners) // Constructor enforces bounds and convexity.
        }
    }

    @Test fun outputSizesFollowNormalizedEdgesOnRotatedPagesAndReceipts() {
        for ((w,h) in listOf(200 to 3000, 3000 to 200, 80 to 80, 1200 to 1600)) {
            val result = PageCrop.FULL.moveHandle(5, -.25f, .5f).moveHandle(4, .25f, .1f)
            assertEquals(w * 3 / 4 to h * 9 / 10, result.outputSize(w, h))
        }
    }
}
