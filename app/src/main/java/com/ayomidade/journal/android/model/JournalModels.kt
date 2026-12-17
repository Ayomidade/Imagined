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
    }
}

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class UserSettings(
    val biometricEnabled: Boolean = false,
    val allowScreenshots: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val onboardingComplete: Boolean = false,
    val lastBackupAt: Long? = null,
    val lastBackupEntryCount: Int = 0,
    val backupReminderDismissedUntil: Long = 0L,
    val safetySnapshotAt: Long? = null,
    val safetySnapshotEntryCount: Int = 0,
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
)
