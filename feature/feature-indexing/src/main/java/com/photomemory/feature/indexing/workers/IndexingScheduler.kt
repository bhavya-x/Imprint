package com.photomemory.feature.indexing.workers

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.photomemory.core.util.IoDispatcher
import com.photomemory.feature.indexing.IndexingPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single place that knows how to enqueue indexing work — workers, app start, and the observer
 * all go through this so constraints stay consistent.
 */
@Singleton
class IndexingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: IndexingPreferences,
    @IoDispatcher @Suppress("unused") private val ioDispatcher: CoroutineDispatcher,
) {

    private val workManager get() = WorkManager.getInstance(context)

    fun ensureInitial() {
        val requireCharging = runBlocking { preferences.requireCharging.first() }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .apply { if (requireCharging) setRequiresCharging(true) }
            .build()

        val req = OneTimeWorkRequestBuilder<InitialIndexingWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniqueWork(
            InitialIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.KEEP,
            req,
        )
    }

    /** Schedule the next batch of initial indexing (replaces the current request). */
    fun scheduleNextInitialBatch() {
        val requireCharging = runBlocking { preferences.requireCharging.first() }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .apply { if (requireCharging) setRequiresCharging(true) }
            .build()

        val req = OneTimeWorkRequestBuilder<InitialIndexingWorker>()
            .setConstraints(constraints)
            .setInitialDelay(1, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniqueWork(
            InitialIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            req,
        )
    }

    fun enqueueIncremental() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .build()
        val req = OneTimeWorkRequestBuilder<IncrementalIndexingWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniqueWork(
            IncrementalIndexingWorker.WORK_NAME,
            ExistingWorkPolicy.KEEP,
            req,
        )
    }

    fun scheduleClusterRefresh() {
        val req = OneTimeWorkRequestBuilder<ClusteringRefreshWorker>()
            .setInitialDelay(30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            ClusteringRefreshWorker.WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            req,
        )
    }

    fun cancelAll() {
        workManager.cancelUniqueWork(InitialIndexingWorker.WORK_NAME)
        workManager.cancelUniqueWork(IncrementalIndexingWorker.WORK_NAME)
        workManager.cancelUniqueWork(ClusteringRefreshWorker.WORK_NAME)
    }
}
