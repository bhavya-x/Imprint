package com.photomemory.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.photomemory.core.model.IndexingPhase

@Entity(
    tableName = "indexing_jobs",
    indices = [
        Index(value = ["mediaStoreId"], unique = true),
        Index(value = ["phase"]),
        Index(value = ["priority"]),
    ],
)
data class IndexingJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaStoreId: Long,
    /** Stored as IndexingPhase.name. */
    val phase: String,
    val priority: Int,
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun phaseEnum(): IndexingPhase = runCatching { IndexingPhase.valueOf(phase) }
        .getOrDefault(IndexingPhase.PENDING)
}
