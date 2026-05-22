package com.photomemory.feature.indexing

import android.content.Context
import android.net.Uri
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.IndexingJobDao
import com.photomemory.core.db.dao.OcrTokenDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.db.dao.PhotoFtsDao
import com.photomemory.core.db.entity.FaceEntity
import com.photomemory.core.db.entity.IndexingJobEntity
import com.photomemory.core.db.entity.OcrTokenEntity
import com.photomemory.core.db.entity.PhotoEntity
import com.photomemory.core.db.entity.PhotoFtsEntity
import com.photomemory.core.db.entity.toJson
import com.photomemory.core.db.vec.VecDatabase
import com.photomemory.core.model.IndexingPhase
import com.photomemory.core.util.BitmapUtils
import com.photomemory.core.util.FileUtils
import com.photomemory.core.util.IoDispatcher
import com.photomemory.core.util.Logger
import com.photomemory.ml.clip.ClipInferenceEngine
import com.photomemory.ml.face.FaceClusteringEngine
import com.photomemory.ml.face.FaceDetector
import com.photomemory.ml.face.FaceEmbedder
import com.photomemory.ml.ocr.OcrProcessor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the per-photo phased indexing pipeline.
 *
 * Each phase is idempotent. The job table is the single source of truth for what's been done.
 *
 *     PENDING → METADATA → THUMBNAIL → FACE_DETECT → FACE_EMBED → OCR → CLIP_EMBED → COMPLETE
 *
 * Workers call [seedJobs] once on first launch, then repeatedly call [runNextBatch] to drain the
 * queue, honoring [ThermalGuard].
 */
