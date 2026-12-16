package org.synapseworks.pageharbor.document.recovery

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.synapseworks.pageharbor.document.annotation.*
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.*
import org.synapseworks.pageharbor.ocr.*

class DraftSessionCodecTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun external(label: String) = DocumentResource("content://synthetic-provider/$label", DocumentResourceOwnership.USER_OR_EXTERNAL)
    private val image = external("image")
    private val pdf = external("pdf")
    private val first = DocumentPage(DocumentPageId(8), image, DocumentSourceCategory.SCAN,
        imageMetadata = DocumentImageMetadata(100, 12, 14), persistentId = "saved-page-1")
    private val second = first.copy(id = DocumentPageId(11), persistentId = null, rotation = DocumentPageRotation.DEGREES_90,
        filter = DocumentFilter.GRAYSCALE, adjustments = ManualImageAdjustments(15, -12),
        annotations = AnnotationLayer.of(listOf(AnnotationMark.create("mark", AnnotationTool.RECTANGLE,
            AnnotationBounds(.1f, .2f, .4f, .5f)))), paperSize = DocumentPaperSize(612f, 792f))
    private val document = DocumentSession(listOf(second, first), pdf, listOf(pdf, external("second-pdf")),
        listOf(first.id, second.id), LibraryDocumentReference("saved", "Example", "folder"))
    private val bounds = OcrTextBounds(0f, 3f, 10f, 20f)
    private val line = OcrTextLine("測試", bounds, .75f, listOf(OcrTextElement("測試", bounds)))
    private val ocr = OcrResult(listOf(
        OcrPageResult(0, "測試", layout = OcrPageLayout(32, 48, 90, listOf(line), listOf(OcrTextBlock(listOf(line), bounds))),
            actualScript = OcrScript.CHINESE),
        OcrPageResult(1, "", OcrPageError.IMAGE_UNREADABLE)))
    private val draft = EditorDraft(document, ocr, OcrScript.CHINESE)

    @Test fun preservesEditsGeometryOrderAndLibraryIdentity() {
        val encoded = DraftSessionCodec.encode(draft)
        val restored = DraftSessionCodec.decode(encoded.metadata) { i, _ -> encoded.sources[i] }
        assertEquals(draft, restored)
        assertFalse(restored.session.canUseDirectPdf)
        assertEquals(listOf(image, pdf, document.originalPdfSources.last()), encoded.sources)
        assertFalse(String(encoded.metadata, Charsets.ISO_8859_1).contains("synthetic-provider"))
    }

    @Test fun restartUsesOnlyPrivateAssetsAndRestoresOriginalPdfFastPath() = runBlocking {
        val clean = DocumentSession(listOf(first), pdf, listOf(pdf), listOf(first.id))
        val encoded = DraftSessionCodec.encode(EditorDraft(clean, null, null))
        val store = DraftCheckpointStore(temporary.root)
        val payloads = listOf("image bytes", "pdf bytes")
        assertEquals(DraftWriteResult.SAVED, store.write(store.nextRevision(), encoded.metadata,
            payloads.map { bytes -> { bytes.byteInputStream() } }))
        val restarted = DraftCheckpointStore(temporary.root)
        assertTrue(restarted.hasCheckpoint())
        val result = restarted.read { data, files ->
            DraftSessionCodec.decode(data) { i, type ->
                assertEquals(payloads[i], files[i].readText())
                assertEquals(if (i == 0) "image/jpeg" else "application/pdf", type)
                external("restored-$i")
            }
        }
        val restored = (result as DraftReadResult.Available).value
        assertTrue(restored.session.canUseDirectPdf)
        assertEquals("content://synthetic-provider/restored-0", restored.session.pages.single().source.reference)
        assertNull(restored.ocr)
        assertNull(restored.script)
        restarted.discard()
        assertFalse(DraftCheckpointStore(temporary.root).hasCheckpoint())
    }

    @Test fun longUnicodeOcrTextSurvivesWithoutModifiedUtfLengthLimit() {
        val text = "測試🙂".repeat(22000)
        val encoded = DraftSessionCodec.encode(draft.copy(ocr = OcrResult(listOf(OcrPageResult(0, text)))))
        assertEquals(text, DraftSessionCodec.decode(encoded.metadata) { i, _ -> encoded.sources[i] }.ocr!!.pages.single().text)
    }

    @Test fun rejectsTruncationUnknownVersionsInvalidReferencesAndTrailingData() {
        val encoded = DraftSessionCodec.encode(draft)
        val corrupt = listOf(encoded.metadata.copyOf(20), encoded.metadata + 0.toByte(),
            encoded.metadata.clone().apply { this[3] = 99 }, encoded.metadata.clone().apply { this[16] = 127 })
        for (bytes in corrupt) assertThrows(Exception::class.java) {
            DraftSessionCodec.decode(bytes) { i, _ -> encoded.sources[i] }
        }
    }

    @Test fun failedNewGenerationLeavesDecodedPreviousEditsIntact() = runBlocking {
        val store = DraftCheckpointStore(temporary.root)
        val encoded = DraftSessionCodec.encode(draft)
        assertEquals(DraftWriteResult.SAVED, store.write(store.nextRevision(), encoded.metadata,
            encoded.sources.map { { "source".byteInputStream() } }))
        assertEquals(DraftWriteResult.FAILED, store.write(store.nextRevision(), encoded.metadata,
            listOf({ throw java.io.IOException() })))
        val reopened = DraftCheckpointStore(temporary.root)
        val restored = reopened.read { metadata, _ -> DraftSessionCodec.decode(metadata) { i, _ -> encoded.sources[i] } }
        assertEquals(draft, (restored as DraftReadResult.Available).value)
    }

    @Test fun delayedDiscardCannotEraseANewerAcceptedGeneration() = runBlocking {
        val store = DraftCheckpointStore(temporary.root)
        val stale = store.nextRevision()
        store.write(store.nextRevision(), byteArrayOf(7), emptyList())
        store.discard(stale)
        assertTrue(store.hasCheckpoint())
        assertArrayEquals(byteArrayOf(7), (store.read { bytes, _ -> bytes } as DraftReadResult.Available).value)
    }

    @Test fun checkingForRecoveryCleansUncommittedOrphansAndPreservesUnrelatedFiles() = runBlocking {
        val stale = File(temporary.root, java.util.UUID.randomUUID().toString()).also { it.mkdir() }
        val other = File(temporary.root, "unrelated").also { it.writeText("keep") }
        assertFalse(DraftCheckpointStore(temporary.root).hasCheckpoint())
        assertFalse(stale.exists())
        assertTrue(other.exists())
    }
}
