package org.synapseworks.pageharbor.document.searchablepdf

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.synapseworks.pageharbor.document.PageExportFailureException
import org.synapseworks.pageharbor.document.PageExportResult
import org.synapseworks.pageharbor.document.PdfJpegResources
import org.synapseworks.pageharbor.ocr.OcrPageResult

/** Creates a local PDF with scanned JPEG pages and an optional invisible OCR text layer. */
interface SearchablePdfGenerator {
    /**
     * Generates only at [SearchablePdfRequest.outputFile]. The caller owns that temporary file
     * after success; this generator deletes it after failure or cancellation.
     */
    suspend fun generate(request: SearchablePdfRequest): SearchablePdfGenerationResult
}

/**
 * Engine-neutral input for one page in its required output order.
 *
 * The caller owns the source and supplies a fresh JPEG stream for this one generation. No URI,
 * file path, scanner type, or PDF-library type crosses the boundary.
 */
data class SearchablePdfPage(
    val openJpegStream: () -> InputStream,
    val ocrResult: OcrPageResult? = null,
    val paperSize: PdfPageSize? = null,
)

/** A caller-provided, private temporary destination and its ordered local page sources. */
data class SearchablePdfRequest(
    val pages: List<SearchablePdfPage>,
    val outputFile: File,
    /** Optional private directory for PdfBox scratch data; defaults to the app cache. */
    val scratchDirectory: File? = null,
    /** Use standard invisible glyphs for readers that skip the default blank Type 3 text layer. */
    val standardInvisibleGlyphs: Boolean = false,
    /** Share-Safe verifies a closed PDF structure that excludes marked content and structure trees. */
    val includeReadingTags: Boolean = true,
    /** Explicit opt-in. Share-Safe and redaction attest exact raw DCT streams. */
    val packJpegResources: Boolean = false,
)

sealed interface SearchablePdfGenerationResult {
    data class Success(
        val pageCount: Int,
        val textLayerPageCount: Int,
    ) : SearchablePdfGenerationResult

    data class Failure(val reason: SearchablePdfGenerationError) : SearchablePdfGenerationResult
}

/** Safe failure categories that deliberately exclude document content, paths, and exception text. */
enum class SearchablePdfGenerationError {
    EMPTY_REQUEST,
    OUTPUT_UNAVAILABLE,
    PAGE_IMAGE_UNREADABLE,
    PAGE_IMAGE_TOO_LARGE,
    GENERATION_FAILED,
}

/**
 * PdfBox-Android implementation. It embeds JPEG streams directly rather than decoding/reencoding
 * page backgrounds, and subsets a PDF-native invisible font to the document's Unicode text.
 */
class PdfBoxSearchablePdfGenerator(context: Context) : SearchablePdfGenerator {
    private val applicationContext: Context = context.applicationContext ?: context

