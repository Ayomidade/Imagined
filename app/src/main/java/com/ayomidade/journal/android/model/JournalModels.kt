package com.ayomidade.journal.android.model

import com.ayomidade.journal.android.letters.EntryKind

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
    val pinnedAt: Long? = null,
    val hidden: Boolean = false,
    val kind: EntryKind = EntryKind.ENTRY,
    val sealedUntil: CalendarDate? = null,
    val sealedAt: Long? = null,
    val openedAt: Long? = null,
    val openedEarly: Boolean = false,
    val label: String? = null,
    val moodNow: Mood? = null,
) {
    val isPinned: Boolean get() = pinnedAt != null
    val isLetter: Boolean get() = kind == EntryKind.LETTER
    val isOpenedLetter: Boolean get() = kind == EntryKind.LETTER && openedAt != null
}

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
        const val NEW_VAULT_ENTRY_KEY = -1L
        const val NEW_LETTER_KEY = -2L
        fun keyFor(entryId: Long?, isVault: Boolean = false): Long =
            entryId ?: if (isVault) NEW_VAULT_ENTRY_KEY else NEW_ENTRY_KEY
    }
}

enum class EntryVisibilityFilter {
    VISIBLE_ONLY,
    HIDDEN_ONLY,
    ALL,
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
    val audioCount: Int = 0,
    val audioBytes: Long = 0L,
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
    val showPromptOfTheDay: Boolean = true,
    val showOnThisDay: Boolean = true,
    val showStreaks: Boolean = true,
    val writingReminderEnabled: Boolean = false,
    val writingReminderHour: Int = 20,
    val writingReminderMinute: Int = 0,
    /** ISO day-of-week values: 1 = Monday through 7 = Sunday. */
    val writingReminderDays: Set<Int> = DEFAULT_REMINDER_DAYS,
    val backupReminderEnabled: Boolean = false,
    /** Local-only ISO yyyy-MM-dd when an entry exists for today, so alarms never unlock Room. */
    val writtenTodayDateIso: String? = null,
    /** Local-only cached total entry count for offline backup-reminder alarm evaluation. */
    val cachedEntryCount: Int = 0,
    /** Local-only ISO yyyy-MM-dd when the last backup-reminder notification was posted. */
    val lastBackupNotificationDateIso: String? = null,
    /** Local-only automatic backup schedule settings (never exported in backups). */
    val autoBackupEnabled: Boolean = false,
    val autoBackupFrequency: com.ayomidade.journal.android.backup.AutoBackupFrequency =
        com.ayomidade.journal.android.backup.AutoBackupFrequency.WEEKLY,
    val autoBackupEntryInterval: Int = com.ayomidade.journal.android.backup.AutoBackupFrequency.DEFAULT_ENTRY_INTERVAL,
    val autoBackupRequiresCharging: Boolean = false,
    /** Local-only counter reset whenever a destination or manual backup finishes. */
    val entriesSinceLastAutoBackup: Int = 0,
    /** Local-only cached destination timestamps so alarms never open Room. */
    val cachedFolderBackupAt: Long? = null,
    val cachedCloudBackupAt: Long? = null,
    val cachedDestinationNeedsAttention: Boolean = false,
    /** Time of day (local wall clock) when letter-ready notifications fire; exported in backup v5. */
    val letterNotificationHour: Int = com.ayomidade.journal.android.letters.LetterConstants.DEFAULT_NOTIFICATION_HOUR,
    val letterNotificationMinute: Int = com.ayomidade.journal.android.letters.LetterConstants.DEFAULT_NOTIFICATION_MINUTE,
    /** Local-only UTC high-water mark so clock rollback never re-seals a ready letter. */
    val letterHighWaterMarkUtcMillis: Long = 0L,
    /** Local-only sorted ISO dates of pending unopened letters so alarms never open Room. */
    val cachedLetterOpenDates: Set<String> = emptySet(),
    /** Local-only ISO yyyy-MM-dd when the last letter-ready notification was posted. */
    val lastLetterNotificationDateIso: String? = null,
    /** Local-only flag tracking whether the first-seal notification explanation was shown. */
    val hasSeenLetterNotificationPrompt: Boolean = false,
    /** Patterns master switch; exported in backup settings. */
    val patternsEnabled: Boolean = true,
    /** Pattern types hidden by the user; exported in backup settings. */
    val hiddenPatternTypes: Set<com.ayomidade.journal.android.patterns.PatternType> = emptySet(),
    /** Whether the weekly review ("Your week") card and screen are enabled; exported in backup settings. */
    val weeklyReviewEnabled: Boolean = true,
    /** Optional generic Sunday-evening notification for "Your week" (off by default); exported in backup settings. */
    val weeklyReviewNotificationEnabled: Boolean = false,
    val weeklyReviewNotificationHour: Int = DEFAULT_WEEKLY_REVIEW_HOUR,
    val weeklyReviewNotificationMinute: Int = DEFAULT_WEEKLY_REVIEW_MINUTE,
    /** Local-only ISO yyyy-MM-dd when the last weekly-review notification was posted. */
    val lastWeeklyReviewNotificationDateIso: String? = null,
    /** Selected in-app language (per-app locale); local-only preference. */
    val appLanguage: com.ayomidade.journal.android.i18n.AppLanguage =
        com.ayomidade.journal.android.i18n.AppLanguage.SYSTEM,
    /** Local-only Lite mode override: null means auto (on for low-RAM devices), true=on, false=off. */
    val liteModeOverride: Boolean? = null,
    /** Optional generic Dec 20 notification for Year in Review (off by default); local-only preference. */
    val yearRecapNotificationEnabled: Boolean = false,
    val yearRecapNotificationHour: Int = DEFAULT_YEAR_RECAP_HOUR,
    val yearRecapNotificationMinute: Int = DEFAULT_YEAR_RECAP_MINUTE,
    /** Local-only year for which the Year in Review notification was last posted. */
    val lastYearRecapNotificationYear: Int? = null,
    /** Local-only flag tracking whether the first-share recap privacy notice was shown. */
    val hasSeenRecapShareNotice: Boolean = false,
    /** Local-only backup counts per calendar year (counts only, never exported). */
    val yearlyBackupCounts: Map<Int, Int> = emptyMap(),
    /** Whether notifications include the decorative circular portrait large icon; exported in backup settings. */
    val showNotificationPortrait: Boolean = true,
    /** Whether the user has completed or skipped the 6-card onboarding tour; exported in backup settings. */
    val hasSeenTour: Boolean = false,
    /** Whether the one-time update card for existing users has been dismissed or opened; exported in backup settings. */
    val hasSeenTourUpdateCard: Boolean = false,
    /** Local-only flag set on fresh PIN setup so the tour opens after the optional restore step. */
    val pendingInitialTour: Boolean = false,
    /** Local-only flag remembering whether a personal picture existed before the last Replace restore. */
    val safetySnapshotHadProfilePicture: Boolean = false,
    /** Local-only metadata for the encrypted personal picture on disk (exported via manifest in backup v6). */
    val profilePictureSha256: String? = null,
    val profilePictureUpdatedAt: Long = 0L,
) {
    companion object {
        val DEFAULT_REMINDER_DAYS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7)
        const val DEFAULT_WEEKLY_REVIEW_HOUR = 19
        const val DEFAULT_WEEKLY_REVIEW_MINUTE = 0
        const val DEFAULT_YEAR_RECAP_HOUR = 18
        const val DEFAULT_YEAR_RECAP_MINUTE = 0
    }
}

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
    val pinnedAt: Long? = null,
    val hidden: Boolean = false,
    val kind: EntryKind = EntryKind.ENTRY,
    val sealedUntil: CalendarDate? = null,
    val sealedAt: Long? = null,
    val openedAt: Long? = null,
    val openedEarly: Boolean = false,
    val label: String? = null,
    val moodNow: Mood? = null,
)

