package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.photomemory.core.db.entity.PhotoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(photo: PhotoEntity): Long

    @Upsert
    suspend fun upsert(photo: PhotoEntity)

    @Upsert
    suspend fun upsertAll(photos: List<PhotoEntity>)

    @Update
    suspend fun update(photo: PhotoEntity)

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun getById(id: Long): PhotoEntity?

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE mediaStoreId = :mediaStoreId")
    suspend fun getByMediaStoreId(mediaStoreId: Long): PhotoEntity?

    @Query("SELECT id FROM photos WHERE isIndexed = 1")
    suspend fun getAllIndexedIds(): List<Long>

    @Query("""
        SELECT id FROM photos
        WHERE dateTaken >= :start AND dateTaken <= :end
        ORDER BY dateTaken DESC
    """)
    suspend fun getIdsByDateRange(start: Long, end: Long): List<Long>

    @Query("""
        SELECT id FROM photos
        WHERE albumName IS NOT NULL AND lower(albumName) LIKE '%screenshot%'
    """)
    suspend fun getScreenshotIds(): List<Long>

    @Query("SELECT * FROM photos ORDER BY dateTaken DESC LIMIT :limit OFFSET :offset")
    fun observeAll(limit: Int, offset: Int): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos ORDER BY dateTaken DESC")
    fun observeAll(): Flow<List<PhotoEntity>>

    @Query("SELECT COUNT(*) FROM photos")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM photos WHERE isIndexed = 1")
    fun observeIndexedCount(): Flow<Int>

    @Query("UPDATE photos SET isIndexed = 1, indexedAt = :now WHERE id = :id")
    suspend fun markIndexed(id: Long, now: Long)

    @Query("UPDATE photos SET thumbnailPath = :path WHERE id = :id")
    suspend fun updateThumbnailPath(id: Long, path: String)

    @Query("UPDATE photos SET hasFaces = :hasFaces WHERE id = :id")
    suspend fun updateHasFaces(id: Long, hasFaces: Boolean)

    @Query("UPDATE photos SET hasOcr = :hasOcr, ocrText = :text WHERE id = :id")
    suspend fun updateOcr(id: Long, hasOcr: Boolean, text: String?)

    @Query("UPDATE photos SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("""
        SELECT id FROM photos WHERE isIndexed = 1
        ORDER BY dateTaken DESC LIMIT 1
    """)
    suspend fun mostRecentlyTakenIndexedId(): Long?

    /**
     * Recency score in [0, 1] where 1 = today, decays exponentially with age in days.
     * Implemented as: exp(-ageDays / 30).
     */
    @Query("""
        SELECT 
            CASE WHEN dateTaken = 0 THEN 0
                 ELSE 1.0 / (1.0 + (:now - dateTaken) / (1000.0 * 60.0 * 60.0 * 24.0 * 30.0))
            END AS score
        FROM photos WHERE id = :id
    """)
    suspend fun getRecencyScore(id: Long, now: Long = System.currentTimeMillis()): Float?

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM photos")
    suspend fun deleteAll()
}
