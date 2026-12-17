package com.ayomidade.journal.android

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.security.BiometricHelper
import com.ayomidade.journal.android.security.LockGateState
import com.ayomidade.journal.android.ui.navigation.AyomidadeApp
import com.ayomidade.journal.android.ui.theme.shouldUseDarkTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val container: AppContainer
        get() = (application as AyomidadeApplication).container

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Block screenshots and recents previews by default until settings are read.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        splashScreen.setKeepOnScreenCondition {
            container.appLockManager.gateState.value is LockGateState.Loading
        }

        if (container.appLockManager.gateState.value is LockGateState.Loading) {
            lifecycleScope.launch {
                container.appLockManager.initialize()
            }
        }
        // Remove stale share-cache and temporary media files without opening the database.
        // Skip deleting camera/audio temp files on state restoration so an active camera capture completes.
        java.io.File(cacheDir, "backup_share").takeIf { it.isDirectory }
            ?.listFiles()
            ?.forEach { it.delete() }
        if (savedInstanceState == null) {
            MediaStore.cleanupStaleTempFilesStatic(this)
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

            AyomidadeApp(
                container = container,
                windowSizeClass = windowSizeClass,
                onRequestBiometricUnlock = ::promptBiometricUnlock,
                onRequestBiometricEnable = ::promptBiometricEnable,
            )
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
}
