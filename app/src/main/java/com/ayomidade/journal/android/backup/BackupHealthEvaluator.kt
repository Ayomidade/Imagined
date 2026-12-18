package com.ayomidade.journal.android.backup

import java.util.concurrent.TimeUnit

/**
 * Pure evaluator for overall backup health across this phone, enabled folder destinations,
 * enabled cloud file destinations, and recent manual backups.
 */
object BackupHealthEvaluator {
    val RECENT_WINDOW_MS: Long = TimeUnit.DAYS.toMillis(7)

    fun evaluate(
        destinations: List<BackupDestination>,
        lastManualBackupAt: Long?,
        nowMillis: Long,
    ): BackupHealthSnapshot {
        val enabled = destinations.filter { it.enabled }
        val enabledFolders = enabled.filter { it.type == BackupDestinationType.LOCAL_FOLDER }
        val enabledClouds = enabled.filter { it.type == BackupDestinationType.CLOUD_FILE }

        val lastFolderSuccessAt = enabledFolders
            .filter { it.lastStatus.isSuccess }
            .mapNotNull { it.lastSuccessAt }
            .maxOrNull()

        val lastCloudSuccessAt = enabledClouds
            .filter { it.lastStatus.isSuccess }
            .mapNotNull { it.lastSuccessAt }
            .maxOrNull()

        val hasFolderCopy = isRecent(lastFolderSuccessAt, nowMillis)
        val hasCloudCopy = isRecent(lastCloudSuccessAt, nowMillis)
        val hasRecentManual = isRecent(lastManualBackupAt, nowMillis)

        val level = when {
            hasFolderCopy && hasCloudCopy -> BackupHealthLevel.PROTECTED
            hasFolderCopy || hasCloudCopy || hasRecentManual -> BackupHealthLevel.PARTLY_PROTECTED
            else -> BackupHealthLevel.NOT_PROTECTED
        }

        val lastAnySuccessAt = listOfNotNull(
            lastFolderSuccessAt,
            lastCloudSuccessAt,
            lastManualBackupAt,
        ).maxOrNull()

        val needsAttentionCount = enabled.count {
            it.lastStatus == BackupDestinationStatus.NEEDS_ATTENTION
        }

        return BackupHealthSnapshot(
            level = level,
            hasPhoneCopy = true,
            hasFolderCopy = hasFolderCopy,
            hasCloudCopy = hasCloudCopy,
            lastFolderSuccessAt = lastFolderSuccessAt,
            lastCloudSuccessAt = lastCloudSuccessAt,
            lastAnySuccessAt = lastAnySuccessAt,
            needsAttentionCount = needsAttentionCount,
            enabledDestinationCount = enabled.size,
            hasAnyFolderDestination = destinations.any { it.type == BackupDestinationType.LOCAL_FOLDER },
            hasAnyCloudDestination = destinations.any { it.type == BackupDestinationType.CLOUD_FILE },
        )
    }

    fun isRecent(timestampMillis: Long?, nowMillis: Long): Boolean {
        if (timestampMillis == null) return false
        val elapsed = nowMillis - timestampMillis
        return elapsed in 0L..RECENT_WINDOW_MS || elapsed < 0L
    }
}
