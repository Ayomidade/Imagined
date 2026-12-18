package com.ayomidade.journal.android.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DateRangePreset
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.SearchFilters
import com.ayomidade.journal.android.model.SearchSort
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.search.SearchSnippet
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.TagPillRow
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.detail.EntryDetailPane
import com.ayomidade.journal.android.ui.media.TimelineAttachmentIndicator
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.journalPreviewBodyStyleFor
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    isTwoPane: Boolean,
    photoColumns: Int,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onEditEntry: (Long) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onManageTags: () -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onTogglePinEntry: ((Long) -> Unit)? = null,
    onExportEntry: ((Long) -> Unit)? = null,
    onToggleHiddenEntry: ((Long, Boolean) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showFilterSheet by remember { mutableStateOf(false) }

    if (showFilterSheet) {
        SearchFilterSheet(
            filters = state.filters,
            availableTags = state.availableTags,
            onToggleTag = viewModel::toggleTag,
            onSetTagMatchMode = viewModel::setTagMatchMode,
            onSetMoodRange = viewModel::setMoodRange,
            onSetDatePreset = viewModel::setDatePreset,
            onSetCustomDateRange = viewModel::setCustomDateRange,
            onToggleHasPhotos = viewModel::toggleHasPhotos,
            onToggleHasVoiceNotes = viewModel::toggleHasVoiceNotes,
            onClearAll = viewModel::clearAll,
            onManageTags = onManageTags,
            onDismiss = { showFilterSheet = false },
        )
    }

    if (isTwoPane) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            SearchListColumn(
                state = state,
                isTwoPane = true,
                onQueryChange = viewModel::onQueryChange,
                onClearQuery = viewModel::clearQuery,
                onOpenFilters = { showFilterSheet = true },
                onToggleHasPhotos = viewModel::toggleHasPhotos,
                onToggleHasVoiceNotes = viewModel::toggleHasVoiceNotes,
                onClearAll = viewModel::clearAll,
                onToggleSort = {
                    viewModel.setSort(
                        if (state.sort == SearchSort.NEWEST) SearchSort.OLDEST else SearchSort.NEWEST,
                    )
                },
                onEntryClick = { entry -> viewModel.selectEntry(entry.id) },
                onTagClick = onTagClick,
                onLoadMore = viewModel::loadNextPage,
                modifier = Modifier
                    .weight(0.45f)
                    .widthIn(min = 300.dp, max = 460.dp)
                    .fillMaxHeight(),
            )
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .weight(0.55f)
                    .fillMaxHeight()
                    .background(LocalBrandAccents.current.pageSurface)
                    .statusBarsPadding(),
            ) {
                val selected = state.selectedEntry
                if (selected != null) {
                    EntryDetailPane(
                        entry = selected,
                        attachments = state.selectedEntryAttachments,
                        bitmapCache = bitmapCache,
                        voiceNotePlayer = voiceNotePlayer,
                        photoColumns = photoColumns,
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        showInlineActions = true,
                        onEdit = { onEditEntry(selected.id) },
                        onDelete = { onDeleteEntry(selected.id) },
                        onTagClick = onTagClick,
                        onTogglePin = onTogglePinEntry?.let { cb -> { cb(selected.id) } },
                        onExport = onExportEntry?.let { cb -> { cb(selected.id) } },
                        onToggleHidden = onToggleHiddenEntry?.let { cb -> { hide -> cb(selected.id, hide) } },
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        VeloraEmptyState(
                            illustration = VeloraIllustrationKind.EMPTY_SEARCH_IDLE,
                            title = stringResource(R.string.search_select_entry_prompt),
                            illustrationSize = 136.dp,
                        )
                    }
                }
            }
        }
    } else {
        SearchListColumn(
            state = state,
            isTwoPane = false,
            onQueryChange = viewModel::onQueryChange,
            onClearQuery = viewModel::clearQuery,
            onOpenFilters = { showFilterSheet = true },
            onToggleHasPhotos = viewModel::toggleHasPhotos,
            onToggleHasVoiceNotes = viewModel::toggleHasVoiceNotes,
            onClearAll = viewModel::clearAll,
            onToggleSort = {
                viewModel.setSort(
                    if (state.sort == SearchSort.NEWEST) SearchSort.OLDEST else SearchSort.NEWEST,
                )
            },
            onEntryClick = { entry -> onOpenEntry(entry.id) },
            onTagClick = onTagClick,
            onLoadMore = viewModel::loadNextPage,
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
    }
}

