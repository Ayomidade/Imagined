package com.ayomidade.journal.android.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.security.LockGateState
import com.ayomidade.journal.android.security.LockoutPolicy
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import com.ayomidade.journal.android.ui.components.VeloraPortraitAvatar
import com.ayomidade.journal.android.ui.components.VeloraWordmark
import com.ayomidade.journal.android.ui.theme.ErrorDark
import com.ayomidade.journal.android.ui.theme.MidnightContainer
import com.ayomidade.journal.android.ui.theme.OutlineVariantDark
import com.ayomidade.journal.android.ui.theme.VeloraAmber
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LockScreen(
    state: LockGateState.Locked,
    biometricAvailable: Boolean,
    onSubmitPin: suspend (CharArray) -> PinCheckResult,
    onRefreshLockout: suspend () -> Unit,
    onRequestBiometric: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var currentInput by remember { mutableStateOf("") }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var autoPrompted by rememberSaveable { mutableStateOf(false) }

    val canUseBiometric = biometricAvailable && !state.isLockedOut && !state.isChecking

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric && !autoPrompted) {
            autoPrompted = true
            onRequestBiometric()
        }
    }

    LaunchedEffect(state.isLockedOut) {
        while (state.isLockedOut) {
            delay(500L)
            onRefreshLockout()
        }
    }

    fun handleDigit(digit: Char) {
        if (state.isChecking || state.isLockedOut || currentInput.length >= PinHasher.PIN_LENGTH) return
        val next = currentInput + digit
        currentInput = next
        if (next.length == PinHasher.PIN_LENGTH) {
            val pinChars = next.toCharArray()
            scope.launch {
                val result = try {
                    onSubmitPin(pinChars)
                } finally {
                    pinChars.fill('\u0000')
                }
                if (result !is PinCheckResult.Success) {
                    currentInput = ""
                    shakeTrigger += 1
                }
            }
        }
    }

    AdaptivePinScaffold(
        modifier = modifier,
        header = {
            VeloraPortraitAvatar(size = 76.dp, showGlowRing = true, decorative = true)
            Spacer(modifier = Modifier.height(12.dp))
            VeloraWordmark(fontSize = 15.sp, letterSpacing = 4.sp, color = VeloraLavender)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(
                    if (state.isLockedOut) R.string.lock_out_title else R.string.lock_title,
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = VeloraTextDark,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (state.isLockedOut) {
                val formatted = formatDurationShort(state.lockoutRemainingMs)
                Text(
                    text = stringResource(R.string.lock_out_message, formatted),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VeloraAmber,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("lock_out_countdown"),
                )
            } else {
                Text(
                    text = stringResource(R.string.brand_privacy_line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VeloraTextMutedDark,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            PinDotsIndicator(
                enteredLength = currentInput.length,
                isError = state.showWrongPinError && currentInput.isEmpty(),
                shakeTrigger = shakeTrigger,
                filledColor = VeloraLavender,
                emptyBorderColor = VeloraTextMutedDark.copy(alpha = 0.55f),
                errorColor = ErrorDark,
            )
            Spacer(modifier = Modifier.height(16.dp))
            when {
                state.isChecking -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.testTag("lock_checking_progress"),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VeloraLavender,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.lock_checking),
                            style = MaterialTheme.typography.bodySmall,
                            color = VeloraTextMutedDark,
                        )
                    }
                }
                state.showWrongPinError && !state.isLockedOut -> {
                    val remainingTries = LockoutPolicy.attemptsRemainingBeforeLockout(state.failedAttempts)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.lock_wrong_pin),
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorDark,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("lock_wrong_pin_text"),
                        )
                        if (remainingTries in 1..2) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (remainingTries == 1) {
                                    stringResource(R.string.lock_attempt_one_remaining)
                                } else {
                                    stringResource(R.string.lock_attempts_remaining, remainingTries)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = VeloraTextMutedDark,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                else -> {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
            if (biometricAvailable && !state.isLockedOut && !state.isChecking) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onRequestBiometric,
                    modifier = Modifier.testTag("lock_biometric_text_button"),
                ) {
                    Text(
                        text = stringResource(R.string.lock_use_biometric),
                        color = VeloraLavender,
                    )
                }
            }
        },
        keypad = { keySize ->
            PinKeypad(
                onDigit = ::handleDigit,
                onBackspace = {
                    if (!state.isChecking && !state.isLockedOut && currentInput.isNotEmpty()) {
                        currentInput = currentInput.dropLast(1)
                    }
                },
                enabled = !state.isChecking && !state.isLockedOut,
                showBiometric = biometricAvailable,
                onBiometricClick = if (canUseBiometric) onRequestBiometric else null,
                keySize = keySize,
                containerColor = MidnightContainer.copy(alpha = 0.84f),
                contentColor = VeloraTextDark,
                borderColor = OutlineVariantDark,
            )
        },
    )
}

@Composable
internal fun formatDurationShort(durationMs: Long): String {
    val totalSeconds = ((durationMs + 999L) / 1000L).coerceAtLeast(1L).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return when {
        minutes == 0 -> stringResource(R.string.duration_seconds, seconds)
        seconds == 0 -> stringResource(R.string.duration_minutes, minutes)
        else -> stringResource(R.string.duration_minutes_seconds, minutes, seconds)
    }
}
