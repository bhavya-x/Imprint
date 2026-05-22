package com.photomemory.feature.indexing.workers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.photomemory.feature.indexing.IndexingPipeline
import com.photomemory.feature.indexing.IndexingPipeline.Companion.CLUSTER_REFRESH_AFTER_FACES
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Full-library indexing worker.
 *
 *  - Runs as a foreground service (data sync) so the OS keeps it alive across long inference runs.
 *  - Honors a battery-not-low constraint at enqueue time.
 *  - On each invocation, drains a batch then schedules itself again if work remains.
 */
@HiltWorker
class InitialIndexingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val pipeline: IndexingPipeline,
    private val scheduler: IndexingScheduler,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = buildForegroundInfo()

    override suspend fun doWork(): Result {
        runCatching { setForeground(buildForegroundInfo()) }

        pipeline.seedJobs()
        val outcome = pipeline.runNextBatch(BATCH_SIZE)

        if (outcome.newFaces >= CLUSTER_REFRESH_AFTER_FACES) {
            scheduler.scheduleClusterRefresh()
        }

        return when {
            outcome.paused -> Result.retry()
            outcome.processed == 0 -> Result.success()
            else -> {
                scheduler.scheduleNextInitialBatch()
                Result.success()
            }
        }
    }

    private fun buildForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            mgr.getNotificationChannel(CHANNEL_ID) == null
        ) {
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Indexing", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notif: Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("PhotoMemory")
            .setContentText("Indexing your gallery on-device…")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ForegroundInfo(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notif)
        }
    }

    companion object {
        const val WORK_NAME = "initial-indexing"
        const val CHANNEL_ID = "indexing-channel"
        const val NOTIFICATION_ID = 1001
        const val BATCH_SIZE = 8
    }
}
