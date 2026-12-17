package com.ayomidade.journal.android

import android.content.Context
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaKeyManager
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.security.DatabaseKeyManager
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.security.PinVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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

    private val mediaBitmapCacheLazy = lazy { MediaBitmapCache(mediaStore) }
    val mediaBitmapCache: MediaBitmapCache get() = mediaBitmapCacheLazy.value

    private val voiceNotePlayerLazy = lazy { VoiceNotePlayer(appContext, mediaStore) }
    val voiceNotePlayer: VoiceNotePlayer get() = voiceNotePlayerLazy.value

    val attachmentRepository: AttachmentRepository by lazy {
        AttachmentRepository(
            context = appContext,
            database = database,
            mediaStore = mediaStore,
            bitmapCache = mediaBitmapCache,
        )
    }

    val journalRepository: JournalRepository by lazy {
        JournalRepository(
            database = database,
            onAttachmentsPurged = { uuids ->
                attachmentRepository.purgeFiles(uuids)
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
        )
    }
    val backupManager: BackupManager get() = backupManagerLazy.value

    fun onAppBackgrounded(keepUnlockedForSystemFlow: Boolean) {
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.clear()
        }
        if (voiceNotePlayerLazy.isInitialized()) {
            voiceNotePlayer.stop()
        }
        if (!keepUnlockedForSystemFlow && mediaKeyManagerLazy.isInitialized()) {
            mediaKeyManager.clearCachedKey()
        }
    }

    fun onLocked() {
        if (mediaBitmapCacheLazy.isInitialized()) {
            mediaBitmapCache.clear()
        }
        if (voiceNotePlayerLazy.isInitialized()) {
            voiceNotePlayer.stop()
        }
        if (mediaKeyManagerLazy.isInitialized()) {
            mediaKeyManager.clearCachedKey()
        }
        if (mediaStoreLazy.isInitialized()) {
            mediaStore.clearStaging()
        }
    }
}
