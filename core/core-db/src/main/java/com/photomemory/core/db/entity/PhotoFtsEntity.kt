package com.photomemory.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

/**
 * Full-text search shadow table for OCR text.
 *
 * Room requires FTS4 entities to declare a `rowid` integer primary key. SQLite assigns it
 * automatically for new inserts. We mirror [PhotoEntity.id] into the [photoId] column so that
 * joins back to the main table are straightforward.
 */
@Fts4
@Entity(tableName = "photo_fts")
data class PhotoFtsEntity(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowid: Int = 0,
    val photoId: Long,
    val ocrText: String,
    val albumName: String?,
)
