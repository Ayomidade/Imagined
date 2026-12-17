package com.ayomidade.journal.android.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU cache for decrypted thumbnails and full-screen photos.
 * Always cleared when the app locks or enters the background.
 */
class MediaBitmapCache(
    private val mediaStore: MediaStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxCacheBytes: Int = defaultCacheBytes(),
) {
    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun getCachedThumbnail(uuid: String): Bitmap? = cache.get(thumbKey(uuid))

    fun getCachedFullPhoto(uuid: String): Bitmap? = cache.get(fullKey(uuid))

    suspend fun loadThumbnail(uuid: String): Bitmap? {
        cache.get(thumbKey(uuid))?.let { return it }
        return withContext(ioDispatcher) {
            cache.get(thumbKey(uuid))?.let { return@withContext it }
            val fromThumb = runCatching {
                if (!mediaStore.thumbFileExists(uuid)) return@runCatching null
                mediaStore.openThumbnailReader(uuid).use { reader ->
                    reader.openInputStream().use { BitmapFactory.decodeStream(it) }
                }
            }.getOrNull()

            if (fromThumb != null) {
                cache.put(thumbKey(uuid), fromThumb)
                return@withContext fromThumb
            }

            // Lazily regenerate encrypted thumbnail from encrypted full photo (for example after restore).
            val regenerated = runCatching {
                if (!mediaStore.mediaFileExists(uuid)) return@runCatching null
                val sampled = decodeEncryptedSampled(uuid, MediaLimits.THUMBNAIL_MAX_EDGE_PX)
                    ?: return@runCatching null
                val thumbBytes = PhotoProcessor.generateThumbnailBytes(sampled)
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
            val decoded = runCatching {
                if (!mediaStore.mediaFileExists(uuid)) return@runCatching null
                decodeEncryptedSampled(uuid, maxDimension)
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

    private fun decodeEncryptedSampled(uuid: String, maxDimension: Int): Bitmap? {
        mediaStore.openMediaReader(uuid).use { reader ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            reader.openInputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = PhotoProcessor.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
                inPreferredConfig = Bitmap.Config.ARGB_8888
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
        private const val MAX_CACHE_BYTES = 16 * 1024 * 1024

        private fun thumbKey(uuid: String): String = "thumb:$uuid"
        private fun fullKey(uuid: String): String = "full:$uuid"

        private fun defaultCacheBytes(): Int {
            val eighthHeap = (Runtime.getRuntime().maxMemory() / 8L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return minOf(MAX_CACHE_BYTES, eighthHeap).coerceAtLeast(2 * 1024 * 1024)
        }
    }
}
