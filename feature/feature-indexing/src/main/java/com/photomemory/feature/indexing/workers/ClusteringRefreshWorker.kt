package com.photomemory.feature.indexing.workers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.photomemory.core.util.Logger
import com.photomemory.ml.face.FaceClusteringEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ClusteringRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val clusteringEngine: FaceClusteringEngine,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val report = clusteringEngine.refresh()
        Logger.i("ClusteringRefreshWorker", "Refresh complete: $report")
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "clustering-refresh"
    }
}
