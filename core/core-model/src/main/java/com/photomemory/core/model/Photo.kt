package com.photomemory.core.model

/**
 * Pure domain representation of a photo. UI/persistence layers map to/from this type.
 */
data class Photo(
    val id: Long,
    val mediaStoreId: Long,
    val uri: String,
    val dateTaken: Long,
    val dateAdded: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val width: Int,
    val height: Int,
    val orientation: Int,
    val mimeType: String,
    val albumName: String? = null,
    val fileHash: String,
    val thumbnailPath: String? = null,
    val isIndexed: Boolean = false,
    val indexedAt: Long? = null,
    val ocrText: String? = null,
    val hasOcr: Boolean = false,
    val hasFaces: Boolean = false,
    val isFavorite: Boolean = false,
) {
    val aspectRatio: Float
        get() = if (height == 0) 1f else width.toFloat() / height.toFloat()

    val isScreenshot: Boolean
        get() = albumName?.contains("screenshot", ignoreCase = true) == true
}