@Composable
private fun SearchListColumn(
    state: SearchUiState,
    isTwoPane: Boolean,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenFilters: () -> Unit,
    onToggleHasPhotos: () -> Unit,
    onToggleHasVoiceNotes: () -> Unit,
    onClearAll: () -> Unit,
    onToggleSort: () -> Unit,
    onEntryClick: (JournalEntry) -> Unit,
    onTagClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val today = remember { CalendarDate.today() }
    val listState = rememberLazyListState()

    val shouldLoadMore by remember(state.results.size, state.hasMore, state.isLoadingMore) {
        derivedStateOf {
            if (!state.hasMore || state.isLoadingMore || state.results.isEmpty()) {
                false
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= state.results.lastIndex - 5
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(modifier = modifier.statusBarsPadding()) {
        Text(
            text = stringResource(R.string.search_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp),
        )

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.search_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(
                        onClick = onClearQuery,
                        modifier = Modifier.testTag("search_clear_query_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.search_clear_query_cd),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(999.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = LocalBrandAccents.current.pageSurface,
                focusedContainerColor = LocalBrandAccents.current.pageSurface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("search_query_input"),
        )

        Spacer(modifier = Modifier.height(8.dp))

        SearchFilterChipsRow(
            filters = state.filters,
            hasActiveCriteria = state.hasActiveCriteria,
            onOpenFilters = onOpenFilters,
            onToggleHasPhotos = onToggleHasPhotos,
            onToggleHasVoiceNotes = onToggleHasVoiceNotes,
            onClearAll = onClearAll,
        )

        if (state.hasActiveCriteria && (!state.isLoading || state.results.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.search_results_count,
                        state.totalCount,
                        state.totalCount,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("search_results_count"),
                )
                AssistChip(
                    onClick = onToggleSort,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(
                                if (state.sort == SearchSort.NEWEST) {
                                    R.string.search_sort_newest
                                } else {
                                    R.string.search_sort_oldest
                                },
                            ),
                            maxLines = 1,
                        )
                    },
                    modifier = Modifier.testTag("search_sort_button"),
                )
            }
        }

        when {
            !state.hasActiveCriteria -> {
                SearchCenteredState(
                    illustration = VeloraIllustrationKind.EMPTY_SEARCH_IDLE,
                    title = stringResource(R.string.search_empty_prompt),
                    testTag = "search_empty_prompt",
                )
            }
            state.isLoading && state.results.isEmpty() -> {
                val loadingCd = stringResource(R.string.search_loading_cd)
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .semantics { contentDescription = loadingCd }
                            .testTag("search_loading_indicator"),
                    )
                }
            }
            state.results.isEmpty() -> {
                SearchCenteredState(
                    illustration = VeloraIllustrationKind.EMPTY_SEARCH_NONE,
                    title = stringResource(R.string.search_no_results),
                    subtitle = stringResource(R.string.search_no_results_subtitle),
                    testTag = "search_no_results",
                    actionLabel = if (!state.filters.isEmpty) stringResource(R.string.search_clear_all) else null,
                    onAction = onClearAll,
                )
            }
            else -> {
                val tokens = remember(state.query) { state.highlightTokens }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search_results_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = if (isTwoPane) 28.dp else 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = state.results,
                        key = { "search_entry_${it.id}" },
                    ) { entry ->
                        SearchResultCard(
                            entry = entry,
                            today = today,
                            tokens = tokens,
                            attachmentCounts = state.attachmentCounts[entry.id],
                            isSelected = isTwoPane && entry.id == state.selectedEntryId,
                            onClick = { onEntryClick(entry) },
                            onTagClick = onTagClick,
                        )
                    }
                    if (state.isLoadingMore) {
                        item(key = "search_loading_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFilterChipsRow(
    filters: SearchFilters,
    hasActiveCriteria: Boolean,
    onOpenFilters: () -> Unit,
    onToggleHasPhotos: () -> Unit,
    onToggleHasVoiceNotes: () -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = filters.activeFilterCount > 0,
            onClick = onOpenFilters,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = {
                Text(
                    text = if (filters.activeFilterCount > 0) {
                        stringResource(R.string.search_filters_count, filters.activeFilterCount)
                    } else {
                        stringResource(R.string.search_filters_button)
                    },
                    maxLines = 1,
                )
            },
            modifier = Modifier.testTag("search_chip_filters"),
        )
        FilterChip(
            selected = filters.normalizedTags.isNotEmpty(),
            onClick = onOpenFilters,
            label = {
                Text(
                    text = if (filters.normalizedTags.isEmpty()) {
                        stringResource(R.string.search_filter_tags)
                    } else {
                        stringResource(R.string.search_filter_tags_count, filters.normalizedTags.size)
                    },
                    maxLines = 1,
                )
            },
            modifier = Modifier.testTag("search_chip_tags"),
        )
        FilterChip(
            selected = filters.hasMoodFilter,
            onClick = onOpenFilters,
            label = { Text(moodChipLabel(filters), maxLines = 1) },
            modifier = Modifier.testTag("search_chip_mood"),
        )
        FilterChip(
            selected = filters.hasDateFilter,
            onClick = onOpenFilters,
            label = { Text(dateChipLabel(filters), maxLines = 1) },
            modifier = Modifier.testTag("search_chip_date"),
        )
        FilterChip(
            selected = filters.hasPhotos,
            onClick = onToggleHasPhotos,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text(stringResource(R.string.search_filter_has_photos), maxLines = 1) },
            modifier = Modifier.testTag("search_chip_has_photos"),
        )
        FilterChip(
            selected = filters.hasVoiceNotes,
            onClick = onToggleHasVoiceNotes,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text(stringResource(R.string.search_filter_has_voice), maxLines = 1) },
            modifier = Modifier.testTag("search_chip_has_voice"),
        )
        if (hasActiveCriteria) {
            TextButton(
                onClick = onClearAll,
                modifier = Modifier.testTag("search_clear_all_button"),
            ) {
                Text(stringResource(R.string.search_clear_all), maxLines = 1)
            }
        }
    }
}

