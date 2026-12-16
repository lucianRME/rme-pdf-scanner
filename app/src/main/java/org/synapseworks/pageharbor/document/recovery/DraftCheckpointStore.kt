package org.synapseworks.pageharbor.document.recovery

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Limits recovery storage separately from the active document; explicit Save remains available. */
internal data class DraftStorageLimits(
    val metadataBytes: Int = 16 * 1024 * 1024,
    val assetCount: Int = 10_000,
    val assetBytes: Long = 256L * 1024 * 1024,
    val totalBytes: Long = 1024L * 1024 * 1024,
) {
    init {
        require(metadataBytes > 0 && assetCount > 0 && assetBytes > 0 && totalBytes > 0)
    }
}

internal enum class DraftWriteResult { SAVED, SUPERSEDED, FAILED }

internal sealed interface DraftReadResult<out T> {
    data object Missing : DraftReadResult<Nothing>
    data object Invalid : DraftReadResult<Nothing>
    class Available<T>(val value: T) : DraftReadResult<T>
}

/**
 * One app-private checkpoint, independent of Android saved state and the public document library.
 *
 * The session adapter supplies versioned metadata and immutable source streams. A generation is
 * published only after every source and manifest is complete. CURRENT is an atomic pointer to an
 * immutable generation. No external URI, source filename or path is needed in this storage format.
 *
 * A read callback owns its files until it returns, so replacement/discard cannot invalidate a
 * recovery copy in progress. Never retain those File objects outside the callback: copy sources
 * into the normal session-owned import workspace before exposing a recovered session.
 *
 */
