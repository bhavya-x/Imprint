package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.photomemory.core.db.entity.FaceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FaceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(face: FaceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(faces: List<FaceEntity>): List<Long>

    @Update
    suspend fun update(face: FaceEntity)

    @Query("SELECT * FROM faces WHERE id = :id")
    suspend fun getById(id: Long): FaceEntity?

    @Query("SELECT * FROM faces WHERE photoId = :photoId")
    suspend fun getByPhotoId(photoId: Long): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE photoId = :photoId AND embeddingId IS NULL")
    suspend fun getUnembeddedForPhoto(photoId: Long): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE clusterId = :clusterId")
    suspend fun getByClusterId(clusterId: Long): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE clusterId = :clusterId LIMIT :limit")
    suspend fun getByClusterIdLimited(clusterId: Long, limit: Int): List<FaceEntity>

    @Query("SELECT * FROM faces WHERE clusterId = :clusterId")
    fun observeByClusterId(clusterId: Long): Flow<List<FaceEntity>>

    @Query("SELECT DISTINCT photoId FROM faces WHERE clusterId IN (:clusterIds)")
    suspend fun getPhotoIdsByClusterIds(clusterIds: List<Long>): List<Long>

    @Query("""
        SELECT photoId, MAX(detectionScore) AS score
        FROM faces
        WHERE photoId IN (:photoIds) AND clusterId IN (:clusterIds)
        GROUP BY photoId
    """)
    suspend fun getConfidenceScoresRaw(photoIds: List<Long>, clusterIds: List<Long>): List<PhotoScoreRow>

    suspend fun getConfidenceScoresByPhotoAndCluster(
        photoIds: List<Long>,
        clusterIds: List<Long>,
    ): Map<Long, Float> {
        if (photoIds.isEmpty() || clusterIds.isEmpty()) return emptyMap()
        return getConfidenceScoresRaw(photoIds, clusterIds).associate { it.photoId to it.score }
    }

    @Query("UPDATE faces SET embeddingId = :embeddingId WHERE id = :faceId")
    suspend fun setEmbeddingId(faceId: Long, embeddingId: Long)

    @Query("UPDATE faces SET clusterId = :clusterId WHERE id = :faceId")
    suspend fun setClusterId(faceId: Long, clusterId: Long)

    @Query("UPDATE faces SET cropPath = :path WHERE id = :faceId")
    suspend fun setCropPath(faceId: Long, path: String)

    @Query("UPDATE faces SET clusterId = :newClusterId WHERE clusterId = :oldClusterId")
    suspend fun reassignCluster(oldClusterId: Long, newClusterId: Long)

    @Query("SELECT COUNT(*) FROM faces")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM faces WHERE embeddingId IS NOT NULL")
    fun observeEmbeddedCount(): Flow<Int>

    @Query("DELETE FROM faces WHERE photoId = :photoId")
    suspend fun deleteByPhotoId(photoId: Long)
}

data class PhotoScoreRow(val photoId: Long, val score: Float)
