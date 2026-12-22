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
                letterNotificationHour = (prefs[KEY_LETTER_NOTIFICATION_HOUR] ?: DEFAULT_LETTER_NOTIFICATION_HOUR)
                    .coerceIn(0, 23),
                letterNotificationMinute = (prefs[KEY_LETTER_NOTIFICATION_MINUTE] ?: DEFAULT_LETTER_NOTIFICATION_MINUTE)
                    .coerceIn(0, 59),
                letterHighWaterMarkUtcMillis = (prefs[KEY_LETTER_HIGH_WATER_MARK_UTC] ?: 0L).coerceAtLeast(0L),
                cachedLetterOpenDates = decodeIsoDates(prefs[KEY_CACHED_LETTER_OPEN_DATES]),
                lastLetterNotificationDateIso = prefs[KEY_LAST_LETTER_NOTIFICATION_DATE],
                hasSeenLetterNotificationPrompt = prefs[KEY_SEEN_LETTER_NOTIF_PROMPT] ?: false,
                patternsEnabled = prefs[KEY_PATTERNS_ENABLED] ?: true,
                hiddenPatternTypes = decodePatternTypes(prefs[KEY_HIDDEN_PATTERN_TYPES]),
                weeklyReviewEnabled = prefs[KEY_WEEKLY_REVIEW_ENABLED] ?: true,
                weeklyReviewNotificationEnabled = prefs[KEY_WEEKLY_REVIEW_NOTIF_ENABLED] ?: false,
                weeklyReviewNotificationHour = (prefs[KEY_WEEKLY_REVIEW_NOTIF_HOUR] ?: DEFAULT_WEEKLY_REVIEW_HOUR)
                    .coerceIn(0, 23),
                weeklyReviewNotificationMinute = (prefs[KEY_WEEKLY_REVIEW_NOTIF_MINUTE] ?: DEFAULT_WEEKLY_REVIEW_MINUTE)
                    .coerceIn(0, 59),
                lastWeeklyReviewNotificationDateIso = prefs[KEY_LAST_WEEKLY_REVIEW_NOTIF_DATE],
                appLanguage = com.ayomidade.journal.android.i18n.AppLanguage.fromStorage(prefs[KEY_APP_LANGUAGE]),
                liteModeOverride = prefs[KEY_LITE_MODE_OVERRIDE],
                yearRecapNotificationEnabled = prefs[KEY_YEAR_RECAP_NOTIF_ENABLED] ?: false,
                yearRecapNotificationHour = (prefs[KEY_YEAR_RECAP_NOTIF_HOUR] ?: DEFAULT_YEAR_RECAP_HOUR)
                    .coerceIn(0, 23),
                yearRecapNotificationMinute = (prefs[KEY_YEAR_RECAP_NOTIF_MINUTE] ?: DEFAULT_YEAR_RECAP_MINUTE)
                    .coerceIn(0, 59),
                lastYearRecapNotificationYear = prefs[KEY_LAST_YEAR_RECAP_NOTIF_YEAR],
                hasSeenRecapShareNotice = prefs[KEY_SEEN_RECAP_SHARE_NOTICE] ?: false,
                yearlyBackupCounts = decodeYearCounts(prefs[KEY_YEARLY_BACKUP_COUNTS]),
                showNotificationPortrait = prefs[KEY_SHOW_NOTIFICATION_PORTRAIT] ?: true,
                hasSeenTour = prefs[KEY_HAS_SEEN_TOUR] ?: false,
                hasSeenTourUpdateCard = prefs[KEY_HAS_SEEN_TOUR_UPDATE_CARD] ?: false,
                pendingInitialTour = prefs[KEY_PENDING_INITIAL_TOUR] ?: false,
                safetySnapshotHadProfilePicture = prefs[KEY_SAFETY_SNAPSHOT_HAD_PICTURE] ?: false,
                profilePictureSha256 = prefs[KEY_PROFILE_PICTURE_SHA256],
                profilePictureUpdatedAt = prefs[KEY_PROFILE_PICTURE_UPDATED_AT] ?: 0L,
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
        letterNotificationHour: Int? = null,
        letterNotificationMinute: Int? = null,
        patternsEnabled: Boolean? = null,
        hiddenPatternTypes: Set<com.ayomidade.journal.android.patterns.PatternType>? = null,
        weeklyReviewEnabled: Boolean? = null,
        weeklyReviewNotificationEnabled: Boolean? = null,
        weeklyReviewNotificationHour: Int? = null,
        weeklyReviewNotificationMinute: Int? = null,
        showNotificationPortrait: Boolean? = null,
        hasSeenTour: Boolean? = null,
        hasSeenTourUpdateCard: Boolean? = null,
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
            letterNotificationHour?.let { prefs[KEY_LETTER_NOTIFICATION_HOUR] = it.coerceIn(0, 23) }
            letterNotificationMinute?.let { prefs[KEY_LETTER_NOTIFICATION_MINUTE] = it.coerceIn(0, 59) }
            patternsEnabled?.let { prefs[KEY_PATTERNS_ENABLED] = it }
            hiddenPatternTypes?.let {
                val encoded = encodePatternTypes(it)
                if (encoded.isEmpty()) prefs.remove(KEY_HIDDEN_PATTERN_TYPES) else prefs[KEY_HIDDEN_PATTERN_TYPES] = encoded
            }
            weeklyReviewEnabled?.let { prefs[KEY_WEEKLY_REVIEW_ENABLED] = it }
            weeklyReviewNotificationEnabled?.let { prefs[KEY_WEEKLY_REVIEW_NOTIF_ENABLED] = it }
            weeklyReviewNotificationHour?.let { prefs[KEY_WEEKLY_REVIEW_NOTIF_HOUR] = it.coerceIn(0, 23) }
            weeklyReviewNotificationMinute?.let { prefs[KEY_WEEKLY_REVIEW_NOTIF_MINUTE] = it.coerceIn(0, 59) }
            showNotificationPortrait?.let { prefs[KEY_SHOW_NOTIFICATION_PORTRAIT] = it }
            hasSeenTour?.let {
                prefs[KEY_HAS_SEEN_TOUR] = it
                if (it) prefs[KEY_PENDING_INITIAL_TOUR] = false
            }
            hasSeenTourUpdateCard?.let { prefs[KEY_HAS_SEEN_TOUR_UPDATE_CARD] = it }
        }
    }

    suspend fun recordBackup(atMillis: Long, entryCount: Int) {
        val year = java.time.Instant.ofEpochMilli(atMillis)
            .atZone(java.time.ZoneId.systemDefault())
            .year
        dataStore.edit {
            it[KEY_LAST_BACKUP_AT] = atMillis
            it[KEY_LAST_BACKUP_ENTRY_COUNT] = entryCount
            it[KEY_ENTRIES_SINCE_LAST_AUTO_BACKUP] = 0
            it.remove(KEY_REMINDER_DISMISSED_UNTIL)
            it.remove(KEY_LAST_BACKUP_NOTIFICATION_DATE)
            val counts = decodeYearCounts(it[KEY_YEARLY_BACKUP_COUNTS]).toMutableMap()
            counts[year] = ((counts[year] ?: 0).coerceAtLeast(0)) + 1
            it[KEY_YEARLY_BACKUP_COUNTS] = encodeYearCounts(counts)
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

    suspend fun recordSafetySnapshot(
        atMillis: Long,
        entryCount: Int,
        hadProfilePicture: Boolean = false,
    ) {
        dataStore.edit {
            it[KEY_SAFETY_SNAPSHOT_AT] = atMillis
            it[KEY_SAFETY_SNAPSHOT_ENTRY_COUNT] = entryCount
            it[KEY_SAFETY_SNAPSHOT_HAD_PICTURE] = hadProfilePicture
        }
    }

    suspend fun clearSafetySnapshot() {
        dataStore.edit {
            it.remove(KEY_SAFETY_SNAPSHOT_AT)
            it.remove(KEY_SAFETY_SNAPSHOT_ENTRY_COUNT)
            it.remove(KEY_SAFETY_SNAPSHOT_HAD_PICTURE)
        }
    }

    suspend fun setLetterNotificationTime(hour: Int, minute: Int) {
        dataStore.edit {
            it[KEY_LETTER_NOTIFICATION_HOUR] = hour.coerceIn(0, 23)
            it[KEY_LETTER_NOTIFICATION_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun updateLetterHighWaterMark(nowUtcMillis: Long) {
        if (nowUtcMillis <= 0L) return
        dataStore.edit {
            val prev = (it[KEY_LETTER_HIGH_WATER_MARK_UTC] ?: 0L).coerceAtLeast(0L)
            if (nowUtcMillis > prev) {
                it[KEY_LETTER_HIGH_WATER_MARK_UTC] = nowUtcMillis
            }
        }
    }

    suspend fun updateCachedLetterOpenDates(datesIso: Set<String>) {
        dataStore.edit {
            val encoded = encodeIsoDates(datesIso)
            if (encoded.isEmpty()) {
                it.remove(KEY_CACHED_LETTER_OPEN_DATES)
            } else {
                it[KEY_CACHED_LETTER_OPEN_DATES] = encoded
            }
        }
    }

    suspend fun setLastLetterNotificationDate(dateIso: String?) {
        dataStore.edit {
            if (dateIso == null) {
                it.remove(KEY_LAST_LETTER_NOTIFICATION_DATE)
            } else {
                it[KEY_LAST_LETTER_NOTIFICATION_DATE] = dateIso
            }
        }
    }

    suspend fun markLetterNotificationPromptSeen() {
        dataStore.edit { it[KEY_SEEN_LETTER_NOTIF_PROMPT] = true }
    }

    suspend fun setPatternsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_PATTERNS_ENABLED] = enabled }
    }

    suspend fun setPatternTypeHidden(type: com.ayomidade.journal.android.patterns.PatternType, hidden: Boolean) {
        dataStore.edit { prefs ->
            val current = decodePatternTypes(prefs[KEY_HIDDEN_PATTERN_TYPES]).toMutableSet()
            if (hidden) current.add(type) else current.remove(type)
            val encoded = encodePatternTypes(current)
            if (encoded.isEmpty()) prefs.remove(KEY_HIDDEN_PATTERN_TYPES) else prefs[KEY_HIDDEN_PATTERN_TYPES] = encoded
        }
    }

    suspend fun setWeeklyReviewEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_WEEKLY_REVIEW_ENABLED] = enabled }
    }

    suspend fun setWeeklyReviewNotificationEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_WEEKLY_REVIEW_NOTIF_ENABLED] = enabled }
    }

    suspend fun setWeeklyReviewNotificationTime(hour: Int, minute: Int) {
        dataStore.edit {
            it[KEY_WEEKLY_REVIEW_NOTIF_HOUR] = hour.coerceIn(0, 23)
            it[KEY_WEEKLY_REVIEW_NOTIF_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setLastWeeklyReviewNotificationDate(dateIso: String?) {
        dataStore.edit {
            if (dateIso == null) {
                it.remove(KEY_LAST_WEEKLY_REVIEW_NOTIF_DATE)
            } else {
                it[KEY_LAST_WEEKLY_REVIEW_NOTIF_DATE] = dateIso
            }
        }
    }

    suspend fun setAppLanguage(language: com.ayomidade.journal.android.i18n.AppLanguage) {
        dataStore.edit { it[KEY_APP_LANGUAGE] = language.storageValue }
    }

    suspend fun setLiteModeOverride(enabled: Boolean?) {
        dataStore.edit {
            if (enabled == null) {
                it.remove(KEY_LITE_MODE_OVERRIDE)
            } else {
                it[KEY_LITE_MODE_OVERRIDE] = enabled
            }
        }
    }

    suspend fun setYearRecapNotificationEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_YEAR_RECAP_NOTIF_ENABLED] = enabled }
    }

    suspend fun setYearRecapNotificationTime(hour: Int, minute: Int) {
        dataStore.edit {
            it[KEY_YEAR_RECAP_NOTIF_HOUR] = hour.coerceIn(0, 23)
            it[KEY_YEAR_RECAP_NOTIF_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setLastYearRecapNotificationYear(year: Int?) {
        dataStore.edit {
            if (year == null) {
                it.remove(KEY_LAST_YEAR_RECAP_NOTIF_YEAR)
            } else {
                it[KEY_LAST_YEAR_RECAP_NOTIF_YEAR] = year
            }
        }
    }

    suspend fun markRecapShareNoticeSeen() {
        dataStore.edit { it[KEY_SEEN_RECAP_SHARE_NOTICE] = true }
    }

    suspend fun setShowNotificationPortrait(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_NOTIFICATION_PORTRAIT] = show }
    }

    suspend fun markInitialPinCreatedForTour() {
        dataStore.edit {
            it[KEY_PENDING_INITIAL_TOUR] = true
            it[KEY_HAS_SEEN_TOUR] = false
            it[KEY_HAS_SEEN_TOUR_UPDATE_CARD] = true
        }
    }

    suspend fun markTourCompletedOrSkipped() {
        dataStore.edit {
            it[KEY_HAS_SEEN_TOUR] = true
            it[KEY_HAS_SEEN_TOUR_UPDATE_CARD] = true
            it[KEY_PENDING_INITIAL_TOUR] = false
        }
    }

    suspend fun markTourUpdateCardSeen() {
        dataStore.edit { it[KEY_HAS_SEEN_TOUR_UPDATE_CARD] = true }
    }

    suspend fun setProfilePictureMetadata(sha256: String?, updatedAt: Long) {
        dataStore.edit {
            if (sha256.isNullOrBlank()) {
                it.remove(KEY_PROFILE_PICTURE_SHA256)
                it.remove(KEY_PROFILE_PICTURE_UPDATED_AT)
            } else {
                it[KEY_PROFILE_PICTURE_SHA256] = sha256
                it[KEY_PROFILE_PICTURE_UPDATED_AT] = updatedAt
            }
        }
    }

    companion object {
        const val DEFAULT_REMINDER_HOUR = 20
        const val DEFAULT_REMINDER_MINUTE = 0
        const val DEFAULT_LETTER_NOTIFICATION_HOUR =
            com.ayomidade.journal.android.letters.LetterConstants.DEFAULT_NOTIFICATION_HOUR
        const val DEFAULT_LETTER_NOTIFICATION_MINUTE =
            com.ayomidade.journal.android.letters.LetterConstants.DEFAULT_NOTIFICATION_MINUTE
        const val DEFAULT_WEEKLY_REVIEW_HOUR = UserSettings.DEFAULT_WEEKLY_REVIEW_HOUR
        const val DEFAULT_WEEKLY_REVIEW_MINUTE = UserSettings.DEFAULT_WEEKLY_REVIEW_MINUTE
        const val DEFAULT_YEAR_RECAP_HOUR = UserSettings.DEFAULT_YEAR_RECAP_HOUR
        const val DEFAULT_YEAR_RECAP_MINUTE = UserSettings.DEFAULT_YEAR_RECAP_MINUTE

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

        private val KEY_LETTER_NOTIFICATION_HOUR = intPreferencesKey("letter_notification_hour")
        private val KEY_LETTER_NOTIFICATION_MINUTE = intPreferencesKey("letter_notification_minute")
        private val KEY_LETTER_HIGH_WATER_MARK_UTC = longPreferencesKey("letter_high_water_mark_utc")
        private val KEY_CACHED_LETTER_OPEN_DATES = stringPreferencesKey("cached_letter_open_dates")
        private val KEY_LAST_LETTER_NOTIFICATION_DATE = stringPreferencesKey("last_letter_notification_date")
        private val KEY_SEEN_LETTER_NOTIF_PROMPT = booleanPreferencesKey("seen_letter_notif_prompt")

        private val KEY_PATTERNS_ENABLED = booleanPreferencesKey("patterns_enabled")
        private val KEY_HIDDEN_PATTERN_TYPES = stringPreferencesKey("hidden_pattern_types")
        private val KEY_WEEKLY_REVIEW_ENABLED = booleanPreferencesKey("weekly_review_enabled")
        private val KEY_WEEKLY_REVIEW_NOTIF_ENABLED = booleanPreferencesKey("weekly_review_notif_enabled")
        private val KEY_WEEKLY_REVIEW_NOTIF_HOUR = intPreferencesKey("weekly_review_notif_hour")
        private val KEY_WEEKLY_REVIEW_NOTIF_MINUTE = intPreferencesKey("weekly_review_notif_minute")
        private val KEY_LAST_WEEKLY_REVIEW_NOTIF_DATE = stringPreferencesKey("last_weekly_review_notif_date")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_LITE_MODE_OVERRIDE = booleanPreferencesKey("lite_mode_override")
        private val KEY_YEAR_RECAP_NOTIF_ENABLED = booleanPreferencesKey("year_recap_notif_enabled")
        private val KEY_YEAR_RECAP_NOTIF_HOUR = intPreferencesKey("year_recap_notif_hour")
        private val KEY_YEAR_RECAP_NOTIF_MINUTE = intPreferencesKey("year_recap_notif_minute")
        private val KEY_LAST_YEAR_RECAP_NOTIF_YEAR = intPreferencesKey("last_year_recap_notif_year")
        private val KEY_SEEN_RECAP_SHARE_NOTICE = booleanPreferencesKey("seen_recap_share_notice")
        private val KEY_YEARLY_BACKUP_COUNTS = stringPreferencesKey("yearly_backup_counts")
        private val KEY_SHOW_NOTIFICATION_PORTRAIT = booleanPreferencesKey("show_notification_portrait")
        private val KEY_HAS_SEEN_TOUR = booleanPreferencesKey("has_seen_tour")
        private val KEY_HAS_SEEN_TOUR_UPDATE_CARD = booleanPreferencesKey("has_seen_tour_update_card")
        private val KEY_PENDING_INITIAL_TOUR = booleanPreferencesKey("pending_initial_tour")
        private val KEY_SAFETY_SNAPSHOT_HAD_PICTURE = booleanPreferencesKey("safety_snapshot_had_profile_picture")
        private val KEY_PROFILE_PICTURE_SHA256 = stringPreferencesKey("profile_picture_sha256")
        private val KEY_PROFILE_PICTURE_UPDATED_AT = longPreferencesKey("profile_picture_updated_at")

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

        fun encodePatternTypes(types: Set<com.ayomidade.journal.android.patterns.PatternType>): String =
            types.map { it.storageKey }.sorted().joinToString(",")

        fun decodePatternTypes(raw: String?): Set<com.ayomidade.journal.android.patterns.PatternType> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.split(",")
                .mapNotNull { com.ayomidade.journal.android.patterns.PatternType.fromStorage(it) }
                .toSet()
        }

        private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

        fun encodeIsoDates(dates: Set<String>): String =
            dates.filter { ISO_DATE_REGEX.matches(it) }.sorted().joinToString(",")

        fun decodeIsoDates(raw: String?): Set<String> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.split(",")
                .map { it.trim() }
                .filter { ISO_DATE_REGEX.matches(it) }
                .toSortedSet()
        }

        fun encodeYearCounts(counts: Map<Int, Int>): String =
            counts.entries
                .filter { it.key in 1970..2200 && it.value > 0 }
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }

        fun decodeYearCounts(raw: String?): Map<Int, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = linkedMapOf<Int, Int>()
            for (token in raw.split(",")) {
                val parts = token.trim().split(":")
                if (parts.size != 2) continue
                val year = parts[0].toIntOrNull() ?: continue
                val count = parts[1].toIntOrNull() ?: continue
                if (year in 1970..2200 && count > 0) {
                    result[year] = count
                }
            }
            return result
        }
    }
}
