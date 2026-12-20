package com.ayomidade.journal.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ayomidade.journal.android.backup.BackupReminderPolicy
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.perf.DevicePerformance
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
            action != ReminderContract.ACTION_BACKUP_REMINDER &&
            action != ReminderContract.ACTION_LETTER_READY &&
            action != ReminderContract.ACTION_WEEKLY_REVIEW &&
            action != ReminderContract.ACTION_YEAR_RECAP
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
                    ReminderContract.ACTION_LETTER_READY -> {
                        handleLetterAlarm(appContext, settingsRepo, scheduler, now)
                    }
                    ReminderContract.ACTION_WEEKLY_REVIEW -> {
                        handleWeeklyReviewAlarm(appContext, settingsRepo, scheduler, now)
                    }
                    ReminderContract.ACTION_YEAR_RECAP -> {
                        handleYearRecapAlarm(appContext, settingsRepo, scheduler, now)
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
                ReminderNotifications.postWritingReminder(
                    context = context,
                    showPortrait = settings.showNotificationPortrait,
                    isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, context),
                )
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
                ReminderNotifications.postBackupReminder(
                    context = context,
                    showPortrait = settings.showNotificationPortrait,
                    isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, context),
                ).also { sent ->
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

        internal suspend fun handleLetterAlarm(
            context: Context,
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            if (settings.cachedLetterOpenDates.isEmpty()) {
                scheduler.cancelLetterAlarm()
                return false
            }
            val nowMillis = now.toInstant().toEpochMilli()
            settingsRepository.updateLetterHighWaterMark(nowMillis)
            val effectiveDate = LetterStatusEvaluator.effectiveDate(
                nowUtcMillis = nowMillis,
                highWaterMarkUtcMillis = settings.letterHighWaterMarkUtcMillis,
                zoneId = now.zone,
            )
            val effectiveIso = effectiveDate.toIsoString()
            val todayIso = CalendarDate(now.year, now.monthValue, now.dayOfMonth).toIsoString()
            val hasDueLetter = settings.cachedLetterOpenDates.any { it <= effectiveIso }
            val alreadyNotifiedToday = settings.lastLetterNotificationDateIso == todayIso
            var nextLastNotified = settings.lastLetterNotificationDateIso
            val posted = if (hasDueLetter && !alreadyNotifiedToday) {
                ReminderNotifications.postLetterReady(
                    context = context,
                    showPortrait = settings.showNotificationPortrait,
                    isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, context),
                ).also { sent ->
                    if (sent) {
                        settingsRepository.setLastLetterNotificationDate(todayIso)
                        nextLastNotified = todayIso
                    }
                }
            } else {
                false
            }
            scheduler.scheduleLetterAlarm(
                openDatesIso = settings.cachedLetterOpenDates,
                lastNotifiedDateIso = nextLastNotified,
                hour = settings.letterNotificationHour,
                minute = settings.letterNotificationMinute,
                now = now.plusSeconds(1),
            )
            return posted
        }

        internal suspend fun handleWeeklyReviewAlarm(
            context: Context,
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            if (!settings.weeklyReviewEnabled || !settings.weeklyReviewNotificationEnabled) {
                scheduler.cancelWeeklyReviewAlarm()
                return false
            }
            val todayIso = CalendarDate(now.year, now.monthValue, now.dayOfMonth).toIsoString()
            val alreadyNotifiedToday = settings.lastWeeklyReviewNotificationDateIso == todayIso
            val posted = if (!alreadyNotifiedToday) {
                ReminderNotifications.postWeeklyReview(
                    context = context,
                    showPortrait = settings.showNotificationPortrait,
                    isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, context),
                ).also { sent ->
                    if (sent) {
                        settingsRepository.setLastWeeklyReviewNotificationDate(todayIso)
                    }
                }
            } else {
                false
            }
            scheduler.scheduleWeeklyReviewAlarm(
                hour = settings.weeklyReviewNotificationHour,
                minute = settings.weeklyReviewNotificationMinute,
                now = now.plusSeconds(1),
            )
            return posted
        }

        internal suspend fun handleYearRecapAlarm(
            context: Context,
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            if (!settings.yearRecapNotificationEnabled) {
                scheduler.cancelYearRecapAlarm()
                return false
            }
            val targetYear = now.year
            val alreadyNotified = settings.lastYearRecapNotificationYear == targetYear
            val posted = if (!alreadyNotified) {
                ReminderNotifications.postYearRecap(
                    context = context,
                    showPortrait = settings.showNotificationPortrait,
                    isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, context),
                ).also { sent ->
                    if (sent) {
                        settingsRepository.setLastYearRecapNotificationYear(targetYear)
                    }
                }
            } else {
                false
            }
            scheduler.scheduleYearRecapAlarm(
                hour = settings.yearRecapNotificationHour,
                minute = settings.yearRecapNotificationMinute,
                now = now.plusSeconds(1),
            )
            return posted
        }
    }
}