sealed interface PinToggleResult {
    data object Pinned : PinToggleResult
    data class Unpinned(val previousPinnedAt: Long) : PinToggleResult
    data object LimitReached : PinToggleResult
    data object NotFound : PinToggleResult
}

data class JournalTemplate(
    val id: Long,
    val uuid: String,
    val name: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sortOrder: Int,
)

data class EntryTextSlice(
    val id: Long,
    val title: String,
    val body: String,
)

data class InsightsDayAggregate(
    val entryDate: String,
    val entryCount: Int,
    val moodSum: Int,
    val moodCount: Int,
) {
    val averageMood: Double?
        get() = if (moodCount > 0) moodSum.toDouble() / moodCount.toDouble() else null
}

data class MoodCountRow(
    val mood: Int,
    val count: Int,
)

data class InsightsRevision(
    val entryCount: Int = 0,
    val maxUpdatedAt: Long? = null,
)

enum class MoodTrendRange {
    LAST_7_DAYS,
    LAST_30_DAYS,
    LAST_12_MONTHS,
}

data class MoodTrendPoint(
    val label: String,
    val fullLabel: String,
    /** Average mood in 1.0..5.0, or null when no mood was recorded in this bucket. */
    val averageMood: Double?,
    val moodCount: Int,
)

data class WeekdayCount(
    /** ISO day of week: 1 = Monday through 7 = Sunday. */
    val dayOfWeekIso: Int,
    val count: Int,
)

data class StreakSummary(
    val current: Int = 0,
    val longest: Int = 0,
)

data class InsightsData(
    val streaks: StreakSummary = StreakSummary(),
    val thisWeekCount: Int = 0,
    val thisMonthCount: Int = 0,
    val allTimeCount: Int = 0,
    val totalWords: Long = 0L,
    val moodTrend7Days: List<MoodTrendPoint> = emptyList(),
    val moodTrend30Days: List<MoodTrendPoint> = emptyList(),
    val moodTrend12Months: List<MoodTrendPoint> = emptyList(),
    val moodCounts: Map<Mood, Int> = emptyMap(),
    val weekdayCounts: List<WeekdayCount> = emptyList(),
    val topTags: List<TagWithCount> = emptyList(),
) {
    fun trendFor(range: MoodTrendRange): List<MoodTrendPoint> = when (range) {
        MoodTrendRange.LAST_7_DAYS -> moodTrend7Days
        MoodTrendRange.LAST_30_DAYS -> moodTrend30Days
        MoodTrendRange.LAST_12_MONTHS -> moodTrend12Months
    }
}

data class TimelineInsightsPreview(
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val thisWeekCount: Int = 0,
    val thisMonthCount: Int = 0,
    val allTimeCount: Int = 0,
)
