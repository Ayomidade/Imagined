package com.ayomidade.journal.android.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.exifinterface.media.ExifInterface
import com.ayomidade.journal.android.media.EncryptedMediaFile.toHexLower
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ProcessedProfilePicture(
    val bytes: ByteArray,
    val sha256: String,
    val width: Int,
    val height: Int,
    val mimeType: String = MIME_JPEG,
) {
    companion object {
        const val MIME_JPEG = "image/jpeg"
        const val MIME_PNG = "image/png"
    }
}

/**
 * Decodes, orients, center/user-crops, and re-encodes a personal profile picture to a
 * metadata-free 256 x 256 image. All EXIF metadata (orientation, GPS, camera, date) is stripped.
 */
object ProfilePictureProcessor {
    const val OUTPUT_SIZE_PX = 256
    const val MAX_PREVIEW_EDGE_PX = 1024
    const val MAX_ENCODED_BYTES = 512L * 1024L
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 4f
    private const val MAX_SOURCE_DIMENSION = 100_000
    private const val JPEG_QUALITY = 90
    private const val BACKGROUND_COLOR = 0xFF101126.toInt()

    /**
     * Decodes a picked photo into an EXIF-oriented, bounded bitmap for the circular crop UI.
     * Throws [MediaException.UnreadablePhoto] for missing, invalid, or non-image inputs.
     */
    fun decodeSourceForCrop(
        openStream: () -> InputStream?,
        maxEdgePx: Int = MAX_PREVIEW_EDGE_PX,
    ): Bitmap {
        val orientation = readExifOrientation(openStream)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = openStream()
            ?: throw MediaException.UnreadablePhoto("Could not open profile photo stream")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

        val mime = bounds.outMimeType?.lowercase(Locale.ROOT)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > MAX_SOURCE_DIMENSION || bounds.outHeight > MAX_SOURCE_DIMENSION ||
            mime.isNullOrBlank() || !mime.startsWith("image/") || mime == "image/unknown"
        ) {
            throw MediaException.UnreadablePhoto("Invalid profile photo dimensions or format")
        }

