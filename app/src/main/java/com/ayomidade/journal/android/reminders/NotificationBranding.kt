package com.ayomidade.journal.android.reminders

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import com.ayomidade.journal.android.media.DefaultAvatar
import com.ayomidade.journal.android.media.EncryptedMediaReader
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.media.ProfilePictureStore
import com.ayomidade.journal.android.perf.DevicePerformance
import kotlin.math.min

/**
 * Builds and caches the circular portrait Bitmap used as the notification large icon.
 * Uses the user's encrypted personal picture when present, otherwise falls back to
 * [DefaultAvatar.ICON_DRAWABLE_RES]. Safe to call from BroadcastReceivers and WorkManager workers
 * without leaking a Context. Falls back cleanly to null if decoding fails so notifications still
 * post with the small silhouette icon.
 */
object NotificationBranding {

    const val STANDARD_SIZE_PX = 256
    const val LITE_SIZE_PX = 192
    const val CENTER_CROP_FRACTION = 2f / 3f

    private data class CacheKey(val targetSizePx: Int, val sourceStamp: String)

    private val lock = Any()
    private val cache = HashMap<CacheKey, Bitmap>(4)

    fun targetSizePx(isLiteMode: Boolean): Int =
        if (isLiteMode) LITE_SIZE_PX else STANDARD_SIZE_PX

    /**
     * Returns the cached circular portrait Bitmap sized for standard (256 px) or Lite mode
     * (192 px), or null if decoding fails. Rebuilds automatically whenever the encrypted
     * personal picture file changes or is removed. Never retains a reference to [context].
     */
    fun getLargeIcon(
        context: Context,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Bitmap? {
        val appContext = context.applicationContext ?: context
        val customFile = runCatching { ProfilePictureStore.encryptedFile(appContext) }.getOrNull()
        val hasCustom = customFile != null && customFile.isFile && customFile.length() > 0L
        val stamp = if (hasCustom && customFile != null) {
            "custom:${customFile.lastModified()}:${customFile.length()}"
        } else {
            "default:${DefaultAvatar.ICON_DRAWABLE_RES}"
        }
        val targetSize = targetSizePx(isLiteMode)
        val cacheKey = CacheKey(targetSize, stamp)

        synchronized(lock) {
            val cached = cache[cacheKey]
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }

        val circular: Bitmap? = if (hasCustom && customFile != null) {
            decodeCustomPictureCircular(appContext, customFile, targetSize)
                ?: decodeDefaultCircular(appContext, targetSize)
        } else {
            decodeDefaultCircular(appContext, targetSize)
        }
        if (circular == null) return null

        synchronized(lock) {
            val existing = cache[cacheKey]
            if (existing != null && !existing.isRecycled) {
                circular.recycle()
                return existing
            }
            // Keep cache tiny (drop stale stamps for this target size).
            cache.keys.removeAll { it.targetSizePx == targetSize && it != cacheKey }
            cache[cacheKey] = circular
            return circular
        }
    }

    /**
     * Test-friendly entry point allowing custom decode logic (for example simulating decode failure
     * or injecting a personal picture) while exercising the exact same crop, circular mask, and
     * in-memory cache path.
     */
    internal fun getLargeIconWithDecoder(
        isLiteMode: Boolean,
        sourceStamp: String = "default",
        applyCenterCrop: Boolean = true,
        decoder: (targetSizePx: Int) -> Bitmap?,
    ): Bitmap? {
        val targetSize = targetSizePx(isLiteMode)
        val cacheKey = CacheKey(targetSize, sourceStamp)
        synchronized(lock) {
            val cached = cache[cacheKey]
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }
        val decoded = try {
            decoder(targetSize)
        } catch (_: Throwable) {
            null
        } ?: return null
        val circular = try {
            if (applyCenterCrop) {
                createCircularCroppedBitmap(decoded, targetSize)
            } else {
                ProfilePictureProcessor.createCircularBitmap(decoded, targetSize)
            }
        } catch (_: Throwable) {
            null
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
        if (circular == null) return null
        synchronized(lock) {
            val existing = cache[cacheKey]
            if (existing != null && !existing.isRecycled) {
                circular.recycle()
                return existing
            }
            cache.keys.removeAll { it.targetSizePx == targetSize && it != cacheKey }
            cache[cacheKey] = circular
            return circular
        }
    }

    internal fun clearCache() {
        synchronized(lock) {
            cache.clear()
        }
    }

    internal fun computeInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        targetSizePx: Int,
    ): Int {
        val croppedMinSide = (min(srcWidth, srcHeight) * CENTER_CROP_FRACTION).toInt()
        if (croppedMinSide <= 0 || targetSizePx <= 0) return 1
        var sampleSize = 1
        while ((croppedMinSide / (sampleSize * 2)) >= targetSizePx) {
            sampleSize *= 2
        }
        return sampleSize
    }

    internal fun createCircularCroppedBitmap(
        source: Bitmap,
        targetSizePx: Int,
    ): Bitmap {
        require(targetSizePx > 0) { "targetSizePx must be positive" }
        val minSide = min(source.width, source.height).toFloat()
        val cropSide = (minSide * CENTER_CROP_FRACTION).coerceAtLeast(1f)
        val cropLeft = (source.width - cropSide) / 2f
        val cropTop = (source.height - cropSide) / 2f
        val scale = targetSizePx.toFloat() / cropSide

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

    private fun decodeCustomPictureCircular(
        appContext: Context,
        customFile: java.io.File,
        targetSizePx: Int,
    ): Bitmap? {
        val keyManager = MediaKeyManager(appContext)
        return try {
            val bytes = keyManager.withKey { key ->
                EncryptedMediaReader(customFile, key, ProfilePictureStore.BINDING_ID).use { reader ->
                    reader.readAllBytes()
                }
            }
            val decoded = try {
                ProfilePictureProcessor.decodeStoredBitmap(bytes)
            } finally {
                bytes.fill(0)
            } ?: return null
            try {
                ProfilePictureProcessor.createCircularBitmap(decoded, targetSizePx)
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } catch (_: Throwable) {
            null
        } finally {
            keyManager.clearCachedKey()
        }
    }

    private fun decodeDefaultCircular(
        context: Context,
        targetSizePx: Int,
    ): Bitmap? {
        val decoded = DefaultAvatar.renderDefaultMarkBitmap(context, targetSizePx) ?: return null
        return try {
            ProfilePictureProcessor.createCircularBitmap(decoded, targetSizePx)
        } catch (_: Throwable) {
            null
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }
}
