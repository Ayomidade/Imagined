package com.ayomidade.journal.android.reminders

object ReminderContract {
    const val CHANNEL_WRITING = "velora_writing_reminder"
    const val CHANNEL_BACKUP = "velora_backup_reminder"
    const val CHANNEL_LETTERS = "velora_letters"
    const val CHANNEL_WEEKLY_REVIEW = "velora_weekly_review"
    const val CHANNEL_YEAR_RECAP = "velora_year_recap"
    const val CHANNEL_RECORDING = "velora_recording"

    const val NOTIFICATION_ID_WRITING = 5001
    const val NOTIFICATION_ID_BACKUP = 5002
    const val NOTIFICATION_ID_BACKUP_STATUS = 5003
    const val NOTIFICATION_ID_LETTER = 5004
    const val NOTIFICATION_ID_WEEKLY_REVIEW = 5005
    const val NOTIFICATION_ID_YEAR_RECAP = 5006
    const val NOTIFICATION_ID_RECORDING = 5007

    const val REQUEST_CODE_WRITING_ALARM = 6001
    const val REQUEST_CODE_BACKUP_ALARM = 6002
    const val REQUEST_CODE_LETTER_ALARM = 6003
    const val REQUEST_CODE_WEEKLY_REVIEW_ALARM = 6004
    const val REQUEST_CODE_YEAR_RECAP_ALARM = 6005
    const val REQUEST_CODE_WRITING_CONTENT = 6101
    const val REQUEST_CODE_BACKUP_CONTENT = 6102
    const val REQUEST_CODE_BACKUP_HEALTH_CONTENT = 6103
    const val REQUEST_CODE_LETTER_CONTENT = 6104
    const val REQUEST_CODE_WEEKLY_REVIEW_CONTENT = 6105
    const val REQUEST_CODE_YEAR_RECAP_CONTENT = 6106
    const val REQUEST_CODE_RECORDING_CONTENT = 6107
    const val REQUEST_CODE_RECORDING_PAUSE = 6108
    const val REQUEST_CODE_RECORDING_STOP = 6109

    const val ACTION_WRITING_REMINDER = "com.ayomidade.journal.android.action.WRITING_REMINDER"
    const val ACTION_BACKUP_REMINDER = "com.ayomidade.journal.android.action.BACKUP_REMINDER"
    const val ACTION_LETTER_READY = "com.ayomidade.journal.android.action.LETTER_READY"
    const val ACTION_WEEKLY_REVIEW = "com.ayomidade.journal.android.action.WEEKLY_REVIEW"
    const val ACTION_YEAR_RECAP = "com.ayomidade.journal.android.action.YEAR_RECAP"

    const val EXTRA_DESTINATION = "com.ayomidade.journal.android.extra.REMINDER_DESTINATION"
    const val DESTINATION_NEW_ENTRY = "new_entry"
    const val DESTINATION_SETTINGS = "settings"
    const val DESTINATION_BACKUP_HEALTH = "backup_health"
    const val DESTINATION_LETTERS = "letters"
    const val DESTINATION_WEEKLY_REVIEW = "weekly_review"
    const val DESTINATION_YEAR_RECAP = "year_recap"
    const val DESTINATION_RECORDING = "recording"

    const val DEFAULT_WRITING_HOUR = 20
    const val DEFAULT_WRITING_MINUTE = 0
    const val DEFAULT_BACKUP_HOUR = 10
    const val DEFAULT_BACKUP_MINUTE = 0
    const val DEFAULT_LETTER_HOUR = 9
    const val DEFAULT_LETTER_MINUTE = 0
    const val DEFAULT_WEEKLY_REVIEW_HOUR = 19
    const val DEFAULT_WEEKLY_REVIEW_MINUTE = 0
    const val DEFAULT_YEAR_RECAP_HOUR = 18
    const val DEFAULT_YEAR_RECAP_MINUTE = 0
}
