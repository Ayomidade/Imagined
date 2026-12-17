package com.ayomidade.journal.android.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.ayomidade.journal.android.media.EncryptedMediaFile.toHexLower
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class ProcessedPhoto(
    val jpegBytes: ByteArray,
    val thumbnailBytes: ByteArray,
    val width: Int,
    val height: Int,
    val sha256: String,
    val mimeType: String = MIME_JPEG,
) {
    companion object {
        const val MIME_JPEG = "image/jpeg"
    }
}

/**
 * Decodes picked or captured photos using BitmapFactory with downsampling, applies EXIF
 * orientation, re-encodes to JPEG (stripping all EXIF metadata including GPS/camera/date),
 * enforces the 2048 px and 2 MB limits, and generates an encrypted-ready thumbnail.
 */
object PhotoProcessor {
    private const val MAX_SOURCE_DIMENSION = 100_000
    private val PRIMARY_QUALITIES = intArrayOf(90, 85, 80, 72, 64, 56, 48, 40, 32)
    private val FALLBACK_QUALITIES = intArrayOf(75, 60, 48, 36)
    private const val THUMBNAIL_QUALITY = 75
    private const val MAX_RESCALE_ATTEMPTS = 4
    private const val RESCALE_FACTOR = 0.85f

    fun processPhoto(
        openStream: () -> InputStream?,
        maxEdgePx: Int = MediaLimits.MAX_PHOTO_EDGE_PX,
        maxBytes: Long = MediaLimits.MAX_PHOTO_BYTES,
        thumbnailMaxEdgePx: Int = MediaLimits.THUMBNAIL_MAX_EDGE_PX,
    ): ProcessedPhoto {
        val orientation = readExifOrientation(openStream)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = openStream() ?: throw MediaException.UnreadablePhoto("Could not open photo stream")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        val mime = bounds.outMimeType?.lowercase(Locale.ROOT)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > MAX_SOURCE_DIMENSION || bounds.outHeight > MAX_SOURCE_DIMENSION ||
            mime.isNullOrBlank() || !mime.startsWith("image/") || mime == "image/unknown"
        ) {
            throw MediaException.UnreadablePhoto("Invalid photo dimensions or format")
        }

        var sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
        var working: Bitmap? = decodeSampled(openStream, sampleSize)
        if (working == null) {
            throw MediaException.UnreadablePhoto("Photo could not be decoded")
        }

        try {
            val oriented = applyExifOrientation(working, orientation)
            if (oriented !== working) {
                working.recycle()
                working = oriented
            }

            val flattened = flattenAlphaIfNeeded(working)
            if (flattened !== working) {
                working.recycle()
                working = flattened
            }

            val bounded = scaleDownToMaxEdge(working, maxEdgePx)
            if (bounded !== working) {
                working.recycle()
                working = bounded
            }

            val (jpegBytes, finalBitmap) = compressWithinLimit(working, maxBytes)
            working = finalBitmap

            val thumbBytes = generateThumbnailBytes(finalBitmap, thumbnailMaxEdgePx)
            val sha256 = MessageDigest.getInstance("SHA-256").digest(jpegBytes).toHexLower()

            return ProcessedPhoto(
                jpegBytes = jpegBytes,
                thumbnailBytes = thumbBytes,
                width = finalBitmap.width,
                height = finalBitmap.height,
                sha256 = sha256,
            )
        } finally {
            working?.recycle()
        }
    }

    fun generateThumbnailBytes(
        source: Bitmap,
        maxEdgePx: Int = MediaLimits.THUMBNAIL_MAX_EDGE_PX,
    ): ByteArray {
        val scaled = scaleDownToMaxEdge(source, maxEdgePx)
        try {
            return compressJpeg(scaled, THUMBNAIL_QUALITY)
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    fun calculateInSampleSize(width: Int, height: Int, reqMaxEdge: Int): Int {
        var sample = 1
        var longest = max(width, height)
        while (longest / 2 >= reqMaxEdge) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    private fun decodeSampled(openStream: () -> InputStream?, initialSample: Int): Bitmap? {
        var sample = initialSample
        repeat(2) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            try {
                val stream = openStream() ?: return null
                val decoded = stream.use { BitmapFactory.decodeStream(it, null, opts) }
                if (decoded != null) return decoded
                return null
            } catch (_: OutOfMemoryError) {
                sample *= 2
            } catch (_: Exception) {
                return null
            }
        }
        return null
    }

    private fun readExifOrientation(openStream: () -> InputStream?): Int {
        return try {
            val stream = openStream() ?: return ExifInterface.ORIENTATION_NORMAL
            stream.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: OutOfMemoryError) {
            throw MediaException.UnreadablePhoto("Not enough memory to rotate photo", e)
        }
    }

    private fun flattenAlphaIfNeeded(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        return out
    }

    private fun scaleDownToMaxEdge(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdgePx) return bitmap
        val scale = maxEdgePx.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun compressWithinLimit(
        initial: Bitmap,
        maxBytes: Long,
    ): Pair<ByteArray, Bitmap> {
        var current = initial
        for (quality in PRIMARY_QUALITIES) {
            val bytes = compressJpeg(current, quality)
            if (bytes.size.toLong() <= maxBytes) {
                return bytes to current
            }
        }
        repeat(MAX_RESCALE_ATTEMPTS) {
            val nextW = (current.width * RESCALE_FACTOR).roundToInt().coerceAtLeast(1)
            val nextH = (current.height * RESCALE_FACTOR).roundToInt().coerceAtLeast(1)
            val resized = Bitmap.createScaledBitmap(current, nextW, nextH, true)
            if (resized !== current) {
                current.recycle()
                current = resized
            }
            for (quality in FALLBACK_QUALITIES) {
                val bytes = compressJpeg(current, quality)
                if (bytes.size.toLong() <= maxBytes) {
                    return bytes to current
                }
            }
        }
        throw MediaException.TooLarge("Photo exceeds 2 MB even after compression")
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream(64 * 1024)
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
            throw MediaException.UnreadablePhoto("Failed to encode JPEG")
        }
        return out.toByteArray()
    }
}
