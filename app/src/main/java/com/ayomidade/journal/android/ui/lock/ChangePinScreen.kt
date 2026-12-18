package com.ayomidade.journal.android.ui.lock

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.security.LockoutPolicy
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ChangePinStep {
    VERIFY_CURRENT,
    ENTER_NEW,
    CONFIRM_NEW,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangePinScreen(
    onVerifyCurrentPin: suspend (CharArray) -> PinCheckResult,
    onSaveNewPin: suspend (CharArray) -> Unit,
    onBack: () -> Unit,
    onSuccess: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckMatchesOtherPin: (suspend (CharArray) -> Boolean)? = null,
    @StringRes matchesOtherPinErrorRes: Int = R.string.change_pin_matches_vault_error,
    @StringRes screenTitleRes: Int = R.string.settings_change_pin_title,
    @StringRes currentTitleRes: Int = R.string.change_pin_current_title,
    @StringRes currentSubtitleRes: Int = R.string.change_pin_current_subtitle,
    @StringRes newTitleRes: Int = R.string.change_pin_new_title,
    @StringRes newSubtitleRes: Int = R.string.change_pin_new_subtitle,
    @StringRes savingLabelRes: Int = R.string.pin_setup_saving,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(ChangePinStep.VERIFY_CURRENT) }
    var currentPinVerified by remember { mutableStateOf("") }
    var proposedPin by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockoutRemainingMs by remember { mutableLongStateOf(0L) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }

    val isLockedOut = step == ChangePinStep.VERIFY_CURRENT && lockoutRemainingMs > 0L

    LaunchedEffect(isLockedOut) {
        while (lockoutRemainingMs > 0L) {
            delay(500L)
            lockoutRemainingMs = (lockoutRemainingMs - 500L).coerceAtLeast(0L)
        }
    }

    fun handleDigit(digit: Char) {
        if (isBusy || isLockedOut || input.length >= PinHasher.PIN_LENGTH) return
        errorRes = null
        val next = input + digit
        input = next
        if (next.length < PinHasher.PIN_LENGTH) return

        when (step) {
            ChangePinStep.VERIFY_CURRENT -> {
                isBusy = true
                val chars = next.toCharArray()
                scope.launch {
                    val result = try {
                        onVerifyCurrentPin(chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                    isBusy = false
                    when (result) {
                        PinCheckResult.Success -> {
                            currentPinVerified = next
                            failedAttempts = 0
                            lockoutRemainingMs = 0L
                            input = ""
                            step = ChangePinStep.ENTER_NEW
                        }
                        is PinCheckResult.Wrong -> {
                            input = ""
                            failedAttempts = result.failedAttempts
                            lockoutRemainingMs = result.lockoutRemainingMs
                            errorRes = if (result.lockoutRemainingMs == 0L) R.string.lock_wrong_pin else null
                            shakeTrigger += 1
                        }
                        is PinCheckResult.LockedOut -> {
                            input = ""
                            lockoutRemainingMs = result.lockoutRemainingMs
                            errorRes = null
                            shakeTrigger += 1
                        }
                    }
                }
            }
            ChangePinStep.ENTER_NEW -> {
                if (next == currentPinVerified) {
                    input = ""
                    errorRes = R.string.change_pin_same_error
                    shakeTrigger += 1
                } else if (onCheckMatchesOtherPin != null) {
                    isBusy = true
                    val chars = next.toCharArray()
                    scope.launch {
                        val matchesOther = try {
                            onCheckMatchesOtherPin(chars)
                        } finally {
                            chars.fill('\u0000')
                        }
                        isBusy = false
                        if (matchesOther) {
                            input = ""
                            errorRes = matchesOtherPinErrorRes
                            shakeTrigger += 1
                        } else {
                            proposedPin = next
                            input = ""
                            step = ChangePinStep.CONFIRM_NEW
                        }
                    }
                } else {
                    proposedPin = next
                    input = ""
                    step = ChangePinStep.CONFIRM_NEW
                }
            }
            ChangePinStep.CONFIRM_NEW -> {
                if (next == proposedPin) {
                    isBusy = true
                    val chars = next.toCharArray()
                    scope.launch {
                        val saved = try {
                            onSaveNewPin(chars)
                            true
                        } catch (_: Exception) {
                            false
                        } finally {
                            chars.fill('\u0000')
                            isBusy = false
                        }
                        if (saved) {
                            currentPinVerified = ""
                            proposedPin = ""
                            onSuccess()
                        } else {
                            proposedPin = ""
                            input = ""
                            step = ChangePinStep.ENTER_NEW
                            errorRes = matchesOtherPinErrorRes
                            shakeTrigger += 1
                        }
                    }
                } else {
                    input = ""
                    errorRes = R.string.pin_setup_mismatch
                    shakeTrigger += 1
                }
            }
        }
    }

    val titleRes = when (step) {
        ChangePinStep.VERIFY_CURRENT -> if (isLockedOut) R.string.lock_out_title else currentTitleRes
        ChangePinStep.ENTER_NEW -> newTitleRes
        ChangePinStep.CONFIRM_NEW -> R.string.change_pin_confirm_title
    }
    val subtitleRes = when (step) {
        ChangePinStep.VERIFY_CURRENT -> currentSubtitleRes
        ChangePinStep.ENTER_NEW -> newSubtitleRes
        ChangePinStep.CONFIRM_NEW -> R.string.change_pin_confirm_subtitle
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(screenTitleRes)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("change_pin_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AdaptivePinScaffold(
                backgroundColor = MaterialTheme.colorScheme.background,
                applyTopSafePadding = false,
                header = {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (isLockedOut) {
                        Text(
                            text = stringResource(
                                R.string.lock_out_message,
                                formatDurationShort(lockoutRemainingMs),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("change_pin_lockout_text"),
                        )
                    } else {
                        Text(
                            text = stringResource(subtitleRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    PinDotsIndicator(
                        enteredLength = input.length,
                        isError = errorRes != null,
                        shakeTrigger = shakeTrigger,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    when {
                        isBusy -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(
                                        if (step == ChangePinStep.CONFIRM_NEW) savingLabelRes else R.string.lock_checking,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        errorRes != null -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(errorRes!!),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                                if (step == ChangePinStep.VERIFY_CURRENT && errorRes == R.string.lock_wrong_pin) {
                                    val remaining = LockoutPolicy.attemptsRemainingBeforeLockout(failedAttempts)
                                    if (remaining in 1..2) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = if (remaining == 1) {
                                                stringResource(R.string.lock_attempt_one_remaining)
                                            } else {
                                                stringResource(R.string.lock_attempts_remaining, remaining)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        else -> Spacer(modifier = Modifier.height(20.dp))
                    }
                },
                keypad = { keySize ->
                    PinKeypad(
                        onDigit = ::handleDigit,
                        onBackspace = {
                            if (!isBusy && !isLockedOut && input.isNotEmpty()) {
                                input = input.dropLast(1)
                                errorRes = null
                            }
                        },
                        enabled = !isBusy && !isLockedOut,
                        keySize = keySize,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                },
            )
        }
    }
}
