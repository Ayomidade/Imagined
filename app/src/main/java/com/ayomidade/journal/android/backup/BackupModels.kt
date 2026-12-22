package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
data class BackupAttachment(
    val uuid: String,
    val entryUuid: String,
    val type: String,
    val mimeType: String,
    val byteSize: Long,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val sha256: String,
    val createdAt: Long,
)

@Serializable
data class BackupProfilePicture(
    val mimeType: String,
    val byteSize: Long,
    val sha256: String,
    val updatedAt: Long = 0L,
)

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val schemaVersion: Int,
    val createdAt: Long,
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int,
    val totalAttachmentBytes: Long = 0L,
    val attachments: List<BackupAttachment> = emptyList(),
    val templateCount: Int? = null,
    val profilePicture: BackupProfilePicture? = null,
)

@Serializable
data class BackupEntry(
    val uuid: String,
    val title: String,
    val body: String,
    val mood: Int,
    val entryDate: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinnedAt: Long? = null,
    val hidden: Boolean = false,
    val kind: String = "ENTRY",
    val sealedUntil: String? = null,
    val sealedAt: Long? = null,
    val openedAt: Long? = null,
    val openedEarly: Boolean = false,
    val label: String? = null,
    val moodNow: Int? = null,
)

@Serializable
data class BackupTag(
    val uuid: String,
    val name: String,
)

@Serializable
data class BackupEntryTag(
    val entryUuid: String,
    val tagUuid: String,
)

@Serializable
data class BackupTheme(
    val themeMode: String,
    val dynamicColor: Boolean,
)

@Serializable
data class BackupTemplate(
    val uuid: String,
    val name: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sortOrder: Int = 0,
)

@Serializable
data class BackupSettings(
    val weekStart: String? = null,
    val showPromptOfTheDay: Boolean? = null,
    val showOnThisDay: Boolean? = null,
    val showStreaks: Boolean? = null,
    val writingReminderEnabled: Boolean? = null,
    val writingReminderHour: Int? = null,
    val writingReminderMinute: Int? = null,
    val writingReminderDays: List<Int>? = null,
    val backupReminderEnabled: Boolean? = null,
    val letterNotificationHour: Int? = null,
    val letterNotificationMinute: Int? = null,
    val patternsEnabled: Boolean? = null,
    val hiddenPatternTypes: List<String>? = null,
    val weeklyReviewEnabled: Boolean? = null,
    val weeklyReviewNotificationEnabled: Boolean? = null,
    val weeklyReviewNotificationHour: Int? = null,
    val weeklyReviewNotificationMinute: Int? = null,
    val showNotificationPortrait: Boolean? = null,
    val hasSeenTour: Boolean? = null,
    val hasSeenTourUpdateCard: Boolean? = null,
)

@Serializable
data class BackupData(
    val entries: List<BackupEntry>,
    val tags: List<BackupTag>,
    val entryTags: List<BackupEntryTag>,
    val theme: BackupTheme? = null,
    val templates: List<BackupTemplate> = emptyList(),
    val settings: BackupSettings? = null,
)

data class BackupEstimate(
    val entryCount: Int,
    val attachmentCount: Int,
    val totalAttachmentBytes: Long,
    val estimatedTotalBytes: Long,
    val freeSpaceBytes: Long,
    val hasEnoughSpace: Boolean,
)

data class BackupPreview(
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int = 0,
    val totalAttachmentBytes: Long = 0L,
    val earliestDate: CalendarDate?,
    val latestDate: CalendarDate?,
    val createdAt: Long,
)

data class ParsedBackup(
    val manifest: BackupManifest,
    val data: BackupData,
    val preview: BackupPreview,
)

enum class RestoreMode {
    MERGE,
    REPLACE,
}

data class RestoreResult(
    val mode: RestoreMode,
    val addedCount: Int,
    val updatedCount: Int,
    val unchangedCount: Int,
    val totalEntries: Int,
    val totalTags: Int,
    val restoredAttachments: Int = 0,
)

data class ExportResult(
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int = 0,
    val createdAt: Long,
)

enum class BackupStage {
    PREPARING_KEY,
    WRITING_BACKUP,
    VERIFYING_BACKUP,
    READING_BACKUP,
    STAGING_MEDIA,
    SAVING_SNAPSHOT,
    RESTORING,
    UNDOING_RESTORE,
}

data class BackupProgress(
    val stage: BackupStage,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L,
    val isCancellable: Boolean = true,
)

enum class PassphraseStrength {
    EMPTY,
    TOO_SHORT,
    FAIR,
    GOOD,
    STRONG,
}

const val MIN_PASSPHRASE_LENGTH = 10

fun evaluatePassphraseStrength(passphrase: CharSequence): PassphraseStrength {
    val length = passphrase.length
    if (length == 0) return PassphraseStrength.EMPTY
    if (length < MIN_PASSPHRASE_LENGTH) return PassphraseStrength.TOO_SHORT
    var classes = 0
    if (passphrase.any { it.isLowerCase() }) classes++
    if (passphrase.any { it.isUpperCase() }) classes++
    if (passphrase.any { it.isDigit() }) classes++
    if (passphrase.any { !it.isLetterOrDigit() }) classes++
    return when {
        length >= 16 && classes >= 3 -> PassphraseStrength.STRONG
        length >= 18 -> PassphraseStrength.STRONG
        length >= 12 && classes >= 2 -> PassphraseStrength.GOOD
        else -> PassphraseStrength.FAIR
    }
}

sealed class BackupException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class WrongPassphrase(cause: Throwable? = null) : BackupException("Wrong passphrase", cause)
    class CorruptFile(cause: Throwable? = null) : BackupException("Corrupt backup file", cause)
    class UnsupportedVersion(val version: Int? = null, cause: Throwable? = null) :
        BackupException("Unsupported backup version", cause)
    class MissingMedia(cause: Throwable? = null) : BackupException("An attachment file is missing", cause)
    class InsufficientSpace(cause: Throwable? = null) : BackupException("Not enough free storage space", cause)
    class Cancelled(cause: Throwable? = null) : BackupException("Operation cancelled", cause)
    class IoError(cause: Throwable? = null) : BackupException("Could not read or write backup", cause)
}

fun Throwable.findBackupException(): BackupException? {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth < 12) {
        if (current is BackupException) return current
        current = current.cause
        depth++
    }
    return null
}
