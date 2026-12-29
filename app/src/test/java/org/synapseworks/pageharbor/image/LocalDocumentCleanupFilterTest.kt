package org.synapseworks.pageharbor.image

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDocumentCleanupFilterTest {
    @Test
    fun rollingLuminanceMatchesExistingCleanupAcrossAlphaAndEdgeRows() {
        // Pixel checksums captured from the pre-cache implementation, including single-axis pages.
        for ((width, height, expected) in listOf(
            Triple(1, 1, 5346208),
            Triple(1, 47, -1554723246),
            Triple(79, 1, 502836906),
            Triple(109, 67, -1617781751),
            Triple(577, 513, 1701853749),
        )) {
            val source = ArgbImage(width, height, IntArray(width * height) { i ->
                val alpha = when {
                    i % 13 == 0 -> 0
                    i % 11 == 0 -> 91
                    else -> 255
                }
                (alpha shl 24) or ((i * 7919 + i * i * 1031 + 0x519381) and 0xffffff)
            })
            assertEquals(expected, LocalDocumentCleanupFilter.apply(source).pixels.contentHashCode())
        }
    }

    @Test
    fun solidPrintDoesNotBleachSurroundingPaperOrEraseFaintRules() {
        val width = 512
        val source = ArgbImage(width, 256, IntArray(width * 256) { i ->
            val x = i % width
            val y = i / width
            when {
                x in 120..231 && y in 56..151 -> gray(32)
                x in 280..391 && y in 56..151 -> 0xff387948.toInt()
                y == 52 -> gray(216)
                else -> gray(234)
            }
        })
        val result = LocalDocumentCleanupFilter.apply(source)
        fun level(x: Int, y: Int) = channel(result.pixels[y * width + x])
        val paper = level(32, 32)
        for (x in listOf(160, 320)) {
            for (y in 53..55) assertTrue(abs(level(x, y) - paper) <= 1)
            assertTrue(paper - level(x, 52) >= 16)
        }
        assertTrue(abs(level(140, 96) - level(180, 96)) <= 1)
        assertTrue(abs(level(300, 96) - level(340, 96)) <= 1)
    }

    @Test
    fun cleanupReducesPaperShadowVariationWithoutRemovingDarkText() {
        val width = 192
        val height = 96
        val source = ArgbImage(width, height, IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (y in 42..45 && x in 12 until width - 12) gray(0) else gray(160 + x * 80 / (width - 1))
        })
        val output = DocumentImageFilterEngine.apply(source, DocumentFilter.DOCUMENT_CLEANUP)
        val shadow = 16 * width + 16
        val light = 16 * width + 176
        val beforeDifference = abs(channel(source.pixels[shadow]) - channel(source.pixels[light]))
        val afterDifference = abs(channel(output.pixels[shadow]) - channel(output.pixels[light]))
        assertTrue(afterDifference < beforeDifference / 2)
        assertTrue(channel(output.pixels[shadow]) > channel(source.pixels[shadow]) + 20)
        assertEquals(0, channel(output.pixels[43 * width + 80]))
    }

    @Test
    fun outputPreservesDimensionsAlphaAndSourceAndDoesNotInventAnUpscale() {
        val source = ArgbImage(65, 35, IntArray(65 * 35) { index ->
            val alpha = when (index % 3) { 0 -> 0; 1 -> 127; else -> 255 }
            alpha shl 24 or ((index * 71) and 0x00ffffff)
        })
        val snapshot = source.pixels.copyOf()
        val output = DocumentImageFilterEngine.apply(source, DocumentFilter.DOCUMENT_CLEANUP)
        assertNotSame(source.pixels, output.pixels)
        assertEquals(source.width, output.width)
        assertEquals(source.height, output.height)
        source.pixels.indices.forEach { index ->
            assertEquals(source.pixels[index] ushr 24, output.pixels[index] ushr 24)
            if (source.pixels[index] ushr 24 == 0) assertEquals(source.pixels[index], output.pixels[index])
        }
        assertArrayEquals(snapshot, source.pixels)
        assertArrayEquals(output.pixels, DocumentImageFilterEngine.apply(source, DocumentFilter.DOCUMENT_CLEANUP).pixels)
    }

    @Test
    fun tinyAndOneDimensionalInputsRemainSafeAndBlackAndWhiteStayStable() {
        listOf(1 to 1, 1 to 37, 43 to 1).forEach { (width, height) ->
            listOf(0, 255).forEach { channel ->
                val source = ArgbImage(width, height, IntArray(width * height) { gray(channel) })
                assertArrayEquals(source.pixels, LocalDocumentCleanupFilter.apply(source).pixels)
            }
        }
    }

    @Test
    fun darkFlatRegionsAreNotTurnedIntoWhitePaper() {
        val source = ArgbImage(64, 64, IntArray(64 * 64) { gray(40) })
        val output = LocalDocumentCleanupFilter.apply(source)
        assertTrue(output.pixels.all { channel(it) in 40..80 })
    }

    @Test
    fun transparentNeighborsDoNotProduceSharpeningHalos() {
        val width = 64
        val plain = ArgbImage(width, 40, IntArray(width * 40) { gray(220) })
        val edge = ArgbImage(width, 40, IntArray(width * 40) { index ->
            if (index % width < 8) 0x00010203 else gray(220)
        })
        val baseline = LocalDocumentCleanupFilter.apply(plain)
        val output = LocalDocumentCleanupFilter.apply(edge)
        output.pixels.indices.forEach { index ->
            if (index % width < 8) assertEquals(0x00010203, output.pixels[index])
            else assertEquals(baseline.pixels[index], output.pixels[index])
        }
    }

    @Test
    fun streamingRowsAndWholeImageUseIdenticalProcessing() {
        val width = 70
        val height = 90
        val source = ArgbImage(width, height, IntArray(width * height) { index ->
            val alpha = if (index % 13 == 0) 127 else 255
            alpha shl 24 or ((index * 73) and 0x00ffffff)
        })
        val output = IntArray(source.pixels.size)
        var reads = 0
        var writes = 0
        LocalDocumentCleanupFilter.process(
            width, height,
            readRow = { y, row ->
                reads++
                source.pixels.copyInto(row, startIndex = y * width, endIndex = (y + 1) * width)
            },
            writeRow = { y, row ->
                assertEquals(writes++, y)
                row.copyInto(output, destinationOffset = y * width)
            },
        )
        assertEquals(height * 2, reads)
        assertEquals(height, writes)
        assertArrayEquals(LocalDocumentCleanupFilter.apply(source).pixels, output)
    }

    @Test
    fun cancellationDuringStatisticsPublishesNoRowsAndDoesNotModifySource() {
        val source = ArgbImage(40, 40, IntArray(40 * 40) { gray(180) })
        val snapshot = source.pixels.copyOf()
        var checks = 0
        var writes = 0
        assertThrows(CancellationException::class.java) {
            LocalDocumentCleanupFilter.process(
                source.width, source.height,
                readRow = { y, row -> source.pixels.copyInto(row, startIndex = y * 40, endIndex = (y + 1) * 40) },
                writeRow = { _, _ -> writes++ },
                ensureActive = { if (++checks == 5) throw CancellationException() },
            )
        }
        assertEquals(0, writes)
        assertArrayEquals(snapshot, source.pixels)
    }

    @Test
    fun cancellationDuringOutputStopsAtTheNextRow() {
        var writes = 0
        assertThrows(CancellationException::class.java) {
            LocalDocumentCleanupFilter.process(
                40, 40,
                readRow = { _, row -> row.fill(gray(180)) },
                writeRow = { _, _ -> writes++ },
                ensureActive = { if (writes == 3) throw CancellationException() },
            )
        }
        assertEquals(3, writes)
    }

    @Test
    fun readFailurePropagatesBeforeAnyOutput() {
        var writes = 0
        assertThrows(IOException::class.java) {
            LocalDocumentCleanupFilter.process(
                40, 40,
                readRow = { y, row -> if (y == 4) throw IOException() else row.fill(gray(180)) },
                writeRow = { _, _ -> writes++ },
            )
        }
        assertEquals(0, writes)
    }

    @Test
    fun invalidAndOverflowingDimensionsFailBeforeSourceAccess() {
        listOf(0 to 1, 1 to 0, -1 to 32, 46_341 to 46_341).forEach { (width, height) ->
            assertThrows(IllegalArgumentException::class.java) {
                LocalDocumentCleanupFilter.process(width, height,
                    readRow = { _, _ -> error("Must not read invalid input") },
                    writeRow = { _, _ -> error("Must not publish invalid input") })
            }
        }
    }

    @Test
    fun parallelBandsMatchSerialPixelsAndPublishInOrderOnTheCallingThread() {
        val caller = Thread.currentThread()
        for ((width, height) in listOf(1 to 83, 79 to 1, 41 to 40, 55 to 41, 96 to 160, 517 to 483)) {
            val source = IntArray(width * height) { i ->
                val alpha = when {
                    i % 23 == 0 -> 0
                    i % 31 == 0 -> 128
                    else -> 255
                }
                (alpha shl 24) or (i * 238741 and 0xffffff)
            }
            val expected = LocalDocumentCleanupFilter.apply(ArgbImage(width, height, source)).pixels
            for (workers in 2..4) {
                val actual = IntArray(source.size)
                var writes = 0
                LocalDocumentCleanupFilter.process(width, height,
                    readRow = { y, row ->
                        check(Thread.currentThread() === caller)
                        source.copyInto(row, 0, y * width, (y + 1) * width)
                    },
                    writeRow = { y, row ->
                        check(Thread.currentThread() === caller)
                        assertEquals(writes++, y)
                        row.copyInto(actual, y * width)
                    },
                    ensureActive = { check(Thread.currentThread() === caller) },
                    workers = workers,
                )
                assertEquals(height, writes)
                assertArrayEquals(expected, actual)
            }
        }
    }

    @Test
    fun cancellationBetweenBandsStopsPublication() {
        for (failAfter in listOf(39, 40, 159, 160, 161, 999)) {
            var writes = 0
            try {
                LocalDocumentCleanupFilter.process(293, 323,
                    readRow = { _, row -> row.fill(gray(240)) },
                    writeRow = { y, row ->
                        assertEquals(writes++, y)
                        assertTrue(row.all { it == row[0] })
                    },
                    ensureActive = { if (writes == failAfter) throw CancellationException() },
                    workers = 4,
                )
                assertEquals(999, failAfter)
                assertEquals(323, writes)
            } catch (_: CancellationException) {
                assertEquals(failAfter, writes)
            }
        }
    }

    @Test
    fun concurrentRequestStreamsWhileTheFirstOwnsTheBandsAndFailureReleasesThem() {
        val held = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        fun render(block: Boolean): Int {
            var reads = 0
            var writes = 0
            LocalDocumentCleanupFilter.process(91, 165,
                readRow = { _, row -> row.fill(gray(240)); reads++ },
                writeRow = { y, row ->
                    assertEquals(writes++, y)
                    assertTrue(row.all { it == row.first() })
                    if (block) {
                        held.countDown()
                        check(release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                        throw IOException()
                    }
                },
                workers = 4,
            )
            assertEquals(165, writes)
            return reads
        }

        try {
            val first = executor.submit { assertThrows(IOException::class.java) { render(true) } }
            assertTrue(held.await(10, java.util.concurrent.TimeUnit.SECONDS))
            // The serial fallback reads exactly twice. Bands additionally read boundary rows.
            assertEquals(330, render(false))
            release.countDown()
            first.get(10, java.util.concurrent.TimeUnit.SECONDS)
            assertTrue(render(false) > 330)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun smallerDevicesAndSmallOrVeryWideSourcesKeepStreaming() {
        assertEquals(1, LocalDocumentCleanupFilter.workerCount(1800, 2500, 4, 512))
        assertEquals(1, LocalDocumentCleanupFilter.workerCount(1800, 2500, 8, 128))
        assertEquals(1, LocalDocumentCleanupFilter.workerCount(320, 240, 8, 256))
        assertEquals(1, LocalDocumentCleanupFilter.workerCount(5000, 600, 8, 256))
        assertEquals(4, LocalDocumentCleanupFilter.workerCount(1800, 2500, 8, 256))
    }

    private fun gray(channel: Int): Int = -0x1000000 or (channel shl 16) or (channel shl 8) or channel
    private fun channel(pixel: Int): Int = pixel and 255
}
