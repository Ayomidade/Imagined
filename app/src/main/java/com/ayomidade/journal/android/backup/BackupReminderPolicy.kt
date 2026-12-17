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
}
