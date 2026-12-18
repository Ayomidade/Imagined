package com.ayomidade.journal.android.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ayomidade.journal.android.backup.AutoBackupFrequency
import com.ayomidade.journal.android.model.ThemeMode
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ayomidade_settings",
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<UserSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            UserSettings(
                biometricEnabled = prefs[KEY_BIOMETRIC_ENABLED] ?: false,
                allowScreenshots = prefs[KEY_ALLOW_SCREENSHOTS] ?: false,
                themeMode = ThemeMode.fromStorage(prefs[KEY_THEME_MODE]),
                dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
                weekStart = WeekStart.fromStorage(prefs[KEY_WEEK_START]),
                onboardingComplete = prefs[KEY_ONBOARDING_COMPLETE] ?: false,
                lastBackupAt = prefs[KEY_LAST_BACKUP_AT],
                lastBackupEntryCount = prefs[KEY_LAST_BACKUP_ENTRY_COUNT] ?: 0,
                backupReminderDismissedUntil = prefs[KEY_REMINDER_DISMISSED_UNTIL] ?: 0L,
                safetySnapshotAt = prefs[KEY_SAFETY_SNAPSHOT_AT],
                safetySnapshotEntryCount = prefs[KEY_SAFETY_SNAPSHOT_ENTRY_COUNT] ?: 0,
                showPromptOfTheDay = prefs[KEY_SHOW_PROMPT_OF_THE_DAY] ?: true,
                showOnThisDay = prefs[KEY_SHOW_ON_THIS_DAY] ?: true,
                showStreaks = prefs[KEY_SHOW_STREAKS] ?: true,
                writingReminderEnabled = prefs[KEY_WRITING_REMINDER_ENABLED] ?: false,
                writingReminderHour = (prefs[KEY_WRITING_REMINDER_HOUR] ?: DEFAULT_REMINDER_HOUR).coerceIn(0, 23),
                writingReminderMinute = (prefs[KEY_WRITING_REMINDER_MINUTE] ?: DEFAULT_REMINDER_MINUTE).coerceIn(0, 59),
                writingReminderDays = decodeDays(prefs[KEY_WRITING_REMINDER_DAYS]),
                backupReminderEnabled = prefs[KEY_BACKUP_REMINDER_ENABLED] ?: false,
                writtenTodayDateIso = prefs[KEY_WRITTEN_TODAY_DATE],
                cachedEntryCount = (prefs[KEY_CACHED_ENTRY_COUNT] ?: 0).coerceAtLeast(0),
                lastBackupNotificationDateIso = prefs[KEY_LAST_BACKUP_NOTIFICATION_DATE],
                autoBackupEnabled = prefs[KEY_AUTO_BACKUP_ENABLED] ?: false,
                autoBackupFrequency = AutoBackupFrequency.fromStorage(prefs[KEY_AUTO_BACKUP_FREQUENCY]),
                autoBackupEntryInterval = AutoBackupFrequency.clampEntryInterval(
                    prefs[KEY_AUTO_BACKUP_ENTRY_INTERVAL] ?: AutoBackupFrequency.DEFAULT_ENTRY_INTERVAL,
                ),
                autoBackupRequiresCharging = prefs[KEY_AUTO_BACKUP_REQUIRES_CHARGING] ?: false,
                entriesSinceLastAutoBackup = (prefs[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] ?: 0).coerceAtLeast(0),
                cachedFolderBackupAt = prefs[KEY_CACHED_FOLDER_BACKUP_AT],
                cachedCloudBackupAt = prefs[KEY_CACHED_CLOUD_BACKUP_AT],
                cachedDestinationNeedsAttention = prefs[KEY_CACHED_DEST_NEEDS_ATTENTION] ?: false,
            )
        }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setAllowScreenshots(allowed: Boolean) {
        dataStore.edit { it[KEY_ALLOW_SCREENSHOTS] = allowed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.storageValue }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setWeekStart(weekStart: WeekStart) {
        dataStore.edit { it[KEY_WEEK_START] = weekStart.storageValue }
    }

    suspend fun setOnboardingComplete(complete: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_COMPLETE] = complete }
    }

    suspend fun setShowPromptOfTheDay(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_PROMPT_OF_THE_DAY] = show }
    }

    suspend fun setShowOnThisDay(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_ON_THIS_DAY] = show }
    }

    suspend fun setShowStreaks(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_STREAKS] = show }
    }

    suspend fun setWritingReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_WRITING_REMINDER_ENABLED] = enabled }
    }

    suspend fun setWritingReminderTime(hour: Int, minute: Int) {
        dataStore.edit {
            it[KEY_WRITING_REMINDER_HOUR] = hour.coerceIn(0, 23)
            it[KEY_WRITING_REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setWritingReminderDays(days: Set<Int>) {
        dataStore.edit {
            it[KEY_WRITING_REMINDER_DAYS] = encodeDays(days)
        }
    }

    suspend fun setBackupReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_BACKUP_REMINDER_ENABLED] = enabled }
    }

    suspend fun updateReminderSnapshot(writtenTodayDateIso: String?, cachedEntryCount: Int) {
        dataStore.edit {
            if (writtenTodayDateIso == null) {
                it.remove(KEY_WRITTEN_TODAY_DATE)
            } else {
                it[KEY_WRITTEN_TODAY_DATE] = writtenTodayDateIso
            }
            it[KEY_CACHED_ENTRY_COUNT] = cachedEntryCount.coerceAtLeast(0)
        }
    }

    suspend fun setLastBackupNotificationDate(dateIso: String?) {
        dataStore.edit {
            if (dateIso == null) {
                it.remove(KEY_LAST_BACKUP_NOTIFICATION_DATE)
            } else {
                it[KEY_LAST_BACKUP_NOTIFICATION_DATE] = dateIso
            }
        }
    }

    /**
     * Applies non-security preferences restored from a backup or safety copy.
     * Local-only derived flags, notification permission state, and lock settings are never touched.
     */
    suspend fun applyRestoredPreferences(
        themeMode: ThemeMode? = null,
        dynamicColor: Boolean? = null,
        weekStart: WeekStart? = null,
        showPromptOfTheDay: Boolean? = null,
        showOnThisDay: Boolean? = null,
        showStreaks: Boolean? = null,
        writingReminderEnabled: Boolean? = null,
        writingReminderHour: Int? = null,
        writingReminderMinute: Int? = null,
        writingReminderDays: Set<Int>? = null,
        backupReminderEnabled: Boolean? = null,
    ) {
        dataStore.edit { prefs ->
            themeMode?.let { prefs[KEY_THEME_MODE] = it.storageValue }
            dynamicColor?.let { prefs[KEY_DYNAMIC_COLOR] = it }
            weekStart?.let { prefs[KEY_WEEK_START] = it.storageValue }
            showPromptOfTheDay?.let { prefs[KEY_SHOW_PROMPT_OF_THE_DAY] = it }
            showOnThisDay?.let { prefs[KEY_SHOW_ON_THIS_DAY] = it }
            showStreaks?.let { prefs[KEY_SHOW_STREAKS] = it }
            writingReminderEnabled?.let { prefs[KEY_WRITING_REMINDER_ENABLED] = it }
            writingReminderHour?.let { prefs[KEY_WRITING_REMINDER_HOUR] = it.coerceIn(0, 23) }
            writingReminderMinute?.let { prefs[KEY_WRITING_REMINDER_MINUTE] = it.coerceIn(0, 59) }
            writingReminderDays?.let { prefs[KEY_WRITING_REMINDER_DAYS] = encodeDays(it) }
            backupReminderEnabled?.let { prefs[KEY_BACKUP_REMINDER_ENABLED] = it }
        }
    }

    suspend fun recordBackup(atMillis: Long, entryCount: Int) {
        dataStore.edit {
            it[KEY_LAST_BACKUP_AT] = atMillis
            it[KEY_LAST_BACKUP_ENTRY_COUNT] = entryCount
            it[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] = 0
            it.remove(KEY_REMINDER_DISMISSED_UNTIL)
            it.remove(KEY_LAST_BACKUP_NOTIFICATION_DATE)
        }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_BACKUP_ENABLED] = enabled }
    }

    suspend fun setAutoBackupFrequency(frequency: AutoBackupFrequency) {
        dataStore.edit { it[KEY_AUTO_BACKUP_FREQUENCY] = frequency.storageValue }
    }

    suspend fun setAutoBackupEntryInterval(interval: Int) {
        dataStore.edit {
            it[KEY_AUTO_BACKUP_ENTRY_INTERVAL] = AutoBackupFrequency.clampEntryInterval(interval)
        }
    }

    suspend fun setAutoBackupRequiresCharging(requiresCharging: Boolean) {
        dataStore.edit { it[KEY_AUTO_BACKUP_REQUIRES_CHARGING] = requiresCharging }
    }

    suspend fun incrementEntriesSinceLastAutoBackup(): Int {
        var updated = 0
        dataStore.edit {
            updated = ((it[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] ?: 0).coerceAtLeast(0)) + 1
            it[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] = updated
        }
        return updated
    }

    suspend fun resetEntriesSinceLastAutoBackup() {
        dataStore.edit { it[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] = 0 }
    }

    suspend fun updateCachedDestinationSummary(
        lastFolderBackupAt: Long?,
        lastCloudBackupAt: Long?,
        needsAttention: Boolean,
    ) {
        dataStore.edit {
            if (lastFolderBackupAt == null) {
                it.remove(KEY_CACHED_FOLDER_BACKUP_AT)
            } else {
                it[KEY_CACHED_FOLDER_BACKUP_AT] = lastFolderBackupAt
            }
            if (lastCloudBackupAt == null) {
                it.remove(KEY_CACHED_CLOUD_BACKUP_AT)
            } else {
                it[KEY_CACHED_CLOUD_BACKUP_AT] = lastCloudBackupAt
            }
            it[KEY_CACHED_DEST_NEEDS_ATTENTION] = needsAttention
        }
    }

    suspend fun dismissBackupReminderUntil(untilMillis: Long) {
        dataStore.edit { it[KEY_REMINDER_DISMISSED_UNTIL] = untilMillis }
    }

    suspend fun recordSafetySnapshot(atMillis: Long, entryCount: Int) {
        dataStore.edit {
            it[KEY_SAFETY_SNAPSHOT_AT] = atMillis
            it[KEY_SAFETY_SNAPSHOT_ENTRY_COUNT] = entryCount
        }
    }

    suspend fun clearSafetySnapshot() {
        dataStore.edit {
            it.remove(KEY_SAFETY_SNAPSHOT_AT)
            it.remove(KEY_SAFETY_SNAPSHOT_ENTRY_COUNT)
        }
    }

    companion object {
        const val DEFAULT_REMINDER_HOUR = 20
        const val DEFAULT_REMINDER_MINUTE = 0

        private val KEY_BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        private val KEY_ALLOW_SCREENSHOTS = booleanPreferencesKey("allow_screenshots")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_WEEK_START = stringPreferencesKey("week_start")
        private val KEY_ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        private val KEY_LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        private val KEY_LAST_BACKUP_ENTRY_COUNT = intPreferencesKey("last_backup_entry_count")
        private val KEY_REMINDER_DISMISSED_UNTIL = longPreferencesKey("backup_reminder_dismissed_until")
        private val KEY_SAFETY_SNAPSHOT_AT = longPreferencesKey("safety_snapshot_at")
        private val KEY_SAFETY_SNAPSHOT_ENTRY_COUNT = intPreferencesKey("safety_snapshot_entry_count")

        private val KEY_SHOW_PROMPT_OF_THE_DAY = booleanPreferencesKey("show_prompt_of_the_day")
        private val KEY_SHOW_ON_THIS_DAY = booleanPreferencesKey("show_on_this_day")
        private val KEY_SHOW_STREAKS = booleanPreferencesKey("show_streaks")
        private val KEY_WRITING_REMINDER_ENABLED = booleanPreferencesKey("writing_reminder_enabled")
        private val KEY_WRITING_REMINDER_HOUR = intPreferencesKey("writing_reminder_hour")
        private val KEY_WRITING_REMINDER_MINUTE = intPreferencesKey("writing_reminder_minute")
        private val KEY_WRITING_REMINDER_DAYS = stringPreferencesKey("writing_reminder_days")
        private val KEY_BACKUP_REMINDER_ENABLED = booleanPreferencesKey("backup_reminder_enabled")

        private val KEY_WRITTEN_TODAY_DATE = stringPreferencesKey("written_today_date")
        private val KEY_CACHED_ENTRY_COUNT = intPreferencesKey("cached_entry_count")
        private val KEY_LAST_BACKUP_NOTIFICATION_DATE = stringPreferencesKey("last_backup_notification_date")

        private val KEY_AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        private val KEY_AUTO_BACKUP_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        private val KEY_AUTO_BACKUP_ENTRY_INTERVAL = intPreferencesKey("auto_backup_entry_interval")
        private val KEY_AUTO_BACKUP_REQUIRES_CHARGING = booleanPreferencesKey("auto_backup_requires_charging")
        private val KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP = intPreferencesKey("entries_since_last_auto_backup")
        private val KEY_CACHED_FOLDER_BACKUP_AT = longPreferencesKey("cached_folder_backup_at")
        private val KEY_CACHED_CLOUD_BACKUP_AT = longPreferencesKey("cached_cloud_backup_at")
        private val KEY_CACHED_DEST_NEEDS_ATTENTION = booleanPreferencesKey("cached_dest_needs_attention")

        fun encodeDays(days: Set<Int>): String =
            days.filter { it in 1..7 }.sorted().joinToString(",")

        fun decodeDays(raw: String?): Set<Int> {
            if (raw == null) return UserSettings.DEFAULT_REMINDER_DAYS
            if (raw.isBlank()) return emptySet()
            return raw.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..7 }
                .toSet()
        }
    }
}
