package com.ayomidade.journal.android

import android.app.Application
import android.os.StrictMode
import com.ayomidade.journal.android.reminders.ReminderNotifications
import kotlinx.coroutines.launch

class VeloraApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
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
        }
    }
}
