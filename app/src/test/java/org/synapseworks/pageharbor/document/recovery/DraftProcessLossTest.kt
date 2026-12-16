package org.synapseworks.pageharbor.document.recovery

import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DraftProcessLossTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = File(temporary.root, "draft")

    @Test fun interruptedFirstCheckpointLeavesNoRecoverableData() = runBlocking {
        runWriter("interrupt")
        assertTrue(root.walkTopDown().any { it.name == "asset-0.bin" && it.length() > 0 })
        assertFalse(DraftCheckpointStore(root).hasCheckpoint())
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test fun interruptedReplacementRecoversOnlyThePreviousGeneration() = runBlocking {
        runWriter("save")
        val unrelated = File(root, "unrelated").apply { writeText("keep") }
        val originalFiles = root.list()!!.toSet()
        runWriter("interrupt")
        assertEquals(1, (root.list()!!.toSet() - originalFiles).size)

        assertPublishedDraft()
        assertEquals(originalFiles, root.list()!!.toSet())
        assertEquals("keep", unrelated.readText())
    }

    @Test fun completedCheckpointSurvivesImmediateProcessExit() = runBlocking {
        runWriter("save")
        assertPublishedDraft()
    }

    @Test fun completedDiscardSurvivesImmediateProcessExit() = runBlocking {
        runWriter("save")
        runWriter("discard")
        val reopened = DraftCheckpointStore(root)
        assertFalse(reopened.hasCheckpoint())
        assertSame(DraftReadResult.Missing, reopened.read { _, _ -> fail("Discarded draft returned") })
    }

    private suspend fun assertPublishedDraft() {
        val result = DraftCheckpointStore(root).read { metadata, assets ->
            metadata.decodeToString() to assets.map { it.readText() }
        }
        assertEquals("complete" to listOf("first page", "second page"), (result as DraftReadResult.Available).value)
    }

    private fun runWriter(action: String) {
        // Gradle test workers can load the project using a separate classloader.
        val classpath = listOf(DraftCrashWriter::class.java, DraftCheckpointStore::class.java,
            Unit::class.java, Dispatchers::class.java).map {
            File(it.protectionDomain.codeSource.location.toURI())
        }.distinct().joinToString(File.pathSeparator)
        val bin = File(System.getProperty("java.home"), "bin")
        val java = File(bin, "java").takeIf { it.isFile } ?: File(bin, "java.exe")
        val log = temporary.newFile()
        val process = ProcessBuilder(java.path, "-cp", classpath, DraftCrashWriter::class.java.name, root.path, action)
            .redirectErrorStream(true).redirectOutput(log).start()
        try {
            assertTrue("Child JVM timed out", process.waitFor(20, TimeUnit.SECONDS))
            assertEquals(log.readText(), DraftCrashWriter.HALTED, process.exitValue())
        } finally {
            if (process.isAlive) process.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
        }
    }
}

/** Runs only in the child JVM. halt deliberately skips writer cleanup and shutdown hooks. */
private object DraftCrashWriter {
    const val HALTED = 37

    @JvmStatic fun main(args: Array<String>) {
        val store = DraftCheckpointStore(File(args[0]))
        runBlocking {
            when (args[1]) {
                "save" -> {
                    val pages = listOf("first page", "second page").map { page -> { page.byteInputStream() } }
                    check(store.write(store.nextRevision(), "complete".toByteArray(), pages) == DraftWriteResult.SAVED)
                }
                "interrupt" -> {
                    val partial = listOf<() -> InputStream>(
                        { "unfinished page".byteInputStream() },
                        { Runtime.getRuntime().halt(HALTED); error("Expected process exit") },
                    )
                    store.write(store.nextRevision(), "incomplete".toByteArray(), partial)
                    error("Replacement unexpectedly returned")
                }
                "discard" -> store.discard()
                else -> error("Unknown fixture operation")
            }
        }
        Runtime.getRuntime().halt(HALTED)
    }
}
