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
import com.ayomidade.journal.android.perf.DevicePerformance

/**
 * Builds and posts strictly generic, lock-screen-hidden reminder notifications.
 * Notifications never include journal entry titles, text, tags, counts, moods, or streaks.
 *
 * Every notification in the app is constructed through [buildNotification] so the silhouette
 * small icon, brand accent color, lock-screen visibility, and optional portrait large icon are
 * applied consistently.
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
        val recording = NotificationChannel(
            ReminderContract.CHANNEL_RECORDING,
            context.getString(R.string.media_recording_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.media_recording_channel_desc)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
            setShowBadge(false)
        }
        manager.createNotificationChannels(listOf(writing, backup, letters, weekly, yearRecap, recording))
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

    /**
     * Single shared notification builder used by every notification type in the app.
     */
    internal fun buildNotification(
        context: Context,
        channelId: String,
        title: String,
        body: String,
        destination: String,
        requestCode: Int,
        category: String = NotificationCompat.CATEGORY_REMINDER,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
        priority: Int = NotificationCompat.PRIORITY_DEFAULT,
        ongoing: Boolean = false,
        autoCancel: Boolean = true,
        silent: Boolean = false,
        actions: List<NotificationCompat.Action> = emptyList(),
    ): Notification {
        val contentIntent = buildLaunchPendingIntent(
            context = context,
            destination = destination,
            requestCode = requestCode,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_velora)
            .setColor(ContextCompat.getColor(context, R.color.velora_notification_accent))
            .setContentTitle(title)
            .setContentText(body)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(category)
            .setPriority(priority)
            .setOngoing(ongoing)
            .setAutoCancel(autoCancel)
            .setOnlyAlertOnce(true)
            .setSilent(silent)
            .setContentIntent(contentIntent)
        if (ongoing) {
            builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        }
        for (action in actions) {
            builder.addAction(action)
        }
        if (showPortrait) {
            NotificationBranding.getLargeIcon(context, isLiteMode)?.let { portrait ->
                builder.setLargeIcon(portrait)
            }
        }
        return builder.build()
    }

    fun buildWritingReminderNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_WRITING,
        title = context.getString(R.string.reminder_writing_title),
        body = context.getString(R.string.reminder_writing_body),
        destination = ReminderContract.DESTINATION_NEW_ENTRY,
        requestCode = ReminderContract.REQUEST_CODE_WRITING_CONTENT,
        category = NotificationCompat.CATEGORY_REMINDER,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildBackupReminderNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_BACKUP,
        title = context.getString(R.string.reminder_backup_title),
        body = context.getString(R.string.reminder_backup_body),
        destination = ReminderContract.DESTINATION_SETTINGS,
        requestCode = ReminderContract.REQUEST_CODE_BACKUP_CONTENT,
        category = NotificationCompat.CATEGORY_REMINDER,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildBackupFailedNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_BACKUP,
        title = context.getString(R.string.auto_backup_notif_failed_title),
        body = context.getString(R.string.auto_backup_notif_failed_body),
        destination = ReminderContract.DESTINATION_BACKUP_HEALTH,
        requestCode = ReminderContract.REQUEST_CODE_BACKUP_HEALTH_CONTENT,
        category = NotificationCompat.CATEGORY_STATUS,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildBackupNeedsAttentionNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_BACKUP,
        title = context.getString(R.string.auto_backup_notif_attention_title),
        body = context.getString(R.string.auto_backup_notif_attention_body),
        destination = ReminderContract.DESTINATION_BACKUP_HEALTH,
        requestCode = ReminderContract.REQUEST_CODE_BACKUP_HEALTH_CONTENT,
        category = NotificationCompat.CATEGORY_STATUS,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildLetterReadyNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_LETTERS,
        title = context.getString(R.string.letter_notification_title),
        body = context.getString(R.string.letter_notification_body),
        destination = ReminderContract.DESTINATION_LETTERS,
        requestCode = ReminderContract.REQUEST_CODE_LETTER_CONTENT,
        category = NotificationCompat.CATEGORY_REMINDER,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildWeeklyReviewNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_WEEKLY_REVIEW,
        title = context.getString(R.string.weekly_review_notification_title),
        body = context.getString(R.string.weekly_review_notification_body),
        destination = ReminderContract.DESTINATION_WEEKLY_REVIEW,
        requestCode = ReminderContract.REQUEST_CODE_WEEKLY_REVIEW_CONTENT,
        category = NotificationCompat.CATEGORY_REMINDER,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildYearRecapNotification(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification = buildNotification(
        context = context,
        channelId = ReminderContract.CHANNEL_YEAR_RECAP,
        title = context.getString(R.string.year_recap_notification_title),
        body = context.getString(R.string.year_recap_notification_body),
        destination = ReminderContract.DESTINATION_YEAR_RECAP,
        requestCode = ReminderContract.REQUEST_CODE_YEAR_RECAP_CONTENT,
        category = NotificationCompat.CATEGORY_REMINDER,
        showPortrait = showPortrait,
        isLiteMode = isLiteMode,
    )

    fun buildRecordingNotification(
        context: Context,
        isPaused: Boolean,
        pauseResumeIntent: PendingIntent?,
        stopIntent: PendingIntent?,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Notification {
        val actions = buildList {
            if (pauseResumeIntent != null) {
                val label = context.getString(
                    if (isPaused) R.string.media_recorder_resume else R.string.media_recorder_pause,
                )
                val iconRes = if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause
                add(NotificationCompat.Action.Builder(iconRes, label, pauseResumeIntent).build())
            }
            if (stopIntent != null) {
                add(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_media_pause,
                        context.getString(R.string.media_recording_notif_action_stop),
                        stopIntent,
                    ).build(),
                )
            }
        }
        return buildNotification(
            context = context,
            channelId = ReminderContract.CHANNEL_RECORDING,
            title = context.getString(R.string.media_recording_notif_title),
            body = context.getString(
                if (isPaused) R.string.media_recording_notif_body_paused else R.string.media_recording_notif_body_active,
            ),
            destination = ReminderContract.DESTINATION_RECORDING,
            requestCode = ReminderContract.REQUEST_CODE_RECORDING_CONTENT,
            category = NotificationCompat.CATEGORY_SERVICE,
            showPortrait = showPortrait,
            isLiteMode = isLiteMode,
            priority = NotificationCompat.PRIORITY_LOW,
            ongoing = true,
            autoCancel = false,
            silent = true,
            actions = actions,
        )
    }

    fun postWritingReminder(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_WRITING,
        notification = buildWritingReminderNotification(context, showPortrait, isLiteMode),
    )

    fun postBackupReminder(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_BACKUP,
        notification = buildBackupReminderNotification(context, showPortrait, isLiteMode),
    )

    fun postBackupFailed(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_BACKUP_STATUS,
        notification = buildBackupFailedNotification(context, showPortrait, isLiteMode),
    )

    fun postBackupNeedsAttention(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_BACKUP_STATUS,
        notification = buildBackupNeedsAttentionNotification(context, showPortrait, isLiteMode),
    )

    fun postLetterReady(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_LETTER,
        notification = buildLetterReadyNotification(context, showPortrait, isLiteMode),
    )

    fun postWeeklyReview(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_WEEKLY_REVIEW,
        notification = buildWeeklyReviewNotification(context, showPortrait, isLiteMode),
    )

    fun postYearRecap(
        context: Context,
        showPortrait: Boolean = true,
        isLiteMode: Boolean = DevicePerformance.isLowRamDevice(context.applicationContext),
    ): Boolean = postNotification(
        context = context,
        notificationId = ReminderContract.NOTIFICATION_ID_YEAR_RECAP,
        notification = buildYearRecapNotification(context, showPortrait, isLiteMode),
    )

    @SuppressLint("MissingPermission")
    private fun postNotification(
        context: Context,
        notificationId: Int,
        notification: Notification,
    ): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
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
