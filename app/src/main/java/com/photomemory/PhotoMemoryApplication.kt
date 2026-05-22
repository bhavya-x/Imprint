package com.photomemory

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.photomemory.core.db.vec.SqliteVecBootstrap
import com.photomemory.core.util.Logger
import com.photomemory.feature.indexing.MediaStoreObserver
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PhotoMemoryApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var mediaStoreObserver: MediaStoreObserver

    override fun onCreate() {
        super.onCreate()
        // Load sqlite-vec native lib FIRST so Room's first open can register the extension.
        runCatching { SqliteVecBootstrap.loadNativeLibrary() }
            .onFailure { Logger.e(TAG, "sqlite-vec init failed; vector search disabled", it) }

        mediaStoreObserver.register()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    private companion object { const val TAG = "PhotoMemoryApp" }
}
