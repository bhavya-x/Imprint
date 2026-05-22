package com.photomemory.ml.face

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector as MpFaceDetector
import com.google.mediapipe.tasks.vision.facedetector.FaceDetectorResult
import com.photomemory.core.model.BoundingBox
import com.photomemory.core.model.DetectedFace
import com.photomemory.core.model.ModelAsset
import com.photomemory.core.util.AssetUtils
import com.photomemory.core.util.InferenceDispatcher
import com.photomemory.core.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps MediaPipe Tasks' FaceDetector (short-range BlazeFace).
 * Only faces with detection score > [MIN_SCORE] are returned.
 */
@Singleton
class FaceDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    @InferenceDispatcher private val dispatcher: CoroutineDispatcher,
) : AutoCloseable {

    private val mutex = Mutex()

    @Volatile private var detector: MpFaceDetector? = null

    private fun ensure() {
        if (detector != null) return
        synchronized(this) {
            if (detector != null) return
            val modelFile = AssetUtils.stageModel(context, ModelAsset.FaceDetectionShortRange)
            val base = BaseOptions.builder()
                .setModelAssetPath(modelFile.absolutePath)
                .build()
            val options = MpFaceDetector.FaceDetectorOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setMinDetectionConfidence(MIN_SCORE)
                .setMinSuppressionThreshold(0.3f)
                .build()
            detector = MpFaceDetector.createFromOptions(context, options)
            Logger.i(TAG, "MediaPipe FaceDetector initialised")
        }
    }

    suspend fun detect(bitmap: Bitmap): List<DetectedFace> = withContext(dispatcher) {
        ensure()
        mutex.withLock {
            val image = BitmapImageBuilder(bitmap).build()
            val result: FaceDetectorResult = detector!!.detect(image)
            result.detections().mapNotNull { detection ->
                val score = detection.categories().firstOrNull()?.score() ?: 0f
                if (score < MIN_SCORE) return@mapNotNull null
                val r = detection.boundingBox()
                DetectedFace(
                    boundingBox = BoundingBox(
                        left = r.left,
                        top = r.top,
                        right = r.right,
                        bottom = r.bottom,
                    ),
                    score = score,
                )
            }
        }
    }

    @Synchronized
    override fun close() {
        runCatching { detector?.close() }
        detector = null
    }

    companion object {
        private const val TAG = "FaceDetector"
        const val MIN_SCORE = 0.7f

        /** Expand a bbox by [factor] (e.g. 0.20f) to give the embedder enough head-room. */
        fun expandedCropBox(box: BoundingBox, maxW: Float, maxH: Float, factor: Float = 0.20f): BoundingBox =
            box.expanded(factor, maxW, maxH)
    }
}
