package com.ayomidade.journal.android

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.security.BiometricHelper
import com.ayomidade.journal.android.security.LockGateState
import com.ayomidade.journal.android.ui.navigation.VeloraApp
import com.ayomidade.journal.android.ui.theme.shouldUseDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private val container: AppContainer
        get() = (application as VeloraApplication).container

    private val pendingDestination = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Block screenshots by default until settings load, and always hide task snapshots in recents on API 33+.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        splashScreen.setKeepOnScreenCondition {
            container.appLockManager.gateState.value is LockGateState.Loading
        }

        if (container.appLockManager.gateState.value is LockGateState.Loading) {
            lifecycleScope.launch {
                container.appLockManager.initialize()
            }
        }

        val isFreshLaunch = savedInstanceState == null
        if (isFreshLaunch) {
            captureReminderDestination(intent)
        }
        val appContext = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            File(appContext.cacheDir, "backup_share").takeIf { it.isDirectory }
                ?.listFiles()
                ?.forEach { it.delete() }
            if (isFreshLaunch) {
                MediaStore.cleanupStaleTempFilesStatic(appContext)
            }
        }

        lifecycleScope.launch {
            container.settingsRepository.settings
                .map { it.allowScreenshots }
                .distinctUntilChanged()
                .collect { allowed -> applyScreenshotFlag(allowed) }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val gateState by container.appLockManager.gateState.collectAsStateWithLifecycle()
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = UserSettings(),
            )
            val isUnlocked = gateState is LockGateState.Unlocked
            val darkBars = !isUnlocked || shouldUseDarkTheme(settings.themeMode)

            DisposableEffect(darkBars) {
                val style = if (darkBars) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }

            val reminderDestination by pendingDestination.collectAsStateWithLifecycle()

            VeloraApp(
                container = container,
                windowSizeClass = windowSizeClass,
                onRequestBiometricUnlock = ::promptBiometricUnlock,
                onRequestBiometricEnable = ::promptBiometricEnable,
                onRequestBiometricExport = ::promptBiometricExport,
                pendingDestination = reminderDestination,
                onConsumePendingDestination = { pendingDestination.value = null },
            )
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        container.onUserInteraction()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureReminderDestination(intent)
    }

    private fun captureReminderDestination(intent: Intent?) {
        val dest = intent?.getStringExtra(ReminderContract.EXTRA_DESTINATION) ?: return
        intent.removeExtra(ReminderContract.EXTRA_DESTINATION)
        if (dest in ALLOWED_DESTINATIONS) {
            pendingDestination.value = dest
        }
    }

    override fun onResume() {
        super.onResume()
        container.appLockManager.isExternalPickerActive = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            val keepUnlocked = container.appLockManager.isBiometricPromptActive ||
                container.appLockManager.isExternalPickerActive
            container.onAppBackgrounded(keepUnlockedForSystemFlow = keepUnlocked)
            container.appLockManager.onAppBackgrounded()
        }
    }

    private fun applyScreenshotFlag(allowScreenshots: Boolean) {
        if (allowScreenshots) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun promptBiometricUnlock() {
        BiometricHelper.authenticate(
            activity = this,
            title = getString(R.string.lock_biometric_title),
            subtitle = getString(R.string.lock_biometric_subtitle),
            negativeButtonText = getString(R.string.lock_biometric_negative),
            onStarted = { container.appLockManager.isBiometricPromptActive = true },
            onFinished = { container.appLockManager.isBiometricPromptActive = false },
            onSuccess = {
                lifecycleScope.launch {
                    container.appLockManager.unlockWithBiometric()
                }
            },
        )
    }

    private fun promptBiometricEnable(onVerified: () -> Unit) {
        BiometricHelper.authenticate(
            activity = this,
            title = getString(R.string.lock_biometric_enable_title),
            subtitle = getString(R.string.lock_biometric_enable_subtitle),
            negativeButtonText = getString(R.string.action_cancel),
            onStarted = { container.appLockManager.isBiometricPromptActive = true },
            onFinished = { container.appLockManager.isBiometricPromptActive = false },
            onSuccess = onVerified,
        )
    }

    private fun promptBiometricExport(onVerified: () -> Unit) {
        BiometricHelper.authenticate(
            activity = this,
            title = getString(R.string.export_reauth_biometric_title),
            subtitle = getString(R.string.export_reauth_biometric_subtitle),
            negativeButtonText = getString(R.string.lock_biometric_negative),
            onStarted = { container.appLockManager.isBiometricPromptActive = true },
            onFinished = { container.appLockManager.isBiometricPromptActive = false },
            onSuccess = onVerified,
        )
    }

    companion object {
        private val ALLOWED_DESTINATIONS = setOf(
            ReminderContract.DESTINATION_NEW_ENTRY,
            ReminderContract.DESTINATION_SETTINGS,
            ReminderContract.DESTINATION_BACKUP_HEALTH,
            ReminderContract.DESTINATION_LETTERS,
            ReminderContract.DESTINATION_WEEKLY_REVIEW,
            ReminderContract.DESTINATION_RECORDING,
        )
    }
}
