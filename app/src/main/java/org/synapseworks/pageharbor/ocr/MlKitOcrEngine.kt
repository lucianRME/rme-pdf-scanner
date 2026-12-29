package org.synapseworks.pageharbor.ocr

import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * On-device OCR implementation backed by ML Kit's bundled Latin recognizer.
 *
 * This synchronous adapter must be called off the main thread, as required by [OcrEngine]. It
 * opens and processes exactly one session page at a time. ML Kit types and failures remain inside
 * this class; callers receive only RME PDF Scanner's in-memory OCR models.
 */
class MlKitOcrEngine(private val recoverTableCells: Boolean = true) : OcrEngine {
    override fun recognize(pages: List<OcrPage>): OcrResult {
        val recognizer = try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        } catch (_: Exception) {
            return OcrResult(
                pages = pages.mapIndexed { pageIndex, _ ->
                    OcrPageResult(
                        pageIndex = pageIndex,
                        text = "",
                        error = OcrPageError.RECOGNITION_FAILED,
                    )
                },
            )
        }

        return try {
            OcrResult(
                pages = pages.mapIndexed { pageIndex, page ->
                    recognizePage(recognizer, pageIndex, page)
                },
            )
        } finally {
            recognizer.close()
        }
    }

    /** Already oriented and sampled by the camera tool. No intermediate JPEG or second decode. */
    internal fun recognizeUpright(bitmap: android.graphics.Bitmap): OcrPageResult? {
        val recognizer = try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        } catch (_: Exception) {
            return null
        }
        return try {
            val result = MlKitTextRecognitionPipeline.recognizeBitmap(recognizer, bitmap, 0, recoverTableCells)
            pageResult(0, result).takeIf { it.error == null }
        } finally {
            recognizer.close()
        }
    }

    private fun recognizePage(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        pageIndex: Int,
        page: OcrPage,
    ): OcrPageResult {
        return pageResult(pageIndex, MlKitTextRecognitionPipeline.recognize(recognizer, page, recoverTableCells))
    }

    private fun pageResult(pageIndex: Int, result: MlKitPageRecognitionResult): OcrPageResult {
        return when (result) {
            MlKitPageRecognitionResult.ImageUnreadable -> OcrPageResult(
                pageIndex = pageIndex,
                text = "",
                error = OcrPageError.IMAGE_UNREADABLE,
            )
            MlKitPageRecognitionResult.RecognitionFailed -> OcrPageResult(
                pageIndex = pageIndex,
                text = "",
                error = OcrPageError.RECOGNITION_FAILED,
            )
            is MlKitPageRecognitionResult.Success -> OcrPageResult(
                pageIndex = pageIndex,
                text = result.text,
                layout = result.layout,
                actualScript = OcrScript.LATIN,
            )
        }
    }
}
