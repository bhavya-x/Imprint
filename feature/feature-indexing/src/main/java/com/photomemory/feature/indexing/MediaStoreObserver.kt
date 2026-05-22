package com.photomemory.feature.indexing

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.photomemory.core.util.Logger
import com.photomemory.feature.indexing.workers.IndexingScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registers a single global observer on MediaStore.Images and triggers IncrementalIndexingWorker
 * whenever new images arrive. Designed to be installed during `Application.onCreate`.
 */
@Singleton
class MediaStoreObserver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scheduler: IndexingScheduler,
) {
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            Logger.d(TAG, "MediaStore change: $uri")
            scheduler.enqueueIncremental()
        }
    }

    fun register() {
        context.contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            /* notifyForDescendants */ true,
            observer,
        )
    }

    fun unregister() {
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }

    private companion object { const val TAG = "MediaStoreObserver" }
}
