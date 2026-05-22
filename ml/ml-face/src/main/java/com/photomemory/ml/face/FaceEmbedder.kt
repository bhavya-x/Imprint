package com.photomemory.ml.face

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.providers.NNAPIFlags
import android.content.Context
import android.graphics.Bitmap
import com.photomemory.core.model.ModelAsset
import com.photomemory.core.util.AssetUtils
import com.photomemory.core.util.InferenceDispatcher
import com.photomemory.core.util.Logger
import com.photomemory.core.util.VectorMath
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import java.util.EnumSet
import javax.inject.Inject
import javax.inject.Singleton

/**
 * MobileFaceNet ONNX face embedder.
 *
 *  - Input shape: NCHW [1,3,112,112], FLOAT32 normalised to [-1, 1]
 *  - Output: [1,128] float
 *  - Output is L2-normalised before returning.
 */
@Singleton
class FaceEmbedder @Inject constructor(
    @ApplicationContext private val context: Context,
    @InferenceDispatcher private val dispatcher: CoroutineDispatcher,
) : AutoCloseable {

    private val mutex = Mutex()
    @Volatile private var env: OrtEnvironment? = null
    @Volatile private var session: OrtSession? = null

    private fun ensure() {
        if (session != null) return
        synchronized(this) {
            if (session != null) return
            env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                runCatching { addNnapi(EnumSet.of(NNAPIFlags.USE_FP16)) }
                    .onFailure { Logger.w(TAG, "NNAPI unavailable for face embedder: ${it.message}") }
            }
            val file = AssetUtils.stageModel(context, ModelAsset.MobileFaceNet)
            session = env!!.createSession(file.absolutePath, opts)
            Logger.i(TAG, "Loaded MobileFaceNet: ${file.name}")
        }
    }

    suspend fun embed(faceCrop: Bitmap): FloatArray = withContext(dispatcher) {
        ensure()
        mutex.withLock {
            val tensor = preprocess(env!!, faceCrop)
            try {
                val s = session!!
                val outputs = s.run(mapOf(s.inputNames.first() to tensor))
                outputs.use { res ->
                    val raw = (res[0].value as Array<*>).first()
                    @Suppress("UNCHECKED_CAST")
                    val vec = raw as FloatArray
                    VectorMath.l2NormalizeInPlace(vec.copyOf())
                }
            } finally {
                tensor.close()
            }
        }
    }

    @Synchronized
    override fun close() {
        runCatching { session?.close() }
        session = null
    }

    companion object {
        private const val TAG = "FaceEmbedder"
        const val INPUT_SIZE = 112

        internal fun preprocess(env: OrtEnvironment, bitmap: Bitmap): OnnxTensor {
            val resized = if (bitmap.width == INPUT_SIZE && bitmap.height == INPUT_SIZE) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
            }
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val area = INPUT_SIZE * INPUT_SIZE
            val buffer = FloatBuffer.allocate(3 * area)
            val arr = buffer.array()
            for (i in 0 until area) {
                val p = pixels[i]
                val r = ((p shr 16) and 0xFF) / 127.5f - 1f
                val g = ((p shr 8) and 0xFF) / 127.5f - 1f
                val b = (p and 0xFF) / 127.5f - 1f
                arr[i] = r
                arr[i + area] = g
                arr[i + 2 * area] = b
            }
            buffer.position(arr.size)
            buffer.flip()
            if (resized !== bitmap) resized.recycle()

            return OnnxTensor.createTensor(
                env,
                buffer,
                longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
            )
        }
    }
}
