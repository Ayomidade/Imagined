package com.ayomidade.journal.android.model

data class JournalEntry(
    val id: Long,
    val uuid: String,
    val title: String,
    val body: String,
    val mood: Mood,
    val entryDate: CalendarDate,
    val tags: List<String>,
    val createdAt: Long,
    val updatedAt: Long,
)

data class DayGroup(
    val date: CalendarDate,
    val entries: List<JournalEntry>,
)

data class Draft(
    val key: Long,
    val entryId: Long?,
    val title: String,
    val body: String,
    val mood: Mood,
    val entryDate: CalendarDate,
    val tags: List<String>,
    val updatedAt: Long,
) {
    val isNewEntry: Boolean get() = entryId == null
    val hasMeaningfulContent: Boolean
        get() = title.isNotBlank() || body.isNotBlank() || tags.isNotEmpty()

    companion object {
        const val NEW_ENTRY_KEY = 0L
        fun keyFor(entryId: Long?): Long = entryId ?: NEW_ENTRY_KEY
    }
}

enum class AttachmentType(val storageValue: String) {
    PHOTO("photo"),
    AUDIO("audio");

    companion object {
        fun fromStorage(value: String): AttachmentType =
            entries.firstOrNull { it.storageValue == value } ?: PHOTO

        fun fromStorageOrNull(value: String): AttachmentType? =
            entries.firstOrNull { it.storageValue == value }
    }
}

enum class AttachmentState(val storageValue: String) {
    ACTIVE("ACTIVE"),
    PENDING_DELETE("PENDING_DELETE");

    companion object {
        fun fromStorage(value: String): AttachmentState =
            entries.firstOrNull { it.storageValue == value } ?: ACTIVE
    }
}

data class Attachment(
    val id: Long,
    val uuid: String,
    val entryId: Long?,
    val draftKey: Long?,
    val type: AttachmentType,
    val mimeType: String,
    val byteSize: Long,
    val durationMs: Long?,
    val width: Int?,
    val height: Int?,
    val sha256: String,
    val createdAt: Long,
    val state: AttachmentState,
    val isFileMissing: Boolean,
) {
    val isPhoto: Boolean get() = type == AttachmentType.PHOTO
    val isAudio: Boolean get() = type == AttachmentType.AUDIO
}

data class EntryAttachmentCounts(
    val entryId: Long,
    val photoCount: Int,
    val audioCount: Int,
) {
    val total: Int get() = photoCount + audioCount
}

data class MediaStorageStats(
    val attachmentCount: Int = 0,
    val totalBytes: Long = 0L,
)

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

enum class WeekStart(val storageValue: String) {
    MONDAY("monday"),
    SUNDAY("sunday");

    companion object {
        fun fromStorage(value: String?): WeekStart =
            entries.firstOrNull { it.storageValue == value } ?: MONDAY
    }
}

data class UserSettings(
    val biometricEnabled: Boolean = false,
    val allowScreenshots: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val weekStart: WeekStart = WeekStart.MONDAY,
    val onboardingComplete: Boolean = false,
    val lastBackupAt: Long? = null,
    val lastBackupEntryCount: Int = 0,
    val backupReminderDismissedUntil: Long = 0L,
    val safetySnapshotAt: Long? = null,
    val safetySnapshotEntryCount: Int = 0,
)

data class CalendarDaySummary(
    val entryDate: String,
    val entryCount: Int,
    /** Average of valid moods (1..5), or null when none of the day's entries have a mood. */
    val averageMood: Double?,
) {
    val roundedMood: Mood?
        get() = averageMood?.let { avg ->
            Mood.fromValue(kotlin.math.round(avg).toInt().coerceIn(1, 5))
        }
}

data class TagWithCount(
    val id: Long,
    val uuid: String,
    val name: String,
    val normalizedName: String,
    val entryCount: Int,
)

enum class TagSort {
    NAME,
    COUNT,
}

sealed interface TagRenameResult {
    data object Renamed : TagRenameResult
    data object InvalidName : TagRenameResult
    data object NotFound : TagRenameResult
    data class Conflict(val existingTag: TagWithCount) : TagRenameResult
}

enum class SearchSort {
    NEWEST,
    OLDEST,
}

enum class TagMatchMode {
    ANY,
    ALL,
}

enum class DateRangePreset {
    LAST_7_DAYS,
    LAST_30_DAYS,
    THIS_YEAR,
    CUSTOM,
}

data class SearchFilters(
    /** Normalized lowercase tag names. */
    val normalizedTags: Set<String> = emptySet(),
    val tagMatchMode: TagMatchMode = TagMatchMode.ANY,
    val minMood: Int? = null,
    val maxMood: Int? = null,
    val datePreset: DateRangePreset? = null,
    val startDate: CalendarDate? = null,
    val endDate: CalendarDate? = null,
    val hasPhotos: Boolean = false,
    val hasVoiceNotes: Boolean = false,
) {
    val hasMoodFilter: Boolean
        get() = minMood != null || maxMood != null

    val hasDateFilter: Boolean
        get() = startDate != null || endDate != null || datePreset != null

    val activeFilterCount: Int
        get() {
            var count = 0
            if (normalizedTags.isNotEmpty()) count++
            if (hasMoodFilter) count++
            if (hasDateFilter) count++
            if (hasPhotos) count++
            if (hasVoiceNotes) count++
            return count
        }

    val isEmpty: Boolean
        get() = activeFilterCount == 0
}

data class SearchCursor(
    val entryDate: String,
    val createdAt: Long,
    val id: Long,
)

data class SearchPage(
    val items: List<JournalEntry>,
    val attachmentCounts: Map<Long, EntryAttachmentCounts>,
    val totalCount: Int?,
    val nextCursor: SearchCursor?,
)

data class DeletedEntrySnapshot(
    val id: Long,
    val uuid: String,
    val title: String,
    val body: String,
    val mood: Mood,
    val entryDate: CalendarDate,
    val tags: List<String>,
    val createdAt: Long,
    val updatedAt: Long,
    val attachmentUuids: List<String> = emptyList(),
)
