package com.ayomidade.journal.android.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackupReminderPolicyTest {

    private val dayMs = TimeUnit.DAYS.toMillis(1)
    private val now = 1_750_000_000_000L

    @Test
    fun neverBackedUp_showsOnlyAtThreeOrMoreEntries() {
        assertFalse(BackupReminderPolicy.shouldShowReminder(0, null, 0, 0L, now))
        assertFalse(BackupReminderPolicy.shouldShowReminder(2, null, 0, 0L, now))
        assertTrue(BackupReminderPolicy.shouldShowReminder(3, null, 0, 0L, now))
        assertTrue(BackupReminderPolicy.shouldShowReminder(10, null, 0, 0L, now))
    }

    @Test
    fun backedUpRecently_doesNotShowEvenWithNewEntries() {
        val threeDaysAgo = now - 3 * dayMs
        assertFalse(BackupReminderPolicy.shouldShowReminder(10, threeDaysAgo, 5, 0L, now))
        val exactlySevenDaysAgo = now - 7 * dayMs
        assertFalse(BackupReminderPolicy.shouldShowReminder(10, exactlySevenDaysAgo, 5, 0L, now))
    }

    @Test
    fun backedUpOverSevenDaysAgo_showsOnlyWhenNewEntriesAdded() {
        val eightDaysAgo = now - 8 * dayMs
        assertFalse(BackupReminderPolicy.shouldShowReminder(5, eightDaysAgo, 5, 0L, now))
        assertFalse(BackupReminderPolicy.shouldShowReminder(3, eightDaysAgo, 5, 0L, now))
        assertTrue(BackupReminderPolicy.shouldShowReminder(6, eightDaysAgo, 5, 0L, now))
    }

    @Test
    fun dismissal_hidesReminderForThreeDays() {
        val dismissUntil = BackupReminderPolicy.dismissUntilMillis(now)
        assertEquals(now + 3 * dayMs, dismissUntil)
        assertFalse(BackupReminderPolicy.shouldShowReminder(5, null, 0, dismissUntil, now + 2 * dayMs))
        assertTrue(BackupReminderPolicy.shouldShowReminder(5, null, 0, dismissUntil, now + 3 * dayMs))
    }

    @Test
    fun entriesAddedSince_clampsNegativeToZero() {
        assertEquals(0, BackupReminderPolicy.entriesAddedSince(2, 5))
        assertEquals(0, BackupReminderPolicy.entriesAddedSince(5, 5))
        assertEquals(4, BackupReminderPolicy.entriesAddedSince(9, 5))
    }
}
