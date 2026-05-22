package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.photomemory.core.db.entity.OcrTokenEntity

@Dao
interface OcrTokenDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(tokens: List<OcrTokenEntity>)

    @Query("SELECT DISTINCT photoId FROM ocr_tokens WHERE token IN (:tokens)")
    suspend fun getPhotoIdsWithAnyToken(tokens: List<String>): List<Long>

    @Query("""
        SELECT photoId, COUNT(*) AS hits FROM ocr_tokens
        WHERE token IN (:tokens)
        GROUP BY photoId
    """)
    suspend fun getTokenHitCounts(tokens: List<String>): List<TokenHitRow>

    @Query("SELECT DISTINCT token FROM ocr_tokens WHERE photoId = :photoId")
    suspend fun getTokensForPhoto(photoId: Long): List<String>

    @Query("DELETE FROM ocr_tokens WHERE photoId = :photoId")
    suspend fun deleteByPhotoId(photoId: Long)
}

data class TokenHitRow(val photoId: Long, val hits: Int)
