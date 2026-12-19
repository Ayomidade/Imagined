package com.ayomidade.journal.android.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ayomidade.journal.android.MainActivity
import com.ayomidade.journal.android.R

/**
 * Builds and posts strictly generic, lock-screen-hidden reminder notifications.
 * Notifications never include journal entry titles, text, tags, counts, moods, or streaks.
 */
object ReminderNotifications {

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val writing = NotificationChannel(
            ReminderContract.CHANNEL_WRITING,
            context.getString(R.string.reminder_channel_writing_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_writing_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val backup = NotificationChannel(
            ReminderContract.CHANNEL_BACKUP,
            context.getString(R.string.reminder_channel_backup_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_backup_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val letters = NotificationChannel(
            ReminderContract.CHANNEL_LETTERS,
            context.getString(R.string.reminder_channel_letters_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_letters_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val weekly = NotificationChannel(
            ReminderContract.CHANNEL_WEEKLY_REVIEW,
            context.getString(R.string.reminder_channel_weekly_review_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_weekly_review_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        val yearRecap = NotificationChannel(
            ReminderContract.CHANNEL_YEAR_RECAP,
            context.getString(R.string.reminder_channel_year_recap_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_year_recap_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        manager.createNotificationChannels(listOf(writing, backup, letters, weekly, yearRecap))
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun buildWritingReminderNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_NEW_ENTRY,
            requestCode = ReminderContract.REQUEST_CODE_WRITING_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_WRITING)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.reminder_writing_title))
            .setContentText(context.getString(R.string.reminder_writing_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    fun buildBackupReminderNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_SETTINGS,
            requestCode = ReminderContract.REQUEST_CODE_BACKUP_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.reminder_backup_title))
            .setContentText(context.getString(R.string.reminder_backup_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun postWritingReminder(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_WRITING,
                buildWritingReminderNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun postBackupReminder(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_BACKUP,
                buildBackupReminderNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    fun buildBackupFailedNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_BACKUP_HEALTH,
            requestCode = ReminderContract.REQUEST_CODE_BACKUP_HEALTH_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.auto_backup_notif_failed_title))
            .setContentText(context.getString(R.string.auto_backup_notif_failed_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    fun buildBackupNeedsAttentionNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_BACKUP_HEALTH,
            requestCode = ReminderContract.REQUEST_CODE_BACKUP_HEALTH_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.auto_backup_notif_attention_title))
            .setContentText(context.getString(R.string.auto_backup_notif_attention_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun postBackupFailed(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_BACKUP_STATUS,
                buildBackupFailedNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun postBackupNeedsAttention(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_BACKUP_STATUS,
                buildBackupNeedsAttentionNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    fun buildLetterReadyNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_LETTERS,
            requestCode = ReminderContract.REQUEST_CODE_LETTER_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_LETTERS)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.letter_notification_title))
            .setContentText(context.getString(R.string.letter_notification_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun postLetterReady(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_LETTER,
                buildLetterReadyNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    fun buildWeeklyReviewNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_WEEKLY_REVIEW,
            requestCode = ReminderContract.REQUEST_CODE_WEEKLY_REVIEW_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_WEEKLY_REVIEW)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.weekly_review_notification_title))
            .setContentText(context.getString(R.string.weekly_review_notification_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun postWeeklyReview(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_WEEKLY_REVIEW,
                buildWeeklyReviewNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    fun buildYearRecapNotification(context: Context): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = ReminderContract.DESTINATION_YEAR_RECAP,
            requestCode = ReminderContract.REQUEST_CODE_YEAR_RECAP_CONTENT,
        )
        return NotificationCompat.Builder(context, ReminderContract.CHANNEL_YEAR_RECAP)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setContentTitle(context.getString(R.string.year_recap_notification_title))
            .setContentText(context.getString(R.string.year_recap_notification_body))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun postYearRecap(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ReminderContract.NOTIFICATION_ID_YEAR_RECAP,
                buildYearRecapNotification(context),
            )
            true
        }.getOrDefault(false)
    }

    private fun buildLaunchPendingIntent(
        context: Context,
        destination: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReminderContract.EXTRA_DESTINATION, destination)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
