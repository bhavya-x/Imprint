package com.photomemory.core.model

data class SearchResult(
    val photoId: Long,
    val score: Float,
    val clipScore: Float = 0f,
    val ocrScore: Float = 0f,
    val faceScore: Float = 0f,
    val recencyScore: Float = 0f,
    val photo: Photo? = null,
)

/** Tunable hybrid scoring weights — non-recompilation knob via DataStore. */
data class SearchWeights(
    val clip: Float = 0.45f,
    val ocr: Float = 0.25f,
    val face: Float = 0.20f,
    val recency: Float = 0.10f,
) {
    init {
        // soft guard: the four weights should sum to ~1.0; not required for correctness.
    }

    companion object {
        val DEFAULT = SearchWeights()
    }
}
