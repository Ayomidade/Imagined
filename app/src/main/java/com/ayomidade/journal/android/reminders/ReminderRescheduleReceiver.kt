package com.ayomidade.journal.android.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ayomidade.journal.android.data.local.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * Restores scheduled reminder alarms after device reboot, app update, time change, or time-zone
 * change. Reads only [SettingsRepository] and never opens the encrypted database.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in ALLOWED_ACTIONS) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleReschedule(
                    settingsRepository = SettingsRepository(appContext),
                    scheduler = ReminderScheduler(appContext),
                    now = ZonedDateTime.now(),
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        internal val ALLOWED_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
        )

        internal suspend fun handleReschedule(
            settingsRepository: SettingsRepository,
            scheduler: ReminderScheduler,
            now: ZonedDateTime = ZonedDateTime.now(),
        ): ZonedDateTime? {
            val settings = settingsRepository.settings.first()
            return scheduler.rescheduleAll(settings, now)
        }
    }
}
