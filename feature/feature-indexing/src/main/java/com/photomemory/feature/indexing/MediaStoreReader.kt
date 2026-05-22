package com.photomemory.feature.indexing

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.photomemory.core.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class MediaStoreImage(
    val id: Long,
    val uri: Uri,
    val dateTaken: Long,
    val dateAdded: Long,
    val width: Int,
    val height: Int,
    val orientation: Int,
    val mimeType: String,
    val bucketName: String?,
    val isFavorite: Boolean,
    val latitude: Double?,
    val longitude: Double?,
)

@Singleton
class MediaStoreReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** Snapshot of all images currently in MediaStore — primary input to the indexing queue. */
    fun queryAll(): List<MediaStoreImage> = query(selection = null, selectionArgs = null)

    /** Only return images created after [sinceMillis] (DATE_ADDED in ms). */
    fun queryNewerThan(sinceMillis: Long): List<MediaStoreImage> {
        val seconds = (sinceMillis / 1000L).coerceAtLeast(0L)
        return query(
            selection = "${MediaStore.Images.Media.DATE_ADDED} > ?",
            selectionArgs = arrayOf(seconds.toString()),
        )
    }

    fun queryById(mediaStoreId: Long): MediaStoreImage? = query(
        selection = "${MediaStore.Images.Media._ID} = ?",
        selectionArgs = arrayOf(mediaStoreId.toString()),
    ).firstOrNull()

    private fun query(selection: String?, selectionArgs: Array<String>?): List<MediaStoreImage> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.ORIENTATION,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.IS_FAVORITE,
        )

        val out = mutableListOf<MediaStoreImage>()
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val orientCol = cursor.getColumnIndex(MediaStore.Images.Media.ORIENTATION)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val favCol = cursor.getColumnIndex(MediaStore.Images.Media.IS_FAVORITE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val takenMs = if (takenCol >= 0 && !cursor.isNull(takenCol)) cursor.getLong(takenCol) else 0L
                    val addedMs = cursor.getLong(addedCol) * 1000L

                    val (lat, lng) = readGpsFromExif(uri)

                    out += MediaStoreImage(
                        id = id,
                        uri = uri,
                        dateTaken = if (takenMs > 0L) takenMs else addedMs,
                        dateAdded = addedMs,
                        width = if (widthCol >= 0) cursor.getInt(widthCol) else 0,
                        height = if (heightCol >= 0) cursor.getInt(heightCol) else 0,
                        orientation = if (orientCol >= 0) cursor.getInt(orientCol) else 0,
                        mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else "image/*",
                        bucketName = if (bucketCol >= 0) cursor.getString(bucketCol) else null,
                        isFavorite = favCol >= 0 && cursor.getInt(favCol) == 1,
                        latitude = lat,
                        longitude = lng,
                    )
                }
            }
        }.onFailure { Logger.e(TAG, "MediaStore query failed: ${it.message}", it) }

        return out
    }

    /**
     * EXIF GPS lookup. On API 29+ the deprecated MediaStore LATITUDE/LONGITUDE columns are no
     * longer populated, so this is the only reliable path.
     */
    private fun readGpsFromExif(uri: Uri): Pair<Double?, Double?> = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val latLng = exif.latLong
            if (latLng != null) Pair(latLng[0], latLng[1]) else Pair(null, null)
        } ?: Pair(null, null)
    }.getOrDefault(Pair(null, null))

    private companion object { const val TAG = "MediaStoreReader" }
}
