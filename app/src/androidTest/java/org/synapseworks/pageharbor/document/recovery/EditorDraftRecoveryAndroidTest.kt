package org.synapseworks.pageharbor.document.recovery

import android.content.Context
import android.content.ContextWrapper
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.synapseworks.pageharbor.PageHarborSessionViewModel
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.ocr.*

@RunWith(AndroidJUnit4::class)
class EditorDraftRecoveryAndroidTest {
    @Test fun restartedEditorWaitsForUnlockResumesThenDiscards() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val root = File(app.noBackupFilesDir, "recovery-test-$id").also { check(it.mkdir()) }
        val preferencesName = "recovery-test-$id"
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(preferencesName, mode)
        }
        val imports = File(app.cacheDir, "document-imports").also { check(it.isDirectory || it.mkdirs()) }
        val source = File.createTempFile("fixture-", ".jpg", imports).also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", source)
        val page = DocumentPage(DocumentPageId(1), DocumentResource(uri.toString(), DocumentResourceOwnership.USER_OR_EXTERNAL),
            DocumentSourceCategory.SCAN)
        val text = OcrResult(listOf(OcrPageResult(0, "Example")))
        val store = DraftCheckpointStore(File(root, "editor-draft"))
        var unlocked = true
        var editor = PageHarborSessionViewModel()
        suspend fun main(block: () -> Unit) = withContext(Dispatchers.Main) { block() }
        suspend fun awaitPrompt(expected: DraftPrompt) = withTimeout(10_000) {
            while (withContext(Dispatchers.Main) { editor.recovery?.prompt } != expected) delay(10)
        }
        try {
            main {
                editor.configureDraftRecovery(context) { unlocked }
                assertFalse(editor.recovery!!.enabled)
                editor.recovery!!.toggle()
                editor.installDocumentSessionForTest(DocumentSession(listOf(page)))
                assertTrue(editor.rotatePageClockwise(page.id.value))
                editor.ocrUiState = OcrUiState.Success(text)
                editor.lastOcrScript = OcrScript.LATIN
            }
            withTimeout(10_000) { while (!File(root, "editor-draft/CURRENT").isFile) delay(10) }
            main {
                editor.disposeHistoryForTest()
                editor = PageHarborSessionViewModel()
                unlocked = false
                editor.configureDraftRecovery(context) { unlocked }
                editor.recovery!!.checkAfterUnlock()
                editor.recovery!!.discardFromPrompt()
                assertEquals(DraftPrompt.CHECKING, editor.recovery!!.prompt)
                assertTrue(editor.documentPages.isEmpty())
                unlocked = true
                editor.recovery!!.checkAfterUnlock()
            }
            awaitPrompt(DraftPrompt.OFFER)
            main {
                editor.recovery!!.resume()
                unlocked = false
            }
            awaitPrompt(DraftPrompt.OFFER)
            main {
                assertTrue(editor.documentPages.isEmpty())
                unlocked = true
                editor.recovery!!.resume()
            }
            awaitPrompt(DraftPrompt.NONE)
            main {
                val restored = editor.documentPages.single()
                assertEquals(DocumentPageRotation.DEGREES_90, restored.rotation)
                assertEquals(DocumentResourceOwnership.RME_OWNED_TEMPORARY, restored.source.ownership)
                assertNotEquals(page.source.reference, restored.source.reference)
                assertEquals(OcrUiState.Success(text), editor.ocrUiState)
                assertEquals(OcrScript.LATIN, editor.lastOcrScript)
                val otherDraft = EditorDraft(DocumentSession(listOf(page)), null, null)
                assertFalse(editor.installRecoveredDraft(otherDraft))
                editor.clearScan()
            }
            awaitPrompt(DraftPrompt.NONE)
            assertFalse(store.hasCheckpoint())
            main { editor.installDocumentSessionForTest(DocumentSession(listOf(page))) }
            withTimeout(10_000) { while (!File(root, "editor-draft/CURRENT").isFile) delay(10) }
            main {
                editor.disposeHistoryForTest()
                editor = PageHarborSessionViewModel()
                editor.configureDraftRecovery(context) { unlocked }
                editor.recovery!!.checkAfterUnlock()
            }
            awaitPrompt(DraftPrompt.OFFER)
            main {
                unlocked = false
                editor.recovery!!.discardFromPrompt()
                assertEquals(DraftPrompt.OFFER, editor.recovery!!.prompt)
                unlocked = true
                editor.recovery!!.discardFromPrompt()
            }
            awaitPrompt(DraftPrompt.NONE)
            assertFalse(store.hasCheckpoint())
            assertTrue(source.exists())
        } finally {
            main { editor.disposeHistoryForTest() }
            source.delete()
            root.deleteRecursively()
            app.deleteSharedPreferences(preferencesName)
        }
        Unit
    }
}
