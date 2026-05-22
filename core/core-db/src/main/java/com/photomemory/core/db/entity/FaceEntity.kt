package com.photomemory.core.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.photomemory.core.model.BoundingBox
import com.photomemory.core.model.Face
import kotlinx.serialization.json.Json

@Entity(
    tableName = "faces",
    indices = [
        Index(value = ["photoId"]),
        Index(value = ["clusterId"]),
        Index(value = ["embeddingId"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["id"],
            childColumns = ["photoId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ClusterEntity::class,
            parentColumns = ["id"],
            childColumns = ["clusterId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
)
data class FaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val photoId: Long,
    val boundingBoxJson: String,
    val embeddingId: Long? = null,
    val clusterId: Long? = null,
    val detectionScore: Float,
    val cropPath: String? = null,
) {
    fun toDomain(): Face {
        val box = Json.decodeFromString(BoundingBox.serializer(), boundingBoxJson)
        return Face(
            id = id,
            photoId = photoId,
            boundingBox = box,
            embeddingId = embeddingId,
            clusterId = clusterId,
            detectionScore = detectionScore,
            cropPath = cropPath,
        )
    }
}

fun BoundingBox.toJson(): String = Json.encodeToString(BoundingBox.serializer(), this)
