package org.synapseworks.pageharbor.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognizer
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import org.synapseworks.pageharbor.document.session.imageConstraintViolation

internal sealed interface MlKitPageRecognitionResult {
    data class Success(
        val text: String,
        val layout: OcrPageLayout,
    ) : MlKitPageRecognitionResult

    data object ImageUnreadable : MlKitPageRecognitionResult
    data object RecognitionFailed : MlKitPageRecognitionResult
}

/** Shared bitmap/decode/layout pipeline for bundled Latin and optional script recognizers. */
internal object MlKitTextRecognitionPipeline {
    fun recognize(
        recognizer: TextRecognizer,
        page: OcrPage,
        recoverTableCells: Boolean,
        ensureActive: () -> Unit = {},
    ): MlKitPageRecognitionResult {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val bitmap = decodeBoundedBitmap(page, bounds) ?: return MlKitPageRecognitionResult.ImageUnreadable
        return try {
            val original = recognizeBitmap(recognizer, bitmap, page.rotationDegrees, recoverTableCells)
            // Exclude non-Latin scripts and callers requesting raw cells (including redaction).
            if (!recoverTableCells || page.rotationDegrees != 0 ||
                original !is MlKitPageRecognitionResult.Success || original.layout.lines.size > 2
            ) return original
            val checkActive = {
                if (Thread.currentThread().isInterrupted) throw CancellationException()
                ensureActive()
            }
            checkActive()
            val runtime = Runtime.getRuntime()
            val available = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
            if (bounds.outMimeType != "image/jpeg") return original
            val target = AdaptiveOcr.target(bounds.outWidth, bounds.outHeight, page.imageMetadata.sourceByteCount)
                ?: return original
            if (!AdaptiveOcr.canRetry(runtime.maxMemory(), available, target.first.toLong() * target.second)) return original
            try {
                val missing = AdaptiveOcr.hasMissingInk(original.layout) { y, row ->
                    checkActive()
                    bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
                }
                if (!missing) return original
                // The first task has relinquished its pixels. Keep only the recognized
                // geometry and release the page before allocating the detailed retry.
                bitmap.recycle()
                val detailed = decodeStrips(page, bounds, target, checkActive) ?: return original
                val alternate = try {
                    readCleaned(recognizer, detailed, checkActive)
                } finally {
                    detailed.recycle()
                }
                checkActive()
                if (alternate is MlKitPageRecognitionResult.Success &&
                    AdaptiveOcr.accept(original.layout, alternate.layout, alternate.text)
                ) alternate else original
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                original
            } catch (_: Exception) {
                original
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** Owns the detailed decode exclusively. The source stream and borrowed bitmaps stay untouched. */
    private fun readCleaned(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        ensureActive: () -> Unit,
    ): MlKitPageRecognitionResult {
        val width = bitmap.width
        cleanPrivateOcrRows(
            width, bitmap.height,
            readRow = { y, row -> bitmap.getPixels(row, 0, width, 0, y, width, 1) },
            writeRow = { y, row -> bitmap.setPixels(row, 0, width, 0, y, width, 1) },
            ensureActive = ensureActive,
        )
        return recognizeBitmap(recognizer, bitmap, 0, recoverTableCells = false)
    }

    /** The caller owns the bounded input until the synchronous recognition completes. */
    fun recognizeBitmap(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        rotationDegrees: Int,
        recoverTableCells: Boolean,
    ): MlKitPageRecognitionResult {
        if (OcrBitmapDecodePolicy.calculateInSampleSize(bitmap.width, bitmap.height) != 1) {
            return MlKitPageRecognitionResult.ImageUnreadable
        }
        return try {
            val result = readText(recognizer, bitmap, rotationDegrees)
            val swapsDimensions = rotationDegrees == 90 || rotationDegrees == 270
            val layoutBlocks = result.textBlocks.map { block ->
                OcrTextBlock(
                    lines = block.lines.map { it.toOcrLine() },
                    bounds = block.boundingBox.toOcrTextBounds(),
                )
            }
            // A short isolated digit often has an unreliable angle. Use text lines with
            // enough horizontal extent when computing the page slope for row grouping.
            val lineAngles = result.textBlocks.asSequence().flatMap { it.lines.asSequence() }
                .filter { line -> line.boundingBox?.let { it.width() >= 2 * it.height() && it.height() > 0 } == true }
                .map { it.angle }
                .filter(Float::isFinite)
                .sorted()
                .toList()
            val tableRecovery = if (recoverTableCells && rotationDegrees == 0) {
                OcrTableCellRecovery(bitmap.width, bitmap.height) { bounds, height, target ->
                    readCrop(recognizer, bitmap, bounds, height, target)
                }
            } else null
            val resolved = OcrReadingOrderResolver.resolve(
                OcrPageLayout(
                    imageWidthPx = if (swapsDimensions) bitmap.height else bitmap.width,
                    imageHeightPx = if (swapsDimensions) bitmap.width else bitmap.height,
                    rotationDegrees = 0,
                    lines = layoutBlocks.flatMap { it.lines },
                    blocks = layoutBlocks,
                ),
                angleDegrees = lineAngles.getOrElse(lineAngles.size / 2) { 0f },
                tableRecovery = tableRecovery,
            )
            MlKitPageRecognitionResult.Success(
                text = resolved.canonicalText,
                layout = resolved.layout,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            MlKitPageRecognitionResult.RecognitionFailed
        }
    }

    // ML Kit borrows the bitmap until its task finishes. An interrupted wait must not
    // cause the owner's finally block to recycle an in-flight bitmap.
    private fun readText(recognizer: TextRecognizer, bitmap: Bitmap, rotation: Int): Text {
        if (Thread.currentThread().isInterrupted) throw CancellationException()
        val task = recognizer.process(InputImage.fromBitmap(bitmap, rotation))
        try {
            return Tasks.await(task)
        } catch (e: InterruptedException) {
            while (!task.isComplete) {
                try {
                    Tasks.await(task)
                } catch (_: Exception) {
                    // A second interruption or a failed task still leaves cancellation authoritative.
                }
            }
            Thread.currentThread().interrupt()
            throw CancellationException().apply { initCause(e) }
        }
    }

    private fun readCrop(
        recognizer: TextRecognizer,
        bitmap: Bitmap,
        bounds: OcrTextBounds,
        textHeight: Float,
        targetHeight: Int,
    ): OcrTextLine? {
        val source = Rect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
        val width = (source.width() * targetHeight / textHeight).toInt()
        val height = (source.height() * targetHeight / textHeight).toInt()
        if (width !in 1..1024 || height !in 1..1024 || width * height > 262_144) return null
        return try {
            val crop = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(crop).drawBitmap(bitmap, source, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                val result = readText(recognizer, crop, 0)
                val line = result.textBlocks.singleOrNull()?.lines?.singleOrNull() ?: return null
                val scaleX = source.width().toFloat() / width
                val scaleY = source.height().toFloat() / height
                line.toOcrLine { box ->
                    OcrTextBounds(
                        source.left + box.left * scaleX,
                        source.top + box.top * scaleY,
                        source.left + box.right * scaleX,
                        source.top + box.bottom * scaleY,
                    )
                }
            } finally {
                crop.recycle()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw error
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun Text.Line.toOcrLine(mapBounds: (OcrTextBounds) -> OcrTextBounds = { it }) = OcrTextLine(
        text = text,
        bounds = boundingBox.toOcrTextBounds()?.let(mapBounds),
        elements = elements.map { element ->
            OcrTextElement(element.text, element.boundingBox.toOcrTextBounds()?.let(mapBounds))
        },
    )

    private fun android.graphics.Rect?.toOcrTextBounds(): OcrTextBounds? = this?.let { bounds ->
        OcrTextBounds(
            left = bounds.left.toFloat(),
            top = bounds.top.toFloat(),
            right = bounds.right.toFloat(),
            bottom = bounds.bottom.toFloat(),
        )
    }

    /** Reduce one strip at a time. Recognize the whole assembled page exactly once. */
    @Suppress("DEPRECATION")
    private fun decodeStrips(
        page: OcrPage,
        bounds: BitmapFactory.Options,
        target: Pair<Int, Int>,
        ensureActive: () -> Unit = {},
    ): Bitmap? {
        val stripWidth = AdaptiveOcr.stripWidth(bounds.outWidth, target) ?: return null
        val stripHeight = OcrBitmapDecodePolicy.STRIP_HEIGHT
        var owned: Bitmap? = null
        return try {
            page.openJpegStream().use { source ->
                val decoder = BitmapRegionDecoder.newInstance(source, false) ?: return null
                try {
                    val width = bounds.outWidth
                    val height = bounds.outHeight
                    if (decoder.width != width || decoder.height != height) return null
                    val bitmap = Bitmap.createBitmap(target.first, target.second, Bitmap.Config.ARGB_8888)
                    owned = bitmap
                    val canvas = Canvas(bitmap)
                    try {
                        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                        for (top in 0 until height step stripHeight) {
                            val bottom = minOf(top + stripHeight, height)
                            for (left in 0 until width step stripWidth) {
                                ensureActive()
                                if (Thread.currentThread().isInterrupted) throw CancellationException()
                                val right = minOf(left + stripWidth, width)
                                val strip = decoder.decodeRegion(Rect(left, top, right, bottom), null) ?: return null
                                try {
                                    val dest = Rect(
                                        left * bitmap.width / width, top * bitmap.height / height,
                                        right * bitmap.width / width, bottom * bitmap.height / height,
                                    )
                                    canvas.drawBitmap(strip, null, dest, paint)
                                } finally {
                                    strip.recycle()
                                }
                            }
                        }
                    } finally {
                        // A software canvas can retain the page's native pixels even
                        // after recycle(). Detach before returning or falling back.
                        canvas.setBitmap(null)
                    }
                    bitmap
                } finally {
                    decoder.recycle()
                }
            }.also { owned = null }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } finally {
            owned?.recycle()
        }
    }

    /** Two-pass bounded decode shared by every script; source streams are always closed. */
    private fun decodeBoundedBitmap(page: OcrPage, bounds: BitmapFactory.Options): Bitmap? {
        if (org.synapseworks.pageharbor.document.session.DEFAULT_DOCUMENT_SOURCE_LIMITS.imageConstraintViolation(page.imageMetadata) != null) {
            return null
        }
        try {
            page.openJpegStream().use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }

        if (
            org.synapseworks.pageharbor.document.session.DEFAULT_DOCUMENT_SOURCE_LIMITS.imageConstraintViolation(
                page.imageMetadata.copy(width = bounds.outWidth, height = bounds.outHeight),
            ) != null
        ) {
            return null
        }

        val sampleSize = OcrBitmapDecodePolicy.calculateInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
        ) ?: return null
        if (sampleSize == 2 && bounds.outMimeType == "image/jpeg") {
            val target = OcrBitmapDecodePolicy.regionalTarget(
                bounds.outWidth, bounds.outHeight, page.imageMetadata.sourceByteCount, Runtime.getRuntime().maxMemory(),
            )
            if (target != null) decodeStrips(page, bounds, target)?.let { return it }
        }
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return try {
            page.openJpegStream().use { stream ->
                try {
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                } catch (_: OutOfMemoryError) {
                    null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
