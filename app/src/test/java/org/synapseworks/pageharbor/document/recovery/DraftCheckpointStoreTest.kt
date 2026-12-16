package org.synapseworks.pageharbor.document.recovery

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DraftCheckpointStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = File(temporary.root, "recovery")
    private fun sources(vararg values: String): List<() -> InputStream> =
        values.map { value -> { ByteArrayInputStream(value.toByteArray()) } }
    private suspend fun save(store: DraftCheckpointStore, metadata: String = "pages", vararg assets: String): DraftWriteResult =
        store.write(store.nextRevision(), metadata.toByteArray(), sources(*assets))
    private suspend fun contents(store: DraftCheckpointStore): Pair<String, List<String>>? =
        (store.read { metadata, assets -> String(metadata) to assets.map(File::readText) }
            as? DraftReadResult.Available)?.value
    private fun generation(): File = File(root, File(root, "CURRENT").readText())

    @Test fun newProcessReadsCompleteMetadataAndOrderedSourceBytes() = runBlocking {
        assertEquals(DraftWriteResult.SAVED, save(DraftCheckpointStore(root), "ordered:2,1", "second", "first", "original PDF"))
        assertEquals("ordered:2,1" to listOf("second", "first", "original PDF"), contents(DraftCheckpointStore(root)))
    }

    @Test fun replacementPublishesOnlyNewGenerationAndRemovesOldBytes() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "old", "old source")
        val previous = generation()
        assertEquals(DraftWriteResult.SAVED, save(store, "new", "new source"))
        assertFalse(previous.exists())
        assertEquals("new" to listOf("new source"), contents(store))
        assertEquals(2, root.listFiles()!!.size)
    }

    @Test fun failingSourcePreservesPreviousCheckpointAndCleansStaging() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "previous")
        val before = root.list()!!.toSet()
        val failing = listOf<() -> InputStream>({ throw IOException("Synthetic failure") })
        assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), byteArrayOf(1), failing))
        assertEquals("good" to listOf("previous"), contents(store))
        assertEquals(before, root.list()!!.toSet())
    }

    @Test fun sourceCancellationPropagatesWithoutReplacingPreviousCheckpoint() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "previous")
        val before = root.list()!!.toSet()
        try {
            store.write(store.nextRevision(), byteArrayOf(1), listOf({ throw CancellationException() }))
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
        assertEquals("good" to listOf("previous"), contents(store))
        assertEquals(before, root.list()!!.toSet())
    }

    @Test fun partialStreamFailureNeverPublishesPartialSource() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "previous")
        val source = object : InputStream() {
            var reads = 0
            override fun read(): Int = if (reads++ < 10) 7 else throw IOException()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (reads++ == 0) { buffer[offset] = 1; return 1 }
                throw IOException()
            }
        }
        assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), byteArrayOf(1), listOf({ source })))
        assertEquals("good" to listOf("previous"), contents(store))
    }

    @Test fun oldWriterCannotResurrectAnExplicitlyDiscardedDraft() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "old", "old source")
        val stale = store.nextRevision()
        store.discard()
        assertEquals(DraftWriteResult.SUPERSEDED, store.write(stale, byteArrayOf(1), sources("stale")))
        assertSame(DraftReadResult.Missing, DraftCheckpointStore(root).read { _, _ -> fail() })
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test fun newerSessionInvalidatesWriterDuringSourceCopy() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "previous")
        val revision = store.nextRevision()
        val source = { store.nextRevision(); ByteArrayInputStream("obsolete".toByteArray()) as InputStream }
        assertEquals(DraftWriteResult.SUPERSEDED, store.write(revision, byteArrayOf(2), listOf(source)))
        assertEquals("good" to listOf("previous"), contents(store))
    }

    @Test fun oversizedAssetPreservesPreviouslySavedDraft() = runBlocking {
        val store = DraftCheckpointStore(root, DraftStorageLimits(assetBytes = 3))
        assertEquals(DraftWriteResult.SAVED, save(store, "good", "old"))
        assertEquals(DraftWriteResult.FAILED, save(store, "new", "four"))
        assertEquals("good" to listOf("old"), contents(store))
    }

    @Test fun totalBudgetIncludesMetadataAndAllAssets() = runBlocking {
        val store = DraftCheckpointStore(root, DraftStorageLimits(totalBytes = 8))
        assertEquals(DraftWriteResult.SAVED, save(store, "good", "old"))
        assertEquals(DraftWriteResult.FAILED, save(store, "new", "abc", "def"))
        assertEquals("good" to listOf("old"), contents(store))
    }

    @Test fun metadataAndAssetCountsAreBoundedBeforeOpeningSources() = runBlocking {
        val store = DraftCheckpointStore(root, DraftStorageLimits(metadataBytes = 4, assetCount = 1))
        var opened = false
        val source = { opened = true; ByteArrayInputStream(byteArrayOf(1)) as InputStream }
        assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), ByteArray(5), listOf(source)))
        assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), ByteArray(1), listOf(source, source)))
        assertFalse(opened)
    }

    @Test fun sameLengthSourceTamperingIsRejectedBeforeConsumerRuns() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "source")
        File(generation(), "asset-0.bin").writeText("damage")
        var consumed = false
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> consumed = true })
        assertFalse(consumed)
        assertTrue(File(root, "CURRENT").exists())
    }

    @Test fun corruptMetadataDigestIsRejected() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "source")
        val manifest = File(generation(), "manifest.bin")
        val bytes = manifest.readBytes()
        bytes[8] = (bytes[8].toInt() xor 1).toByte()
        manifest.writeBytes(bytes)
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
    }

    @Test fun truncatedAndTrailingManifestDataAreRejected() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "source")
        val manifest = File(generation(), "manifest.bin")
        val original = manifest.readBytes()
        manifest.writeBytes(original + byteArrayOf(1))
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
        manifest.writeBytes(original.copyOf(12))
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
    }

    @Test fun maliciousPointerCannotEscapePrivateRoot() = runBlocking {
        root.mkdirs()
        File(root, "CURRENT").writeText("../" + "x".repeat(33))
        assertSame(DraftReadResult.Invalid, DraftCheckpointStore(root).read { _, _ -> fail() })
    }

    @Test fun symbolicSourceIsRejectedAndDiscardDoesNotFollowIt() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "source")
        val outside = temporary.newFile("unrelated.txt").apply { writeText("retain") }
        val source = File(generation(), "asset-0.bin")
        source.delete()
        Files.createSymbolicLink(source.toPath(), outside.toPath())
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
        store.discard()
        assertEquals("retain", outside.readText())
    }

    @Test fun unpublishedProcessDeathDebrisCannotBecomeARecovery() = runBlocking {
        root.mkdirs()
        val abandoned = File(root, UUID.randomUUID().toString()).apply { mkdir() }
        File(abandoned, "asset-0.bin").writeText("incomplete")
        val unrelated = File(root, "unknown-owner").apply { mkdir() }
        assertSame(DraftReadResult.Missing, DraftCheckpointStore(root).read { _, _ -> fail() })
        assertFalse(abandoned.exists())
        assertTrue(unrelated.exists())
    }

    @Test fun staleWriterDoesNotOpenAnySource() = runBlocking {
        val store = DraftCheckpointStore(root)
        val stale = store.nextRevision()
        store.nextRevision()
        assertEquals(DraftWriteResult.SUPERSEDED, store.write(stale, byteArrayOf(1), listOf({ fail("Opened stale source"); ByteArrayInputStream(byteArrayOf()) })))
    }

    @Test fun missingAssetCannotReachTheSessionAdapter() = runBlocking {
        val store = DraftCheckpointStore(root)
        save(store, "good", "source")
        File(generation(), "asset-0.bin").delete()
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
    }

    @Test fun stricterReopenBudgetRejectsMetadataBeforeConsumerRuns() = runBlocking {
        save(DraftCheckpointStore(root), "metadata exceeds the new total budget")
        val restricted = DraftCheckpointStore(root, DraftStorageLimits(totalBytes = 3))
        assertSame(DraftReadResult.Invalid, restricted.read { _, _ -> fail() })
        assertTrue(File(root, "CURRENT").exists())
    }

    @Test fun discardOfCorruptPointerSymlinkDoesNotDeleteItsTarget() = runBlocking {
        root.mkdirs()
        val outside = temporary.newFile("unrelated-pointer").apply { writeText("keep") }
        Files.createSymbolicLink(File(root, "CURRENT").toPath(), outside.toPath())
        val store = DraftCheckpointStore(root)
        assertSame(DraftReadResult.Invalid, store.read { _, _ -> fail() })
        store.discard()
        assertEquals("keep", outside.readText())
        assertFalse(Files.exists(File(root, "CURRENT").toPath()))
    }
}
