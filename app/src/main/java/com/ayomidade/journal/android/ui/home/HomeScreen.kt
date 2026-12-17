package com.ayomidade.journal.android.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DayGroup
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.ui.backup.BackupReminderCard
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.TagPillRow
import com.ayomidade.journal.android.ui.components.VeloraEmblem
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.components.VeloraWordmark
import com.ayomidade.journal.android.ui.components.veloraHeaderGlow
import com.ayomidade.journal.android.ui.detail.EntryDetailPane
import com.ayomidade.journal.android.ui.media.TimelineAttachmentIndicator
import com.ayomidade.journal.android.ui.theme.JournalPreviewBodyStyle
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    isTwoPane: Boolean,
    photoColumns: Int,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onNewEntry: () -> Unit,
    onResumeDraft: (Draft) -> Unit,
    onEditEntry: (Long) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onBackupNow: () -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onTagClick: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    var showJumpToDate by remember { mutableStateOf(false) }

    val contentForJump = state as? HomeUiState.Content
    val totalEntries = remember(contentForJump) {
        contentForJump?.dayGroups?.sumOf { it.entries.size } ?: 0
    }
    val todayFullLabel = remember { CalendarDate.today().formatFull() }
    if (showJumpToDate && contentForJump != null) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = CalendarDate.today().toUtcStartOfDayMillis(),
        )
        DatePickerDialog(
            onDismissRequest = { showJumpToDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        showJumpToDate = false
                        val millis = pickerState.selectedDateMillis ?: return@TextButton
                        val target = CalendarDate.fromUtcMillis(millis)
                        val index = findTimelineIndexForDate(contentForJump, target) ?: return@TextButton
                        scope.launch {
                            if (reducedMotion) {
                                listState.scrollToItem(index)
                            } else {
                                listState.animateScrollToItem(index)
                            }
                        }
                    },
                    enabled = pickerState.selectedDateMillis != null,
                    modifier = Modifier.testTag("home_jump_date_confirm"),
                ) {
                    Text(stringResource(R.string.timeline_jump_to_date_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpToDate = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (isTwoPane) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .widthIn(min = 300.dp, max = 440.dp)
                    .fillMaxHeight(),
            ) {
                TimelineHeader(
                    todayLabel = todayFullLabel,
                    totalEntries = totalEntries,
                    showJumpToDate = contentForJump != null,
                    onJumpToDate = { showJumpToDate = true },
                    showLockAction = false,
                    onLockNow = onLockNow,
                )
                TimelineBody(
                    state = state,
                    listState = listState,
                    selectedEntryId = (state as? HomeUiState.Content)?.selectedEntry?.id,
                    isTwoPane = true,
                    onEntryClick = { entry -> viewModel.selectEntry(entry.id) },
                    onTagClick = onTagClick,
                    onNewEntry = onNewEntry,
                    onResumeDraft = onResumeDraft,
                    onDiscardDraft = viewModel::discardDraft,
                    onBackupNow = onBackupNow,
                    onDismissBackupReminder = viewModel::dismissBackupReminder,
                )
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .background(LocalBrandAccents.current.pageSurface)
                    .statusBarsPadding(),
            ) {
                val contentState = state as? HomeUiState.Content
                val selected = contentState?.selectedEntry
                if (selected != null) {
                    EntryDetailPane(
                        entry = selected,
                        attachments = contentState.selectedEntryAttachments,
                        bitmapCache = bitmapCache,
                        voiceNotePlayer = voiceNotePlayer,
                        photoColumns = photoColumns,
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        showInlineActions = true,
                        onEdit = { onEditEntry(selected.id) },
                        onDelete = { onDeleteEntry(selected.id) },
                        onTagClick = onTagClick,
                    )
                } else {
                    TwoPaneEmptyDetail(
                        hasEntries = state is HomeUiState.Content,
                        onNewEntry = onNewEntry,
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            TimelineHeader(
                todayLabel = todayFullLabel,
                totalEntries = totalEntries,
                showJumpToDate = contentForJump != null,
                onJumpToDate = { showJumpToDate = true },
                showLockAction = true,
                onLockNow = onLockNow,
            )
            TimelineBody(
                state = state,
                listState = listState,
                selectedEntryId = null,
                isTwoPane = false,
                onEntryClick = { entry -> onOpenEntry(entry.id) },
                onTagClick = onTagClick,
                onNewEntry = onNewEntry,
                onResumeDraft = onResumeDraft,
                onDiscardDraft = viewModel::discardDraft,
                onBackupNow = onBackupNow,
                onDismissBackupReminder = viewModel::dismissBackupReminder,
            )
        }
    }
}

/**
 * Returns the LazyColumn item index of the day header matching [targetDate], or the closest
 * earlier day group if no entry falls on [targetDate] (or the oldest group if all are newer).
 */
internal fun findTimelineIndexForDate(
    content: HomeUiState.Content,
    targetDate: CalendarDate,
): Int? {
    if (content.dayGroups.isEmpty()) return null
    val targetGroupIndex = content.dayGroups.indexOfFirst { it.date <= targetDate }
        .let { if (it >= 0) it else content.dayGroups.lastIndex }
    var itemIndex = 0
    if (content.showBackupReminder) itemIndex++
    if (content.pendingDraft != null) itemIndex++
    for (i in 0 until targetGroupIndex) {
        itemIndex += 1 + content.dayGroups[i].entries.size
    }
    return itemIndex
}

@Composable
private fun TimelineHeader(
    todayLabel: String,
    totalEntries: Int,
    showJumpToDate: Boolean,
    onJumpToDate: () -> Unit,
    showLockAction: Boolean,
    onLockNow: () -> Unit,
) {
    val accents = LocalBrandAccents.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .veloraHeaderGlow(
                isDark = accents.isDark,
                purple = accents.purple,
                blue = accents.blue,
                amber = accents.amber,
            )
            .statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VeloraEmblem(size = 30.dp, framed = true, decorative = true)
                Spacer(modifier = Modifier.width(10.dp))
                VeloraWordmark(
                    fontSize = 15.sp,
                    letterSpacing = 3.6.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showJumpToDate) {
                    IconButton(
                        onClick = onJumpToDate,
                        modifier = Modifier.testTag("home_jump_to_date_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Event,
                            contentDescription = stringResource(R.string.timeline_jump_to_date_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showLockAction) {
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.testTag("home_lock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.action_lock_now),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.home_greeting),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = todayLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (totalEntries > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.home_entry_count, totalEntries, totalEntries),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineBody(
    state: HomeUiState,
    listState: LazyListState,
    selectedEntryId: Long?,
    isTwoPane: Boolean,
    onEntryClick: (JournalEntry) -> Unit,
    onTagClick: (String) -> Unit,
    onNewEntry: () -> Unit,
    onResumeDraft: (Draft) -> Unit,
    onDiscardDraft: (Draft) -> Unit,
    onBackupNow: () -> Unit,
    onDismissBackupReminder: () -> Unit,
) {
    val today = CalendarDate.today()
    when (state) {
        HomeUiState.Loading -> {
            val loadingCd = stringResource(R.string.home_loading_cd)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .semantics { contentDescription = loadingCd }
                        .testTag("home_loading_indicator"),
                )
            }
        }
        is HomeUiState.Empty -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = if (isTwoPane) 28.dp else 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (state.pendingDraft != null) Arrangement.Top else Arrangement.Center,
            ) {
                if (state.pendingDraft != null) {
                    DraftBannerCard(
                        draft = state.pendingDraft,
                        onResume = { onResumeDraft(state.pendingDraft) },
                        onDiscard = { onDiscardDraft(state.pendingDraft) },
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                }
                VeloraEmptyState(
                    illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                    title = stringResource(R.string.home_empty_title),
                    subtitle = stringResource(R.string.home_empty_message),
                    illustrationSize = 176.dp,
                    titleTestTag = "home_empty_text",
                    action = if (!isTwoPane) {
                        {
                            VeloraGradientButton(
                                text = stringResource(R.string.home_empty_cta),
                                onClick = onNewEntry,
                                leadingIcon = Icons.Rounded.Edit,
                                modifier = Modifier.testTag("home_empty_cta_button"),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
        is HomeUiState.Content -> {
            val bottomPadding = if (isTwoPane) 28.dp else 96.dp
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home_timeline_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 0.dp,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.showBackupReminder) {
                    item(key = "backup_reminder") {
                        BackupReminderCard(
                            onBackupNow = onBackupNow,
                            onDismiss = onDismissBackupReminder,
                            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                        )
                    }
                }
                if (state.pendingDraft != null) {
                    item(key = "pending_draft") {
                        DraftBannerCard(
                            draft = state.pendingDraft,
                            onResume = { onResumeDraft(state.pendingDraft) },
                            onDiscard = { onDiscardDraft(state.pendingDraft) },
                            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                        )
                    }
                }
                for (group in state.dayGroups) {
                    stickyHeader(key = "header_${group.date.toIsoString()}") {
                        DayGroupHeader(group = group, today = today)
                    }
                    items(
                        items = group.entries,
                        key = { it.id },
                    ) { entry ->
                        TimelineEntryCard(
                            entry = entry,
                            attachmentCounts = state.attachmentCounts[entry.id],
                            isSelected = isTwoPane && entry.id == selectedEntryId,
                            onClick = { onEntryClick(entry) },
                            onTagClick = onTagClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayGroupHeader(
    group: DayGroup,
    today: CalendarDate,
) {
    val label = group.date.formatHeader(
        referenceToday = today,
        todayLabel = stringResource(R.string.date_today),
        yesterdayLabel = stringResource(R.string.date_yesterday),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = LocalBrandAccents.current.accentText,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.outlineVariant,
                            Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

@Composable
private fun TimelineEntryCard(
    entry: JournalEntry,
    attachmentCounts: EntryAttachmentCounts?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onTagClick: (String) -> Unit,
) {
    val accents = LocalBrandAccents.current
    val reducedMotion = LocalReducedMotion.current
    val displayTitle = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
    val moodLabel = stringResource(entry.mood.labelRes)
    val cardCd = stringResource(R.string.entry_card_cd, displayTitle, moodLabel)
    val cardColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            accents.pageSurface
        },
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "entry_card_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "entry_card_border",
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = borderColor,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("entry_card_${entry.id}")
            .semantics { contentDescription = cardCd },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(Brush.verticalGradient(accents.brandGradientColors)),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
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
                        style = JournalPreviewBodyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (entry.tags.isNotEmpty() || (attachmentCounts != null && attachmentCounts.total > 0)) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (entry.tags.isNotEmpty()) {
                        TagPillRow(tags = entry.tags, onTagClick = onTagClick)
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
}

@Composable
private fun DraftBannerCard(
    draft: Draft,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    Surface(
        onClick = onResume,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_draft_banner"),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (draft.isNewEntry) R.string.home_draft_label else R.string.home_draft_editing_label,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = accents.accentText,
                )
                Text(
                    text = draft.title.ifBlank {
                        draft.body.lineSequence().firstOrNull { it.isNotBlank() }
                            ?: stringResource(R.string.home_draft_untitled)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onResume,
                modifier = Modifier.testTag("home_draft_resume_button"),
            ) {
                Text(
                    text = stringResource(R.string.action_resume),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            IconButton(
                onClick = onDiscard,
                modifier = Modifier.testTag("home_draft_discard_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.action_discard),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun TwoPaneEmptyDetail(
    hasEntries: Boolean,
    onNewEntry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        VeloraEmptyState(
            illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
            title = stringResource(
                if (hasEntries) R.string.home_select_entry_title else R.string.home_empty_title,
            ),
            subtitle = stringResource(
                if (hasEntries) R.string.home_select_entry_subtitle else R.string.home_empty_message,
            ),
            illustrationSize = 156.dp,
            action = {
                VeloraGradientButton(
                    text = stringResource(R.string.action_write_entry),
                    onClick = onNewEntry,
                    leadingIcon = Icons.Rounded.Edit,
                    modifier = Modifier.testTag("pane_new_entry_button"),
                )
            },
        )
    }
}
