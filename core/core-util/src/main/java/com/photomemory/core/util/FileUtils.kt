package com.photomemory.core.util

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.min

object FileUtils {

    /** SHA-256 of the first [bytes] of a file (defaults to 64 KiB — matches indexing spec). */
    fun sha256OfHead(contentResolver: ContentResolver, uri: Uri, bytes: Int = 64 * 1024): String {
        val md = MessageDigest.getInstance("SHA-256")
        contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8 * 1024)
            var remaining = bytes
            while (remaining > 0) {
                val read = input.read(buf, 0, min(buf.size, remaining))
                if (read <= 0) break
                md.update(buf, 0, read)
                remaining -= read
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun thumbnailDir(context: Context): File =
        File(context.filesDir, "thumbnails").apply { if (!exists()) mkdirs() }

    fun faceCropDir(context: Context): File =
        File(context.filesDir, "face_crops").apply { if (!exists()) mkdirs() }

    /** Saves a bitmap as a quality-85 JPEG to [target]. Recycles the bitmap if [recycle]. */
    fun writeJpeg(bitmap: Bitmap, target: File, quality: Int = 85, recycle: Boolean = false): File {
        target.parentFile?.takeIf { !it.exists() }?.mkdirs()
        FileOutputStream(target).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.flush()
        }
        if (recycle && !bitmap.isRecycled) bitmap.recycle()
        return target
    }

    fun pathForThumbnail(context: Context, photoId: Long): File =
        File(thumbnailDir(context), "$photoId.jpg")

    fun pathForFaceCrop(context: Context, faceId: Long): File =
        File(faceCropDir(context), "$faceId.jpg")
}
