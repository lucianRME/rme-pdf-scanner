package org.synapseworks.pageharbor.document.recovery

import android.content.Context
import kotlin.coroutines.CoroutineContext
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import org.synapseworks.pageharbor.PageHarborSessionViewModel
import org.synapseworks.pageharbor.document.session.DocumentResource
import org.synapseworks.pageharbor.document.session.DocumentSession
import org.synapseworks.pageharbor.document.session.DocumentResourceOwnership
import org.synapseworks.pageharbor.document.session.OwnedTemporaryFile
import org.synapseworks.pageharbor.ocr.OcrUiState

internal enum class DraftPrompt { NONE, CHECKING, OFFER, READING, UNREADABLE, REMOVING, REMOVE_FAILED }

/** One editor owns the process-wide draft. Rotation retains its owner with the session ViewModel. */
internal class EditorDraftRecovery private constructor(
    private val app: Context,
    private val editor: PageHarborSessionViewModel,
    private val scope: CoroutineScope,
    private val unlocked: () -> Boolean,
    private val store: DraftCheckpointStore,
) {
    private val preferences = app.getSharedPreferences("editor-recovery", Context.MODE_PRIVATE)
    var enabled by mutableStateOf(preferences.getBoolean("enabled", false))
        private set
    var prompt by mutableStateOf(if (enabled || pendingRemoval?.isActive == true) DraftPrompt.CHECKING else DraftPrompt.NONE)
        private set
    var writeFailed by mutableStateOf(false)
        private set
    private var writer: Job? = null
    private var operation: Job? = null
    private var disableAfterRemoval = false
    private var closed = false
    private var cleanSession = editor.documentSession
    private var checkpointRequested = false

    fun checkAfterUnlock() {
        if (!unlocked() || prompt != DraftPrompt.CHECKING || operation?.isActive == true) return
        operation = scope.launch {
            pendingRemoval?.join()
            enabled = preferences.getBoolean("enabled", false)
            prompt = try {
                if (enabled && store.hasCheckpoint()) DraftPrompt.OFFER else DraftPrompt.NONE
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                DraftPrompt.UNREADABLE
            }
        }
    }

    fun toggle() {
        if (!unlocked() || prompt != DraftPrompt.NONE) return
        if (enabled) {
            disableAfterRemoval = true
            removeDraft()
        } else {
            enabled = true
            preferences.edit().putBoolean("enabled", true).apply()
            changed()
        }
    }

    fun changed() {
        if (!enabled || closed || prompt != DraftPrompt.NONE) return
        writer?.cancel()
        val revision = store.nextRevision()
        if (editor.documentPages.isEmpty()) return
        if (editor.documentSession === cleanSession && editor.ocrUiState !is OcrUiState.Success) {
            if (checkpointRequested) removeDraft()
            return
        }
        checkpointRequested = true
        writer = scope.launch {
            // Coalesce a completed editor mutation and its dependent OCR invalidation.
            delay(250)
            val lease = editor.acquireDocumentSessionLease()
            if (lease == null) {
                writeFailed = true
                return@launch
            }
            try {
                val draft = EditorDraft(lease.session, (editor.ocrUiState as? OcrUiState.Success)?.result, editor.lastOcrScript)
                val result = withContext(Dispatchers.IO) {
                    val encoded = DraftSessionCodec.encode(draft)
                    store.write(revision, encoded.metadata, encoded.sources.map { resource ->
                        { app.contentResolver.openInputStream(Uri.parse(resource.reference)) ?: throw IOException("Unavailable source") }
                    })
                }
                if (result != DraftWriteResult.SUPERSEDED) writeFailed = result == DraftWriteResult.FAILED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                writeFailed = true
            } finally {
                editor.releaseDocumentSessionLease(lease)
            }
        }
    }

    /** The normal editor has accepted a library save/open or an explicit discard. */
    fun cleared() {
        cleanSession = editor.documentSession
        if (enabled && checkpointRequested && !closed && prompt == DraftPrompt.NONE) removeDraft()
    }

    fun referenceChanged(previous: DocumentSession) {
        if (cleanSession === previous) cleanSession = editor.documentSession
        changed()
    }

    fun discardFromPrompt() {
        if (unlocked() && prompt in setOf(DraftPrompt.OFFER, DraftPrompt.UNREADABLE, DraftPrompt.REMOVE_FAILED)) removeDraft()
    }

    private fun removeDraft() {
        if (closed || prompt == DraftPrompt.REMOVING) return
        prompt = DraftPrompt.REMOVING
        writeFailed = false
        writer?.cancel()
        val revision = store.nextRevision()
        checkpointRequested = false
        // Discard completes even when the editor closes while waiting for an active reader.
        pendingRemoval = cleanupScope.launch {
            try {
                store.discard(revision)
                if (disableAfterRemoval) {
                    preferences.edit().putBoolean("enabled", false).apply()
                    enabled = false
                    disableAfterRemoval = false
                }
                prompt = DraftPrompt.NONE
                if (!closed) changed()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                prompt = DraftPrompt.REMOVE_FAILED
            }
        }
    }

    fun resume() {
        if (!unlocked() || prompt !in setOf(DraftPrompt.OFFER, DraftPrompt.UNREADABLE) || !editor.canResumeDraft()) return
        prompt = DraftPrompt.READING
        operation = scope.launch {
            val created = mutableListOf<File>()
            var accepted = false
            try {
                val job = currentCoroutineContext()
                val restored = store.read { metadata, assets ->
                    val imports = File(app.cacheDir, "document-imports")
                    check(imports.isDirectory || imports.mkdirs())
                    val resources = mutableMapOf<Int, DocumentResource>()
                    DraftSessionCodec.decode(metadata) { index, mime ->
                        resources.getOrPut(index) {
                            copySource(assets[index], mime, imports, created, job)
                        }
                    }
                }
                prompt = when (restored) {
                    is DraftReadResult.Available -> {
                        accepted = unlocked() && editor.installRecoveredDraft(restored.value)
                        if (accepted) {
                            checkpointRequested = true
                            DraftPrompt.NONE
                        } else DraftPrompt.OFFER
                    }
                    DraftReadResult.Invalid -> DraftPrompt.UNREADABLE
                    DraftReadResult.Missing -> DraftPrompt.NONE
                }
            } finally {
                if (!accepted) withContext(NonCancellable + Dispatchers.IO) { created.forEach { it.delete() } }
            }
        }
    }

    private fun copySource(
        input: File,
        mime: String,
        imports: File,
        created: MutableList<File>,
        job: CoroutineContext,
    ): DocumentResource {
        val suffix = when (mime) {
            "application/pdf" -> ".pdf"
            "image/jpeg" -> ".jpg"
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            else -> ".bin"
        }
        val file = File.createTempFile("draft-", suffix, imports)
        created.add(file)
        input.inputStream().use { source ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    job.ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            }
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return DocumentResource(uri.toString(), DocumentResourceOwnership.RME_OWNED_TEMPORARY,
            OwnedTemporaryFile(file.path, imports.path))
    }

    fun close() {
        closed = true
        operation?.cancel()
        writer?.cancel()
        if (owner === this) owner = null
    }

    companion object {
        private var owner: EditorDraftRecovery? = null
        private var storage: Pair<File, DraftCheckpointStore>? = null
        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var pendingRemoval: Job? = null

        fun attach(context: Context, editor: PageHarborSessionViewModel, scope: CoroutineScope, unlocked: () -> Boolean): EditorDraftRecovery? {
            if (owner != null || !editor.canResumeDraft()) return null
            val root = File(context.noBackupFilesDir, "editor-draft")
            val store = storage?.takeIf { it.first == root }?.second ?: DraftCheckpointStore(root).also { storage = root to it }
            return EditorDraftRecovery(context.applicationContext, editor, scope, unlocked, store).also { owner = it }
        }
    }
}
