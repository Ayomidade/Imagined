package com.ayomidade.journal.android.reminders

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.perf.DevicePerformance
import kotlin.math.min

/**
 * Builds and caches the circular launcher-portrait Bitmap used as the notification large icon.
 * Safe to call from BroadcastReceivers and WorkManager workers without leaking a Context.
 * Falls back cleanly to null if decoding fails so notifications still post with the small icon.
 */
object NotificationBranding {

    const val STANDARD_SIZE_PX = 256
    const val LITE_SIZE_PX = 192
    const val CENTER_CROP_FRACTION = 2f / 3f

    private val lock = Any()
    private val cache = HashMap<Int, Bitmap>(2)

    fun targetSizePx(isLiteMode: Boolean): Int =
        if (isLiteMode) LITE_SIZE_PX else STANDARD_SIZE_PX

    /**
     * Returns the cached circular portrait Bitmap sized for standard (256 px) or Lite mode
     * (192 px), or null if decoding fails. Never retains a reference to [context].
     */
    fun getLargeIcon(
        context: Context,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Bitmap? {
        val targetSize = targetSizePx(isLiteMode)
        synchronized(lock) {
            val cached = cache[targetSize]
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }
        val appContext = context.applicationContext ?: context
        val decoded = decodeLauncherPortrait(
            resources = appContext.resources,
            resId = R.drawable.velora_icon_foreground,
            targetSizePx = targetSize,
        ) ?: return null
        val circular = try {
            createCircularCroppedBitmap(decoded, targetSize)
        } catch (_: Throwable) {
            null
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
        if (circular == null) return null
        synchronized(lock) {
            val existing = cache[targetSize]
            if (existing != null && !existing.isRecycled) {
                circular.recycle()
                return existing
            }
            cache[targetSize] = circular
            return circular
        }
    }

    /**
     * Test-friendly entry point allowing custom decode logic (for example simulating decode failure)
     * while exercising the exact same crop, circular mask, and in-memory cache path.
     */
    internal fun getLargeIconWithDecoder(
        isLiteMode: Boolean,
        decoder: (targetSizePx: Int) -> Bitmap?,
    ): Bitmap? {
        val targetSize = targetSizePx(isLiteMode)
        synchronized(lock) {
            val cached = cache[targetSize]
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
            createCircularCroppedBitmap(decoded, targetSize)
        } catch (_: Throwable) {
            null
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
        if (circular == null) return null
        synchronized(lock) {
            val existing = cache[targetSize]
            if (existing != null && !existing.isRecycled) {
                circular.recycle()
                return existing
            }
            cache[targetSize] = circular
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

    private fun decodeLauncherPortrait(
        resources: Resources,
        resId: Int,
        targetSizePx: Int,
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeResource(resources, resId, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetSizePx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(resources, resId, decodeOpts)
        } catch (_: Throwable) {
            null
        }
    }
}
