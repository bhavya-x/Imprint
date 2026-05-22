package com.photomemory.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.photomemory.core.model.Photo

@Entity(
    tableName = "photos",
    indices = [
        Index(value = ["mediaStoreId"], unique = true),
        Index(value = ["dateTaken"]),
        Index(value = ["dateAdded"]),
        Index(value = ["fileHash"]),
        Index(value = ["isIndexed"]),
    ],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    @ColumnInfo(defaultValue = "0") val isIndexed: Boolean = false,
    val indexedAt: Long? = null,
    val ocrText: String? = null,
    @ColumnInfo(defaultValue = "0") val hasOcr: Boolean = false,
    @ColumnInfo(defaultValue = "0") val hasFaces: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false,
) {
    fun toDomain(): Photo = Photo(
        id = id,
        mediaStoreId = mediaStoreId,
        uri = uri,
        dateTaken = dateTaken,
        dateAdded = dateAdded,
        latitude = latitude,
        longitude = longitude,
        width = width,
        height = height,
        orientation = orientation,
        mimeType = mimeType,
        albumName = albumName,
        fileHash = fileHash,
        thumbnailPath = thumbnailPath,
        isIndexed = isIndexed,
        indexedAt = indexedAt,
        ocrText = ocrText,
        hasOcr = hasOcr,
        hasFaces = hasFaces,
        isFavorite = isFavorite,
    )
}

fun Photo.toEntity(): PhotoEntity = PhotoEntity(
    id = id,
    mediaStoreId = mediaStoreId,
    uri = uri,
    dateTaken = dateTaken,
    dateAdded = dateAdded,
    latitude = latitude,
    longitude = longitude,
    width = width,
    height = height,
    orientation = orientation,
    mimeType = mimeType,
    albumName = albumName,
    fileHash = fileHash,
    thumbnailPath = thumbnailPath,
    isIndexed = isIndexed,
    indexedAt = indexedAt,
    ocrText = ocrText,
    hasOcr = hasOcr,
    hasFaces = hasFaces,
    isFavorite = isFavorite,
)
