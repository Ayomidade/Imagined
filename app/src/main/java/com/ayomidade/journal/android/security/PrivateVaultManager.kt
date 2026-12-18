package com.ayomidade.journal.android.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

sealed interface VaultState {
    data class NotConfigured(val hasHiddenEntries: Boolean = false) : VaultState
    data class Locked(
        val failedAttempts: Int = 0,
        val lockoutRemainingMs: Long = 0L,
        val isChecking: Boolean = false,
        val showWrongPinError: Boolean = false,
    ) : VaultState {
        val isLockedOut: Boolean get() = lockoutRemainingMs > 0L
    }
    data object Unlocked : VaultState
}

sealed interface VaultPinSetupResult {
    data object Success : VaultPinSetupResult
    data object MatchesMainPin : VaultPinSetupResult
}

sealed interface VaultChangePinResult {
    data object Success : VaultChangePinResult
    data class WrongCurrent(val failedAttempts: Int, val lockoutRemainingMs: Long) : VaultChangePinResult
    data class LockedOut(val lockoutRemainingMs: Long) : VaultChangePinResult
    data object MatchesCurrent : VaultChangePinResult
    data object MatchesMainPin : VaultChangePinResult
}

/**
 * Manages the optional second PIN for the private vault.
 * Uses its own Keystore-backed PinVault file and independent LockoutPolicy counter.
 * Biometrics are intentionally never accepted for the vault.
 * Auto-locks on app background, on main journal lock, and after 2 minutes without interaction.
 */
