package com.ayomidade.journal.android.reminders

object ReminderContract {
    const val CHANNEL_WRITING = "velora_writing_reminder"
    const val CHANNEL_BACKUP = "velora_backup_reminder"

    const val NOTIFICATION_ID_WRITING = 5001
    const val NOTIFICATION_ID_BACKUP = 5002
    const val NOTIFICATION_ID_BACKUP_STATUS = 5003

    const val REQUEST_CODE_WRITING_ALARM = 6001
    const val REQUEST_CODE_BACKUP_ALARM = 6002
    const val REQUEST_CODE_WRITING_CONTENT = 6101
    const val REQUEST_CODE_BACKUP_CONTENT = 6102
    const val REQUEST_CODE_BACKUP_HEALTH_CONTENT = 6103

    const val ACTION_WRITING_REMINDER = "com.ayomidade.journal.android.action.WRITING_REMINDER"
    const val ACTION_BACKUP_REMINDER = "com.ayomidade.journal.android.action.BACKUP_REMINDER"

    const val EXTRA_DESTINATION = "com.ayomidade.journal.android.extra.REMINDER_DESTINATION"
    const val DESTINATION_NEW_ENTRY = "new_entry"
    const val DESTINATION_SETTINGS = "settings"
    const val DESTINATION_BACKUP_HEALTH = "backup_health"

    const val DEFAULT_WRITING_HOUR = 20
    const val DEFAULT_WRITING_MINUTE = 0
    const val DEFAULT_BACKUP_HOUR = 10
    const val DEFAULT_BACKUP_MINUTE = 0
}
