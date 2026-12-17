package com.ayomidade.journal.android.ui.lock

import androidx.compose.foundation.layout.Arrangement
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
import com.ayomidade.journal.android.ui.components.BrandMark
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import com.ayomidade.journal.android.ui.theme.ErrorDark
import com.ayomidade.journal.android.ui.theme.MidnightContainer
import com.ayomidade.journal.android.ui.theme.OutlineVariantDark
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlinx.coroutines.launch

@Composable
fun PinSetupScreen(
    onCreatePin: suspend (CharArray) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var firstPin by remember { mutableStateOf<String?>(null) }
    var currentInput by remember { mutableStateOf("") }
    var showMismatch by remember { mutableStateOf(false) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }

    val isConfirmStep = firstPin != null

    fun handleDigit(digit: Char) {
        if (isSaving || currentInput.length >= PinHasher.PIN_LENGTH) return
        showMismatch = false
        val next = currentInput + digit
        currentInput = next
        if (next.length == PinHasher.PIN_LENGTH) {
            val expected = firstPin
            if (expected == null) {
                firstPin = next
                currentInput = ""
            } else if (expected == next) {
                isSaving = true
                val pinChars = next.toCharArray()
                scope.launch {
                    try {
                        onCreatePin(pinChars)
                    } finally {
                        pinChars.fill('\u0000')
                    }
                }
            } else {
                showMismatch = true
                shakeTrigger += 1
                currentInput = ""
            }
        }
    }

    AdaptivePinScaffold(
        modifier = modifier,
        header = {
            BrandMark(size = 64.dp, framed = false, decorative = true)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(
                    if (isConfirmStep) R.string.pin_setup_confirm_title else R.string.pin_setup_create_title,
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = VeloraTextDark,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (isConfirmStep) R.string.pin_setup_confirm_subtitle else R.string.pin_setup_create_subtitle,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = VeloraTextMutedDark,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            PinDotsIndicator(
                enteredLength = currentInput.length,
                isError = showMismatch,
                shakeTrigger = shakeTrigger,
                filledColor = VeloraLavender,
                emptyBorderColor = VeloraTextMutedDark.copy(alpha = 0.55f),
                errorColor = ErrorDark,
            )
            Spacer(modifier = Modifier.height(16.dp))
            when {
                isSaving -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.testTag("pin_setup_progress"),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VeloraLavender,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.pin_setup_saving),
                            style = MaterialTheme.typography.bodySmall,
                            color = VeloraTextMutedDark,
                        )
                    }
                }
                showMismatch -> {
                    Text(
                        text = stringResource(R.string.pin_setup_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorDark,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("pin_setup_mismatch_text"),
                    )
                }
                else -> {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
            if (isConfirmStep && !isSaving) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = {
                        firstPin = null
                        currentInput = ""
                        showMismatch = false
                    },
                    modifier = Modifier.testTag("pin_setup_start_over"),
                ) {
                    Text(
                        text = stringResource(R.string.pin_setup_start_over),
                        color = VeloraLavender,
                    )
                }
            }
        },
        keypad = { keySize ->
            PinKeypad(
                onDigit = ::handleDigit,
                onBackspace = {
                    if (!isSaving && currentInput.isNotEmpty()) {
                        currentInput = currentInput.dropLast(1)
                        showMismatch = false
                    }
                },
                enabled = !isSaving,
                keySize = keySize,
                containerColor = MidnightContainer.copy(alpha = 0.84f),
                contentColor = VeloraTextDark,
                borderColor = OutlineVariantDark,
            )
        },
    )
}
