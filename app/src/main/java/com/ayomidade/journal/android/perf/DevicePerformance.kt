package com.ayomidade.journal.android.perf

import android.app.ActivityManager
import android.content.Context

/**
 * Lightweight device capability helpers for cheap Android 8+ phones (2 GB RAM, small displays).
 * Lite mode defaults to enabled on low-RAM devices or devices with a low heap class.
 */
object DevicePerformance {

    const val LOW_MEMORY_CLASS_MB = 192
    const val STANDARD_MAX_CACHE_BYTES = 16 * 1024 * 1024
    const val STANDARD_MIN_CACHE_BYTES = 2 * 1024 * 1024
    const val LITE_MAX_CACHE_BYTES = 6 * 1024 * 1024
    const val LITE_MIN_CACHE_BYTES = 1 * 1024 * 1024

    const val STANDARD_THUMBNAIL_MAX_EDGE_PX = 512
    const val LITE_THUMBNAIL_MAX_EDGE_PX = 256

    /** Returns true when Android reports a low-RAM device or the heap class is constrained. */
    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return isLowRamDevice(am.isLowRamDevice, am.memoryClass)
    }

    fun isLowRamDevice(systemIsLowRam: Boolean, memoryClassMb: Int): Boolean =
        systemIsLowRam || (memoryClassMb in 1..LOW_MEMORY_CLASS_MB)

    fun memoryClassMb(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 128
        return am.memoryClass.coerceAtLeast(16)
    }

    /** Resolves effective Lite mode from explicit user override (null means auto from device). */
    fun resolveLiteMode(userOverride: Boolean?, context: Context): Boolean =
        userOverride ?: isLowRamDevice(context)

    fun resolveLiteMode(userOverride: Boolean?, systemIsLowRam: Boolean, memoryClassMb: Int): Boolean =
        userOverride ?: isLowRamDevice(systemIsLowRam, memoryClassMb)

    /** Sizes the in-memory bitmap cache from memory class and Lite mode state. */
    fun computeThumbnailCacheBytes(memoryClassMb: Int, isLiteMode: Boolean): Int {
        val heapBytes = memoryClassMb.coerceAtLeast(16).toLong() * 1024L * 1024L
        return if (isLiteMode) {
            (heapBytes / 16L).coerceIn(LITE_MIN_CACHE_BYTES.toLong(), LITE_MAX_CACHE_BYTES.toLong()).toInt()
        } else {
            (heapBytes / 8L).coerceIn(STANDARD_MIN_CACHE_BYTES.toLong(), STANDARD_MAX_CACHE_BYTES.toLong()).toInt()
        }
    }

    /** Target maximum edge for cached thumbnails. */
    fun thumbnailMaxEdgePx(isLiteMode: Boolean): Int =
        if (isLiteMode) LITE_THUMBNAIL_MAX_EDGE_PX else STANDARD_THUMBNAIL_MAX_EDGE_PX
}
