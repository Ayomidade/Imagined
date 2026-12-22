package com.ayomidade.journal.android

import android.content.Context
import com.ayomidade.journal.android.backup.AutomaticBackupScheduler
import com.ayomidade.journal.android.backup.BackupDestinationManager
import com.ayomidade.journal.android.backup.BackupDestinationStorage
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.SafBackupDestinationStorage
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.data.local.TemplateRepository
import com.ayomidade.journal.android.export.ExportManager
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.patterns.PatternsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.ProfilePictureStore
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.media.VoiceNoteRecorderController
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.reminders.ReminderScheduler
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.security.BackupPassphraseStore
import com.ayomidade.journal.android.security.DatabaseKeyManager
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.security.PinVault
import com.ayomidade.journal.android.security.PrivateVaultManager
import com.ayomidade.journal.android.security.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Manual dependency container wired once at application startup.
 * The encrypted Room database and media store are opened lazily after the user unlocks the journal.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext)
    }

    val pinVault: PinVault by lazy {
        PinVault(appContext)
    }

    val pinHasher: PinHasher by lazy {
        PinHasher()
    }

    val appLockManager: AppLockManager by lazy {
        AppLockManager(
            context = appContext,
            pinVault = pinVault,
            pinHasher = pinHasher,
            settingsRepository = settingsRepository,
        )
    }

    private val privateVaultManagerLazy = lazy {
        PrivateVaultManager(
            context = appContext,
            pinVault = PrivateVaultManager.createDefaultPinVault(appContext),
            pinHasher = pinHasher,
        )
    }
    val privateVaultManager: PrivateVaultManager get() = privateVaultManagerLazy.value

    private val databaseKeyManager: DatabaseKeyManager by lazy {
        DatabaseKeyManager(appContext)
    }

    val database: JournalDatabase by lazy {
        JournalDatabase.buildEncrypted(appContext, databaseKeyManager)
    }

    private val mediaKeyManagerLazy = lazy { MediaKeyManager(appContext) }
    val mediaKeyManager: MediaKeyManager get() = mediaKeyManagerLazy.value

    private val mediaStoreLazy = lazy { MediaStore(appContext, mediaKeyManager) }
    val mediaStore: MediaStore get() = mediaStoreLazy.value

    private val profilePictureStoreLazy = lazy { ProfilePictureStore(appContext, mediaKeyManager) }
    val profilePictureStore: ProfilePictureStore get() = profilePictureStoreLazy.value

    @Volatile
    private var liteModeActive: Boolean =
        com.ayomidade.journal.android.perf.DevicePerformance.isLowRamDevice(appContext)

    private val mediaBitmapCacheLazy = lazy {
        val memClass = com.ayomidade.journal.android.perf.DevicePerformance.memoryClassMb(appContext)
        MediaBitmapCache(
            mediaStore = mediaStore,
            maxCacheBytes = com.ayomidade.journal.android.perf.DevicePerformance
                .computeThumbnailCacheBytes(memClass, liteModeActive),
            memoryClassMb = memClass,
            initialLiteMode = liteModeActive,
        )
    }
    val mediaBitmapCache: MediaBitmapCache get() = mediaBitmapCacheLazy.value

    fun setLiteModeActive(enabled: Boolean) {
        liteModeActive = enabled
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.setLiteMode(enabled)
        }
    }

    @Volatile
    var lastKnownShowNotificationPortrait: Boolean = true

    private val voiceNotePlayerLazy = lazy {
        VoiceNotePlayer(
            context = appContext,
            mediaStore = mediaStore,
            isBlockedByRecording = {
                voiceRecorderControllerLazy.isInitialized() &&
                    voiceRecorderControllerLazy.value.isRecordingActive
            },
        )
    }
    val voiceNotePlayer: VoiceNotePlayer get() = voiceNotePlayerLazy.value

    private val voiceRecorderControllerLazy: Lazy<VoiceNoteRecorderController> = lazy {
        VoiceNoteRecorderController.create(
            context = appContext,
            mediaStore = mediaStore,
            onStopPlayback = {
                if (voiceNotePlayerLazy.isInitialized()) {
                    voiceNotePlayer.stop()
                }
            },
        )
    }
    val voiceRecorderController: VoiceNoteRecorderController get() = voiceRecorderControllerLazy.value

    val attachmentRepository: AttachmentRepository by lazy {
        AttachmentRepository(
            context = appContext,
            database = database,
            mediaStore = mediaStore,
            bitmapCache = mediaBitmapCache,
        )
    }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(appContext)
    }

    val templateRepository: TemplateRepository by lazy {
        TemplateRepository(database = database)
    }

    val insightsRepository: InsightsRepository by lazy {
        InsightsRepository(database = database)
    }

    private val patternsRepositoryLazy = lazy {
        PatternsRepository(database = database)
    }
    val patternsRepository: PatternsRepository get() = patternsRepositoryLazy.value

    private val yearRecapRepositoryLazy = lazy {
        com.ayomidade.journal.android.year.YearRecapRepository(
            database = database,
            settingsRepository = settingsRepository,
        )
    }
    val yearRecapRepository: com.ayomidade.journal.android.year.YearRecapRepository
        get() = yearRecapRepositoryLazy.value

    val backupPassphraseStore: BackupPassphraseStore by lazy {
        BackupPassphraseStore(appContext)
    }

    val backupDestinationStorage: BackupDestinationStorage by lazy {
        SafBackupDestinationStorage(appContext)
    }

    val backupDestinationRepository: BackupDestinationRepository by lazy {
        BackupDestinationRepository(
            dao = database.backupDestinationDao(),
            settingsRepository = settingsRepository,
        )
    }

    val automaticBackupScheduler: AutomaticBackupScheduler by lazy {
        AutomaticBackupScheduler(appContext)
    }

    val journalRepository: JournalRepository by lazy {
        JournalRepository(
            database = database,
            onAttachmentsPurged = { uuids ->
                attachmentRepository.purgeFiles(uuids)
            },
            onEntriesChanged = {
                syncReminderMetadata()
            },
            onEntryCreated = {
                val count = settingsRepository.incrementEntriesSinceLastAutoBackup()
                val current = settingsRepository.settings.first()
                automaticBackupScheduler.onNewEntryCreatedIfDue(current, count)
            },
            onLettersChanged = {
                syncLetterMetadataAndAlarm()
            },
        )
    }

    private val backupManagerLazy = lazy {
        BackupManager(
            context = appContext,
            database = database,
            settingsRepository = settingsRepository,
            mediaStore = mediaStore,
            attachmentRepository = attachmentRepository,
            mediaBitmapCache = mediaBitmapCache,
            profilePictureStore = profilePictureStore,
            onAfterRestore = {
                syncReminderMetadata()
                val updatedSettings = settingsRepository.settings.first()
                reminderScheduler.rescheduleAll(updatedSettings)
                if (privateVaultManagerLazy.isInitialized()) {
                    privateVaultManager.refreshState(journalRepository.countHiddenEntries() > 0)
                }
            },
        )
    }
    val backupManager: BackupManager get() = backupManagerLazy.value

    val backupDestinationManager: BackupDestinationManager by lazy {
        BackupDestinationManager(
            context = appContext,
            backupManager = backupManager,
            repository = backupDestinationRepository,
            storage = backupDestinationStorage,
        )
    }

    val exportManager: ExportManager by lazy {
        ExportManager(
            context = appContext,
            database = database,
            mediaStore = mediaStore,
            isVaultUnlocked = {
                privateVaultManagerLazy.isInitialized() &&
                    privateVaultManager.state.value is VaultState.Unlocked
            },
        )
    }

    /**
     * Syncs only today's written flag and total entry count into DataStore so background reminder
     * alarms never need to unlock SQLCipher.
     */
    suspend fun syncReminderMetadata() {
        val today = CalendarDate.today()
        val wroteToday = journalRepository.countEntriesForDate(today) > 0
        val total = journalRepository.countEntries()
        settingsRepository.updateReminderSnapshot(
            writtenTodayDateIso = if (wroteToday) today.toIsoString() else null,
            cachedEntryCount = total,
        )
        syncLetterMetadataAndAlarm()
    }

    suspend fun syncLetterMetadataAndAlarm() {
        val openDates = journalRepository.getPendingLetterOpenDatesOnce().toSortedSet()
        settingsRepository.updateLetterHighWaterMark(System.currentTimeMillis())
        settingsRepository.updateCachedLetterOpenDates(openDates)
        val updated = settingsRepository.settings.first()
        reminderScheduler.rescheduleLetterAlarm(updated)
    }

    fun onUserInteraction() {
        if (privateVaultManagerLazy.isInitialized()) {
            privateVaultManager.recordInteraction()
        }
    }

    fun onAppBackgrounded(keepUnlockedForSystemFlow: Boolean) {
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.clear()
        }
        if (profilePictureStoreLazy.isInitialized()) {
            profilePictureStore.clearMemoryCache()
        }
        if (voiceNotePlayerLazy.isInitialized()) {
            voiceNotePlayer.stop()
        }
        if (!keepUnlockedForSystemFlow) {
            if (mediaKeyManagerLazy.isInitialized()) {
                mediaKeyManager.clearCachedKey()
            }
            if (privateVaultManagerLazy.isInitialized()) {
                privateVaultManager.lock()
            }
        }
    }

    fun onLocked() {
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.clear()
        }
        if (profilePictureStoreLazy.isInitialized()) {
            profilePictureStore.clearMemoryCache()
        }
        if (voiceNotePlayerLazy.isInitialized()) {
            voiceNotePlayer.stop()
        }
        if (mediaKeyManagerLazy.isInitialized()) {
            mediaKeyManager.clearCachedKey()
        }
        if (patternsRepositoryLazy.isInitialized()) {
            patternsRepository.clearCache()
        }
        if (privateVaultManagerLazy.isInitialized()) {
            privateVaultManager.lock()
        }
        applicationScope.launch {
            com.ayomidade.journal.android.year.YearRecapCardRenderer.clearShareCache(appContext)
            if (mediaStoreLazy.isInitialized()) {
                mediaStore.clearStaging()
                mediaStore.clearExportTemp()
            }
        }
    }

    /** Clears cached media keys and decoded bitmaps after a background backup while locked. */
    fun clearBackgroundSensitiveCaches() {
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.clear()
        }
        if (profilePictureStoreLazy.isInitialized()) {
            profilePictureStore.clearMemoryCache()
        }
        if (mediaKeyManagerLazy.isInitialized()) {
            mediaKeyManager.clearCachedKey()
        }
    }
}
