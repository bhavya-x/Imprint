package com.photomemory.feature.indexing.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.photomemory.feature.indexing.IndexingPipeline
import com.photomemory.feature.indexing.IndexingPreferences
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Lightweight worker fired by a MediaStore ContentObserver. Processes only newly added photos.
 */
@HiltWorker
class IncrementalIndexingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val pipeline: IndexingPipeline,
    private val preferences: IndexingPreferences,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val last = preferences.lastIncrementalScan.first()
        pipeline.seedNewerThan(last)
        preferences.setLastIncrementalScan(System.currentTimeMillis())

        val outcome = pipeline.runNextBatch(BATCH_SIZE)
        return when {
            outcome.paused -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        const val WORK_NAME = "incremental-indexing"
        const val BATCH_SIZE = 3
    }
}
