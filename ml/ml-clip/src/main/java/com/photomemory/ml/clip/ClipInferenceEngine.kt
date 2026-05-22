package com.photomemory.ml.clip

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
import java.nio.LongBuffer
import java.util.EnumSet
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SigLIP text + image encoder over ONNX Runtime Mobile.
 *
 * One process-wide instance. Sessions are heavy to build — lazy-init, share across all callers.
 * All public APIs are suspend functions that hop to the inference dispatcher.
 */
@Singleton
class ClipInferenceEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @InferenceDispatcher private val dispatcher: CoroutineDispatcher,
) : AutoCloseable {

    private val mutex = Mutex()

    @Volatile private var env: OrtEnvironment? = null
    @Volatile private var imageSession: OrtSession? = null
    @Volatile private var textSession: OrtSession? = null
    @Volatile private var tokenizer: SiglipTokenizer? = null

    private fun ensureInitialised() {
        if (env != null && imageSession != null && textSession != null && tokenizer != null) return
        synchronized(this) {
            if (env == null) env = OrtEnvironment.getEnvironment()
            val envLocal = env!!

            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                runCatching {
                    addNnapi(EnumSet.of(NNAPIFlags.USE_FP16))
                }.onFailure {
                    Logger.w(TAG, "NNAPI EP unavailable, falling back to CPU: ${it.message}")
                }
            }

            if (imageSession == null) {
                val file = AssetUtils.stageModel(context, ModelAsset.SiglipImageEncoder)
                imageSession = envLocal.createSession(file.absolutePath, options)
                Logger.i(TAG, "Loaded SigLIP image encoder: ${file.name}")
            }
            if (textSession == null) {
                val file = AssetUtils.stageModel(context, ModelAsset.SiglipTextEncoder)
                textSession = envLocal.createSession(file.absolutePath, options)
                Logger.i(TAG, "Loaded SigLIP text encoder: ${file.name}")
            }
            if (tokenizer == null) {
                tokenizer = SiglipTokenizer.load(context)
            }
        }
    }

    /** Returns an L2-normalised 512-dim image embedding. */
    suspend fun embedImage(bitmap: Bitmap): FloatArray = withContext(dispatcher) {
        ensureInitialised()
        mutex.withLock {
            val session = imageSession!!
            val tensor = ClipPreprocessor.imageToTensor(env!!, bitmap)
            try {
                val inputName = session.inputNames.first()
                val outputs = session.run(mapOf(inputName to tensor))
                outputs.use { res ->
                    val raw = (res[0].value as Array<*>).first()
                    @Suppress("UNCHECKED_CAST")
                    val vec = (raw as FloatArray)
                    VectorMath.l2NormalizeInPlace(vec.copyOf())
                }
            } finally {
                tensor.close()
            }
        }
    }

    /** Returns an L2-normalised 512-dim text embedding. */
    suspend fun embedText(text: String, maxTokens: Int = 64): FloatArray = withContext(dispatcher) {
        ensureInitialised()
        mutex.withLock {
            val session = textSession!!
            val envLocal = env!!
            val tok = tokenizer!!.encode(text, maxLength = maxTokens)

            val idsTensor = OnnxTensor.createTensor(
                envLocal,
                LongBuffer.wrap(tok.inputIds),
                longArrayOf(1, maxTokens.toLong()),
            )
            val maskTensor = OnnxTensor.createTensor(
                envLocal,
                LongBuffer.wrap(tok.attentionMask),
                longArrayOf(1, maxTokens.toLong()),
            )
            try {
                val inputs: MutableMap<String, OnnxTensor> = mutableMapOf()
                val names = session.inputNames.toList()
                // Be permissive with input naming conventions across exports.
                inputs[names.first { it.contains("input_ids", ignoreCase = true) || it == names.first() }] =
                    idsTensor
                names.firstOrNull { it.contains("attention", ignoreCase = true) || it.contains("mask", ignoreCase = true) }
                    ?.let { inputs[it] = maskTensor }

                val outputs = session.run(inputs)
                outputs.use { res ->
                    val raw = (res[0].value as Array<*>).first()
                    @Suppress("UNCHECKED_CAST")
                    val vec = (raw as FloatArray)
                    VectorMath.l2NormalizeInPlace(vec.copyOf())
                }
            } finally {
                idsTensor.close()
                maskTensor.close()
            }
        }
    }

    /** Image embedding dimensionality reported by the loaded session. */
    fun imageEmbeddingDim(): Int? = imageSession?.let { session ->
        val info = session.outputInfo.values.firstOrNull()?.info as? ai.onnxruntime.TensorInfo
        (info?.shape?.getOrNull(1) ?: -1L).toInt().takeIf { it > 0 }
    }

    @Synchronized
    override fun close() {
        runCatching { imageSession?.close() }
        runCatching { textSession?.close() }
        imageSession = null
        textSession = null
        tokenizer = null
        // env is process-shared by ORT — do not close it.
    }

    private companion object {
        const val TAG = "ClipInferenceEngine"
    }
}