internal class DraftCheckpointStore(
    directory: File,
    private val limits: DraftStorageLimits = DraftStorageLimits(),
) {
    private val root = directory.absoluteFile.normalize()
    private val io = Mutex()
    private val commitLock = Any()
    private val revision = AtomicLong()

    /** Call on the session owner thread before scheduling a new checkpoint. */
    fun nextRevision(): Long = synchronized(commitLock) { revision.incrementAndGet() }

    suspend fun write(
        expectedRevision: Long,
        metadata: ByteArray,
        assets: List<() -> InputStream>,
    ): DraftWriteResult {
        if (metadata.size > limits.metadataBytes || assets.size > limits.assetCount ||
            metadata.size.toLong() > limits.totalBytes
        ) return DraftWriteResult.FAILED
        val capturedMetadata = metadata.copyOf()
        val capturedAssets = assets.toList()
        return io.withLock {
            withContext(Dispatchers.IO) {
                if (expectedRevision != revision.get()) return@withContext DraftWriteResult.SUPERSEDED
                val generation = UUID.randomUUID().toString()
                var published = false
                var staged: File? = null
                var pointer: File? = null
                try {
                    ensureRoot()
                    val target = child(generation)
                    check(target.mkdir())
                    staged = target
                    val checks = ArrayList<AssetCheck>(capturedAssets.size)
                    var total = capturedMetadata.size.toLong()
                    for ((index, open) in capturedAssets.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        if (expectedRevision != revision.get()) return@withContext DraftWriteResult.SUPERSEDED
                        val file = File(target, assetName(index))
                        val digest = MessageDigest.getInstance("SHA-256")
                        var count = 0L
                        open().use { source ->
                            FileOutputStream(file).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = source.read(buffer)
                                    if (read < 0) break
                                    if (read == 0) throw IOException("Invalid source stream")
                                    if (read.toLong() > limits.assetBytes - count ||
                                        read.toLong() > limits.totalBytes - total
                                    ) throw IOException("Recovery storage limit")
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    count += read
                                    total += read
                                }
                                output.fd.sync()
                            }
                        }
                        checks += AssetCheck(count, digest.digest())
                    }
                    FileOutputStream(File(target, MANIFEST)).use { output ->
                        val data = DataOutputStream(output)
                        data.writeInt(FORMAT)
                        data.writeInt(capturedMetadata.size)
                        data.write(capturedMetadata)
                        data.write(sha256(capturedMetadata))
                        data.writeInt(checks.size)
                        checks.forEach { check -> data.writeLong(check.bytes); data.write(check.digest) }
                        data.flush()
                        output.fd.sync()
                    }
                    pointer = child("pointer-$generation")
                    FileOutputStream(pointer).use { output ->
                        output.write(generation.toByteArray(Charsets.US_ASCII))
                        output.fd.sync()
                    }
                    val job = currentCoroutineContext()
                    synchronized(commitLock) {
                        job.ensureActive()
                        if (expectedRevision != revision.get()) return@withContext DraftWriteResult.SUPERSEDED
                        Files.move(pointer.toPath(), child(CURRENT).toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        published = true
                    }
                    runCatching { cleanupExcept(generation) }
                    DraftWriteResult.SAVED
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DraftWriteResult.FAILED
                } finally {
                    // A cleanup problem must never remove or misreport an already published draft.
                    pointer?.let { runCatching { Files.deleteIfExists(it.toPath()) } }
                    if (!published) staged?.let(::deleteTree)
                }
            }
        }
    }

    suspend fun <T> read(consume: (metadata: ByteArray, assets: List<File>) -> T): DraftReadResult<T> =
        io.withLock {
            withContext(Dispatchers.IO) {
                if (!root.exists()) return@withContext DraftReadResult.Missing
                try {
                    ensureRoot()
                    val pointer = child(CURRENT)
                    if (!pointer.exists()) {
                        cleanupExcept(null)
                        return@withContext DraftReadResult.Missing
                    }
                    require(pointer.length() == 36L)
                    val generation = pointer.readText(Charsets.US_ASCII)
                    require(GENERATION.matches(generation))
                    val target = child(generation)
                    require(target.isDirectory && !Files.isSymbolicLink(target.toPath()))
                    val manifest = File(target, MANIFEST)
                    require(!Files.isSymbolicLink(manifest.toPath()))
                    val maximumManifest = limits.metadataBytes.toLong() + 44L + limits.assetCount * 40L
                    require(manifest.length() in 44L..maximumManifest)
                    val parsed = DataInputStream(manifest.inputStream().buffered()).use { input ->
                        require(input.readInt() == FORMAT)
                        val size = input.readInt()
                        require(size in 0..limits.metadataBytes)
                        val metadata = ByteArray(size).also(input::readFully)
                        val digest = ByteArray(32).also(input::readFully)
                        require(MessageDigest.isEqual(digest, sha256(metadata)))
                        val count = input.readInt()
                        require(count in 0..limits.assetCount)
                        var total = metadata.size.toLong()
                        require(total <= limits.totalBytes)
                        val files = List(count) { index ->
                            currentCoroutineContext().ensureActive()
                            val bytes = input.readLong()
                            require(bytes in 0..limits.assetBytes && bytes <= limits.totalBytes - total)
                            total += bytes
                            val expected = ByteArray(32).also(input::readFully)
                            val file = File(target, assetName(index))
                            require(file.isFile && !Files.isSymbolicLink(file.toPath()) && file.length() == bytes)
                            val actual = MessageDigest.getInstance("SHA-256")
                            file.inputStream().use { source ->
                                val buffer = ByteArray(64 * 1024)
                                var verified = 0L
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = source.read(buffer)
                                    if (read < 0) break
                                    require(read > 0 && read.toLong() <= bytes - verified)
                                    verified += read
                                    actual.update(buffer, 0, read)
                                }
                                require(verified == bytes)
                            }
                            require(MessageDigest.isEqual(expected, actual.digest()))
                            file
                        }
                        require(input.read() == -1)
                        metadata to files
                    }
                    currentCoroutineContext().ensureActive()
                    // A killed writer can leave an entire unpublished generation next to CURRENT.
                    // Reclaim its space before the editor makes private copies of the verified assets.
                    runCatching { cleanupExcept(generation) }
                    DraftReadResult.Available(consume(parsed.first, parsed.second))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the bytes for a later explicit decision; never auto-delete invalid work.
                    DraftReadResult.Invalid
                }
            }
        }

    suspend fun hasCheckpoint(): Boolean = io.withLock {
        withContext(Dispatchers.IO) {
            if (!root.exists()) return@withContext false
            ensureRoot()
            val present = Files.exists(File(root, CURRENT).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
            if (!present) cleanupExcept(null)
            present
        }
    }

    /** Reserve the revision on the owner thread before launching asynchronous removal. */
    suspend fun discard(expectedRevision: Long = nextRevision()) {
        io.withLock {
            withContext(Dispatchers.IO) {
                if (!root.exists()) return@withContext
                ensureRoot()
                synchronized(commitLock) {
                    if (revision.get() != expectedRevision) return@withContext
                    Files.deleteIfExists(File(root, CURRENT).toPath())
                }
                cleanupExcept(null, requireRemoval = true)
            }
        }
    }

    private fun ensureRoot() {
        require(!Files.isSymbolicLink(root.toPath()))
        Files.createDirectories(root.toPath())
        require(root.isDirectory)
    }

    private fun child(name: String): File = File(root, name).also {
        require(!Files.isSymbolicLink(it.toPath()))
        require(it.canonicalFile.parentFile == root.canonicalFile)
    }

    private fun cleanupExcept(keep: String?, requireRemoval: Boolean = false) {
        val entries = root.listFiles() ?: if (requireRemoval) throw IOException("Recovery storage unavailable") else return
        entries.forEach { file ->
            if (file.name != keep && (GENERATION.matches(file.name) ||
                    file.name.startsWith("pointer-") && GENERATION.matches(file.name.removePrefix("pointer-")))) {
                deleteTree(file)
                if (requireRemoval && Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    throw IOException("Recovery copy remains")
                }
            }
        }
    }

    private fun deleteTree(file: File) {
        // walkFileTree does not follow symbolic links, including corrupt children of owned staging.
        runCatching {
            Files.walkFileTree(file.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                override fun visitFile(path: java.nio.file.Path, attributes: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                    Files.deleteIfExists(path)
                    return java.nio.file.FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(path: java.nio.file.Path, error: IOException?): java.nio.file.FileVisitResult {
                    if (error != null) throw error
                    Files.deleteIfExists(path)
                    return java.nio.file.FileVisitResult.CONTINUE
                }
            })
        }
    }

    private class AssetCheck(val bytes: Long, val digest: ByteArray)

    private companion object {
        const val FORMAT = 1
        const val CURRENT = "CURRENT"
        const val MANIFEST = "manifest.bin"
        val GENERATION = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        fun assetName(index: Int) = "asset-$index.bin"
        fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    }
}
