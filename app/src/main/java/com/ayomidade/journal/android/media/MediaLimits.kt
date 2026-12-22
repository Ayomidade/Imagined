package com.ayomidade.journal.android.media

import java.util.Locale

object MediaLimits {
    const val MAX_ATTACHMENTS_PER_ENTRY = 6
    const val MAX_PHOTO_BYTES = 2L * 1024L * 1024L
    const val MAX_AUDIO_BYTES = 25L * 1024L * 1024L
    const val MAX_AUDIO_DURATION_MS = 3_600_000L
    const val AUDIO_WARNING_DURATION_MS = 55L * 60_000L
    const val AUDIO_SEGMENT_DURATION_MS = 5L * 60_000L
    const val AUDIO_CHANNELS = 1
    const val AUDIO_SAMPLE_RATE_HZ = 16_000
    const val AUDIO_BITRATE_BPS = 32_000
    /** Mono AAC at 32 kbps produces 14.4 MB payload per hour (~15 MB with MP4 container overhead). */
    const val ESTIMATED_AUDIO_BYTES_PER_HOUR = 15L * 1024L * 1024L
    const val MIN_FREE_SPACE_BYTES = 100L * 1024L * 1024L
    const val MIN_FREE_SPACE_DURING_RECORDING_BYTES = 50L * 1024L * 1024L
    const val BACKUP_SPACE_HEADROOM_BYTES = 16L * 1024L * 1024L
    const val UNDO_DELETE_WINDOW_MS = 15_000L
    const val MAX_PHOTO_EDGE_PX = 2048
    const val THUMBNAIL_MAX_EDGE_PX = 384
    const val DEFAULT_CHUNK_SIZE = 65_536
}

sealed class MediaException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class LimitReached(message: String = "Attachment limit reached") : MediaException(message)
    class LowSpace(message: String = "Not enough free storage") : MediaException(message)
    class UnreadablePhoto(message: String = "Could not decode photo", cause: Throwable? = null) :
        MediaException(message, cause)

    class TooLarge(message: String = "Attachment exceeds size limit") : MediaException(message)
    class AudioTooLong(message: String = "Voice note exceeds duration limit") : MediaException(message)
    class MissingFile(message: String = "Encrypted media file is missing") : MediaException(message)
    class CorruptFile(message: String = "Encrypted media file is corrupt or tampered", cause: Throwable? = null) :
        MediaException(message, cause)

    class IoError(message: String = "Media input/output error", cause: Throwable? = null) :
        MediaException(message, cause)
}

fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", safe / kb)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / mb)
        else -> String.format(Locale.US, "%.2f GB", safe / gb)
    }
}

fun formatMediaDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
}
