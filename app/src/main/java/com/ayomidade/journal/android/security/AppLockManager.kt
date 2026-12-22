package com.ayomidade.journal.android.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.ayomidade.journal.android.data.local.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface LockGateState {
    data object Loading : LockGateState
    data object Onboarding : LockGateState
    data object SetupPin : LockGateState
    data object PostSetupRestore : LockGateState
    data class Locked(
        val failedAttempts: Int = 0,
        val lockoutRemainingMs: Long = 0L,
        val isChecking: Boolean = false,
        val showWrongPinError: Boolean = false,
    ) : LockGateState {
        val isLockedOut: Boolean get() = lockoutRemainingMs > 0L
    }
    data object Unlocked : LockGateState
}

sealed interface PinCheckResult {
    data object Success : PinCheckResult
    data class Wrong(val failedAttempts: Int, val lockoutRemainingMs: Long) : PinCheckResult
    data class LockedOut(val lockoutRemainingMs: Long) : PinCheckResult
}

/**
 * Coordinates the app-wide lock gate, PIN setup/verification/change, and lockout tracking.
 * Always starts locked on process restart once a PIN exists.
 */
class AppLockManager(
    private val context: Context,
    private val pinVault: PinVault,
    private val pinHasher: PinHasher,
    private val settingsRepository: SettingsRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val elapsedRealtimeProvider: () -> Long = SystemClock::elapsedRealtime,
    private val epochMillisProvider: () -> Long = System::currentTimeMillis,
) {
    private val _gateState = MutableStateFlow<LockGateState>(LockGateState.Loading)
    val gateState: StateFlow<LockGateState> = _gateState.asStateFlow()

    @Volatile
    var isBiometricPromptActive: Boolean = false

    @Volatile
    var isExternalPickerActive: Boolean = false

    suspend fun initialize() {
        val (hasPin, onboardingComplete, lockout) = withContext(ioDispatcher) {
            val pinExists = pinVault.hasPin()
            val onboarded = settingsRepository.settings.first().onboardingComplete
            val currentLockout = pinVault.getLockout()
            Triple(pinExists, onboarded, currentLockout)
        }
        _gateState.value = when {
            hasPin -> LockGateState.Locked(
                failedAttempts = lockout.failedAttempts,
                lockoutRemainingMs = remainingMs(lockout),
            )
            onboardingComplete -> LockGateState.SetupPin
            else -> LockGateState.Onboarding
        }
    }

    fun proceedToPinSetup() {
        if (_gateState.value is LockGateState.Onboarding) {
            _gateState.value = LockGateState.SetupPin
        }
    }

    suspend fun createInitialPin(pin: CharArray) {
        withContext(ioDispatcher) {
            val record = pinHasher.hashNewPin(pin)
            pinVault.savePinRecord(record)
            settingsRepository.setOnboardingComplete(true)
            settingsRepository.markInitialPinCreatedForTour()
        }
        _gateState.value = LockGateState.PostSetupRestore
    }

    fun finishOnboardingRestore() {
        if (_gateState.value is LockGateState.PostSetupRestore) {
            _gateState.value = LockGateState.Unlocked
        }
    }

    suspend fun verifyPinForUnlock(pin: CharArray): PinCheckResult {
        val currentLockout = withContext(ioDispatcher) { pinVault.getLockout() }
        val activeRemaining = remainingMs(currentLockout)
        if (activeRemaining > 0L) {
            _gateState.value = LockGateState.Locked(
                failedAttempts = currentLockout.failedAttempts,
                lockoutRemainingMs = activeRemaining,
                isChecking = false,
                showWrongPinError = false,
            )
            return PinCheckResult.LockedOut(activeRemaining)
        }

        _gateState.value = LockGateState.Locked(
            failedAttempts = currentLockout.failedAttempts,
            lockoutRemainingMs = 0L,
            isChecking = true,
            showWrongPinError = false,
        )

        val matched = withContext(ioDispatcher) {
            val record = pinVault.getPinRecord() ?: return@withContext false
            pinHasher.verify(pin, record)
        }

        return if (matched) {
            withContext(ioDispatcher) {
                pinVault.saveLockout(LockoutPolicy.recordSuccess())
            }
            _gateState.value = LockGateState.Unlocked
            PinCheckResult.Success
        } else {
            val updated = LockoutPolicy.recordFailure(
                current = currentLockout,
                nowElapsedMs = elapsedRealtimeProvider(),
                nowEpochMs = epochMillisProvider(),
                currentBootCount = readBootCount(),
            )
            withContext(ioDispatcher) { pinVault.saveLockout(updated) }
            val remaining = remainingMs(updated)
            _gateState.value = LockGateState.Locked(
                failedAttempts = updated.failedAttempts,
                lockoutRemainingMs = remaining,
                isChecking = false,
                showWrongPinError = remaining == 0L,
            )
            PinCheckResult.Wrong(updated.failedAttempts, remaining)
        }
    }

    suspend fun unlockWithBiometric() {
        val lockout = withContext(ioDispatcher) { pinVault.getLockout() }
        if (remainingMs(lockout) > 0L) return
        if (_gateState.value !is LockGateState.Locked) return
        withContext(ioDispatcher) {
            pinVault.saveLockout(LockoutPolicy.recordSuccess())
        }
        _gateState.value = LockGateState.Unlocked
    }

    suspend fun verifyCurrentPin(pin: CharArray): Boolean = withContext(ioDispatcher) {
        val record = pinVault.getPinRecord() ?: return@withContext false
        pinHasher.verify(pin, record)
    }

    /**
     * Verifies the main PIN for sensitive unlocked actions (PIN change, unencrypted export,
     * permanent vault wipe) while enforcing the same escalating LockoutPolicy as app unlock.
     */
    suspend fun verifyPinForSensitiveAction(pin: CharArray): PinCheckResult = withContext(ioDispatcher) {
        val currentLockout = pinVault.getLockout()
        val activeRemaining = remainingMs(currentLockout)
        if (activeRemaining > 0L) {
            return@withContext PinCheckResult.LockedOut(activeRemaining)
        }
        val record = pinVault.getPinRecord() ?: return@withContext PinCheckResult.Wrong(1, 0L)
        val matched = pinHasher.verify(pin, record)
        if (matched) {
            pinVault.saveLockout(LockoutPolicy.recordSuccess())
            PinCheckResult.Success
        } else {
            val updated = LockoutPolicy.recordFailure(
                current = currentLockout,
                nowElapsedMs = elapsedRealtimeProvider(),
                nowEpochMs = epochMillisProvider(),
                currentBootCount = readBootCount(),
            )
            pinVault.saveLockout(updated)
            PinCheckResult.Wrong(updated.failedAttempts, remainingMs(updated))
        }
    }

    suspend fun currentLockoutRemainingMs(): Long = withContext(ioDispatcher) {
        remainingMs(pinVault.getLockout())
    }

    suspend fun changePin(newPin: CharArray) {
        withContext(ioDispatcher) {
            val record = pinHasher.hashNewPin(newPin)
            pinVault.savePinRecord(record)
        }
    }

    suspend fun refreshLockoutCountdown() {
        val current = _gateState.value as? LockGateState.Locked ?: return
        if (!current.isLockedOut) return
        val lockout = withContext(ioDispatcher) { pinVault.getLockout() }
        val remaining = remainingMs(lockout)
        _gateState.value = current.copy(
            lockoutRemainingMs = remaining,
            showWrongPinError = if (remaining == 0L) false else current.showWrongPinError,
        )
    }

    fun lockIfUnlocked() {
        if (_gateState.value is LockGateState.Unlocked) {
            _gateState.value = LockGateState.Locked()
        }
    }

    fun onAppBackgrounded() {
        if (isBiometricPromptActive || isExternalPickerActive) return
        val current = _gateState.value
        if (current is LockGateState.Unlocked || current is LockGateState.PostSetupRestore) {
            _gateState.value = LockGateState.Locked()
        }
    }

    private fun remainingMs(snapshot: LockoutSnapshot): Long =
        LockoutPolicy.remainingLockoutMs(
            snapshot = snapshot,
            nowElapsedMs = elapsedRealtimeProvider(),
            nowEpochMs = epochMillisProvider(),
            currentBootCount = readBootCount(),
        )

    private fun readBootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
}
