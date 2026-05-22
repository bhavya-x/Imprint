package com.photomemory.core.model

/** Stored as String in the DB for forward-compatibility. */
enum class IndexingPhase {
    PENDING,
    METADATA,
    THUMBNAIL,
    FACE_DETECT,
    FACE_EMBED,
    OCR,
    CLIP_EMBED,
    COMPLETE,
    FAILED;

    val isTerminal: Boolean get() = this == COMPLETE || this == FAILED

    fun next(): IndexingPhase = when (this) {
        PENDING -> METADATA
        METADATA -> THUMBNAIL
        THUMBNAIL -> FACE_DETECT
        FACE_DETECT -> FACE_EMBED
        FACE_EMBED -> OCR
        OCR -> CLIP_EMBED
        CLIP_EMBED -> COMPLETE
        COMPLETE -> COMPLETE
        FAILED -> FAILED
    }
}

data class IndexingProgress(
    val total: Int,
    val completed: Int,
    val failed: Int,
    val byPhase: Map<IndexingPhase, Int>,
    val currentBatch: Int,
) {
    val pending: Int get() = (total - completed - failed).coerceAtLeast(0)
    val fraction: Float get() = if (total == 0) 0f else completed.toFloat() / total.toFloat()
}
