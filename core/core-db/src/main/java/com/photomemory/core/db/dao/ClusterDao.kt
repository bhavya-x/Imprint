package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.photomemory.core.db.entity.ClusterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ClusterDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(cluster: ClusterEntity): Long

    @Update
    suspend fun update(cluster: ClusterEntity)

    @Query("SELECT * FROM clusters WHERE id = :id")
    suspend fun getById(id: Long): ClusterEntity?

    @Query("SELECT * FROM clusters")
    suspend fun getAll(): List<ClusterEntity>

    @Query("SELECT * FROM clusters ORDER BY faceCount DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ClusterEntity>>

    @Query("SELECT * FROM clusters WHERE faceCount > 0 ORDER BY faceCount DESC")
    fun observeNonEmpty(): Flow<List<ClusterEntity>>

    @Query("SELECT * FROM clusters WHERE label IS NOT NULL AND label != ''")
    suspend fun getLabeled(): List<ClusterEntity>

    @Query("""
        SELECT * FROM clusters
        WHERE label IS NOT NULL AND lower(label) IN (:labelsLower)
    """)
    suspend fun findByLabels(labelsLower: List<String>): List<ClusterEntity>

    @Query("UPDATE clusters SET label = :label, updatedAt = :now WHERE id = :id")
    suspend fun setLabel(id: Long, label: String?, now: Long = System.currentTimeMillis())

    @Query("UPDATE clusters SET representativeFaceId = :faceId, updatedAt = :now WHERE id = :id")
    suspend fun setRepresentative(id: Long, faceId: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE clusters SET faceCount = :count, updatedAt = :now WHERE id = :id")
    suspend fun updateFaceCount(id: Long, count: Int, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM clusters WHERE id = :id")
    suspend fun deleteById(id: Long)
}