    override suspend fun generate(request: SearchablePdfRequest): SearchablePdfGenerationResult =
        withContext(Dispatchers.IO) {
            if (request.pages.isEmpty()) {
                cleanupOutput(request.outputFile)
                return@withContext SearchablePdfGenerationResult.Failure(
                    SearchablePdfGenerationError.EMPTY_REQUEST,
                )
            }
            if (request.outputFile.isDirectory || request.outputFile.parentFile?.isDirectory == false) {
                cleanupOutput(request.outputFile)
                return@withContext SearchablePdfGenerationResult.Failure(
                    SearchablePdfGenerationError.OUTPUT_UNAVAILABLE,
                )
            }

            var pageImageFailure: SearchablePdfGenerationError? = null
            try {
                coroutineContext.ensureActive()
                PDFBoxResourceLoader.init(applicationContext)
                var textLayerPageCount = 0
                val scratchDirectory = request.scratchDirectory ?: applicationContext.cacheDir
                if (!scratchDirectory.isDirectory) {
                    cleanupOutput(request.outputFile)
                    return@withContext SearchablePdfGenerationResult.Failure(
                        SearchablePdfGenerationError.OUTPUT_UNAVAILABLE,
                    )
                }
                val memoryUsage = MemoryUsageSetting
                    .setupMixed(SEARCHABLE_PDF_MAX_MAIN_MEMORY_BYTES)
                    .setTempDir(scratchDirectory)
                PDDocument(memoryUsage).use { document ->
                    val fontSet = InvisibleUnicodePdfFontSet(
                        document = document,
                        standardInvisibleGlyphs = request.standardInvisibleGlyphs,
                        texts = request.pages.asSequence().flatMap { page ->
                            page.ocrResult?.layout?.lines.orEmpty().asSequence().map { it.text }
                        },
                    )
                    val readingTags = if (request.includeReadingTags &&
                        request.pages.any { it.ocrResult?.layout?.lines?.isNotEmpty() == true }
                    ) {
                        SearchablePdfReadingTags()
                    } else null
                    val job = coroutineContext
                    val images = if (request.packJpegResources) {
                        PdfJpegResources(document) { job.ensureActive() }
                    } else null
                    request.pages.forEach { page ->
                        try {
                            coroutineContext.ensureActive()
                            val jpeg = page.openJpegStream().use { input ->
                                JPEGFactory.createFromStream(document, input)
                            }
                            val image = images?.select(jpeg) ?: jpeg
                            val pageSize = page.paperSize ?: PdfPageSize(
                                widthPoints = image.width.toFloat(),
                                heightPoints = image.height.toFloat(),
                            )
                            val pdfPage = PDPage(PDRectangle(pageSize.widthPoints, pageSize.heightPoints))
                            document.addPage(pdfPage)
                            PDPageContentStream(document, pdfPage).use { content ->
                                if (readingTags != null) {
                                    // Keep the scan and its text in one logical page region. A scanned
                                    // diagram or photograph can carry meaning beyond recognized words.
                                    content.appendRawCommands("/Div << /MCID 0 >> BDC\n")
                                }
                                content.drawImage(image, 0f, 0f, pageSize.widthPoints, pageSize.heightPoints)
                                if (writeTextLayer(content, fontSet, page.ocrResult, pageSize)) {
                                    textLayerPageCount++
                                }
                                if (readingTags != null) {
                                    content.endMarkedContent()
                                    readingTags.addPage(pdfPage)
                                }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: PageExportFailureException) {
                            pageImageFailure = when (error.result) {
                                PageExportResult.SourceTooLarge ->
                                    SearchablePdfGenerationError.PAGE_IMAGE_TOO_LARGE

                                else -> SearchablePdfGenerationError.PAGE_IMAGE_UNREADABLE
                            }
                            throw PageImageException
                        } catch (_: Exception) {
                            pageImageFailure = SearchablePdfGenerationError.PAGE_IMAGE_UNREADABLE
                            throw PageImageException
                        }
                    }
                    coroutineContext.ensureActive()
                    if (textLayerPageCount > 0) readingTags?.attach(document)
                    request.outputFile.outputStream().use(document::save)
                    // PdfBox owns the save stream lifecycle. Reopen only to fsync the completed
                    // file after every PDF object and stream has been closed.
                    FileOutputStream(request.outputFile, true).use { output ->
                        output.fd.sync()
                    }
                }
                SearchablePdfGenerationResult.Success(
                    pageCount = request.pages.size,
                    textLayerPageCount = textLayerPageCount,
                )
            } catch (error: CancellationException) {
                cleanupOutput(request.outputFile)
                throw error
            } catch (_: SecurityException) {
                cleanupOutput(request.outputFile)
                SearchablePdfGenerationResult.Failure(
                    pageImageFailure ?: SearchablePdfGenerationError.OUTPUT_UNAVAILABLE,
                )
            } catch (_: Exception) {
                cleanupOutput(request.outputFile)
                SearchablePdfGenerationResult.Failure(
                    pageImageFailure ?: SearchablePdfGenerationError.GENERATION_FAILED,
                )
            }
        }

    /** Only delete files; a malformed request must never turn a directory into a cleanup target. */
    private fun cleanupOutput(outputFile: File) {
        if (outputFile.isFile) outputFile.delete()
    }

    private fun writeTextLayer(
        content: PDPageContentStream,
        fontSet: InvisibleUnicodePdfFontSet,
        ocrResult: OcrPageResult?,
        pageSize: PdfPageSize,
    ): Boolean {
        val layout = ocrResult?.layout ?: return false
        if (ocrResult.error != null || layout.rotationDegrees != 0) return false

        var wroteText = false
        layout.lines.forEach { line ->
            if (line.text.isBlank()) return@forEach
            val mappedBounds = mapOcrBoundsToPdf(
                bounds = line.bounds ?: return@forEach,
                sourceWidthPx = layout.imageWidthPx,
                sourceHeightPx = layout.imageHeightPx,
                pageSize = pageSize,
            ) ?: return@forEach
            val fontSize = mappedBounds.top - mappedBounds.bottom
            if (fontSize <= 0f) return@forEach
            val runs = fontSet.encode(line.text)
            val totalCodePoints = runs.sumOf(InvisibleUnicodeTextRun::codePointCount)
            if (totalCodePoints == 0) return@forEach
            var horizontalOffset = 0f
            runs.forEach { run ->
                val runWidth = (mappedBounds.right - mappedBounds.left) *
                    run.codePointCount / totalCodePoints
                val unscaledWidth = run.codePointCount * fontSize
                content.beginText()
                content.setRenderingMode(RenderingMode.NEITHER)
                content.setFont(run.font, fontSize)
                content.setHorizontalScaling(runWidth / unscaledWidth * 100f)
                content.newLineAtOffset(mappedBounds.left + horizontalOffset, mappedBounds.bottom)
                content.appendRawCommands("${run.encodedBytes.toPdfHexString()} Tj\n")
                content.endText()
                horizontalOffset += runWidth
            }
            wroteText = true
        }
        return wroteText
    }

    private data object PageImageException : Exception()

}

private const val SEARCHABLE_PDF_MAX_MAIN_MEMORY_BYTES = 8L * 1_024L * 1_024L
