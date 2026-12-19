package com.ayomidade.journal.android

import android.app.Application
import android.os.StrictMode
import com.ayomidade.journal.android.reminders.ReminderNotifications
import kotlinx.coroutines.launch

class VeloraApplication : Application() {
    lateinit var container: AppContainer
        private set

    @Volatile
    var lastStartupDurationMs: Long = 0L
        private set

    override fun onCreate() {
        val startNs = System.nanoTime()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build(),
            )
        }
        super.onCreate()
        container = AppContainer(this)
        container.applicationScope.launch {
            ReminderNotifications.ensureChannels(this@VeloraApplication)
            com.ayomidade.journal.android.year.YearRecapCardRenderer.clearShareCache(this@VeloraApplication)
        }
        lastStartupDurationMs = (System.nanoTime() - startNs) / 1_000_000L
    }
}
