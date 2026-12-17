package com.ayomidade.journal.android.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.ui.components.MoodPicker
import com.ayomidade.journal.android.ui.components.TagInputSection
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.detail.DeleteEntryDialog
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    bitmapCache: MediaBitmapCache,
    mediaStore: MediaStore,
    voiceNotePlayer: VoiceNotePlayer,
    appLockManager: AppLockManager,
    photoColumns: Int,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onShowMessage: (Int) -> Unit,
    onClose: (draftSaved: Boolean) -> Unit,
    onSaved: (Long) -> Unit,
    onEmptySaveAttempt: () -> Unit,
    onDeleteExisting: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by voiceNotePlayer.state.collectAsStateWithLifecycle()
    val accents = LocalBrandAccents.current
    var showDatePicker by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { messageRes ->
            onShowMessage(messageRes)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.flushDraftOnLeave()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.flushDraftOnLeave() }
    }

    fun handleBack() {
        val savedDraft = viewModel.flushDraftOnLeave()
        onClose(savedDraft)
    }

    BackHandler(enabled = !state.isCommitting) {
        handleBack()
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.entryDate.toUtcStartOfDayMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            viewModel.onDateChange(CalendarDate.fromUtcMillis(millis))
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("editor_date_confirm_button"),
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    val existingId = state.entryId
    if (showDeleteDialog && existingId != null) {
        DeleteEntryDialog(
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                viewModel.markDeletedExternally()
                onDeleteExisting(existingId)
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = accents.pageSurface,
        topBar = {
            TopAppBar(
                title = { SaveStatusIndicator(status = state.saveStatus) },
                navigationIcon = {
                    IconButton(
                        onClick = ::handleBack,
                        enabled = !state.isCommitting,
                        modifier = Modifier.testTag("editor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (existingId != null) {
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            enabled = !state.isCommitting,
                            modifier = Modifier.testTag("editor_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    VeloraGradientButton(
                        text = stringResource(R.string.action_save),
                        onClick = {
                            viewModel.saveEntry(
                                onSaved = onSaved,
                                onEmpty = onEmptySaveAttempt,
                            )
                        },
                        enabled = !state.isLoading && !state.isCommitting && !state.isProcessingMedia,
                        isLoading = state.isCommitting,
                        minHeight = 48.dp,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("editor_save_button"),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = accents.pageSurface,
                ),
            )
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    val openedTimeLabel = remember(existingId) {
                        if (existingId == null) {
                            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(LocalTime.now())
                        } else {
                            null
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DateChipButton(
                            date = state.entryDate,
                            onClick = { showDatePicker = true },
                        )
                        if (openedTimeLabel != null) {
                            Text(
                                text = openedTimeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    val titleStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    BasicTextField(
                        value = state.title,
                        onValueChange = viewModel::onTitleChange,
                        textStyle = titleStyle,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        decorationBox = { innerTextField ->
                            if (state.title.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.editor_title_placeholder),
                                    style = titleStyle.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    ),
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_title_input"),
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    accents.expressiveRuleColors.map { it.copy(alpha = 0.65f) },
                                ),
                            ),
                    )
                    Spacer(modifier = Modifier.height(18.dp))

                    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    BasicTextField(
                        value = state.body,
                        onValueChange = viewModel::onBodyChange,
                        textStyle = bodyStyle,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        minLines = 10,
                        decorationBox = { innerTextField ->
                            if (state.body.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.editor_body_placeholder),
                                    style = bodyStyle.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    ),
                                )
                            }
                            innerTextField()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 240.dp)
                            .testTag("editor_body_input"),
                    )

                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(18.dp))

                    EditorAttachmentSection(
                        attachments = state.attachments,
                        isProcessing = state.isProcessingMedia,
                        photoColumns = photoColumns,
                        bitmapCache = bitmapCache,
                        mediaStore = mediaStore,
                        appLockManager = appLockManager,
                        playbackState = playbackState,
                        onPhotosSelected = viewModel::onPhotosSelected,
                        onCameraPhotoCaptured = viewModel::onCameraPhotoCaptured,
                        onCameraPhotoCancelled = viewModel::onCameraPhotoCancelled,
                        onVoiceNoteRecorded = viewModel::onVoiceNoteRecorded,
                        onStopPlayback = voiceNotePlayer::stop,
                        onTogglePlay = voiceNotePlayer::togglePlay,
                        onSeek = voiceNotePlayer::seekTo,
                        onPhotoClick = onOpenPhotoViewer,
                        onRemoveAttachment = { att ->
                            if (playbackState.activeUuid == att.uuid) {
                                voiceNotePlayer.stop()
                            }
                            onRemoveAttachment(att)
                        },
                        onShowMessage = onShowMessage,
                    )

                    Spacer(modifier = Modifier.height(22.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = stringResource(R.string.mood_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MoodPicker(
                        selectedMood = state.mood,
                        onSelect = viewModel::onMoodChange,
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    Text(
                        text = stringResource(R.string.editor_tags_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    TagInputSection(
                        tags = state.tags,
                        input = state.tagInput,
                        allKnownTags = state.allKnownTags,
                        onInputChange = viewModel::onTagInputChange,
                        onAddTag = viewModel::onAddTag,
                        onRemoveTag = viewModel::onRemoveTag,
                    )

                    Spacer(modifier = Modifier.height(40.dp))
                }
            }
        }
    }
}

@Composable
private fun DateChipButton(
    date: CalendarDate,
    onClick: () -> Unit,
) {
    val accents = LocalBrandAccents.current
    val fullLabel = date.formatFull()
    val cd = stringResource(R.string.editor_pick_date_cd, fullLabel)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .testTag("editor_date_button")
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                tint = accents.accentText,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = fullLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SaveStatusIndicator(status: SaveStatus) {
    val accents = LocalBrandAccents.current
    val reducedMotion = LocalReducedMotion.current
    AnimatedContent(
        targetState = status,
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            }
        },
        label = "editor_save_status",
    ) { current ->
        when (current) {
            SaveStatus.IDLE -> Unit
            SaveStatus.SAVING -> {
                Text(
                    text = stringResource(R.string.editor_status_saving),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("editor_status_saving"),
                )
            }
            SaveStatus.SAVED -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("editor_status_saved"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accents.accentText,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.editor_status_saved),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SaveStatus.DRAFT_RESTORED -> {
                Text(
                    text = stringResource(R.string.editor_status_draft_restored),
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.accentText,
                    modifier = Modifier.testTag("editor_status_restored"),
                )
            }
        }
    }
}
