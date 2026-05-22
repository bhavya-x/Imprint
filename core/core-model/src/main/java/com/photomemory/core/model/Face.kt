package com.photomemory.core.model

import kotlinx.serialization.Serializable

@Serializable
data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val area: Float get() = width * height

    /** Expand bounding box by [factor] (e.g. 0.20f for 20%). Result is clamped to [0, maxW/maxH]. */
    fun expanded(factor: Float, maxWidth: Float, maxHeight: Float): BoundingBox {
        val dx = width * factor / 2f
        val dy = height * factor / 2f
        return BoundingBox(
            left = (left - dx).coerceAtLeast(0f),
            top = (top - dy).coerceAtLeast(0f),
            right = (right + dx).coerceAtMost(maxWidth),
            bottom = (bottom + dy).coerceAtMost(maxHeight),
        )
    }
}

data class Face(
    val id: Long,
    val photoId: Long,
    val boundingBox: BoundingBox,
    val embeddingId: Long? = null,
    val clusterId: Long? = null,
    val detectionScore: Float,
    val cropPath: String? = null,
)

data class DetectedFace(
    val boundingBox: BoundingBox,
    val score: Float,
)
