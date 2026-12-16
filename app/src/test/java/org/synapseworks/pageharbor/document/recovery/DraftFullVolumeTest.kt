package org.synapseworks.pageharbor.document.recovery

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class DraftFullVolumeTest {
    /** M52_BOUNDED_VOLUME is a disposable, mounted test image. Never exhaust a host volume. */
    @Test fun fullDestinationPreservesCommittedCheckpoint() = runBlocking {
        val path = System.getenv("M52_BOUNDED_VOLUME")
        assumeTrue(path != null)
        val volume = File(requireNotNull(path))
        require(volume.isDirectory && volume.totalSpace in 1..32L * 1024 * 1024)
        val work = Files.createTempDirectory(volume.toPath(), "m52-").toFile()
        try {
            val root = File(work, "draft")
            val store = DraftCheckpointStore(root)
            val chunk = ByteArray(64 * 1024) { 0x52 }
            val sources = listOf({ ByteArrayInputStream(chunk) })
            assertEquals(DraftWriteResult.SAVED, store.write(store.nextRevision(), byteArrayOf(1), sources))
            val generation = File(root, "CURRENT").readText()
            val failure = runCatching {
                File(work, "filler").outputStream().use { out -> repeat(520) { out.write(chunk) }; out.fd.sync() }
            }.exceptionOrNull()
            assertTrue("Expected kernel ENOSPC", failure is IOException &&
                failure.message.orEmpty().contains("No space left", ignoreCase = true))
            assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), byteArrayOf(2), sources))
            assertEquals(generation, File(root, "CURRENT").readText())
            val read = DraftCheckpointStore(root).read { metadata, assets ->
                metadata.contentEquals(byteArrayOf(1)) && assets.single().readBytes().contentEquals(chunk)
            }
            assertTrue(read is DraftReadResult.Available && read.value)
        } finally {
            check(work.deleteRecursively())
        }
    }
}
