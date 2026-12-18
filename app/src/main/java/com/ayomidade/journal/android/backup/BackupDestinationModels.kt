package com.ayomidade.journal.android.backup

import com.ayomidade.journal.android.model.CalendarDate

enum class BackupDestinationType(val storageValue: String) {
    LOCAL_FOLDER("local_folder"),
    CLOUD_FILE("cloud_file");

    companion object {
        fun fromStorage(value: String?): BackupDestinationType =
            entries.firstOrNull { it.storageValue == value } ?: LOCAL_FOLDER
    }
}

enum class BackupDestinationStatus(val storageValue: String) {
    NEVER_RUN("never_run"),
    VERIFIED("verified"),
    SAVED_UNVERIFIED("saved_unverified"),
    FAILED("failed"),
    NEEDS_ATTENTION("needs_attention");

    val isSuccess: Boolean
        get() = this == VERIFIED || this == SAVED_UNVERIFIED

    companion object {
        fun fromStorage(value: String?): BackupDestinationStatus =
            entries.firstOrNull { it.storageValue == value } ?: NEVER_RUN
    }
}

data class BackupDestination(
    val id: Long,
    val type: BackupDestinationType,
    val label: String,
    val uri: String,
    val lastAttemptAt: Long?,
    val lastSuccessAt: Long?,
    val lastStatus: BackupDestinationStatus,
    val lastSizeBytes: Long?,
    val keepCount: Int,
    val enabled: Boolean,
) {
    companion object {
        const val DEFAULT_KEEP_COUNT = 5
        const val MIN_KEEP_COUNT = 1
        const val MAX_KEEP_COUNT = 20

        fun clampKeepCount(value: Int): Int = value.coerceIn(MIN_KEEP_COUNT, MAX_KEEP_COUNT)
    }
}

enum class BackupHealthLevel {
    PROTECTED,
    PARTLY_PROTECTED,
    NOT_PROTECTED,
}

data class BackupHealthSnapshot(
    val level: BackupHealthLevel = BackupHealthLevel.NOT_PROTECTED,
    val hasPhoneCopy: Boolean = true,
    val hasFolderCopy: Boolean = false,
    val hasCloudCopy: Boolean = false,
    val lastFolderSuccessAt: Long? = null,
    val lastCloudSuccessAt: Long? = null,
    val lastAnySuccessAt: Long? = null,
    val needsAttentionCount: Int = 0,
    val enabledDestinationCount: Int = 0,
    val hasAnyFolderDestination: Boolean = false,
    val hasAnyCloudDestination: Boolean = false,
) {
    val hasAttentionNeeded: Boolean get() = needsAttentionCount > 0
}

enum class AutoBackupFrequency(val storageValue: String) {
    DAILY("daily"),
    WEEKLY("weekly"),
    AFTER_ENTRIES("after_entries");

    companion object {
        fun fromStorage(value: String?): AutoBackupFrequency =
            entries.firstOrNull { it.storageValue == value } ?: WEEKLY

        const val DEFAULT_ENTRY_INTERVAL = 5
        const val MIN_ENTRY_INTERVAL = 1
        const val MAX_ENTRY_INTERVAL = 50

        fun clampEntryInterval(value: Int): Int = value.coerceIn(MIN_ENTRY_INTERVAL, MAX_ENTRY_INTERVAL)
    }
}

data class DestinationRunOutcome(
    val destinationId: Long,
    val destinationLabel: String,
    val type: BackupDestinationType,
    val status: BackupDestinationStatus,
    val sizeBytes: Long? = null,
    val rotatedCount: Int = 0,
    val isTransientError: Boolean = false,
    val isInsufficientSpace: Boolean = false,
    val isPermissionLost: Boolean = false,
)

data class BackupAllResult(
    val outcomes: List<DestinationRunOutcome>,
    val createdAt: Long,
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int,
) {
    val succeededCount: Int get() = outcomes.count { it.status.isSuccess }
    val verifiedCount: Int get() = outcomes.count { it.status == BackupDestinationStatus.VERIFIED }
    val unverifiedCount: Int get() = outcomes.count { it.status == BackupDestinationStatus.SAVED_UNVERIFIED }
    val needsAttentionCount: Int get() = outcomes.count { it.status == BackupDestinationStatus.NEEDS_ATTENTION }
    val failedCount: Int get() = outcomes.count { it.status == BackupDestinationStatus.FAILED }
    val anySucceeded: Boolean get() = succeededCount > 0
    val anyNeedsAttention: Boolean get() = needsAttentionCount > 0
    val anyFailed: Boolean get() = failedCount > 0
    val anyTransientFailure: Boolean get() = outcomes.any { it.status == BackupDestinationStatus.FAILED && it.isTransientError }
}

data class StagedBackup(
    val exportResult: ExportResult,
    val visibleEntryCount: Int,
    val sizeBytes: Long,
    val sha256Hex: String,
)

data class BackupDryRunResult(
    val entryCount: Int,
    val tagCount: Int,
    val attachmentCount: Int,
    val totalAttachmentBytes: Long,
    val earliestDate: CalendarDate?,
    val latestDate: CalendarDate?,
    val createdAt: Long,
    val formatVersion: Int,
)
