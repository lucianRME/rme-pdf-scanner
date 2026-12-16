package org.synapseworks.pageharbor.document.recovery

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.synapseworks.pageharbor.document.annotation.AnnotationLayer
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.image.ManualImageAdjustments
import org.synapseworks.pageharbor.ocr.*

internal data class EditorDraft(val session: DocumentSession, val ocr: OcrResult?, val script: OcrScript?)
internal data class EncodedDraft(val metadata: ByteArray, val sources: List<DocumentResource>)

/** Asset indices are the only references on disk. A restore supplies fresh session-owned resources. */
internal object DraftSessionCodec {
    private const val VERSION = 1
    private const val METADATA_LIMIT = 16 * 1024 * 1024
    private const val ITEM_LIMIT = 100_000

    fun encode(draft: EditorDraft): EncodedDraft {
        val session = draft.session
        require(session.pages.isNotEmpty())
        val sources = LinkedHashMap<DocumentResource, Int>()
        fun index(source: DocumentResource) = sources.getOrPut(source) { sources.size }
        val bytes = object : ByteArrayOutputStream() {
            override fun write(b: Int) { require(count < METADATA_LIMIT); super.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                require(len <= METADATA_LIMIT - count)
                super.write(b, off, len)
            }
        }
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.items(session.pages) { page ->
                writeLong(page.id.value)
                writeInt(index(page.source))
                string(page.sourceCategory.name)
                string(page.contentType)
                optional(page.imageMetadata.sourceByteCount) { writeLong(it) }
                optional(page.imageMetadata.width) { writeInt(it) }
                optional(page.imageMetadata.height) { writeInt(it) }
                string(page.rotation.name)
                string(page.filter.name)
                optional(page.persistentId) { string(it) }
                writeInt(page.adjustments.brightness)
                writeInt(page.adjustments.contrast)
                string(page.annotations.encode())
                optional(page.paperSize) { string(it.encode()) }
            }
            out.items(session.originalPdfSources) { writeInt(index(it)) }
            out.optional(session.directPdfSource) { writeInt(index(it)) }
            out.items(session.directPdfPageIds) { writeLong(it.value) }
            out.optional(session.libraryDocument) {
                string(it.documentId)
                string(it.title)
                optional(it.folderId) { id -> string(id) }
            }
            out.optional(draft.ocr) { result ->
                items(result.pages) { page ->
                    writeInt(page.pageIndex)
                    string(page.text)
                    optional(page.error) { string(it.name) }
                    optional(page.actualScript) { string(it.name) }
                    optional(page.layout) { layout ->
                        writeInt(layout.imageWidthPx)
                        writeInt(layout.imageHeightPx)
                        writeInt(layout.rotationDegrees)
                        string(layout.placementMode.name)
                        items(layout.lines) { line(it) }
                        items(layout.blocks) { block ->
                            bounds(block.bounds)
                            items(block.lines) { line(it) }
                        }
                    }
                }
                optional(draft.script) { string(it.name) }
            }
        }
        return EncodedDraft(bytes.toByteArray(), sources.keys.toList())
    }

    fun decode(metadata: ByteArray, source: (index: Int, mime: String) -> DocumentResource): EditorDraft {
        require(metadata.size <= METADATA_LIMIT)
        return DataInputStream(ByteArrayInputStream(metadata)).use { input ->
            with(input) {
                require(readInt() == VERSION)
                val pages = items {
                    val id = DocumentPageId(readLong())
                    val asset = readInt()
                    val category = enumValueOf<DocumentSourceCategory>(string())
                    val mime = string()
                    DocumentPage(id, source(asset, mime), category,
                        mime, DocumentImageMetadata(optional { readLong() }, optional { readInt() }, optional { readInt() }),
                        enumValueOf<DocumentPageRotation>(string()), enumValueOf<DocumentFilter>(string()), optional { string() },
                        ManualImageAdjustments(readInt(), readInt()), AnnotationLayer.decode(string()),
                        optional { requireNotNull(DocumentPaperSize.decode(string())) })
                }
                require(pages.isNotEmpty())
                val originals = items { source(readInt(), "application/pdf") }
                val direct = optional { source(readInt(), "application/pdf") }
                val ids = items { DocumentPageId(readLong()) }
                val library = optional { LibraryDocumentReference(string(), string(), optional { string() }) }
                val session = DocumentSession(pages, direct, originals, ids, library)
                var script: OcrScript? = null
                val result = optional {
                    val recognized = items {
                        val page = readInt()
                        require(page in pages.indices)
                        val text = string()
                        val error = optional { enumValueOf<OcrPageError>(string()) }
                        val actual = optional { enumValueOf<OcrScript>(string()) }
                        val layout = optional {
                            val width = readInt()
                            val height = readInt()
                            val rotation = readInt()
                            val mode = enumValueOf<OcrTextPlacementMode>(string())
                            val lines = items { line() }
                            val blocks = items {
                                val box = bounds()
                                OcrTextBlock(items { line() }, box)
                            }
                            OcrPageLayout(width, height, rotation, lines, blocks, mode)
                        }
                        OcrPageResult(page, text, error, layout, actual)
                    }
                    require(recognized.map { it.pageIndex }.distinct().size == recognized.size)
                    script = optional { enumValueOf<OcrScript>(string()) }
                    OcrResult(recognized)
                }
                require(read() == -1)
                EditorDraft(session, result, script)
            }
        }
    }

    private fun DataOutputStream.line(value: OcrTextLine) {
        string(value.text)
        bounds(value.bounds)
        optional(value.confidence) { writeFloat(it) }
        items(value.elements) { string(it.text); bounds(it.bounds) }
    }
    private fun DataInputStream.line() = OcrTextLine(string(), bounds(), optional { readFloat() },
        items { OcrTextElement(string(), bounds()) })
    private fun DataOutputStream.bounds(box: OcrTextBounds?) = optional(box) {
        writeFloat(it.left); writeFloat(it.top); writeFloat(it.right); writeFloat(it.bottom)
    }
    private fun DataInputStream.bounds() = optional { OcrTextBounds(readFloat(), readFloat(), readFloat(), readFloat()) }

    private fun DataOutputStream.string(value: String) {
        require(value.length <= METADATA_LIMIT)
        val data = value.toByteArray(Charsets.UTF_8)
        writeInt(data.size)
        write(data)
    }
    private fun DataInputStream.string(): String {
        val size = readInt()
        require(size in 0..available())
        return ByteArray(size).also(::readFully).toString(Charsets.UTF_8)
    }
    private inline fun <T> DataOutputStream.items(values: List<T>, put: DataOutputStream.(T) -> Unit) {
        require(values.size <= ITEM_LIMIT)
        writeInt(values.size)
        values.forEach { put(it) }
    }
    private inline fun <T> DataInputStream.items(get: DataInputStream.() -> T): List<T> {
        val count = readInt()
        require(count in 0..minOf(ITEM_LIMIT, available()))
        return List(count) { get() }
    }
    private inline fun <T : Any> DataOutputStream.optional(value: T?, put: DataOutputStream.(T) -> Unit) {
        writeBoolean(value != null)
        if (value != null) put(value)
    }
    private inline fun <T> DataInputStream.optional(get: DataInputStream.() -> T): T? =
        when (readUnsignedByte()) { 0 -> null; 1 -> get(); else -> error("Invalid draft field") }
}