class PrivateVaultManager(
    private val context: Context,
    private val pinVault: PinVault,
    private val pinHasher: PinHasher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val elapsedRealtimeProvider: () -> Long = SystemClock::elapsedRealtime,
    private val epochMillisProvider: () -> Long = System::currentTimeMillis,
    private val autoLockTimeoutMs: Long = AUTO_LOCK_TIMEOUT_MS,
) {
    private val _state = MutableStateFlow<VaultState>(VaultState.NotConfigured(false))
    val state: StateFlow<VaultState> = _state.asStateFlow()

    @Volatile
    private var lastInteractionElapsedMs: Long = 0L

    @Volatile
    private var cachedHasPin: Boolean = false

    suspend fun hasVaultPin(): Boolean = withContext(ioDispatcher) {
        pinVault.hasPin().also { cachedHasPin = it }
    }

    suspend fun refreshState(hasHiddenEntries: Boolean) {
        val (hasPin, lockout) = withContext(ioDispatcher) {
            val exists = pinVault.hasPin()
            val snapshot = if (exists) pinVault.getLockout() else LockoutSnapshot()
            exists to snapshot
        }
        cachedHasPin = hasPin
        val current = _state.value
        _state.value = when {
            !hasPin -> VaultState.NotConfigured(hasHiddenEntries = hasHiddenEntries)
            current is VaultState.Unlocked -> VaultState.Unlocked
            else -> VaultState.Locked(
                failedAttempts = lockout.failedAttempts,
                lockoutRemainingMs = remainingMs(lockout),
            )
        }
    }

    suspend fun setupVaultPin(
        newPin: CharArray,
        matchesMainPin: suspend (CharArray) -> Boolean,
    ): VaultPinSetupResult {
        if (matchesMainPin(newPin)) {
            return VaultPinSetupResult.MatchesMainPin
        }
        withContext(ioDispatcher) {
            val record = pinHasher.hashNewPin(newPin)
            pinVault.savePinRecord(record)
        }
        cachedHasPin = true
        lastInteractionElapsedMs = elapsedRealtimeProvider()
        _state.value = VaultState.Unlocked
        return VaultPinSetupResult.Success
    }

    suspend fun unlock(pin: CharArray): PinCheckResult {
        val currentLockout = withContext(ioDispatcher) { pinVault.getLockout() }
        val activeRemaining = remainingMs(currentLockout)
        if (activeRemaining > 0L) {
            _state.value = VaultState.Locked(
                failedAttempts = currentLockout.failedAttempts,
                lockoutRemainingMs = activeRemaining,
                isChecking = false,
                showWrongPinError = false,
            )
            return PinCheckResult.LockedOut(activeRemaining)
        }

        _state.value = VaultState.Locked(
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
            cachedHasPin = true
            lastInteractionElapsedMs = elapsedRealtimeProvider()
            _state.value = VaultState.Unlocked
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
            _state.value = VaultState.Locked(
                failedAttempts = updated.failedAttempts,
                lockoutRemainingMs = remaining,
                isChecking = false,
                showWrongPinError = remaining == 0L,
            )
            PinCheckResult.Wrong(updated.failedAttempts, remaining)
        }
    }

    suspend fun verifyVaultPinForSensitiveAction(pin: CharArray): PinCheckResult = withContext(ioDispatcher) {
        val currentLockout = pinVault.getLockout()
        val activeRemaining = remainingMs(currentLockout)
        if (activeRemaining > 0L) {
            return@withContext PinCheckResult.LockedOut(activeRemaining)
        }
        val record = pinVault.getPinRecord() ?: return@withContext PinCheckResult.Wrong(1, 0L)
        if (pinHasher.verify(pin, record)) {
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

    suspend fun changeVaultPin(
        currentPin: CharArray,
        newPin: CharArray,
        matchesMainPin: suspend (CharArray) -> Boolean,
    ): VaultChangePinResult {
        when (val check = verifyVaultPinForSensitiveAction(currentPin)) {
            is PinCheckResult.LockedOut -> return VaultChangePinResult.LockedOut(check.lockoutRemainingMs)
            is PinCheckResult.Wrong -> return VaultChangePinResult.WrongCurrent(
                check.failedAttempts,
                check.lockoutRemainingMs,
            )
            PinCheckResult.Success -> Unit
        }
        if (currentPin.contentEquals(newPin)) {
            return VaultChangePinResult.MatchesCurrent
        }
        if (matchesMainPin(newPin)) {
            return VaultChangePinResult.MatchesMainPin
        }
        withContext(ioDispatcher) {
            val record = pinHasher.hashNewPin(newPin)
            pinVault.savePinRecord(record)
        }
        cachedHasPin = true
        lastInteractionElapsedMs = elapsedRealtimeProvider()
        return VaultChangePinResult.Success
    }

    suspend fun matchesVaultPin(pin: CharArray): Boolean = withContext(ioDispatcher) {
        val record = pinVault.getPinRecord() ?: return@withContext false
        pinHasher.verify(pin, record)
    }

    suspend fun refreshLockoutCountdown() {
        val current = _state.value as? VaultState.Locked ?: return
        if (!current.isLockedOut) return
        val lockout = withContext(ioDispatcher) { pinVault.getLockout() }
        val remaining = remainingMs(lockout)
        _state.value = current.copy(
            lockoutRemainingMs = remaining,
            showWrongPinError = if (remaining == 0L) false else current.showWrongPinError,
        )
    }

    fun lock() {
        if (_state.value is VaultState.Unlocked) {
            _state.value = if (cachedHasPin) VaultState.Locked() else VaultState.NotConfigured(false)
        }
    }

    fun recordInteraction() {
        if (_state.value is VaultState.Unlocked) {
            lastInteractionElapsedMs = elapsedRealtimeProvider()
        }
    }

    fun checkInactivityTimeout(): Boolean {
        if (_state.value !is VaultState.Unlocked) return false
        val elapsed = elapsedRealtimeProvider() - lastInteractionElapsedMs
        if (elapsed >= autoLockTimeoutMs) {
            lock()
            return true
        }
        return false
    }

    suspend fun removeVaultPin() {
        withContext(ioDispatcher) {
            pinVault.clearPinRecord()
        }
        cachedHasPin = false
        lastInteractionElapsedMs = 0L
        _state.value = VaultState.NotConfigured(hasHiddenEntries = false)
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

    companion object {
        const val AUTO_LOCK_TIMEOUT_MS = 120_000L
        private const val VAULT_KEY_ALIAS = "velora_private_vault_pin_v1"
        private const val VAULT_FILE_NAME = "velora_private_vault_pin.bin"
        private val VAULT_AAD = "velora_private_vault_pin_v1".toByteArray(Charsets.UTF_8)

        fun createDefaultPinVault(context: Context): PinVault = PinVault(
            context = context,
            crypto = KeystoreCrypto(VAULT_KEY_ALIAS),
            fileName = VAULT_FILE_NAME,
            aad = VAULT_AAD,
        )
    }
}
