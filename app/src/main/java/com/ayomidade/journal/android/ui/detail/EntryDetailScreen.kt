package com.ayomidade.journal.android.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.formatRelativeDateTime
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.TagPillRow
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.media.PhotoAttachmentGrid
import com.ayomidade.journal.android.ui.media.VoiceNotePlayerRow
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

sealed interface EntryDetailUiState {
    data object Loading : EntryDetailUiState
    data object NotFound : EntryDetailUiState
    data class Loaded(
        val entry: JournalEntry,
        val attachments: List<Attachment> = emptyList(),
    ) : EntryDetailUiState
}

class EntryDetailViewModel(
    entryId: Long,
    repository: JournalRepository,
    attachmentRepository: AttachmentRepository,
) : ViewModel() {
    val uiState: StateFlow<EntryDetailUiState> = combine(
        repository.observeEntry(entryId),
        attachmentRepository.observeActiveForEntry(entryId),
    ) { entry, attachments ->
        if (entry == null) {
            EntryDetailUiState.NotFound
        } else {
            EntryDetailUiState.Loaded(entry = entry, attachments = attachments)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = EntryDetailUiState.Loading,
    )

    companion object {
        fun factory(
            entryId: Long,
            repository: JournalRepository,
            attachmentRepository: AttachmentRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { EntryDetailViewModel(entryId, repository, attachmentRepository) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(
    viewModel: EntryDetailViewModel,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    photoColumns: Int,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onTagClick: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteDialog by remember { mutableStateOf(false) }
    val loadedEntry = (state as? EntryDetailUiState.Loaded)?.entry

    if (showDeleteDialog && loadedEntry != null) {
        DeleteEntryDialog(
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete(loadedEntry.id)
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = LocalBrandAccents.current.pageSurface,
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (loadedEntry != null) {
                        IconButton(
                            onClick = { onEdit(loadedEntry.id) },
                            modifier = Modifier.testTag("detail_edit_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("detail_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = LocalBrandAccents.current.pageSurface,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (val current = state) {
                EntryDetailUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                EntryDetailUiState.NotFound -> {
                    VeloraEmptyState(
                        illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                        title = stringResource(R.string.detail_not_found),
                        illustrationSize = 132.dp,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
                is EntryDetailUiState.Loaded -> {
                    EntryDetailPane(
                        entry = current.entry,
                        attachments = current.attachments,
                        bitmapCache = bitmapCache,
                        voiceNotePlayer = voiceNotePlayer,
                        photoColumns = photoColumns,
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        showInlineActions = false,
                        onEdit = { onEdit(current.entry.id) },
                        onDelete = { onDelete(current.entry.id) },
                        onTagClick = onTagClick,
                    )
                }
            }
        }
    }
}

/**
 * Reusable reading pane displayed standalone on compact phones and in the right pane on tablets.
 */
@Composable
fun EntryDetailPane(
    entry: JournalEntry,
    attachments: List<Attachment>,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    photoColumns: Int,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    showInlineActions: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onTagClick: (String) -> Unit = {},
) {
    val accents = LocalBrandAccents.current
    val playbackState by voiceNotePlayer.state.collectAsStateWithLifecycle()
    val photos = remember(attachments) { attachments.filter { it.isPhoto } }
    val voiceNotes = remember(attachments) { attachments.filter { it.isAudio } }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        DeleteEntryDialog(
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(accents.pageSurface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = if (showInlineActions) 20.dp else 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.entryDate.formatFull(),
                        style = MaterialTheme.typography.labelLarge,
                        color = accents.accentText,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    MoodBadge(mood = entry.mood)
                }
                if (showInlineActions) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.testTag("pane_detail_edit_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.testTag("pane_detail_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (entry.title.isNotBlank()) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(
                    text = stringResource(R.string.entry_untitled),
                    style = MaterialTheme.typography.headlineMedium.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(accents.expressiveRuleColors)),
            )
            Spacer(modifier = Modifier.height(20.dp))

            if (entry.body.isNotBlank()) {
                Text(
                    text = entry.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (photos.isNotEmpty()) {
                Spacer(modifier = Modifier.height(22.dp))
                PhotoAttachmentGrid(
                    photos = photos,
                    columns = photoColumns,
                    bitmapCache = bitmapCache,
                    onPhotoClick = { index -> onOpenPhotoViewer(photos, index) },
                )
            }

            if (voiceNotes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    voiceNotes.forEachIndexed { index, note ->
                        VoiceNotePlayerRow(
                            attachment = note,
                            playbackState = playbackState,
                            onTogglePlay = { voiceNotePlayer.togglePlay(note) },
                            onSeek = { pos -> voiceNotePlayer.seekTo(note.uuid, pos) },
                            index = index,
                        )
                    }
                }
            }

            if (entry.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(28.dp))
                TagPillRow(tags = entry.tags, onTagClick = onTagClick)
            }

            Spacer(modifier = Modifier.height(32.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.detail_updated_at, formatRelativeDateTime(entry.updatedAt)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
fun DeleteEntryDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.detail_delete_title)) },
        text = { Text(stringResource(R.string.detail_delete_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_entry_button"),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_entry_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
