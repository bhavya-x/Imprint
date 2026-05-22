package com.photomemory.core.model

data class FaceCluster(
    val id: Long,
    val label: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val representativeFaceId: Long? = null,
    val faceCount: Int = 0,
) {
    val displayName: String
        get() = label?.takeIf { it.isNotBlank() } ?: "Person #$id"

    val isLabeled: Boolean
        get() = !label.isNullOrBlank()
}
