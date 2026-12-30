package org.synapseworks.pageharbor.ocr

import java.util.concurrent.CancellationException
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.synapseworks.pageharbor.image.ArgbImage
import org.synapseworks.pageharbor.image.LocalDocumentCleanupFilter

class OcrBitmapCleanupTest {
    @Test
    fun borrowedRowsStayUnchangedUntilTheNextBandHasReadThem() {
        val width = 199
        val random = Random(78329)
        for (height in listOf(39, 40, 41, 159, 160, 161, 321)) {
            val source = IntArray(width * height) { random.nextInt() or 0xff000000.toInt() }
            val reference = LocalDocumentCleanupFilter.apply(ArgbImage(width, height, source)).pixels
            for (workers in listOf(1, 4)) {
                val pixels = source.copyOf()
                var written = 0
                cleanPrivateOcrRows(
                    width, height,
                    readRow = { y, row -> pixels.copyInto(row, 0, y * width, (y + 1) * width) },
                    writeRow = { y, row ->
                        assertEquals(written++, y)
                        row.copyInto(pixels, y * width)
                    },
                    ensureActive = {},
                    workers = workers,
                )
                assertEquals(height, written)
                assertArrayEquals(reference, pixels)
            }
        }
    }

    @Test
    fun cancellationStopsThePrivateBitmapWithoutDeliveringPendingRows() {
        var written = 0
        try {
            cleanPrivateOcrRows(200, 400,
                readRow = { _, row -> row.fill(0xffd0d0d0.toInt()) },
                writeRow = { _, _ -> written++ },
                ensureActive = { if (written == 25) throw CancellationException() },
                workers = 4,
            )
            error("Cancellation ignored")
        } catch (_: CancellationException) {
            assertEquals(25, written)
        }
    }
}
