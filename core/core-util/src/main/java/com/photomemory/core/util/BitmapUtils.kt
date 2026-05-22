package com.photomemory.core.util

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ThumbnailUtils
import android.net.Uri
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.photomemory.core.model.BoundingBox
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapUtils {

    /** Decode an image URI into a Bitmap whose longest side is at most [maxLongestSide] px. */
    fun decodeSampled(
        contentResolver: ContentResolver,
        uri: Uri,
        maxLongestSide: Int,
    ): Bitmap? {
        // First pass: bounds only.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val longest = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / sample > maxLongestSide) sample *= 2

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return null

        val rotated = applyExifRotation(contentResolver, uri, raw)

        // Optionally tighten to exact max dimension.
        val tightLongest = max(rotated.width, rotated.height)
        return if (tightLongest > maxLongestSide) {
            val scale = maxLongestSide.toFloat() / tightLongest
            val w = (rotated.width * scale).roundToInt().coerceAtLeast(1)
            val h = (rotated.height * scale).roundToInt().coerceAtLeast(1)
            val resized = Bitmap.createScaledBitmap(rotated, w, h, true)
            if (resized !== rotated) rotated.recycle()
            resized
        } else {
            rotated
        }
    }

    /** Read EXIF orientation and rotate the bitmap accordingly. Recycles the input on rotation. */
    fun applyExifRotation(contentResolver: ContentResolver, uri: Uri, src: Bitmap): Bitmap {
        val orientation = runCatching {
            contentResolver.openInputStream(uri)?.use { s: InputStream ->
                ExifInterface(s).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return src
        }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (rotated !== src) src.recycle()
        return rotated
    }

    /** Generate a square center-cropped thumbnail of [size] px. */
    fun centerSquareThumbnail(src: Bitmap, size: Int): Bitmap =
        ThumbnailUtils.extractThumbnail(src, size, size, ThumbnailUtils.OPTIONS_RECYCLE_INPUT)

    /** Crop a face region from a full-resolution bitmap using normalized or absolute bbox. */
    fun cropToBox(src: Bitmap, box: BoundingBox): Bitmap? {
        val l = box.left.toInt().coerceIn(0, src.width - 1)
        val t = box.top.toInt().coerceIn(0, src.height - 1)
        val r = box.right.toInt().coerceIn(l + 1, src.width)
        val b = box.bottom.toInt().coerceIn(t + 1, src.height)
        val w = r - l
        val h = b - t
        if (w <= 0 || h <= 0) return null
        return Bitmap.createBitmap(src, l, t, w, h)
    }

    fun aspectFit(target: Bitmap, w: Int, h: Int): Bitmap {
        if (target.width == w && target.height == h) return target
        return Bitmap.createScaledBitmap(target, w, h, true)
    }

    fun size(src: Bitmap): Size = Size(src.width, src.height)
}
