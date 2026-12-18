package com.ayomidade.journal.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ayomidade.journal.android.backup.BackupReminderPolicy
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * Handles fired writing and backup reminder alarms without ever opening the encrypted database.
 * Uses only minimal local flags stored in [SettingsRepository] and always reschedules the next
 * alarm when the reminder remains enabled.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != ReminderContract.ACTION_WRITING_REMINDER &&
            action != ReminderContract.ACTION_BACKUP_REMINDER
        ) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settingsRepo = SettingsRepository(appContext)
                val scheduler = ReminderScheduler(appContext)
                val now = ZonedDateTime.now()
                when (action) {
                    ReminderContract.ACTION_WRITING_REMINDER -> {
                        handleWritingAlarm(appContext, settingsRepo, scheduler, now)
                    }
                    ReminderContract.ACTION_BACKUP_REMINDER -> {
                        handleBackupAlarm(appContext, settingsRepo, scheduler, now)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        internal suspend fun handleWritingAlarm(
            context: Context,
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            if (!settings.writingReminderEnabled) {
                scheduler.cancelWritingReminder()
                return false
            }
            val today = CalendarDate(now.year, now.monthValue, now.dayOfMonth)
            val alreadyWroteToday = settings.writtenTodayDateIso == today.toIsoString()
            val posted = if (!alreadyWroteToday) {
                ReminderNotifications.postWritingReminder(context)
            } else {
                false
            }
            // Advance slightly so an alarm delivered right on the boundary schedules tomorrow or next day.
            scheduler.scheduleWritingReminder(
                hour = settings.writingReminderHour,
                minute = settings.writingReminderMinute,
                daysOfWeek = settings.writingReminderDays,
                now = now.plusSeconds(1),
            )
            return posted
        }

        internal suspend fun handleBackupAlarm(
            context: Context,
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            if (!settings.backupReminderEnabled) {
                scheduler.cancelBackupReminder()
                return false
            }
            val todayIso = CalendarDate(now.year, now.monthValue, now.dayOfMonth).toIsoString()
            val nowMillis = now.toInstant().toEpochMilli()
            val isDue = BackupReminderPolicy.shouldShowReminder(
                currentEntryCount = settings.cachedEntryCount,
                lastBackupAt = settings.lastBackupAt,
                lastBackupEntryCount = settings.lastBackupEntryCount,
                dismissedUntilMillis = settings.backupReminderDismissedUntil,
                nowMillis = nowMillis,
            )
            val alreadyNotifiedToday = settings.lastBackupNotificationDateIso == todayIso
            val posted = if (isDue && !alreadyNotifiedToday) {
                ReminderNotifications.postBackupReminder(context).also { sent ->
                    if (sent) {
                        settingsRepository.setLastBackupNotificationDate(todayIso)
                    }
                }
            } else {
                false
            }
            scheduler.scheduleBackupReminder(now = now.plusSeconds(1))
            return posted
        }
    }
}