@Composable
private fun moodChipLabel(filters: SearchFilters): String {
    val min = filters.minMood
    val max = filters.maxMood
    return when {
        min != null && max != null && min == max -> stringResource(Mood.fromValue(min).labelRes)
        min != null && max != null -> stringResource(
            R.string.search_filter_mood_range,
            stringResource(Mood.fromValue(min).labelRes),
            stringResource(Mood.fromValue(max).labelRes),
        )
        min != null -> stringResource(
            R.string.search_filter_mood_from_only,
            stringResource(Mood.fromValue(min).labelRes),
        )
        max != null -> stringResource(
            R.string.search_filter_mood_to_only,
            stringResource(Mood.fromValue(max).labelRes),
        )
        else -> stringResource(R.string.search_filter_mood)
    }
}

@Composable
private fun dateChipLabel(filters: SearchFilters): String = when (filters.datePreset) {
    DateRangePreset.LAST_7_DAYS -> stringResource(R.string.search_filter_date_7d)
    DateRangePreset.LAST_30_DAYS -> stringResource(R.string.search_filter_date_30d)
    DateRangePreset.THIS_YEAR -> stringResource(R.string.search_filter_date_year)
    DateRangePreset.CUSTOM -> {
        val start = filters.startDate?.formatMedium()
        val end = filters.endDate?.formatMedium()
        when {
            start != null && end != null -> stringResource(R.string.backup_preview_dates_range, start, end)
            start != null -> start
            else -> stringResource(R.string.search_filter_date_custom)
        }
    }
    null -> stringResource(R.string.search_filter_date)
}

