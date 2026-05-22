package com.photomemory.core.db.vec

import androidx.sqlite.db.SimpleSQLiteQuery
import com.photomemory.core.db.AppDatabase
import com.photomemory.core.db.VecDimensions
import com.photomemory.core.util.Logger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Match result from a sqlite-vec KNN query. [distance] is L2 distance (smaller = closer).
 */
data class VecMatch(
    val id: Long,
    val distance: Float,
)

/**
 * Thin wrapper around the two sqlite-vec virtual tables. All queries are blocking and intended
 * to be called from a coroutine context (IO or Default).
 */
@Singleton
class VecDatabase @Inject constructor(
    private val database: AppDatabase,
) {

    /**
     * Inserts (or replaces) a CLIP embedding for [photoId]. The vector must be
     * [VecDimensions.CLIP]-dimensional, ideally L2-normalised.
     */
    fun upsertClip(photoId: Long, embedding: FloatArray) {
        require(embedding.size == VecDimensions.CLIP) {
            "CLIP embedding must be ${VecDimensions.CLIP}-dim, got ${embedding.size}"
        }
        val blob = floatsToBlob(embedding)
        database.openHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO clip_embeddings(photo_id, embedding) VALUES (?, ?)",
            arrayOf<Any>(photoId, blob),
        )
    }

    fun upsertFace(faceId: Long, embedding: FloatArray) {
        require(embedding.size == VecDimensions.FACE) {
            "Face embedding must be ${VecDimensions.FACE}-dim, got ${embedding.size}"
        }
        val blob = floatsToBlob(embedding)
        database.openHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO face_embeddings(face_id, embedding) VALUES (?, ?)",
            arrayOf<Any>(faceId, blob),
        )
    }

    fun deleteClip(photoId: Long) {
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM clip_embeddings WHERE photo_id = ?",
            arrayOf<Any>(photoId),
        )
    }

    fun deleteFace(faceId: Long) {
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM face_embeddings WHERE face_id = ?",
            arrayOf<Any>(faceId),
        )
    }

    /**
     * Returns the [limit] nearest CLIP embeddings to [queryEmbedding].
     * If [candidateIds] is non-null and non-empty, results are restricted to those photo IDs.
     */
    fun searchClipKnn(
        queryEmbedding: FloatArray,
        limit: Int,
        candidateIds: List<Long>? = null,
    ): List<VecMatch> {
        require(queryEmbedding.size == VecDimensions.CLIP)
        val blob = floatsToBlob(queryEmbedding)
        val db = database.openHelper.readableDatabase

        return if (candidateIds.isNullOrEmpty()) {
            val q = SimpleSQLiteQuery(
                """
                SELECT photo_id, distance
                FROM clip_embeddings
                WHERE embedding MATCH ? AND k = ?
                ORDER BY distance
                """.trimIndent(),
                arrayOf<Any>(blob, limit),
            )
            executeMatches(db, q)
        } else {
            // sqlite-vec supports `WHERE photo_id IN (...)` as a pre-filter on vec0 tables.
            // We chunk huge candidate lists to keep parameter binding within SQLite's 999 limit.
            val all = mutableListOf<VecMatch>()
            candidateIds.chunked(900).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val args = mutableListOf<Any>().apply {
                    add(blob)
                    addAll(chunk.map { it as Any })
                    add(limit)
                }
                val q = SimpleSQLiteQuery(
                    """
                    SELECT photo_id, distance
                    FROM clip_embeddings
                    WHERE embedding MATCH ? AND photo_id IN ($placeholders) AND k = ?
                    ORDER BY distance
                    """.trimIndent(),
                    args.toTypedArray(),
                )
                all.addAll(executeMatches(db, q))
            }
            all.sortedBy { it.distance }.take(limit)
        }
    }

    fun searchFaceKnn(queryEmbedding: FloatArray, limit: Int): List<VecMatch> {
        require(queryEmbedding.size == VecDimensions.FACE)
        val blob = floatsToBlob(queryEmbedding)
        val q = SimpleSQLiteQuery(
            """
            SELECT face_id, distance
            FROM face_embeddings
            WHERE embedding MATCH ? AND k = ?
            ORDER BY distance
            """.trimIndent(),
            arrayOf<Any>(blob, limit),
        )
        return executeMatches(database.openHelper.readableDatabase, q)
    }

    fun getFaceEmbedding(faceId: Long): FloatArray? {
        val q = SimpleSQLiteQuery(
            "SELECT embedding FROM face_embeddings WHERE face_id = ?",
            arrayOf<Any>(faceId),
        )
        database.openHelper.readableDatabase.query(q).use { c ->
            if (!c.moveToFirst()) return null
            val blob = c.getBlob(0)
            return blobToFloats(blob)
        }
    }

    private fun executeMatches(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        q: SimpleSQLiteQuery,
    ): List<VecMatch> {
        val out = mutableListOf<VecMatch>()
        runCatching {
            db.query(q).use { c ->
                while (c.moveToNext()) {
                    out += VecMatch(id = c.getLong(0), distance = c.getFloat(1))
                }
            }
        }.onFailure { Logger.e("VecDatabase", "KNN query failed: ${it.message}", it) }
        return out
    }

    companion object {
        /** little-endian float32 blob format expected by sqlite-vec. */
        @JvmStatic
        fun floatsToBlob(v: FloatArray): ByteArray {
            val out = java.nio.ByteBuffer.allocate(v.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (f in v) out.putFloat(f)
            return out.array()
        }

        @JvmStatic
        fun blobToFloats(b: ByteArray): FloatArray {
            require(b.size % 4 == 0) { "Blob size ${b.size} is not a multiple of 4" }
            val buf = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val out = FloatArray(b.size / 4)
            for (i in out.indices) out[i] = buf.getFloat()
            return out
        }
    }
}
