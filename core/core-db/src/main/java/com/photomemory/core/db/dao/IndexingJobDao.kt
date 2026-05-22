package com.photomemory.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.photomemory.core.db.entity.IndexingJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface IndexingJobDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(job: IndexingJobEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(jobs: List<IndexingJobEntity>): List<Long>

    @Update
    suspend fun update(job: IndexingJobEntity)

    @Query("SELECT * FROM indexing_jobs WHERE id = :id")
    suspend fun getById(id: Long): IndexingJobEntity?

    @Query("SELECT * FROM indexing_jobs WHERE mediaStoreId = :mediaStoreId")
    suspend fun getByMediaStoreId(mediaStoreId: Long): IndexingJobEntity?

    /**
     * The work queue: jobs that are not terminal, ordered by priority desc then created asc.
     * We exclude jobs that have failed too many times so they don't block the queue.
     */
    @Query("""
        SELECT * FROM indexing_jobs
        WHERE phase NOT IN ('COMPLETE', 'FAILED')
          AND attempts < :maxAttempts
        ORDER BY priority DESC, createdAt ASC
        LIMIT :limit
    """)
    suspend fun getNextBatch(limit: Int, maxAttempts: Int = 5): List<IndexingJobEntity>

    @Query("SELECT COUNT(*) FROM indexing_jobs WHERE phase = 'COMPLETE'")
    fun observeCompletedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM indexing_jobs WHERE phase = 'FAILED'")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM indexing_jobs")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT phase, COUNT(*) as count FROM indexing_jobs GROUP BY phase")
    fun observePhaseBreakdown(): Flow<List<PhaseCountRow>>

    @Query("""
        UPDATE indexing_jobs
        SET phase = :phase, updatedAt = :now, attempts = attempts + :incAttempts, lastError = :error
        WHERE id = :id
    """)
    suspend fun updatePhase(
        id: Long,
        phase: String,
        now: Long = System.currentTimeMillis(),
        incAttempts: Int = 0,
        error: String? = null,
    )

    @Query("DELETE FROM indexing_jobs WHERE phase = 'COMPLETE'")
    suspend fun purgeCompleted()

    @Query("DELETE FROM indexing_jobs")
    suspend fun deleteAll()
}

data class PhaseCountRow(val phase: String, val count: Int)