        val initialSample = PhotoProcessor.calculateInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            reqMaxEdge = maxEdgePx,
        )
        var working = decodeSampled(openStream, initialSample)
            ?: throw MediaException.UnreadablePhoto("Profile photo could not be decoded")

        try {
            val oriented = applyExifOrientation(working, orientation)
            if (oriented !== working) {
                working.recycle()
                working = oriented
            }
            val scaled = scaleDownIfNeeded(working, maxEdgePx)
            if (scaled !== working) {
                working.recycle()
                working = scaled
            }
            return working
        } catch (t: Throwable) {
            if (!working.isRecycled) working.recycle()
            if (t is MediaException) throw t
            throw MediaException.UnreadablePhoto("Profile photo could not be prepared", t)
        }
    }

    /**
     * Crops [source] to a square using normalized pan offsets (in -0.5..0.5 fractions of image
     * shift relative to the crop box) and [zoom] >= 1f, then renders to a fresh 256 x 256
     * JPEG with zero EXIF metadata.
     */
    fun cropToSquare256(
        source: Bitmap,
        panXFraction: Float = 0f,
        panYFraction: Float = 0f,
        zoom: Float = 1f,
    ): ProcessedProfilePicture {
        require(source.width > 0 && source.height > 0) { "Source bitmap must be non-empty" }
        val safeZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val baseSide = min(source.width, source.height).toFloat()
        val cropSide = (baseSide / safeZoom).coerceIn(1f, baseSide)
        val maxShiftX = ((source.width - cropSide) / 2f).coerceAtLeast(0f)
        val maxShiftY = ((source.height - cropSide) / 2f).coerceAtLeast(0f)

        // Panning the image right (positive panX) reveals content further left in source coordinates.
        val shiftX = (-panXFraction.coerceIn(-1f, 1f)) * maxShiftX
        val shiftY = (-panYFraction.coerceIn(-1f, 1f)) * maxShiftY

        val centerX = source.width / 2f + shiftX
        val centerY = source.height / 2f + shiftY
        val left = (centerX - cropSide / 2f).coerceIn(0f, source.width - cropSide)
        val top = (centerY - cropSide / 2f).coerceIn(0f, source.height - cropSide)

        val srcRect = Rect(
            left.roundToInt().coerceIn(0, source.width - 1),
            top.roundToInt().coerceIn(0, source.height - 1),
            (left + cropSide).roundToInt().coerceIn(1, source.width),
            (top + cropSide).roundToInt().coerceIn(1, source.height),
        )
        val dstRect = Rect(0, 0, OUTPUT_SIZE_PX, OUTPUT_SIZE_PX)

        val output = Bitmap.createBitmap(OUTPUT_SIZE_PX, OUTPUT_SIZE_PX, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(BACKGROUND_COLOR)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, srcRect, dstRect, paint)

            val outStream = ByteArrayOutputStream(24 * 1024)
            if (!output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, outStream)) {
                throw MediaException.UnreadablePhoto("Could not encode cropped profile photo")
            }
            val bytes = outStream.toByteArray()
            if (bytes.isEmpty() || bytes.size.toLong() > MAX_ENCODED_BYTES) {
                throw MediaException.TooLarge("Profile photo exceeds maximum size")
            }
            val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()
            return ProcessedProfilePicture(
                bytes = bytes,
                sha256 = sha256,
                width = OUTPUT_SIZE_PX,
                height = OUTPUT_SIZE_PX,
                mimeType = ProcessedProfilePicture.MIME_JPEG,
            )
        } finally {
            output.recycle()
        }
    }

    /**
     * One-shot helper that decodes with EXIF orientation, crops to 256 x 256, and strips metadata.
     */
    fun processStreamTo256(
        openStream: () -> InputStream?,
        panXFraction: Float = 0f,
        panYFraction: Float = 0f,
        zoom: Float = 1f,
    ): ProcessedProfilePicture {
        val decoded = decodeSourceForCrop(openStream)
        return try {
            cropToSquare256(decoded, panXFraction = panXFraction, panYFraction = panYFraction, zoom = zoom)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    /**
     * Decodes a validated 256 x 256 personal photo byte array into an in-memory Bitmap.
     */
    fun decodeStoredBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    /**
     * Renders a circular masked bitmap from [source] at [targetSizePx] x [targetSizePx].
     */
    fun createCircularBitmap(source: Bitmap, targetSizePx: Int = OUTPUT_SIZE_PX): Bitmap {
        require(targetSizePx > 0) { "targetSizePx must be positive" }
        val minSide = min(source.width, source.height).toFloat().coerceAtLeast(1f)
        val cropLeft = (source.width - minSide) / 2f
        val cropTop = (source.height - minSide) / 2f
        val scale = targetSizePx.toFloat() / minSide

        val output = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val matrix = Matrix().apply {
            setTranslate(-cropLeft, -cropTop)
            postScale(scale, scale)
        }
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(matrix)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
        }
        val radius = targetSizePx / 2f
        canvas.drawCircle(radius, radius, radius, paint)
        return output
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
                return stream.use { BitmapFactory.decodeStream(it, null, opts) }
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
            throw MediaException.UnreadablePhoto("Not enough memory to rotate profile photo", e)
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdgePx) return bitmap
        val scale = maxEdgePx.toFloat() / longest.toFloat()
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    /**
     * Computes valid max pixel pan offsets for the circular crop preview matching [cropToSquare256].
     */
    fun maxPreviewPanFraction(zoom: Float): Float {
        return if (zoom <= MIN_ZOOM) 0f else 1f
    }

    /**
     * Checks whether [mimeType] is supported for a profile picture inside a backup payload.
     */
    fun isSupportedBackupMime(mimeType: String): Boolean {
        val lower = mimeType.lowercase(Locale.ROOT)
        return lower == ProcessedProfilePicture.MIME_JPEG || lower == ProcessedProfilePicture.MIME_PNG
    }
}
