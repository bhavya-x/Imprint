package com.photomemory.core.util

import kotlin.math.sqrt

object VectorMath {

    /** L2-normalize in place and return the same array. Safe for zero vectors. */
    fun l2NormalizeInPlace(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += x.toDouble() * x.toDouble()
        val norm = sqrt(sum)
        if (norm <= 1e-12) return v
        val inv = (1.0 / norm).toFloat()
        for (i in v.indices) v[i] = v[i] * inv
        return v
    }

    fun dot(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Vector sizes differ: ${a.size} vs ${b.size}" }
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    /** Cosine similarity in [-1, 1]. Assumes inputs are normalized for best performance. */
    fun cosineSimilarity(a: FloatArray, b: FloatArray, alreadyNormalized: Boolean = true): Float {
        return if (alreadyNormalized) {
            dot(a, b)
        } else {
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in a.indices) {
                dot += a[i] * b[i]
                na += a[i] * a[i]
                nb += b[i] * b[i]
            }
            val denom = sqrt(na) * sqrt(nb)
            if (denom <= 1e-12) 0f else (dot / denom).toFloat()
        }
    }

    /** Cosine distance in [0, 2]. */
    fun cosineDistance(a: FloatArray, b: FloatArray, alreadyNormalized: Boolean = true): Float =
        1f - cosineSimilarity(a, b, alreadyNormalized)

    /** Compute the rolling-mean update of a centroid given the previous centroid and new vector. */
    fun rollingMeanUpdate(centroid: FloatArray, newVec: FloatArray, oldCount: Int): FloatArray {
        require(centroid.size == newVec.size)
        val k = oldCount.toFloat()
        val out = FloatArray(centroid.size)
        for (i in centroid.indices) {
            out[i] = (centroid[i] * k + newVec[i]) / (k + 1f)
        }
        return l2NormalizeInPlace(out)
    }
}
