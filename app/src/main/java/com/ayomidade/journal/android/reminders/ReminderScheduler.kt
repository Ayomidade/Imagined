package com.ayomidade.journal.android.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ayomidade.journal.android.model.UserSettings
import java.time.ZonedDateTime

/**
 * Schedules and cancels inexact offline reminder alarms using [AlarmManager.setAndAllowWhileIdle].
 * Does not require SCHEDULE_EXACT_ALARM or USE_EXACT_ALARM.
 */
class ReminderScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager: AlarmManager? = appContext.getSystemService(AlarmManager::class.java)

    fun rescheduleAll(
        settings: UserSettings,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime? {
        val nextWriting = if (settings.writingReminderEnabled) {
            scheduleWritingReminder(
                hour = settings.writingReminderHour,
                minute = settings.writingReminderMinute,
                daysOfWeek = settings.writingReminderDays,
                now = now,
            )
        } else {
            cancelWritingReminder()
            null
        }
        if (settings.backupReminderEnabled) {
            scheduleBackupReminder(now = now)
        } else {
            cancelBackupReminder()
        }
        rescheduleLetterAlarm(settings = settings, now = now)
        if (settings.weeklyReviewEnabled && settings.weeklyReviewNotificationEnabled) {
            scheduleWeeklyReviewAlarm(
                hour = settings.weeklyReviewNotificationHour,
                minute = settings.weeklyReviewNotificationMinute,
                now = now,
            )
        } else {
            cancelWeeklyReviewAlarm()
        }
        if (settings.yearRecapNotificationEnabled) {
            scheduleYearRecapAlarm(
                hour = settings.yearRecapNotificationHour,
                minute = settings.yearRecapNotificationMinute,
                now = now,
            )
        } else {
            cancelYearRecapAlarm()
        }
        return nextWriting
    }

    fun scheduleWritingReminder(
        hour: Int,
        minute: Int,
        daysOfWeek: Set<Int>,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime? {
        val next = ReminderScheduleCalculator.nextWritingReminder(now, hour, minute, daysOfWeek)
        if (next == null) {
            cancelWritingReminder()
            return null
        }
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_WRITING_REMINDER,
            requestCode = ReminderContract.REQUEST_CODE_WRITING_ALARM,
        )
        alarmManager?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            pi,
        )
        return next
    }

    fun cancelWritingReminder() {
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_WRITING_REMINDER,
            requestCode = ReminderContract.REQUEST_CODE_WRITING_ALARM,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager?.cancel(pi)
        pi.cancel()
    }

    fun scheduleBackupReminder(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime {
        val next = ReminderScheduleCalculator.nextBackupReminder(now)
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_BACKUP_REMINDER,
            requestCode = ReminderContract.REQUEST_CODE_BACKUP_ALARM,
        )
        alarmManager?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            pi,
        )
        return next
    }

    fun cancelBackupReminder() {
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_BACKUP_REMINDER,
            requestCode = ReminderContract.REQUEST_CODE_BACKUP_ALARM,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager?.cancel(pi)
        pi.cancel()
    }

    fun rescheduleLetterAlarm(
        settings: UserSettings,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime? {
        return scheduleLetterAlarm(
            openDatesIso = settings.cachedLetterOpenDates,
            lastNotifiedDateIso = settings.lastLetterNotificationDateIso,
            hour = settings.letterNotificationHour,
            minute = settings.letterNotificationMinute,
            now = now,
        )
    }

    fun scheduleLetterAlarm(
        openDatesIso: Set<String>,
        lastNotifiedDateIso: String?,
        hour: Int,
        minute: Int,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime? {
        val next = ReminderScheduleCalculator.nextLetterAlarm(
            now = now,
            openDatesIso = openDatesIso,
            lastNotifiedDateIso = lastNotifiedDateIso,
            hour = hour,
            minute = minute,
        )
        if (next == null) {
            cancelLetterAlarm()
            return null
        }
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_LETTER_READY,
            requestCode = ReminderContract.REQUEST_CODE_LETTER_ALARM,
        )
        alarmManager?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            pi,
        )
        return next
    }

    fun cancelLetterAlarm() {
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_LETTER_READY,
            requestCode = ReminderContract.REQUEST_CODE_LETTER_ALARM,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager?.cancel(pi)
        pi.cancel()
    }

    fun scheduleWeeklyReviewAlarm(
        hour: Int,
        minute: Int,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime {
        val next = ReminderScheduleCalculator.nextWeeklyReviewAlarm(now, hour, minute)
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_WEEKLY_REVIEW,
            requestCode = ReminderContract.REQUEST_CODE_WEEKLY_REVIEW_ALARM,
        )
        alarmManager?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            pi,
        )
        return next
    }

    fun cancelWeeklyReviewAlarm() {
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_WEEKLY_REVIEW,
            requestCode = ReminderContract.REQUEST_CODE_WEEKLY_REVIEW_ALARM,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager?.cancel(pi)
        pi.cancel()
    }

    fun scheduleYearRecapAlarm(
        hour: Int,
        minute: Int,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime {
        val next = ReminderScheduleCalculator.nextYearRecapAlarm(now, hour, minute)
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_YEAR_RECAP,
            requestCode = ReminderContract.REQUEST_CODE_YEAR_RECAP_ALARM,
        )
        alarmManager?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toInstant().toEpochMilli(),
            pi,
        )
        return next
    }

    fun cancelYearRecapAlarm() {
        val pi = buildAlarmPendingIntent(
            context = appContext,
            action = ReminderContract.ACTION_YEAR_RECAP,
            requestCode = ReminderContract.REQUEST_CODE_YEAR_RECAP_ALARM,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager?.cancel(pi)
        pi.cancel()
    }

    companion object {
        internal fun buildAlarmPendingIntent(
            context: Context,
            action: String,
            requestCode: Int,
            flags: Int,
        ): PendingIntent? {
            val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(context, requestCode, intent, flags)
        }

        private fun buildAlarmPendingIntent(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
