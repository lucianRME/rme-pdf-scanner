package org.synapseworks.pageharbor.document

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Random
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class PdfJpegStreamTest {
    private val repetitive = ByteArray(160_013) { (it % 239).toByte() }

    private fun pack(data: ByteArray, check: () -> Unit = {}): ByteArray =
        ByteArrayOutputStream().also { out ->
            deflatePdfJpeg(data.inputStream(), out, check)
        }.toByteArray()

    @Test fun exactRoundTripIncludesPartialFinalChunk() {
        val packed = pack(repetitive)
        assertTrue(worthPackingPdfJpeg(repetitive.size.toLong(), packed.size.toLong()))
        openPackedPdfJpeg(packed.inputStream()).use {
            assertTrue(samePdfBytes(repetitive.inputStream(), it) {})
        }
        assertFalse(samePdfBytes(repetitive.inputStream(), repetitive.copyOf(repetitive.size - 1).inputStream()) {})
        assertFalse(samePdfBytes(repetitive.inputStream(), repetitive.copyOf(repetitive.size + 1).inputStream()) {})
        val changed = repetitive.copyOf().apply { this[lastIndex]++ }
        assertFalse(samePdfBytes(repetitive.inputStream(), changed.inputStream()) {})
    }

    @Test fun retainOriginalWhenEntropyOrOverheadErasesSavings() {
        val noise = ByteArray(128_000).also { Random(304L).nextBytes(it) }
        assertFalse(worthPackingPdfJpeg(noise.size.toLong(), pack(noise).size.toLong()))
        assertFalse(worthPackingPdfJpeg(400_000, 399_999))
        assertFalse(worthPackingPdfJpeg(400_000, 0))
    }

    @Test fun rejectTruncatedDamagedAndOverexpandedWrappers() {
        val packed = pack(repetitive)
        val corrupt = packed.clone().apply { this[lastIndex]++ }
        for (invalid in listOf(packed.copyOf(packed.size - 2), corrupt, pack(ByteArray(MAX_PACKED_JPEG_BYTES + 1)))) {
            assertThrows(IOException::class.java) {
                openPackedPdfJpeg(invalid.inputStream()).use { it.copyTo(ByteArrayOutputStream()) }
            }
        }
        openPackedPdfJpeg(pack(ByteArray(MAX_PACKED_JPEG_BYTES)).inputStream()).use {
            assertEquals(MAX_PACKED_JPEG_BYTES.toLong(), it.skip(MAX_PACKED_JPEG_BYTES.toLong()))
            assertEquals(-1, it.read())
        }
    }

    @Test fun storageFailureAndCancellationAreNotReportedAsSuccess() {
        val failed = object : OutputStream() {
            override fun write(b: Int) = throw IOException()
        }
        assertThrows(IOException::class.java) { deflatePdfJpeg(repetitive.inputStream(), failed) {} }
        var chunks = 0
        assertThrows(CancellationException::class.java) {
            pack(repetitive) { if (++chunks == 2) throw CancellationException() }
        }
        assertThrows(CancellationException::class.java) {
            samePdfBytes(repetitive.inputStream(), repetitive.inputStream()) { throw CancellationException() }
        }
    }
}
