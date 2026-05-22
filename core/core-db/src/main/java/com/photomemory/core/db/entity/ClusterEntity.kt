package com.photomemory.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.photomemory.core.model.FaceCluster

@Entity(tableName = "clusters")
data class ClusterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val representativeFaceId: Long? = null,
    @ColumnInfo(defaultValue = "0") val faceCount: Int = 0,
) {
    fun toDomain(): FaceCluster = FaceCluster(
        id = id,
        label = label,
        createdAt = createdAt,
        updatedAt = updatedAt,
        representativeFaceId = representativeFaceId,
        faceCount = faceCount,
    )
}
