package com.ayomidade.journal.android.backup

import java.util.concurrent.TimeUnit

/**
 * Determines when the dismissible backup reminder card appears at the top of the Home timeline.
 */
object BackupReminderPolicy {
    const val MIN_ENTRIES_FOR_FIRST_BACKUP = 3
    val REMINDER_INTERVAL_MS: Long = TimeUnit.DAYS.toMillis(7)
    val DISMISS_DURATION_MS: Long = TimeUnit.DAYS.toMillis(3)

    fun entriesAddedSince(currentEntryCount: Int, lastBackupEntryCount: Int): Int =
        (currentEntryCount - lastBackupEntryCount).coerceAtLeast(0)

    fun dismissUntilMillis(nowMillis: Long): Long = nowMillis + DISMISS_DURATION_MS

    fun shouldShowReminder(
        currentEntryCount: Int,
        lastBackupAt: Long?,
        lastBackupEntryCount: Int,
        dismissedUntilMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (nowMillis < dismissedUntilMillis) return false
        if (lastBackupAt == null) {
            return currentEntryCount >= MIN_ENTRIES_FOR_FIRST_BACKUP
        }
        val elapsed = nowMillis - lastBackupAt
        if (elapsed <= REMINDER_INTERVAL_MS) return false
        return entriesAddedSince(currentEntryCount, lastBackupEntryCount) > 0
    }

    /**
     * Health-aware rule for the Home backup card:
     * - Hidden when overall status is Protected (unless a destination needs attention).
     * - Shown immediately (unless snoozed) when any enabled destination needs attention.
     * - Shown when Not protected or Partly protected once the user has at least 3 entries
     *   (or already had a prior backup that went stale).
     */
    fun shouldShowForHealth(
        currentEntryCount: Int,
        health: BackupHealthSnapshot,
        dismissedUntilMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (nowMillis < dismissedUntilMillis) return false
        if (health.hasAttentionNeeded) return true
        return when (health.level) {
            BackupHealthLevel.PROTECTED -> false
            BackupHealthLevel.NOT_PROTECTED ->
                currentEntryCount >= MIN_ENTRIES_FOR_FIRST_BACKUP || health.lastAnySuccessAt != null
            BackupHealthLevel.PARTLY_PROTECTED ->
                currentEntryCount >= MIN_ENTRIES_FOR_FIRST_BACKUP
        }
    }
}
