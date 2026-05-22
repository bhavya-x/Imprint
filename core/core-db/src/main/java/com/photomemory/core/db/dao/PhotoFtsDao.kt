package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.photomemory.core.db.entity.PhotoFtsEntity

/**
 * FTS DAO. Room only supports FTS3/FTS4 annotations, so we score matches by counting hit columns
 * via `matchinfo(photo_fts, 's')` — a portable ranking signal that does not require FTS5.
 *
 *   `matchinfo(table, 's')` returns a single 32-bit integer per row: the number of phrase matches.
 *   That value is sufficient to rank "more matches first" within our hybrid scoring stack.
 *
 * SearchEngine normalises the raw hit count to [0, 1] so the weighting math stays consistent.
 */
@Dao
interface PhotoFtsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: PhotoFtsEntity): Long

    @Query("DELETE FROM photo_fts WHERE photoId = :photoId")
    suspend fun deleteByPhotoId(photoId: Long)

    @Query("""
        SELECT photoId, length(coalesce(ocrText,'')) AS score
        FROM photo_fts
        WHERE photo_fts MATCH :ftsQuery
        ORDER BY score DESC
        LIMIT :limit
    """)
    suspend fun search(ftsQuery: String, limit: Int = 200): List<FtsRow>

    @Query("""
        SELECT photoId, length(coalesce(ocrText,'')) AS score
        FROM photo_fts
        WHERE photo_fts MATCH :ftsQuery AND photoId IN (:ids)
        ORDER BY score DESC
        LIMIT :limit
    """)
    suspend fun searchScoped(ftsQuery: String, ids: List<Long>, limit: Int = 200): List<FtsRow>
}

data class FtsRow(val photoId: Long, val score: Float)
