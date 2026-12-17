package com.ayomidade.journal.android.media

import java.util.Locale

object MediaLimits {
    const val MAX_ATTACHMENTS_PER_ENTRY = 6
    const val MAX_PHOTO_BYTES = 2L * 1024L * 1024L
    const val MAX_AUDIO_BYTES = 5L * 1024L * 1024L
    const val MAX_AUDIO_DURATION_MS = 120_000L
    const val AUDIO_WARNING_DURATION_MS = 105_000L
    const val MIN_FREE_SPACE_BYTES = 100L * 1024L * 1024L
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
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
