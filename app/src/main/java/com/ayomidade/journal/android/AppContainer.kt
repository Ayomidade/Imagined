package com.ayomidade.journal.android

import android.content.Context
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.data.local.JournalDatabase
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.security.DatabaseKeyManager
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.security.PinVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container wired once at application startup.
 * The encrypted Room database is opened lazily after the user unlocks the journal.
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

    val journalRepository: JournalRepository by lazy {
        JournalRepository(database)
    }

    val backupManager: BackupManager by lazy {
        BackupManager(
            context = appContext,
            database = database,
            settingsRepository = settingsRepository,
        )
    }
}
