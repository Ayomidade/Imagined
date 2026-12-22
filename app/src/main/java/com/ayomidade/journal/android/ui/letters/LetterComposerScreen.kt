package com.ayomidade.journal.android.ui.letters

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.rounded.MailLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.letters.LetterConstants
import com.ayomidade.journal.android.letters.LetterDateValidator
import com.ayomidade.journal.android.letters.LetterPreset
import com.ayomidade.journal.android.letters.LetterPrompts
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.media.VoiceNoteRecorderController
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.ui.components.MoodPicker
import com.ayomidade.journal.android.ui.editor.EditorAttachmentSection
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.security.secureModalBottomSheetProperties

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LetterComposerScreen(
    viewModel: LetterComposerViewModel,
    bitmapCache: MediaBitmapCache,
    mediaStore: MediaStore,
    voiceNotePlayer: VoiceNotePlayer,
    voiceRecorderController: VoiceNoteRecorderController,
    appLockManager: AppLockManager,
    photoColumns: Int,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onShowMessage: (Int) -> Unit,
    onSealedFinished: (openDate: CalendarDate) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by voiceNotePlayer.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showPromptsSheet by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showSealConfirm by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showNotifPrompt by rememberSaveable { mutableStateOf(false) }
    var pendingSealedOpenDateIso by rememberSaveable { mutableStateOf<String?>(null) }

    val finishAfterSeal = {
        val date = pendingSealedOpenDateIso?.let(CalendarDate::parseOrNull) ?: state.openDate
        pendingSealedOpenDateIso = null
        onSealedFinished(date)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.markNotificationPromptSeen()
        finishAfterSeal()
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msgRes ->
            snackbarHostState.showSnackbar(context.getString(msgRes))
        }
    }

    fun handleBack() {
        if (viewModel.goBackStep()) return
        if (state.hasAnyUnsavedContent) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    BackHandler(onBack = ::handleBack)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.letter_composer_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = ::handleBack,
                        modifier = Modifier.testTag("letter_composer_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (state.step == LetterComposerStep.WRITE) {
                        TextButton(
                            onClick = { showPromptsSheet = true },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("letter_composer_prompts_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.letter_composer_prompts_button))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!state.isLoading) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.step != LetterComposerStep.WRITE) {
                            OutlinedButton(
                                onClick = { viewModel.goBackStep() },
                                enabled = !state.isSealing,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("letter_composer_prev_step"),
                            ) {
                                Text(stringResource(R.string.letter_composer_back))
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        when (state.step) {
                            LetterComposerStep.WRITE -> {
                                Button(
                                    onClick = { viewModel.goToStep(LetterComposerStep.SCHEDULE) },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("letter_composer_next_step"),
                                ) {
                                    Text(stringResource(R.string.letter_composer_next))
                                }
                            }
                            LetterComposerStep.SCHEDULE -> {
                                Button(
                                    onClick = { viewModel.goToStep(LetterComposerStep.REVIEW) },
                                    enabled = state.isOpenDateValid,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("letter_composer_to_review"),
                                ) {
                                    Text(stringResource(R.string.letter_composer_next))
                                }
                            }
                            LetterComposerStep.REVIEW -> {
                                Button(
                                    onClick = { showSealConfirm = true },
                                    enabled = !state.isSealing,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("letter_composer_seal_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MailLock,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.letter_composer_seal_button))
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ComposerStepIndicator(currentStep = state.step)

                    when (state.step) {
                        LetterComposerStep.WRITE -> {
                            OutlinedTextField(
                                value = state.title,
                                onValueChange = viewModel::onTitleChange,
                                label = { Text(stringResource(R.string.letter_composer_title_label)) },
                                placeholder = { Text(stringResource(R.string.letter_composer_title_placeholder)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("letter_composer_title_input"),
                            )
                            OutlinedTextField(
                                value = state.body,
                                onValueChange = viewModel::onBodyChange,
                                label = { Text(stringResource(R.string.letter_composer_body_label)) },
                                placeholder = { Text(stringResource(R.string.letter_composer_body_placeholder)) },
                                minLines = 7,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("letter_composer_body_input"),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.letter_composer_mood_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                MoodPicker(
                                    selectedMood = state.mood,
                                    onSelect = viewModel::onMoodChange,
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            EditorAttachmentSection(
                                attachments = state.attachments,
                                isProcessing = state.isProcessingMedia,
                                photoColumns = photoColumns,
                                bitmapCache = bitmapCache,
                                mediaStore = mediaStore,
                                voiceRecorderController = voiceRecorderController,
                                targetEntryId = null,
                                targetDraftKey = Draft.NEW_LETTER_KEY,
                                isVaultNew = false,
                                appLockManager = appLockManager,
                                playbackState = playbackState,
                                onPhotosSelected = viewModel::onPhotosSelected,
                                onCameraPhotoCaptured = viewModel::onCameraPhotoCaptured,
                                onCameraPhotoCancelled = viewModel::onCameraPhotoCancelled,
                                onVoiceNoteRecorded = viewModel::onVoiceNoteRecorded,
                                onStopPlayback = voiceNotePlayer::stop,
                                onTogglePlay = voiceNotePlayer::togglePlay,
                                onSeek = voiceNotePlayer::seekTo,
                                onSkipBackward = { uuid -> voiceNotePlayer.skipBy(uuid, -VoiceNotePlayer.SKIP_INTERVAL_MS) },
                                onSkipForward = { uuid -> voiceNotePlayer.skipBy(uuid, VoiceNotePlayer.SKIP_INTERVAL_MS) },
                                onCycleSpeed = voiceNotePlayer::cyclePlaybackSpeed,
                                onPhotoClick = onOpenPhotoViewer,
                                onRemoveAttachment = onRemoveAttachment,
                                onShowMessage = onShowMessage,
                            )
                        }

                        LetterComposerStep.SCHEDULE -> {
                            Text(
                                text = stringResource(R.string.letter_composer_open_date_heading),
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val presets = listOf(
                                    LetterPreset.ONE_MONTH to R.string.letter_composer_preset_1m,
                                    LetterPreset.SIX_MONTHS to R.string.letter_composer_preset_6m,
                                    LetterPreset.ONE_YEAR to R.string.letter_composer_preset_1y,
                                    LetterPreset.FIVE_YEARS to R.string.letter_composer_preset_5y,
                                )
                                presets.forEach { (preset, labelRes) ->
                                    FilterChip(
                                        selected = state.selectedPreset == preset,
                                        onClick = { viewModel.selectPreset(preset) },
                                        label = { Text(stringResource(labelRes)) },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("letter_preset_${preset.name.lowercase()}"),
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("letter_composer_custom_date"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${stringResource(R.string.letter_composer_custom_date)}: ${state.openDate.formatMedium()}",
                                )
                            }
                            Text(
                                text = stringResource(R.string.letter_composer_date_bounds),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            OutlinedTextField(
                                value = state.label,
                                onValueChange = viewModel::onLabelChange,
                                label = { Text(stringResource(R.string.letter_composer_label_field)) },
                                placeholder = { Text(stringResource(R.string.letter_composer_label_placeholder)) },
                                singleLine = true,
                                supportingText = {
                                    Text("${state.label.length} / ${LetterConstants.MAX_LABEL_LENGTH}")
                                },
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("letter_composer_label_input"),
                            )
                        }

                        LetterComposerStep.REVIEW -> {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MailLock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.letter_composer_review_heading),
                                        style = MaterialTheme.typography.headlineSmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.letter_composer_review_body),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Text(
                                        text = stringResource(
                                            R.string.letter_composer_review_open_date,
                                            state.openDate.formatMedium(),
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val cleanedLabel = LetterDateValidator.sanitizeLabel(state.label)
                                    Text(
                                        text = if (cleanedLabel != null) {
                                            stringResource(R.string.letter_composer_review_label, cleanedLabel)
                                        } else {
                                            stringResource(R.string.letter_composer_review_no_label)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.letter_composer_review_promise),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showPromptsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPromptsSheet = false },
            properties = secureModalBottomSheetProperties(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.letter_composer_prompts_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                LetterPrompts.allPromptResIds.forEachIndexed { idx, promptRes ->
                    val promptText = stringResource(promptRes)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable {
                                viewModel.insertPrompt(promptText)
                                showPromptsSheet = false
                            }
                            .testTag("letter_prompt_item_$idx"),
                    ) {
                        Text(
                            text = promptText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val minDate = remember(state.effectiveToday) { LetterDateValidator.minOpenDate(state.effectiveToday) }
        val maxDate = remember(state.effectiveToday) { LetterDateValidator.maxOpenDate(state.effectiveToday) }
        val minMillis = remember(minDate) { minDate.toUtcStartOfDayMillis() }
        val maxMillis = remember(maxDate) { maxDate.toUtcStartOfDayMillis() }
        val selectable = remember(minMillis, maxMillis) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis in minMillis..maxMillis

                override fun isSelectableYear(year: Int): Boolean =
                    year in minDate.year..maxDate.year
            }
        }
        val initialMillis = state.openDate.toUtcStartOfDayMillis().coerceIn(minMillis, maxMillis)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            yearRange = minDate.year..maxDate.year,
            selectableDates = selectable,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            properties = secureDialogProperties(),
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = pickerState.selectedDateMillis ?: return@TextButton
                        val picked = CalendarDate.fromUtcMillis(millis)
                        if (LetterDateValidator.isValidNewOpenDate(picked, state.effectiveToday)) {
                            viewModel.selectCustomOpenDate(picked)
                            showDatePicker = false
                        }
                    },
                    enabled = pickerState.selectedDateMillis != null,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showSealConfirm) {
        AlertDialog(
            onDismissRequest = { showSealConfirm = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.letter_composer_seal_confirm_title)) },
            text = { Text(stringResource(R.string.letter_composer_seal_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showSealConfirm = false
                        viewModel.sealLetter { _, openDate, shouldPrompt ->
                            pendingSealedOpenDateIso = openDate.toIsoString()
                            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !ReminderNotifications.hasNotificationPermission(context)
                            if (shouldPrompt && needsPermission) {
                                showNotifPrompt = true
                            } else {
                                finishAfterSeal()
                            }
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("letter_composer_seal_confirm"),
                ) {
                    Text(stringResource(R.string.letter_composer_seal_confirm_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSealConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.letter_composer_discard_title)) },
            text = { Text(stringResource(R.string.letter_composer_discard_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.saveDraftAndLeave(onClose)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.letter_composer_keep_draft))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardDraft(onClose)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.letter_composer_discard))
                }
            },
        )
    }

    if (showNotifPrompt) {
        AlertDialog(
            onDismissRequest = {
                showNotifPrompt = false
                viewModel.markNotificationPromptSeen()
                finishAfterSeal()
            },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.letter_notif_prompt_title)) },
            text = { Text(stringResource(R.string.letter_notif_prompt_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showNotifPrompt = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.markNotificationPromptSeen()
                            finishAfterSeal()
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("letter_notif_prompt_allow"),
                ) {
                    Text(stringResource(R.string.letter_notif_prompt_allow))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showNotifPrompt = false
                        viewModel.markNotificationPromptSeen()
                        finishAfterSeal()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.letter_notif_prompt_skip))
                }
            },
        )
    }
}

@Composable
private fun ComposerStepIndicator(
    currentStep: LetterComposerStep,
) {
    val steps = listOf(
        LetterComposerStep.WRITE to R.string.letter_composer_step_write,
        LetterComposerStep.SCHEDULE to R.string.letter_composer_step_schedule,
        LetterComposerStep.REVIEW to R.string.letter_composer_step_review,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        steps.forEach { (step, labelRes) ->
            val active = step == currentStep
            val completed = step.ordinal < currentStep.ordinal
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = when {
                    active -> MaterialTheme.colorScheme.primary
                    completed -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            active -> MaterialTheme.colorScheme.onPrimary
                            completed -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