@Composable
private fun SearchResultCard(
    entry: JournalEntry,
    today: CalendarDate,
    tokens: List<String>,
    attachmentCounts: EntryAttachmentCounts?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onTagClick: (String) -> Unit,
) {
    val accents = LocalBrandAccents.current
    val highlightBg = accents.accentRibbon.copy(alpha = 0.36f)
    val highlightFg = MaterialTheme.colorScheme.onSurface
    val displayTitle = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
    val titleAnnotated = remember(entry.title, tokens, highlightBg, highlightFg) {
        if (entry.title.isBlank() || tokens.isEmpty()) {
            null
        } else {
            val ranges = SearchSnippet.findMatchRanges(entry.title, tokens)
            if (ranges.isEmpty()) null else buildHighlightedString(entry.title, ranges, highlightBg, highlightFg)
        }
    }
    val bodySnippet = remember(entry.body, tokens) {
        if (entry.body.isBlank()) null else SearchSnippet.buildBodySnippet(entry.body, tokens)
    }
    val bodyAnnotated = remember(bodySnippet, highlightBg, highlightFg) {
        bodySnippet?.let { snippet ->
            if (snippet.ranges.isEmpty()) {
                AnnotatedString(snippet.text)
            } else {
                buildHighlightedString(snippet.text, snippet.ranges, highlightBg, highlightFg)
            }
        }
    }
    val moodLabel = stringResource(entry.mood.labelRes)
    val cardCd = stringResource(R.string.entry_card_cd, displayTitle, moodLabel)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            accents.pageSurface
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = cardCd }
            .testTag("search_result_card_${entry.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = entry.entryDate.formatShort(referenceToday = today),
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.accentText,
                )
                MoodBadge(mood = entry.mood, showLabel = false)
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (titleAnnotated != null) {
                Text(
                    text = titleAnnotated,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = displayTitle,
                    style = if (entry.title.isBlank()) {
                        MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic)
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = if (entry.title.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (bodyAnnotated != null && bodyAnnotated.text.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = bodyAnnotated,
                    style = journalPreviewBodyStyleFor(LocalAppLanguage.current.usesSystemDiacriticFonts),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.tags.isNotEmpty() || (attachmentCounts != null && attachmentCounts.total > 0)) {
                Spacer(modifier = Modifier.height(8.dp))
                if (entry.tags.isNotEmpty()) {
                    TagPillRow(tags = entry.tags, onTagClick = onTagClick)
                }
                if (attachmentCounts != null && attachmentCounts.total > 0) {
                    if (entry.tags.isNotEmpty()) Spacer(modifier = Modifier.height(6.dp))
                    TimelineAttachmentIndicator(
                        photoCount = attachmentCounts.photoCount,
                        audioCount = attachmentCounts.audioCount,
                    )
                }
            }
        }
    }
}

private fun buildHighlightedString(
    text: String,
    ranges: List<IntRange>,
    background: Color,
    contentColor: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    val style = SpanStyle(
        background = background,
        color = contentColor,
        fontWeight = FontWeight.SemiBold,
    )
    for (range in ranges) {
        val start = range.first.coerceIn(0, text.length)
        val endExclusive = (range.last + 1).coerceIn(start, text.length)
        if (endExclusive > start) {
            addStyle(style, start, endExclusive)
        }
    }
}

@Composable
private fun SearchCenteredState(
    illustration: VeloraIllustrationKind,
    title: String,
    testTag: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        VeloraEmptyState(
            illustration = illustration,
            title = title,
            subtitle = subtitle,
            illustrationSize = 148.dp,
            titleTestTag = testTag,
            action = if (actionLabel != null && onAction != null) {
                {
                    TextButton(
                        onClick = onAction,
                        modifier = Modifier.testTag("search_empty_clear_button"),
                    ) {
                        Text(actionLabel)
                    }
                }
            } else {
                null
            },
        )
    }
}
