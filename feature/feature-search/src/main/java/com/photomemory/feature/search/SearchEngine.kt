package com.photomemory.feature.search

import androidx.annotation.VisibleForTesting
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.db.dao.PhotoFtsDao
import com.photomemory.core.db.vec.VecDatabase
import com.photomemory.core.model.ParsedQuery
import com.photomemory.core.model.SearchResult
import com.photomemory.core.model.SearchWeights
import com.photomemory.core.util.DefaultDispatcher
import com.photomemory.ml.clip.ClipInferenceEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Hybrid retrieval engine.
 *
 *  Execution order:
 *   1. Parse the query (handled by [QueryParser] upstream)
 *   2. Build candidate set via SQL filters (people / date / screenshot)
 *   3. Score with CLIP, OCR (FTS), face confidence, recency
 *   4. Weighted combination → top N
 *
 *  The flow emits an empty list first so UIs can show a "searching…" state, then the final
 *  ranked result. Cancellation propagates if the user types over the previous query.
 */
@Singleton
class SearchEngine @Inject constructor(
    private val photoDao: PhotoDao,
    private val faceDao: FaceDao,
    private val clusterDao: ClusterDao,
    private val ftsDao: PhotoFtsDao,
    private val vecDb: VecDatabase,
    private val clip: ClipInferenceEngine,
    private val queryParser: QueryParser,
    @DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {

    @Volatile var weights: SearchWeights = SearchWeights.DEFAULT

    fun search(
        rawQuery: String,
        limit: Int = 100,
    ): Flow<List<SearchResult>> = flow {
        val parsed = queryParser.parse(rawQuery)
        // Always emit empty first so the UI can clear stale results & show a spinner.
        emit(emptyList())

        if (parsed.isEmpty) {
            emit(emptyList())
            return@flow
        }

        val outcome = runSearch(parsed, limit)
        emit(outcome)
    }.flowOn(dispatcher)

    @VisibleForTesting
    internal suspend fun runSearch(parsed: ParsedQuery, limit: Int): List<SearchResult> {
        // STEP 1: Candidate filtering -----------------------------------------------------------
        val candidateIds: MutableSet<Long> = mutableSetOf()
        var firstFilterApplied = false

        val clusterIdsForLabel = if (parsed.personLabels.isNotEmpty()) {
            val matched = clusterDao.findByLabels(parsed.personLabels.map { it.lowercase() })
                .map { it.id }
            val facePhotoIds = faceDao.getPhotoIdsByClusterIds(matched).toSet()
            applyFilter(candidateIds, facePhotoIds, firstFilterApplied)
            firstFilterApplied = true
            matched
        } else emptyList()

        val dateRange = parsed.dateRange
        if (dateRange != null) {
            val datePhotoIds = photoDao.getIdsByDateRange(dateRange.start, dateRange.end).toSet()
            applyFilter(candidateIds, datePhotoIds, firstFilterApplied)
            firstFilterApplied = true
        }

        if (parsed.isScreenshotQuery) {
            val screenshotIds = photoDao.getScreenshotIds().toSet()
            applyFilter(candidateIds, screenshotIds, firstFilterApplied)
            firstFilterApplied = true
        }

        val searchSpace: List<Long> = if (!firstFilterApplied) {
            photoDao.getAllIndexedIds()
        } else {
            candidateIds.toList()
        }
        if (searchSpace.isEmpty()) return emptyList()

        // STEP 2: CLIP vector similarity --------------------------------------------------------
        val clipScores: Map<Long, Float> = if (parsed.semanticQuery.isNotBlank()) {
            val textVec = clip.embedText(parsed.semanticQuery)
            val matches = vecDb.searchClipKnn(textVec, limit = max(limit * 2, 200), candidateIds = searchSpace)
            matches.associate { it.id to distanceToSimilarity(it.distance) }
        } else {
            // No semantic anchor — use a uniform score so other signals can dominate.
            searchSpace.associateWith { 0.5f }
        }

        // STEP 3: OCR FTS search ----------------------------------------------------------------
        val ocrScores: Map<Long, Float> = when {
            parsed.textTerms.isNotEmpty() -> {
                val q = buildFtsQuery(parsed.textTerms)
                ftsDao.searchScoped(q, searchSpace, limit = max(limit * 2, 200))
                    .associate { it.photoId to normaliseFtsScore(it.score) }
            }
            parsed.isScreenshotQuery && parsed.semanticQuery.isNotBlank() -> {
                val q = buildFtsQuery(parsed.semanticQuery.split(" ").filter { it.length > 2 })
                if (q.isBlank()) emptyMap()
                else ftsDao.searchScoped(q, searchSpace, limit = max(limit * 2, 200))
                    .associate { it.photoId to normaliseFtsScore(it.score) }
            }
            else -> emptyMap()
        }

        // STEP 4: Face confidence scores --------------------------------------------------------
        val faceScores: Map<Long, Float> = if (parsed.personLabels.isNotEmpty() && clusterIdsForLabel.isNotEmpty()) {
            faceDao.getConfidenceScoresByPhotoAndCluster(searchSpace, clusterIdsForLabel)
        } else emptyMap()

        // STEP 5: Recency scoring ---------------------------------------------------------------
        val recencyScores: Map<Long, Float> = if (parsed.recencyBoost) {
            searchSpace.associateWith { id -> photoDao.getRecencyScore(id) ?: 0f }
        } else emptyMap()

        // STEP 6: Weighted combination & ranking ------------------------------------------------
        val w = weights
        val out = ArrayList<SearchResult>(searchSpace.size)
        for (id in searchSpace) {
            val cs = clipScores[id] ?: 0f
            val os = ocrScores[id] ?: 0f
            val fs = faceScores[id] ?: 0f
            val rs = recencyScores[id] ?: 0f
            val final = (cs * w.clip) + (os * w.ocr) + (fs * w.face) + (rs * w.recency)
            if (final > 0.05f) {
                out += SearchResult(
                    photoId = id,
                    score = final,
                    clipScore = cs,
                    ocrScore = os,
                    faceScore = fs,
                    recencyScore = rs,
                )
            }
        }
        out.sortByDescending { it.score }
        val top = if (out.size > limit) out.subList(0, limit) else out
        // Hydrate with photo metadata for the UI.
        val photos = photoDao.getByIds(top.map { it.photoId }).associateBy { it.id }
        return top.map { it.copy(photo = photos[it.photoId]?.toDomain()) }
    }

    private fun applyFilter(
        accum: MutableSet<Long>,
        next: Set<Long>,
        alreadyApplied: Boolean,
    ) {
        if (alreadyApplied) accum.retainAll(next) else accum.addAll(next)
    }

    @VisibleForTesting
    internal fun distanceToSimilarity(distance: Float): Float = 1f / (1f + distance)

    /**
     * Normalise FTS bm25 scores to [0, 1] using a soft squashing function. bm25 raw scores from
     * SQLite are unbounded — we keep ordering intact while compressing magnitudes.
     */
    @VisibleForTesting
    internal fun normaliseFtsScore(raw: Float): Float = raw / (raw + 1f)

    @VisibleForTesting
    internal fun buildFtsQuery(terms: List<String>): String =
        terms.filter { it.isNotBlank() }
            .joinToString(" OR ") { sanitiseFtsTerm(it) + "*" }
            .ifBlank { "" }

    private fun sanitiseFtsTerm(t: String): String =
        // Strip FTS punctuation, keep alphanumerics — prevents syntax errors and injection.
        t.replace(Regex("[^A-Za-z0-9]"), "")
}
