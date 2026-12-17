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

    suspend fun recordBackup(atMillis: Long, entryCount: Int) {
        dataStore.edit {
            it[KEY_LAST_BACKUP_AT] = atMillis
            it[KEY_LAST_BACKUP_ENTRY_COUNT] = entryCount
            it.remove(KEY_REMINDER_DISMISSED_UNTIL)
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
    }
}
