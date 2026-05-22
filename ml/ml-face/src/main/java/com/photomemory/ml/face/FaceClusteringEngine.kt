package com.photomemory.ml.face

import androidx.annotation.VisibleForTesting
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.entity.ClusterEntity
import com.photomemory.core.db.vec.VecDatabase
import com.photomemory.core.util.Logger
import com.photomemory.core.util.VectorMath
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Online DBSCAN-style face clustering.
 *
 *  - Threshold [ASSIGN_THRESHOLD] (cosine distance): a face joins a cluster if its distance to
 *    the cluster centroid is below this.
 *  - Stricter [MERGE_THRESHOLD] is used by ClusteringRefreshWorker.
 *  - Centroids are recomputed by rolling-mean and re-normalised, since all face embeddings are
 *    unit vectors.
 */
@Singleton
class FaceClusteringEngine @Inject constructor(
    private val clusterDao: ClusterDao,
    private val faceDao: FaceDao,
    private val vecDatabase: VecDatabase,
) {

    private val mutex = Mutex()

    /** In-memory centroid cache: clusterId -> centroid. */
    @Volatile private var centroidCache: MutableMap<Long, FloatArray>? = null

    suspend fun assign(faceId: Long, embedding: FloatArray): Long = mutex.withLock {
        val centroids = ensureCentroidCache()

        val (nearestId, nearestDistance) = nearestCentroid(centroids, embedding)
        Logger.d(TAG, "face=$faceId nearestCluster=$nearestId d=$nearestDistance")

        return@withLock if (nearestId != null && nearestDistance < ASSIGN_THRESHOLD) {
            updateCentroidRolling(nearestId, embedding)
            faceDao.setClusterId(faceId, nearestId)
            val newCount = (faceDao.getByClusterId(nearestId)).size
            clusterDao.updateFaceCount(nearestId, newCount)
            // Set representative if cluster previously had none.
            val cluster = clusterDao.getById(nearestId)
            if (cluster?.representativeFaceId == null) {
                clusterDao.setRepresentative(nearestId, faceId)
            }
            nearestId
        } else {
            // Create a new singleton cluster
            val now = System.currentTimeMillis()
            val newId = clusterDao.insert(
                ClusterEntity(
                    label = null,
                    createdAt = now,
                    updatedAt = now,
                    representativeFaceId = faceId,
                    faceCount = 1,
                ),
            )
            faceDao.setClusterId(faceId, newId)
            centroids[newId] = embedding.copyOf()
            newId
        }
    }

    /**
     * Re-evaluate cluster centroids and optionally merge tightly-related clusters. Called by
     * ClusteringRefreshWorker after a large batch of new faces.
     *
     *  - Recomputes centroid from all member face embeddings to fix drift.
     *  - Merges cluster B into A if their centroid distance < [MERGE_THRESHOLD] AND neither has
     *    been user-labelled (preserves user intent).
     */
    suspend fun refresh(): RefreshReport = mutex.withLock {
        val clusters = clusterDao.getAll().filter { it.faceCount > 0 }
        var merged = 0

        // Recompute centroids from member embeddings.
        val centroids = HashMap<Long, FloatArray>()
        for (cluster in clusters) {
            val faces = faceDao.getByClusterId(cluster.id)
            val vectors = faces.mapNotNull { face ->
                face.embeddingId?.let { vecDatabase.getFaceEmbedding(it) }
            }
            if (vectors.isEmpty()) continue
            val dim = vectors.first().size
            val sum = FloatArray(dim)
            for (v in vectors) for (i in 0 until dim) sum[i] += v[i]
            for (i in 0 until dim) sum[i] /= vectors.size.toFloat()
            centroids[cluster.id] = VectorMath.l2NormalizeInPlace(sum)
        }

        // Merge close cluster pairs (skip labelled clusters).
        val labelled = clusters.filter { !it.label.isNullOrBlank() }.map { it.id }.toSet()
        val ids = centroids.keys.toList()
        val merge = HashMap<Long, Long>() // child -> parent
        for (i in ids.indices) {
            val a = ids[i]
            if (a in merge) continue
            val ca = centroids[a]!!
            for (j in i + 1 until ids.size) {
                val b = ids[j]
                if (b in merge) continue
                val cb = centroids[b]!!
                val d = VectorMath.cosineDistance(ca, cb)
                if (d < MERGE_THRESHOLD) {
                    // Prefer to merge into a labelled cluster if one of them is labelled.
                    val (parent, child) = when {
                        a in labelled -> a to b
                        b in labelled -> b to a
                        else -> a to b
                    }
                    if (child in labelled) continue
                    merge[child] = parent
                }
            }
        }

        for ((child, parent) in merge) {
            faceDao.reassignCluster(child, parent)
            clusterDao.deleteById(child)
            centroids.remove(child)
            merged++
        }

        // Update face counts.
        for (id in centroids.keys) {
            val count = faceDao.getByClusterId(id).size
            clusterDao.updateFaceCount(id, count)
        }

        centroidCache = centroids
        Logger.i(TAG, "Cluster refresh: ${clusters.size} clusters, merged=$merged")
        RefreshReport(totalClusters = centroids.size, mergedPairs = merged)
    }

    @VisibleForTesting
    internal suspend fun ensureCentroidCache(): MutableMap<Long, FloatArray> {
        centroidCache?.let { return it }
        val all = clusterDao.getAll().filter { it.faceCount > 0 }
        val map = HashMap<Long, FloatArray>(all.size)
        for (cluster in all) {
            // Pick the representative face's embedding as the initial centroid; if none, average.
            val repFaceId = cluster.representativeFaceId
            val repFace = repFaceId?.let { faceDao.getById(it) }
            val embedId = repFace?.embeddingId
            val centroid = if (embedId != null) {
                vecDatabase.getFaceEmbedding(embedId)
            } else {
                val faces = faceDao.getByClusterIdLimited(cluster.id, 8)
                val vectors = faces.mapNotNull { it.embeddingId?.let(vecDatabase::getFaceEmbedding) }
                if (vectors.isEmpty()) null else averageAndNormalize(vectors)
            }
            if (centroid != null) map[cluster.id] = centroid
        }
        centroidCache = map
        return map
    }

    @VisibleForTesting
    internal fun nearestCentroid(
        centroids: Map<Long, FloatArray>,
        query: FloatArray,
    ): Pair<Long?, Float> {
        if (centroids.isEmpty()) return null to Float.MAX_VALUE
        var bestId: Long? = null
        var bestD = Float.MAX_VALUE
        for ((id, c) in centroids) {
            val d = VectorMath.cosineDistance(c, query)
            if (d < bestD) { bestD = d; bestId = id }
        }
        return bestId to bestD
    }

    private suspend fun updateCentroidRolling(clusterId: Long, newVec: FloatArray) {
        val cluster = clusterDao.getById(clusterId) ?: return
        val cache = ensureCentroidCache()
        val current = cache[clusterId] ?: newVec.copyOf()
        val updated = VectorMath.rollingMeanUpdate(current, newVec, oldCount = cluster.faceCount)
        cache[clusterId] = updated
    }

    private fun averageAndNormalize(vectors: List<FloatArray>): FloatArray {
        val dim = vectors.first().size
        val sum = FloatArray(dim)
        for (v in vectors) for (i in 0 until dim) sum[i] += v[i]
        for (i in 0 until dim) sum[i] /= vectors.size.toFloat()
        return VectorMath.l2NormalizeInPlace(sum)
    }

    /** Invalidate caches. Called when labels change or clusters are merged externally. */
    fun invalidate() {
        centroidCache = null
    }

    data class RefreshReport(val totalClusters: Int, val mergedPairs: Int)

    companion object {
        private const val TAG = "FaceClusteringEngine"
        @VisibleForTesting const val ASSIGN_THRESHOLD = 0.35f
        @VisibleForTesting const val MERGE_THRESHOLD = 0.25f
    }
}
