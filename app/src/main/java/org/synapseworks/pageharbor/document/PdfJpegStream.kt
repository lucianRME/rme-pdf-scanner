package org.synapseworks.pageharbor.document

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

// Bound the extra work per export page and expansion when re-opening an existing PDF.
internal const val MAX_PACKED_JPEG_BYTES = 4 * 1024 * 1024
private const val BLOCK = 16 * 1024

/** Allow for the longer filter dictionary and the extra decoder on every page render. */
internal fun worthPackingPdfJpeg(original: Long, packed: Long): Boolean =
    packed > 0 && original - packed >= maxOf(512L, original / 100)

internal fun deflatePdfJpeg(input: InputStream, output: OutputStream, checkActive: () -> Unit) {
    val codec = Deflater(Deflater.BEST_SPEED)
    try {
        val stream = DeflaterOutputStream(output, codec, BLOCK)
        val buffer = ByteArray(BLOCK)
        while (true) {
            checkActive()
            val size = input.read(buffer)
            if (size == -1) break
            if (size == 0) throw IOException()
            stream.write(buffer, 0, size)
        }
        stream.finish()
    } finally {
        codec.end()
    }
}

/** Avoid unconstrained PDFBox expansion when a size profile opens a wrapped JPEG. */
internal fun openPackedPdfJpeg(source: InputStream): InputStream = object : InputStream() {
    private val decoded = InflaterInputStream(source)
    private var remaining = MAX_PACKED_JPEG_BYTES

    override fun read(): Int {
        val value = decoded.read()
        if (value >= 0 && --remaining < 0) throw IOException()
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = decoded.read(buffer, offset, minOf(length, remaining + 1))
        if (n > 0) {
            remaining -= n
            if (remaining < 0) throw IOException()
        }
        return n
    }

    override fun close() = decoded.close()
}

/** Compare to EOF, including unequal read boundaries and the last partial block. */
internal fun samePdfBytes(first: InputStream, second: InputStream, checkActive: () -> Unit): Boolean {
    val expected = ByteArray(BLOCK)
    val actual = ByteArray(BLOCK)
    val other = DataInputStream(second)
    while (true) {
        checkActive()
        val n = first.read(expected)
        if (n == -1) return other.read() == -1
        if (n == 0) return false
        try {
            other.readFully(actual, 0, n)
        } catch (_: EOFException) {
            return false
        }
        if (!expected.contentEquals(actual)) return false
    }
}
