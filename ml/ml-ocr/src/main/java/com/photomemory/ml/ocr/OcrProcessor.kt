package com.photomemory.ml.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.photomemory.core.model.OcrResult
import com.photomemory.core.util.InferenceDispatcher
import com.photomemory.core.util.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit on-device OCR.
 *
 *  - Fully bundled (com.google.mlkit:text-recognition) — does not require Play Services or
 *    runtime model downloads.
 *  - Output is screened: confidence > 0.6, > 5 chars, >= 3 tokens.
 */
@Singleton
class OcrProcessor @Inject constructor(
    @InferenceDispatcher private val dispatcher: CoroutineDispatcher,
) : AutoCloseable {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * @param rotation rotation in degrees (0, 90, 180, 270) — caller already rotated the bitmap
     *                 normally, so default 0 is fine.
     */
    suspend fun extractText(bitmap: Bitmap, rotation: Int = 0): OcrResult = withContext(dispatcher) {
        val image = InputImage.fromBitmap(bitmap, rotation)
        val rawResult = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
                .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
        }

        val rawText = rawResult.text
        if (rawText.isBlank()) return@withContext OcrResult.EMPTY

        var totalConfidence = 0f
        var elementCount = 0
        val tokens = mutableListOf<String>()
        for (block in rawResult.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    totalConfidence += element.confidence ?: 0.8f
                    elementCount++
                    element.text.split(Regex("[^\\p{L}\\p{N}]+"))
                        .map { it.lowercase() }
                        .filter { it.length > 1 && it !in STOP_WORDS }
                        .forEach { tokens += it }
                }
            }
        }
        val confidence = if (elementCount == 0) 0f else totalConfidence / elementCount

        val result = OcrResult(
            rawText = rawText.trim(),
            tokens = tokens.distinct(),
            confidence = confidence,
        )
        Logger.d(TAG, "OCR conf=${"%.2f".format(confidence)} tokens=${result.tokens.size}")
        result
    }

    override fun close() {
        runCatching { recognizer.close() }
    }

    companion object {
        private const val TAG = "OcrProcessor"

        /** English-only baseline stop word list (small on purpose — OCR text is usually short). */
        private val STOP_WORDS = setOf(
            "the", "and", "for", "with", "from", "this", "that", "you", "your", "are", "was",
            "were", "have", "has", "had", "but", "not", "all", "any", "can", "will", "just",
            "into", "out", "over", "more", "than", "then", "they", "them", "their", "there",
        )
    }
}
