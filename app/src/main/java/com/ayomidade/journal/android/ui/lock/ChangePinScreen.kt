package com.ayomidade.journal.android.ui.lock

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import kotlinx.coroutines.launch

private enum class ChangePinStep {
    VERIFY_CURRENT,
    ENTER_NEW,
    CONFIRM_NEW,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangePinScreen(
    onVerifyCurrentPin: suspend (CharArray) -> Boolean,
    onSaveNewPin: suspend (CharArray) -> Unit,
    onBack: () -> Unit,
    onSuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(ChangePinStep.VERIFY_CURRENT) }
    var currentPinVerified by remember { mutableStateOf("") }
    var proposedPin by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }

    fun handleDigit(digit: Char) {
        if (isBusy || input.length >= PinHasher.PIN_LENGTH) return
        errorRes = null
        val next = input + digit
        input = next
        if (next.length < PinHasher.PIN_LENGTH) return

        when (step) {
            ChangePinStep.VERIFY_CURRENT -> {
                isBusy = true
                val chars = next.toCharArray()
                scope.launch {
                    val ok = try {
                        onVerifyCurrentPin(chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                    isBusy = false
                    if (ok) {
                        currentPinVerified = next
                        input = ""
                        step = ChangePinStep.ENTER_NEW
                    } else {
                        input = ""
                        errorRes = R.string.lock_wrong_pin
                        shakeTrigger += 1
                    }
                }
            }
            ChangePinStep.ENTER_NEW -> {
                if (next == currentPinVerified) {
                    input = ""
                    errorRes = R.string.change_pin_same_error
                    shakeTrigger += 1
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
                        try {
                            onSaveNewPin(chars)
                            onSuccess()
                        } finally {
                            chars.fill('\u0000')
                            isBusy = false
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
        ChangePinStep.VERIFY_CURRENT -> R.string.change_pin_current_title
        ChangePinStep.ENTER_NEW -> R.string.change_pin_new_title
        ChangePinStep.CONFIRM_NEW -> R.string.change_pin_confirm_title
    }
    val subtitleRes = when (step) {
        ChangePinStep.VERIFY_CURRENT -> R.string.change_pin_current_subtitle
        ChangePinStep.ENTER_NEW -> R.string.change_pin_new_subtitle
        ChangePinStep.CONFIRM_NEW -> R.string.change_pin_confirm_subtitle
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_change_pin_title)) },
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
                    Text(
                        text = stringResource(subtitleRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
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
                                        if (step == ChangePinStep.VERIFY_CURRENT) {
                                            R.string.lock_checking
                                        } else {
                                            R.string.pin_setup_saving
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        errorRes != null -> {
                            Text(
                                text = stringResource(errorRes!!),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                        else -> Spacer(modifier = Modifier.height(20.dp))
                    }
                },
                keypad = { keySize ->
                    PinKeypad(
                        onDigit = ::handleDigit,
                        onBackspace = {
                            if (!isBusy && input.isNotEmpty()) {
                                input = input.dropLast(1)
                                errorRes = null
                            }
                        },
                        enabled = !isBusy,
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
