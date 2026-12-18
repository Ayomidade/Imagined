package com.ayomidade.journal.android.ui.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.security.LockoutPolicy
import com.ayomidade.journal.android.security.PinCheckResult
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.security.VaultChangePinResult
import com.ayomidade.journal.android.security.VaultPinSetupResult
import com.ayomidade.journal.android.security.VaultState
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.PinDotsIndicator
import com.ayomidade.journal.android.ui.components.PinKeypad
import com.ayomidade.journal.android.ui.components.TagPillRow
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraGradientFab
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.lock.AdaptivePinScaffold
import com.ayomidade.journal.android.ui.lock.ChangePinScreen
import com.ayomidade.journal.android.ui.lock.formatDurationShort
import com.ayomidade.journal.android.ui.media.TimelineAttachmentIndicator
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.security.securePopupProperties
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.journalPreviewBodyStyleFor
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    onMatchesMainPin: suspend (CharArray) -> Boolean,
    onVerifyMainPinForWipe: suspend (CharArray) -> PinCheckResult,
    onGetMainLockoutRemainingMs: suspend () -> Long,
    onBack: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onNewVaultEntry: () -> Unit,
    onRestoreFromBackup: () -> Unit,
    onShowMessage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vaultState by viewModel.vaultState.collectAsStateWithLifecycle()
    val listState by viewModel.listState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var isChangingPin by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    LaunchedEffect(vaultState) {
        if (vaultState !is VaultState.Unlocked) {
            isChangingPin = false
        }
    }

    if (isChangingPin && vaultState is VaultState.Unlocked) {
        var verifiedCurrentChars by remember { mutableStateOf<CharArray?>(null) }
        DisposableEffect(Unit) {
            onDispose {
                verifiedCurrentChars?.fill('\u0000')
                verifiedCurrentChars = null
            }
        }
        BackHandler {
            verifiedCurrentChars?.fill('\u0000')
            verifiedCurrentChars = null
            isChangingPin = false
        }
        ChangePinScreen(
            onVerifyCurrentPin = { pin ->
                val result = viewModel.verifyVaultPin(pin)
                if (result is PinCheckResult.Success) {
                    verifiedCurrentChars?.fill('\u0000')
                    verifiedCurrentChars = pin.copyOf()
                }
                result
            },
            onSaveNewPin = { newPin ->
                val current = verifiedCurrentChars
                try {
                    if (current != null) {
                        val res = viewModel.changeVaultPin(current, newPin, onMatchesMainPin)
                        if (res !is VaultChangePinResult.Success) {
                            throw IllegalStateException("Vault PIN update rejected")
                        }
                    } else {
                        val res = viewModel.setupPin(newPin, onMatchesMainPin)
                        if (res !is VaultPinSetupResult.Success) {
                            throw IllegalStateException("Vault PIN setup rejected")
                        }
                    }
                } finally {
                    verifiedCurrentChars?.fill('\u0000')
                    verifiedCurrentChars = null
                }
            },
            onBack = {
                verifiedCurrentChars?.fill('\u0000')
                verifiedCurrentChars = null
                isChangingPin = false
            },
            onSuccess = {
                isChangingPin = false
                onShowMessage(R.string.vault_change_pin_success)
            },
            onCheckMatchesOtherPin = onMatchesMainPin,
            matchesOtherPinErrorRes = R.string.vault_setup_matches_main_error,
            screenTitleRes = R.string.vault_change_pin,
            currentTitleRes = R.string.vault_change_pin_current_title,
            currentSubtitleRes = R.string.vault_change_pin_current_subtitle,
            newTitleRes = R.string.vault_change_pin_new_title,
            newSubtitleRes = R.string.vault_change_pin_new_subtitle,
            savingLabelRes = R.string.vault_setup_saving,
        )
        return
    }

    when (val current = vaultState) {
        is VaultState.NotConfigured -> {
            VaultPinSetupView(
                hasHiddenEntries = current.hasHiddenEntries,
                onBack = onBack,
                onSubmitPin = { pin -> viewModel.setupPin(pin, onMatchesMainPin) },
                onSetupComplete = { onShowMessage(R.string.vault_setup_done_snackbar) },
                modifier = modifier,
            )
        }
        is VaultState.Locked -> {
            VaultUnlockView(
                state = current,
                onBack = onBack,
                onSubmitPin = viewModel::unlock,
                onRefreshLockout = viewModel::refreshLockoutCountdown,
                onVerifyMainPinForWipe = onVerifyMainPinForWipe,
                onGetMainLockoutRemainingMs = onGetMainLockoutRemainingMs,
                onRestoreFromBackup = {
                    onBack()
                    onRestoreFromBackup()
                },
                onWipeConfirmed = {
                    scope.launch {
                        viewModel.wipeAllHiddenEntries()
                        onShowMessage(R.string.vault_wipe_done_snackbar)
                    }
                },
                modifier = modifier,
            )
        }
        VaultState.Unlocked -> {
            VaultEntriesView(
                state = listState,
                onBack = onBack,
                onLockNow = {
                    viewModel.lock()
                    onShowMessage(R.string.vault_locked_snackbar)
                },
                onChangeVaultPin = { isChangingPin = true },
                onSearchQueryChange = viewModel::onSearchQueryChange,
                onClearSearch = viewModel::clearSearch,
                onOpenEntry = onOpenEntry,
                onNewVaultEntry = onNewVaultEntry,
                modifier = modifier,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultPinSetupView(
    hasHiddenEntries: Boolean,
    onBack: () -> Unit,
    onSubmitPin: suspend (CharArray) -> VaultPinSetupResult,
    onSetupComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var firstPin by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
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

        if (!confirming) {
            firstPin = next
            input = ""
            confirming = true
        } else if (next != firstPin) {
            input = ""
            errorRes = R.string.pin_setup_mismatch
            shakeTrigger += 1
        } else {
            isBusy = true
            val chars = next.toCharArray()
            scope.launch {
                val result = try {
                    onSubmitPin(chars)
                } finally {
                    chars.fill('\u0000')
                }
                isBusy = false
                when (result) {
                    VaultPinSetupResult.Success -> onSetupComplete()
                    VaultPinSetupResult.MatchesMainPin -> {
                        firstPin = ""
                        confirming = false
                        input = ""
                        errorRes = R.string.vault_setup_matches_main_error
                        shakeTrigger += 1
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("vault_setup_back_button"),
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
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = LocalBrandAccents.current.accentText,
                        modifier = Modifier.size(36.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(
                            if (confirming) R.string.vault_setup_confirm_title else R.string.vault_setup_create_title,
                        ),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (confirming) R.string.vault_setup_confirm_subtitle else R.string.vault_setup_create_subtitle,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (hasHiddenEntries) {
                        Spacer(modifier = Modifier.height(10.dp))
                        VaultNoticeCard(
                            text = stringResource(R.string.vault_restored_pending_note),
                            highlighted = true,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    VaultNoticeCard(
                        text = stringResource(R.string.vault_honesty_note),
                        highlighted = false,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    PinDotsIndicator(
                        enteredLength = input.length,
                        isError = errorRes != null,
                        shakeTrigger = shakeTrigger,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    when {
                        isBusy -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.vault_setup_saving),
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
                                modifier = Modifier.testTag("vault_setup_error_text"),
                            )
                        }
                        else -> Spacer(modifier = Modifier.height(20.dp))
                    }
                    if (confirming && !isBusy) {
                        TextButton(
                            onClick = {
                                firstPin = ""
                                confirming = false
                                input = ""
                                errorRes = null
                            },
                            modifier = Modifier.testTag("vault_setup_start_over"),
                        ) {
                            Text(stringResource(R.string.pin_setup_start_over))
                        }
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
                        showBiometric = false,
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

private enum class ForgotVaultStep {
    NONE,
    OPTIONS,
    TYPE_DELETE,
    CONFIRM_MAIN_PIN,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultUnlockView(
    state: VaultState.Locked,
    onBack: () -> Unit,
    onSubmitPin: suspend (CharArray) -> PinCheckResult,
    onRefreshLockout: suspend () -> Unit,
    onVerifyMainPinForWipe: suspend (CharArray) -> PinCheckResult,
    onGetMainLockoutRemainingMs: suspend () -> Long,
    onRestoreFromBackup: () -> Unit,
    onWipeConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var forgotStep by remember { mutableStateOf(ForgotVaultStep.NONE) }
    var deleteKeywordInput by remember { mutableStateOf("") }
    val deleteKeyword = stringResource(R.string.vault_wipe_confirm_keyword)

    LaunchedEffect(state.isLockedOut) {
        while (state.isLockedOut) {
            delay(500L)
            onRefreshLockout()
        }
    }

    fun handleDigit(digit: Char) {
        if (state.isChecking || state.isLockedOut || input.length >= PinHasher.PIN_LENGTH) return
        val next = input + digit
        input = next
        if (next.length == PinHasher.PIN_LENGTH) {
            val chars = next.toCharArray()
            scope.launch {
                val result = try {
                    onSubmitPin(chars)
                } finally {
                    chars.fill('\u0000')
                }
                if (result !is PinCheckResult.Success) {
                    input = ""
                    shakeTrigger += 1
                }
            }
        }
    }

    when (forgotStep) {
        ForgotVaultStep.NONE -> Unit
        ForgotVaultStep.OPTIONS -> {
            AlertDialog(
                onDismissRequest = { forgotStep = ForgotVaultStep.NONE },
                properties = secureDialogProperties(),
                title = { Text(stringResource(R.string.vault_forgot_title)) },
                text = { Text(stringResource(R.string.vault_forgot_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deleteKeywordInput = ""
                            forgotStep = ForgotVaultStep.TYPE_DELETE
                        },
                        modifier = Modifier.testTag("vault_forgot_delete_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.vault_forgot_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                forgotStep = ForgotVaultStep.NONE
                                onRestoreFromBackup()
                            },
                            modifier = Modifier.testTag("vault_forgot_restore_button"),
                        ) {
                            Text(stringResource(R.string.vault_forgot_restore))
                        }
                        TextButton(onClick = { forgotStep = ForgotVaultStep.NONE }) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                },
            )
        }
        ForgotVaultStep.TYPE_DELETE -> {
            AlertDialog(
                onDismissRequest = { forgotStep = ForgotVaultStep.NONE },
                properties = secureDialogProperties(),
                title = { Text(stringResource(R.string.vault_wipe_confirm_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = stringResource(R.string.vault_wipe_confirm_message),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = deleteKeywordInput,
                            onValueChange = { deleteKeywordInput = it },
                            label = { Text(stringResource(R.string.vault_wipe_confirm_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_wipe_keyword_input"),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { forgotStep = ForgotVaultStep.CONFIRM_MAIN_PIN },
                        enabled = deleteKeywordInput.trim() == deleteKeyword,
                        modifier = Modifier.testTag("vault_wipe_continue_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.vault_wipe_confirm_continue),
                            color = if (deleteKeywordInput.trim() == deleteKeyword) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { forgotStep = ForgotVaultStep.NONE }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
        ForgotVaultStep.CONFIRM_MAIN_PIN -> {
            MainPinConfirmDialog(
                title = stringResource(R.string.vault_wipe_pin_title),
                subtitle = stringResource(R.string.vault_wipe_pin_subtitle),
                onVerifyMainPin = onVerifyMainPinForWipe,
                onGetLockoutRemainingMs = onGetMainLockoutRemainingMs,
                onDismiss = { forgotStep = ForgotVaultStep.NONE },
                onVerified = {
                    forgotStep = ForgotVaultStep.NONE
                    onWipeConfirmed()
                },
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("vault_unlock_back_button"),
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
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = LocalBrandAccents.current.accentText,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(
                            if (state.isLockedOut) R.string.lock_out_title else R.string.vault_unlock_title,
                        ),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (state.isLockedOut) {
                        Text(
                            text = stringResource(
                                R.string.lock_out_message,
                                formatDurationShort(state.lockoutRemainingMs),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("vault_lockout_countdown"),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.vault_explanation),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    PinDotsIndicator(
                        enteredLength = input.length,
                        isError = state.showWrongPinError && input.isEmpty(),
                        shakeTrigger = shakeTrigger,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    when {
                        state.isChecking -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.lock_checking),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        state.showWrongPinError && !state.isLockedOut -> {
                            val remainingTries = LockoutPolicy.attemptsRemainingBeforeLockout(state.failedAttempts)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(R.string.lock_wrong_pin),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("vault_wrong_pin_text"),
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        else -> Spacer(modifier = Modifier.height(20.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = { forgotStep = ForgotVaultStep.OPTIONS },
                        modifier = Modifier.testTag("vault_forgot_pin_button"),
                    ) {
                        Text(stringResource(R.string.vault_forgot_pin))
                    }
                },
                keypad = { keySize ->
                    PinKeypad(
                        onDigit = ::handleDigit,
                        onBackspace = {
                            if (!state.isChecking && !state.isLockedOut && input.isNotEmpty()) {
                                input = input.dropLast(1)
                            }
                        },
                        enabled = !state.isChecking && !state.isLockedOut,
                        showBiometric = false,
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

@Composable
internal fun MainPinConfirmDialog(
    title: String,
    subtitle: String,
    onVerifyMainPin: suspend (CharArray) -> PinCheckResult,
    onGetLockoutRemainingMs: suspend () -> Long,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
    showBiometric: Boolean = false,
    onRequestBiometric: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var isChecking by remember { mutableStateOf(false) }
    var showWrong by remember { mutableStateOf(false) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockoutRemainingMs by remember { mutableLongStateOf(0L) }
    var shakeTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        lockoutRemainingMs = onGetLockoutRemainingMs()
    }

    LaunchedEffect(lockoutRemainingMs > 0L) {
        while (lockoutRemainingMs > 0L) {
            delay(500L)
            lockoutRemainingMs = onGetLockoutRemainingMs()
        }
    }

    val isLockedOut = lockoutRemainingMs > 0L

    fun handleDigit(digit: Char) {
        if (isChecking || isLockedOut || input.length >= PinHasher.PIN_LENGTH) return
        showWrong = false
        val next = input + digit
        input = next
        if (next.length == PinHasher.PIN_LENGTH) {
            isChecking = true
            val chars = next.toCharArray()
            scope.launch {
                val result = try {
                    onVerifyMainPin(chars)
                } finally {
                    chars.fill('\u0000')
                }
                isChecking = false
                when (result) {
                    PinCheckResult.Success -> onVerified()
                    is PinCheckResult.Wrong -> {
                        input = ""
                        failedAttempts = result.failedAttempts
                        lockoutRemainingMs = result.lockoutRemainingMs
                        showWrong = result.lockoutRemainingMs == 0L
                        shakeTrigger += 1
                    }
                    is PinCheckResult.LockedOut -> {
                        input = ""
                        lockoutRemainingMs = result.lockoutRemainingMs
                        showWrong = false
                        shakeTrigger += 1
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isChecking) onDismiss() },
        properties = secureDialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 20.dp).widthIn(max = 380.dp),
        title = {
            Text(
                text = title,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
                PinDotsIndicator(
                    enteredLength = input.length,
                    isError = showWrong && input.isEmpty(),
                    shakeTrigger = shakeTrigger,
                )
                Spacer(modifier = Modifier.height(12.dp))
                when {
                    isChecking -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    isLockedOut -> {
                        Text(
                            text = stringResource(
                                R.string.lock_out_message,
                                formatDurationShort(lockoutRemainingMs),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    showWrong -> {
                        val remaining = LockoutPolicy.attemptsRemainingBeforeLockout(failedAttempts)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.lock_wrong_pin),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            if (remaining in 1..2) {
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
                    else -> Spacer(modifier = Modifier.height(18.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
                PinKeypad(
                    onDigit = ::handleDigit,
                    onBackspace = {
                        if (!isChecking && !isLockedOut && input.isNotEmpty()) {
                            input = input.dropLast(1)
                            showWrong = false
                        }
                    },
                    enabled = !isChecking && !isLockedOut,
                    showBiometric = showBiometric && !isLockedOut && onRequestBiometric != null,
                    onBiometricClick = onRequestBiometric,
                    keySize = 54.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isChecking,
                modifier = Modifier.testTag("main_pin_confirm_cancel"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultEntriesView(
    state: VaultListUiState,
    onBack: () -> Unit,
    onLockNow: () -> Unit,
    onChangeVaultPin: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onNewVaultEntry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("vault_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.testTag("vault_lock_now_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.vault_lock_now_cd),
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("vault_more_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.entry_more_actions_cd),
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            properties = securePopupProperties(),
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.vault_change_pin)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Password,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onChangeVaultPin()
                                },
                                modifier = Modifier.testTag("vault_menu_change_pin"),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            VeloraGradientFab(
                onClick = onNewVaultEntry,
                contentDescription = stringResource(R.string.vault_write_entry_cd),
                icon = Icons.Rounded.Edit,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("vault_new_entry_fab"),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.vault_search_placeholder)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = onClearSearch,
                                modifier = Modifier.testTag("vault_search_clear"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.search_clear_query_cd),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("vault_search_input"),
                )

                if (state.entries.isEmpty() && !state.isSearching) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.searchQuery.isNotBlank()) {
                            VeloraEmptyState(
                                illustration = VeloraIllustrationKind.EMPTY_SEARCH_IDLE,
                                title = stringResource(R.string.search_no_results),
                                subtitle = stringResource(R.string.search_no_results_subtitle),
                                illustrationSize = 136.dp,
                            )
                        } else {
                            VeloraEmptyState(
                                illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                                title = stringResource(R.string.vault_empty_title),
                                subtitle = stringResource(R.string.vault_empty_message),
                                illustrationSize = 140.dp,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("vault_entries_list"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 104.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = state.entries,
                            key = { it.id },
                        ) { entry ->
                            VaultEntryCard(
                                entry = entry,
                                attachmentCounts = state.attachmentCounts[entry.id],
                                onClick = { onOpenEntry(entry.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultEntryCard(
    entry: JournalEntry,
    attachmentCounts: EntryAttachmentCounts?,
    onClick: () -> Unit,
) {
    val accents = LocalBrandAccents.current
    val displayTitle = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
    val moodLabel = stringResource(entry.mood.labelRes)
    val cd = stringResource(R.string.entry_card_cd, displayTitle, moodLabel)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = accents.pageSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("vault_entry_card_${entry.id}")
            .semantics { contentDescription = cd },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = entry.entryDate.formatMedium(),
                style = MaterialTheme.typography.labelSmall,
                color = accents.accentText,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = displayTitle,
                    style = if (entry.title.isBlank()) {
                        MaterialTheme.typography.titleLarge.copy(fontStyle = FontStyle.Italic)
                    } else {
                        MaterialTheme.typography.titleLarge
                    },
                    color = if (entry.title.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                )
                MoodBadge(mood = entry.mood, showLabel = false)
            }
            if (entry.body.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = entry.body,
                    style = journalPreviewBodyStyleFor(LocalAppLanguage.current.usesSystemDiacriticFonts),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.tags.isNotEmpty() || (attachmentCounts != null && attachmentCounts.total > 0)) {
                Spacer(modifier = Modifier.height(10.dp))
                if (entry.tags.isNotEmpty()) {
                    TagPillRow(tags = entry.tags, onTagClick = {})
                }
                if (attachmentCounts != null && attachmentCounts.total > 0) {
                    if (entry.tags.isNotEmpty()) Spacer(modifier = Modifier.height(8.dp))
                    TimelineAttachmentIndicator(
                        photoCount = attachmentCounts.photoCount,
                        audioCount = attachmentCounts.audioCount,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultNoticeCard(
    text: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = 1.dp).size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