@Singleton
class IndexingPipeline @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val photoDao: PhotoDao,
    private val faceDao: FaceDao,
    private val clusterDao: ClusterDao,
    private val jobDao: IndexingJobDao,
    private val ocrTokenDao: OcrTokenDao,
    private val ftsDao: PhotoFtsDao,
    private val vecDb: VecDatabase,
    private val mediaStoreReader: MediaStoreReader,
    private val clip: ClipInferenceEngine,
    private val faceDetector: FaceDetector,
    private val faceEmbedder: FaceEmbedder,
    private val clusterer: FaceClusteringEngine,
    private val ocr: OcrProcessor,
    private val thermalGuard: ThermalGuard,
) {

    private val newFaceCounter = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Scans MediaStore and inserts new IndexingJob rows for any images not yet tracked.
     * Idempotent — duplicates are ignored by OnConflictStrategy.IGNORE.
     */
    suspend fun seedJobs() = withContext(ioDispatcher) {
        val images = mediaStoreReader.queryAll()
        val now = System.currentTimeMillis()
        val jobs = images.map { img ->
            IndexingJobEntity(
                mediaStoreId = img.id,
                phase = IndexingPhase.PENDING.name,
                priority = IndexingPriority.compute(img.dateTaken, img.isFavorite, img.bucketName, now),
                createdAt = now,
                updatedAt = now,
            )
        }
        jobDao.insertAll(jobs)
        Logger.i(TAG, "Seeded ${jobs.size} jobs (existing duplicates ignored)")
    }

    /** Seed only newly added jobs since [sinceMillis]. */
    suspend fun seedNewerThan(sinceMillis: Long) = withContext(ioDispatcher) {
        val images = mediaStoreReader.queryNewerThan(sinceMillis)
        val now = System.currentTimeMillis()
        val jobs = images.map { img ->
            IndexingJobEntity(
                mediaStoreId = img.id,
                phase = IndexingPhase.PENDING.name,
                priority = IndexingPriority.compute(img.dateTaken, img.isFavorite, img.bucketName, now),
                createdAt = now,
                updatedAt = now,
            )
        }
        jobDao.insertAll(jobs)
    }

    /**
     * Process up to [batchSize] images, respecting thermal state.
     * Returns the number of jobs *advanced to terminal state* in this call.
     */
    suspend fun runNextBatch(batchSize: Int): BatchOutcome = withContext(ioDispatcher) {
        if (thermalGuard.shouldPause()) {
            return@withContext BatchOutcome(processed = 0, paused = true, newFaces = 0)
        }

        val effectiveBatch = thermalGuard.recommendedBatchSize(batchSize).coerceAtLeast(1)
        val jobs = jobDao.getNextBatch(effectiveBatch)
        if (jobs.isEmpty()) return@withContext BatchOutcome(processed = 0, paused = false, newFaces = 0)

        var processed = 0
        var faceDelta = 0
        for (job in jobs) {
            if (thermalGuard.shouldPause()) break
            runCatching {
                faceDelta += processSingle(job)
                processed++
            }.onFailure { t ->
                Logger.e(TAG, "Job ${job.id} (ms=${job.mediaStoreId}) failed at ${job.phase}: ${t.message}", t)
                jobDao.updatePhase(
                    id = job.id,
                    phase = if (job.attempts + 1 >= MAX_ATTEMPTS) IndexingPhase.FAILED.name else job.phase,
                    incAttempts = 1,
                    error = t.message?.take(500),
                )
            }
        }
        BatchOutcome(processed = processed, paused = false, newFaces = newFaceCounter.getAndSet(0) + faceDelta)
    }

    /**
     * Run all remaining phases of [job] until completion or until interrupted. The persisted
     * `phase` value represents the *next* unit of work to execute. `PENDING` is a transient
     * "nothing started" marker and advances immediately to `METADATA`.
     */
    private suspend fun processSingle(job: IndexingJobEntity): Int {
        var current = job
        var phase = current.phaseEnum()
        var faceDelta = 0

        while (!phase.isTerminal) {
            if (thermalGuard.shouldPause()) {
                Logger.w(TAG, "Pausing at phase=$phase due to thermal state")
                break
            }
            when (phase) {
                IndexingPhase.PENDING -> Unit // No work — transient state, advance to METADATA.
                IndexingPhase.METADATA -> handleMetadata(current)
                IndexingPhase.THUMBNAIL -> handleThumbnail(current)
                IndexingPhase.FACE_DETECT -> handleFaceDetect(current)
                IndexingPhase.FACE_EMBED -> faceDelta += handleFaceEmbed(current)
                IndexingPhase.OCR -> handleOcr(current)
                IndexingPhase.CLIP_EMBED -> handleClipEmbed(current)
                IndexingPhase.COMPLETE,
                IndexingPhase.FAILED -> Unit // Loop guard would have exited already.
            }
            phase = phase.next()
            jobDao.updatePhase(current.id, phase.name)
            current = current.copy(phase = phase.name)
        }
        return faceDelta
    }

    // ------------------------- Phase implementations -------------------------

    private suspend fun handleMetadata(job: IndexingJobEntity) {
        val existing = photoDao.getByMediaStoreId(job.mediaStoreId)
        if (existing != null) return // already populated

        val img = mediaStoreReader.queryById(job.mediaStoreId)
            ?: throw IllegalStateException("MediaStore id ${job.mediaStoreId} no longer exists")

        val hash = runCatching {
            FileUtils.sha256OfHead(context.contentResolver, img.uri)
        }.getOrDefault("")

        val now = System.currentTimeMillis()
        val photo = PhotoEntity(
            mediaStoreId = img.id,
            uri = img.uri.toString(),
            dateTaken = img.dateTaken,
            dateAdded = img.dateAdded,
            latitude = img.latitude,
            longitude = img.longitude,
            width = img.width,
            height = img.height,
            orientation = img.orientation,
            mimeType = img.mimeType,
            albumName = img.bucketName,
            fileHash = hash,
            isFavorite = img.isFavorite,
            indexedAt = null,
            isIndexed = false,
        )
        photoDao.upsert(photo)
        Logger.d(TAG, "METADATA done for ms=${job.mediaStoreId}")
    }

    private suspend fun handleThumbnail(job: IndexingJobEntity) {
        val photo = requirePhoto(job)
        val bitmap = BitmapUtils.decodeSampled(
            context.contentResolver, Uri.parse(photo.uri), maxLongestSide = 512,
        ) ?: throw IllegalStateException("Cannot decode bitmap for ${photo.uri}")

        val thumb = BitmapUtils.centerSquareThumbnail(bitmap, 256)
        val file = FileUtils.pathForThumbnail(context, photo.id)
        FileUtils.writeJpeg(thumb, file, recycle = true)
        photoDao.updateThumbnailPath(photo.id, file.absolutePath)
    }

    private suspend fun handleFaceDetect(job: IndexingJobEntity) {
        val photo = requirePhoto(job)
        val bitmap = BitmapUtils.decodeSampled(
            context.contentResolver, Uri.parse(photo.uri), maxLongestSide = 1024,
        ) ?: return

        val faces = faceDetector.detect(bitmap)
        if (faces.isNotEmpty()) {
            val entities = faces.map { face ->
                FaceEntity(
                    photoId = photo.id,
                    boundingBoxJson = face.boundingBox.toJson(),
                    detectionScore = face.score,
                )
            }
            faceDao.insertAll(entities)
            photoDao.updateHasFaces(photo.id, true)
        }
        bitmap.recycle()
    }

    private suspend fun handleFaceEmbed(job: IndexingJobEntity): Int {
        val photo = requirePhoto(job)
        val unembedded = faceDao.getUnembeddedForPhoto(photo.id)
        if (unembedded.isEmpty()) return 0

        val bitmap = BitmapUtils.decodeSampled(
            context.contentResolver, Uri.parse(photo.uri), maxLongestSide = 1024,
        ) ?: return 0

        var count = 0
        for (face in unembedded) {
            val box = face.toDomain().boundingBox.expanded(
                factor = 0.20f,
                maxWidth = bitmap.width.toFloat(),
                maxHeight = bitmap.height.toFloat(),
            )
            val crop = BitmapUtils.cropToBox(bitmap, box) ?: continue
            val resized = BitmapUtils.aspectFit(crop, FaceEmbedder.INPUT_SIZE, FaceEmbedder.INPUT_SIZE)
            if (resized !== crop) crop.recycle()

            val embedding = faceEmbedder.embed(resized)
            // Persist crop to disk so the Faces UI can display it without re-cropping.
            val cropFile = FileUtils.pathForFaceCrop(context, face.id)
            FileUtils.writeJpeg(resized, cropFile, recycle = true)
            faceDao.setCropPath(face.id, cropFile.absolutePath)

            vecDb.upsertFace(face.id, embedding)
            faceDao.setEmbeddingId(face.id, face.id)

            clusterer.assign(face.id, embedding)
            count++
        }
        bitmap.recycle()
        newFaceCounter.addAndGet(count)
        return count
    }

    private suspend fun handleOcr(job: IndexingJobEntity) {
        val photo = requirePhoto(job)
        val thumbPath = photo.thumbnailPath ?: return
        val thumbBitmap = android.graphics.BitmapFactory.decodeFile(thumbPath) ?: return

        val result = ocr.extractText(thumbBitmap)
        thumbBitmap.recycle()

        if (result.isUseful) {
            photoDao.updateOcr(photo.id, true, result.rawText)
            ocrTokenDao.insertAll(
                result.tokens.map { OcrTokenEntity(photoId = photo.id, token = it) },
            )
            ftsDao.insert(
                PhotoFtsEntity(
                    photoId = photo.id,
                    ocrText = result.rawText,
                    albumName = photo.albumName,
                ),
            )
        } else {
            photoDao.updateOcr(photo.id, false, null)
        }
    }

    private suspend fun handleClipEmbed(job: IndexingJobEntity) {
        val photo = requirePhoto(job)
        val thumbPath = photo.thumbnailPath ?: return
        val bitmap = android.graphics.BitmapFactory.decodeFile(thumbPath) ?: return

        val embedding = clip.embedImage(bitmap)
        bitmap.recycle()

        vecDb.upsertClip(photo.id, embedding)
        photoDao.markIndexed(photo.id, System.currentTimeMillis())
    }

    private suspend fun requirePhoto(job: IndexingJobEntity): PhotoEntity {
        return photoDao.getByMediaStoreId(job.mediaStoreId)
            ?: throw IllegalStateException("PhotoEntity missing for job ${job.id}")
    }

    data class BatchOutcome(val processed: Int, val paused: Boolean, val newFaces: Int)

    companion object {
        private const val TAG = "IndexingPipeline"
        private const val MAX_ATTEMPTS = 5

        /** Threshold for triggering a clustering refresh worker. */
        const val CLUSTER_REFRESH_AFTER_FACES = 50
    }
}
