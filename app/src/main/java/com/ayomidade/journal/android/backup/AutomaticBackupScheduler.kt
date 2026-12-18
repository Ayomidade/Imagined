package com.ayomidade.journal.android.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.ayomidade.journal.android.model.UserSettings
import java.util.concurrent.TimeUnit

/**
 * Schedules or cancels offline WorkManager jobs for automatic backups (or reminder-only prompts
 * when the user has not opted into remembering their backup passphrase).
 *
 * Always keeps NetworkType.NOT_REQUIRED so WorkManager never checks network connectivity.
 */
class AutomaticBackupScheduler(
    private val workManagerProvider: () -> WorkManager,
) {
    constructor(context: Context) : this({ WorkManager.getInstance(context.applicationContext) })

    fun sync(settings: UserSettings) {
        val workManager = workManagerProvider()
        if (!settings.autoBackupEnabled) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            workManager.cancelUniqueWork(UNIQUE_ENTRIES_WORK)
            return
        }
        val constraints = buildConstraints(settings.autoBackupRequiresCharging)
        when (settings.autoBackupFrequency) {
            AutoBackupFrequency.DAILY, AutoBackupFrequency.WEEKLY -> {
                workManager.cancelUniqueWork(UNIQUE_ENTRIES_WORK)
                val request = buildPeriodicRequest(settings.autoBackupFrequency, constraints)
                workManager.enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }
            AutoBackupFrequency.AFTER_ENTRIES -> {
                workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                if (shouldTriggerForEntryCount(
                        entriesSinceLastBackup = settings.entriesSinceLastAutoBackup,
                        interval = settings.autoBackupEntryInterval,
                    )
                ) {
                    enqueueEntryTriggeredWork(workManager, constraints)
                }
            }
        }
    }

    fun onNewEntryCreatedIfDue(settings: UserSettings, newEntriesSinceBackup: Int) {
        if (!settings.autoBackupEnabled) return
        if (settings.autoBackupFrequency != AutoBackupFrequency.AFTER_ENTRIES) return
        if (!shouldTriggerForEntryCount(newEntriesSinceBackup, settings.autoBackupEntryInterval)) return
        val constraints = buildConstraints(settings.autoBackupRequiresCharging)
        enqueueEntryTriggeredWork(workManagerProvider(), constraints)
    }

    fun cancelAll() {
        val workManager = workManagerProvider()
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        workManager.cancelUniqueWork(UNIQUE_ENTRIES_WORK)
    }

    private fun enqueueEntryTriggeredWork(workManager: WorkManager, constraints: Constraints) {
        val request = buildOneTimeRequest(constraints)
        workManager.enqueueUniqueWork(
            UNIQUE_ENTRIES_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK = "velora_auto_backup_periodic"
        const val UNIQUE_ENTRIES_WORK = "velora_auto_backup_entries"
        const val BACKOFF_DELAY_MINUTES = 15L

        fun buildConstraints(requiresCharging: Boolean): Constraints =
            Constraints.Builder()
                .setRequiresCharging(requiresCharging)
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .build()

        fun buildPeriodicRequest(
            frequency: AutoBackupFrequency,
            constraints: Constraints,
        ): PeriodicWorkRequest {
            val (repeatInterval, repeatUnit, flexInterval, flexUnit) = when (frequency) {
                AutoBackupFrequency.DAILY -> ScheduleWindow(1L, TimeUnit.DAYS, 2L, TimeUnit.HOURS)
                AutoBackupFrequency.WEEKLY -> ScheduleWindow(7L, TimeUnit.DAYS, 6L, TimeUnit.HOURS)
                AutoBackupFrequency.AFTER_ENTRIES -> ScheduleWindow(7L, TimeUnit.DAYS, 6L, TimeUnit.HOURS)
            }
            return PeriodicWorkRequestBuilder<AutomaticBackupWorker>(
                repeatInterval,
                repeatUnit,
                flexInterval,
                flexUnit,
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_MINUTES, TimeUnit.MINUTES)
                .build()
        }

        fun buildOneTimeRequest(constraints: Constraints): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<AutomaticBackupWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_MINUTES, TimeUnit.MINUTES)
                .build()

        fun shouldTriggerForEntryCount(entriesSinceLastBackup: Int, interval: Int): Boolean {
            val clamped = AutoBackupFrequency.clampEntryInterval(interval)
            return entriesSinceLastBackup >= clamped
        }

        private data class ScheduleWindow(
            val repeatInterval: Long,
            val repeatUnit: TimeUnit,
            val flexInterval: Long,
            val flexUnit: TimeUnit,
        )
    }
}
