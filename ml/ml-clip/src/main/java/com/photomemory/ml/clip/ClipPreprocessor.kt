package com.photomemory.ml.clip

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import android.graphics.Bitmap
import java.nio.FloatBuffer

/**
 * Preprocessing for the SigLIP image encoder.
 *
 *  - Resize to 224×224 (bilinear, OK for inference-time)
 *  - Channel order RGB
 *  - Normalize with mean=0.5, std=0.5 (per channel) — matches the official SigLIP recipe
 *  - Layout NCHW [1,3,224,224] FLOAT32
 */
internal object ClipPreprocessor {

    const val IMAGE_SIZE = 224
    private const val CHANNELS = 3

    private val MEAN = floatArrayOf(0.5f, 0.5f, 0.5f)
    private val STD = floatArrayOf(0.5f, 0.5f, 0.5f)

    fun imageToTensor(env: OrtEnvironment, bitmap: Bitmap): OnnxTensor {
        val resized = if (bitmap.width == IMAGE_SIZE && bitmap.height == IMAGE_SIZE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, IMAGE_SIZE, IMAGE_SIZE, true)
        }

        val pixels = IntArray(IMAGE_SIZE * IMAGE_SIZE)
        resized.getPixels(pixels, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)

        val buffer = FloatBuffer.allocate(CHANNELS * IMAGE_SIZE * IMAGE_SIZE)
        // NCHW layout: write all R values, then all G, then all B.
        val area = IMAGE_SIZE * IMAGE_SIZE
        val arr = buffer.array()
        for (i in 0 until area) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            arr[i] = (r - MEAN[0]) / STD[0]
            arr[i + area] = (g - MEAN[1]) / STD[1]
            arr[i + 2 * area] = (b - MEAN[2]) / STD[2]
        }
        buffer.position(arr.size)
        buffer.flip()

        // Recycle the temporary if we allocated it
        if (resized !== bitmap) resized.recycle()

        val shape = longArrayOf(1, CHANNELS.toLong(), IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong())
        return OnnxTensor.createTensor(env, buffer, shape)
    }
}
