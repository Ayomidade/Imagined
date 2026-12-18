package com.ayomidade.journal.android.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.ayomidade.journal.android.perf.DevicePerformance
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU cache for decrypted thumbnails and full-screen photos.
 * Sized from device memory class and Lite mode, and always cleared when the app locks
 * or enters the background.
 */
class MediaBitmapCache(
    private val mediaStore: MediaStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxCacheBytes: Int = defaultCacheBytes(),
    private val memoryClassMb: Int = defaultMemoryClassMb(),
    initialLiteMode: Boolean = false,
) {
    @Volatile
    private var liteMode: Boolean = initialLiteMode

    @Volatile
    private var cache: LruCache<String, Bitmap> = createCache(maxCacheBytes)

    val maxCacheBytes: Int
        get() = cache.maxSize()

    val isLiteMode: Boolean
        get() = liteMode

    /** Updates Lite mode dynamically and resizes the in-memory bitmap cache safely. */
    fun setLiteMode(enabled: Boolean) {
        if (liteMode == enabled) return
        liteMode = enabled
        val newLimit = DevicePerformance.computeThumbnailCacheBytes(memoryClassMb, enabled)
        cache.evictAll()
        cache = createCache(newLimit)
    }

    fun getCachedThumbnail(uuid: String): Bitmap? = cache.get(thumbKey(uuid))

    fun getCachedFullPhoto(uuid: String): Bitmap? = cache.get(fullKey(uuid))

    suspend fun loadThumbnail(uuid: String): Bitmap? {
        cache.get(thumbKey(uuid))?.let { return it }
        return withContext(ioDispatcher) {
            cache.get(thumbKey(uuid))?.let { return@withContext it }
            val currentLite = liteMode
            val targetMaxEdge = DevicePerformance.thumbnailMaxEdgePx(currentLite)
            val fromThumb = runCatching {
                if (!mediaStore.thumbFileExists(uuid)) return@runCatching null
                decodeThumbStream(uuid, targetMaxEdge, currentLite)
            }.getOrNull()

            if (fromThumb != null) {
                cache.put(thumbKey(uuid), fromThumb)
                return@withContext fromThumb
            }

            // Lazily regenerate encrypted thumbnail from encrypted full photo (for example after restore).
            val regenerated = runCatching {
                if (!mediaStore.mediaFileExists(uuid)) return@runCatching null
                val sampled = decodeEncryptedSampled(uuid, targetMaxEdge, preferRgb565 = currentLite)
                    ?: return@runCatching null
                val thumbBytes = PhotoProcessor.generateThumbnailBytes(sampled, targetMaxEdge)
                runCatching { mediaStore.writeThumbnailBytes(uuid, thumbBytes) }
                sampled
            }.getOrNull()

            if (regenerated != null) {
                cache.put(thumbKey(uuid), regenerated)
            }
            regenerated
        }
    }

    suspend fun loadFullPhoto(uuid: String, maxDimension: Int = MediaLimits.MAX_PHOTO_EDGE_PX): Bitmap? {
        cache.get(fullKey(uuid))?.let { return it }
        return withContext(ioDispatcher) {
            cache.get(fullKey(uuid))?.let { return@withContext it }
            val effectiveMax = if (liteMode) minOf(maxDimension, LITE_FULL_PHOTO_MAX_EDGE_PX) else maxDimension
            val decoded = runCatching {
                if (!mediaStore.mediaFileExists(uuid)) return@runCatching null
                decodeEncryptedSampled(uuid, effectiveMax, preferRgb565 = liteMode)
            }.getOrNull()
            if (decoded != null) {
                cache.put(fullKey(uuid), decoded)
            }
            decoded
        }
    }

    fun remove(uuid: String) {
        cache.remove(thumbKey(uuid))
        cache.remove(fullKey(uuid))
    }

    fun clear() {
        cache.evictAll()
    }

    private fun decodeThumbStream(uuid: String, targetMaxEdge: Int, currentLite: Boolean): Bitmap? {
        mediaStore.openThumbnailReader(uuid).use { reader ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            reader.openInputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = PhotoProcessor.calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetMaxEdge)
                inPreferredConfig = if (currentLite) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            return try {
                reader.openInputStream().use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (_: OutOfMemoryError) {
                opts.inSampleSize *= 2
                reader.openInputStream().use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }
    }

    private fun decodeEncryptedSampled(uuid: String, maxDimension: Int, preferRgb565: Boolean): Bitmap? {
        mediaStore.openMediaReader(uuid).use { reader ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            reader.openInputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = PhotoProcessor.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
                inPreferredConfig = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            return try {
                reader.openInputStream().use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (_: OutOfMemoryError) {
                opts.inSampleSize *= 2
                reader.openInputStream().use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }
    }

    companion object {
        private const val LITE_FULL_PHOTO_MAX_EDGE_PX = 1280

        private fun createCache(maxBytes: Int): LruCache<String, Bitmap> =
            object : LruCache<String, Bitmap>(maxBytes.coerceAtLeast(DevicePerformance.LITE_MIN_CACHE_BYTES)) {
                override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
            }

        private fun thumbKey(uuid: String): String = "thumb:$uuid"
        private fun fullKey(uuid: String): String = "full:$uuid"

        private fun defaultMemoryClassMb(): Int {
            val maxMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt()
            return maxMb.coerceAtLeast(16)
        }

        private fun defaultCacheBytes(): Int =
            DevicePerformance.computeThumbnailCacheBytes(defaultMemoryClassMb(), isLiteMode = false)
    }
}
