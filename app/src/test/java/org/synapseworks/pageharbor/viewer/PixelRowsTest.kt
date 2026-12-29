package org.synapseworks.pageharbor.viewer

import org.junit.Assert.*
import org.junit.Test

class PixelRowsTest {
    @Test fun oneArrayForFullStripsAndAnExactTail() {
        val rows = PixelRows()
        val full = rows.acquire(1440, ROWS_PER_CALL)
        repeat(179) { assertSame(full, rows.acquire(1440, ROWS_PER_CALL)) }
        full.fill(1)
        val tail = rows.acquire(1440, 3)
        assertEquals(4320, tail.size)
        assertTrue(tail.all { it == 0 })
        assertEquals(24, rows.acquire(3, ROWS_PER_CALL).size)
    }

    @Test fun portraitPagesUseFewerCallsWithTheSameMaximumPayload() {
        for (width in 1..VIEW_EDGE) {
            val strip = rowsPerCall(width)
            assertTrue(strip in 8..VIEW_EDGE)
            assertTrue(width * strip <= 1440 * 8)
            assertEquals(width * strip, PixelRows().acquire(width,strip).size)
        }
        assertEquals(11, rowsPerCall(1018))
        assertEquals(8, rowsPerCall(1440))
        assertThrows(IllegalArgumentException::class.java) { PixelRows().acquire(1440,9) }
    }
}
