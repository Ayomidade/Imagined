package com.ayomidade.journal.android.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ayomidade.journal.android.VeloraApplication
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.perf.DevicePerformance
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.security.BackupPassphraseStore
import com.ayomidade.journal.android.security.LockGateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Runs scheduled offline backups using WorkManager without requiring the user's PIN.
 * Opens the encrypted database through the existing Keystore-wrapped database key only when
 * needed. When no backup passphrase has been remembered, posts only a generic reminder.
 *
 * Notifications never include entry content, counts, or file names.
 */
class AutomaticBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? VeloraApplication)?.container
            ?: return Result.failure()
        val settings = container.settingsRepository.settings.first()
        val showPortrait = settings.showNotificationPortrait
        val isLiteMode = DevicePerformance.resolveLiteMode(settings.liteModeOverride, applicationContext)
        return execute(
            settingsRepository = container.settingsRepository,
            passphraseStore = container.backupPassphraseStore,
            destinationRepositoryProvider = { container.backupDestinationRepository },
            destinationManagerProvider = { container.backupDestinationManager },
            runAttemptCount = runAttemptCount,
            todayIsoProvider = { CalendarDate.today().toIsoString() },
            postReminder = {
                ReminderNotifications.postBackupReminder(applicationContext, showPortrait, isLiteMode)
            },
            postNeedsAttention = {
                ReminderNotifications.postBackupNeedsAttention(applicationContext, showPortrait, isLiteMode)
            },
            postFailed = {
                ReminderNotifications.postBackupFailed(applicationContext, showPortrait, isLiteMode)
            },
            onFinished = {
                if (container.appLockManager.gateState.value !is LockGateState.Unlocked) {
                    container.clearBackgroundSensitiveCaches()
                }
            },
        )
    }

    companion object {
        const val MAX_RETRY_ATTEMPTS = 2

        internal suspend fun execute(
            settingsRepository: SettingsRepository,
            passphraseStore: BackupPassphraseStore,
            destinationRepositoryProvider: () -> BackupDestinationRepository,
            destinationManagerProvider: () -> BackupDestinationManager,
            runAttemptCount: Int,
            todayIsoProvider: () -> String,
            postReminder: () -> Boolean,
            postNeedsAttention: () -> Boolean,
            postFailed: () -> Boolean,
            onFinished: () -> Unit = {},
        ): Result {
            var passphrase: CharArray? = null
            try {
                val settings = settingsRepository.settings.first()
                if (!settings.autoBackupEnabled) {
                    return Result.success()
                }

                passphrase = passphraseStore.loadPassphrase()
                if (passphrase == null || passphrase.isEmpty()) {
                    // Reminder-only mode when the user has not opted into saving their passphrase.
                    val todayIso = todayIsoProvider()
                    if (settings.lastBackupNotificationDateIso != todayIso) {
                        if (postReminder()) {
                            settingsRepository.setLastBackupNotificationDate(todayIso)
                        }
                    }
                    if (settings.autoBackupFrequency == AutoBackupFrequency.AFTER_ENTRIES) {
                        settingsRepository.resetEntriesSinceLastAutoBackup()
                    }
                    return Result.success()
                }

                val enabled = destinationRepositoryProvider().getEnabledOnce()
                if (enabled.isEmpty()) {
                    return Result.success()
                }

                val result = try {
                    destinationManagerProvider().backUpToAllEnabled(passphrase)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val backupError = e.findBackupException()
                    if (backupError is BackupException.InsufficientSpace ||
                        backupError is BackupException.MissingMedia
                    ) {
                        postFailed()
                        return Result.failure()
                    }
                    return retryOrFail(runAttemptCount, postFailed)
                }

                if (result.anyNeedsAttention) {
                    postNeedsAttention()
                }

                if (result.anyTransientFailure && !result.anySucceeded) {
                    return retryOrFail(runAttemptCount, postFailed)
                }
                if (result.anyFailed && !result.anyNeedsAttention && !result.anyTransientFailure) {
                    postFailed()
                } else if (result.anyTransientFailure && result.anySucceeded) {
                    return retryOrFail(runAttemptCount, postFailed)
                }

                return Result.success()
            } finally {
                passphrase?.fill('\u0000')
                onFinished()
            }
        }

        private fun retryOrFail(runAttemptCount: Int, postFailed: () -> Boolean): Result {
            return if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                postFailed()
                Result.failure()
            }
        }
    }
}
