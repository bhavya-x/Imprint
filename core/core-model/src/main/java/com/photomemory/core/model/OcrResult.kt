package com.photomemory.core.model

data class OcrResult(
    val rawText: String,
    val tokens: List<String>,
    val confidence: Float,
) {
    val isUseful: Boolean
        get() = confidence > 0.6f && rawText.length > 5 && tokens.size >= 3

    companion object {
        val EMPTY = OcrResult(rawText = "", tokens = emptyList(), confidence = 0f)
    }
}
