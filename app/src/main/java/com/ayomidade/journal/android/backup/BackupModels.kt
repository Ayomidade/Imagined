package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val schemaVersion: Int,
    val createdAt: Long,
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int,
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
data class BackupData(
    val entries: List<BackupEntry>,
    val tags: List<BackupTag>,
    val entryTags: List<BackupEntryTag>,
    val theme: BackupTheme? = null,
)

data class BackupPreview(
    val entryCount: Int,
    val tagCount: Int,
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
)

data class ExportResult(
    val entryCount: Int,
    val tagCount: Int,
    val createdAt: Long,
)

enum class BackupStage {
    PREPARING_KEY,
    WRITING_BACKUP,
    VERIFYING_BACKUP,
    READING_BACKUP,
    SAVING_SNAPSHOT,
    RESTORING,
    UNDOING_RESTORE,
}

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
