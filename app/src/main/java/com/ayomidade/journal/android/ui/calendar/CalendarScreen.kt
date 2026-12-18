package com.ayomidade.journal.android.ui.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.VoiceNotePlayer
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.CalendarDaySummary
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.ui.components.CalendarMoodIndicator
import com.ayomidade.journal.android.ui.components.MoodBadge
import com.ayomidade.journal.android.ui.components.TagPillRow
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.detail.EntryDetailPane
import com.ayomidade.journal.android.ui.media.TimelineAttachmentIndicator
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.journalPreviewBodyStyleFor
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private const val PAGER_CENTER_PAGE = 600
private const val PAGER_PAGE_COUNT = 1_201
private const val MIN_PICKER_YEAR = 1970
private const val MAX_PICKER_YEAR = 2070

@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    isExpanded: Boolean,
    isWideLayout: Boolean,
    photoColumns: Int,
    bitmapCache: MediaBitmapCache,
    voiceNotePlayer: VoiceNotePlayer,
    onOpenPhotoViewer: (photos: List<Attachment>, index: Int) -> Unit,
    onOpenEntry: (Long) -> Unit,
    onWriteForDay: (CalendarDate) -> Unit,
    onEditEntry: (Long) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onTogglePinEntry: ((Long) -> Unit)? = null,
    onExportEntry: ((Long) -> Unit)? = null,
    onToggleHiddenEntry: ((Long, Boolean) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val today = remember { CalendarDate.today() }
    val anchorMonth = remember { today.toYearMonth() }
    val reducedMotion = LocalReducedMotion.current
    var showMonthPicker by remember { mutableStateOf(false) }

    val initialPage = remember(anchorMonth) {
        (PAGER_CENTER_PAGE + anchorMonth.monthsUntil(state.displayedMonth))
            .coerceIn(0, PAGER_PAGE_COUNT - 1)
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { PAGER_PAGE_COUNT })

    LaunchedEffect(pagerState, anchorMonth) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val month = anchorMonth.plusMonths((page - PAGER_CENTER_PAGE).toLong())
                viewModel.selectMonth(month)
            }
    }

    LaunchedEffect(state.displayedMonth, anchorMonth) {
        val targetPage = (PAGER_CENTER_PAGE + anchorMonth.monthsUntil(state.displayedMonth))
            .coerceIn(0, PAGER_PAGE_COUNT - 1)
        if (pagerState.currentPage != targetPage) {
            if (reducedMotion || abs(targetPage - pagerState.currentPage) > 2) {
                pagerState.scrollToPage(targetPage)
            } else {
                pagerState.animateScrollToPage(targetPage)
            }
        }
    }

    if (showMonthPicker) {
        MonthYearPickerDialog(
            initialMonth = state.displayedMonth,
            onDismiss = { showMonthPicker = false },
            onConfirm = { picked ->
                showMonthPicker = false
                viewModel.selectMonth(picked)
            },
        )
    }

    if (isExpanded) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.48f)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                CalendarHeader(
                    month = state.displayedMonth,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onOpenPicker = { showMonthPicker = true },
                    onToday = viewModel::goToToday,
                )
                CalendarPagerCard(
                    pagerState = pagerState,
                    anchorMonth = anchorMonth,
                    weekStart = state.weekStart,
                    today = today,
                    selectedDate = state.selectedDate,
                    summariesCache = state.monthSummariesCache,
                    onSelectDate = viewModel::selectDate,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier
                    .weight(0.52f)
                    .fillMaxHeight()
                    .background(LocalBrandAccents.current.pageSurface)
                    .statusBarsPadding(),
            ) {
                val selectedEntry = state.selectedEntry
                if (selectedEntry != null) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { viewModel.selectEntry(null) },
                                modifier = Modifier.testTag("calendar_detail_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.calendar_back_to_day_cd),
                                )
                            }
                            Text(
                                text = state.selectedDate?.formatMedium().orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        EntryDetailPane(
                            entry = selectedEntry,
                            attachments = state.selectedEntryAttachments,
                            bitmapCache = bitmapCache,
                            voiceNotePlayer = voiceNotePlayer,
                            photoColumns = photoColumns,
                            onOpenPhotoViewer = onOpenPhotoViewer,
                            showInlineActions = true,
                            onEdit = { onEditEntry(selectedEntry.id) },
                            onDelete = { onDeleteEntry(selectedEntry.id) },
                            onTagClick = onTagClick,
                            onTogglePin = onTogglePinEntry?.let { cb -> { cb(selectedEntry.id) } },
                            onExport = onExportEntry?.let { cb -> { cb(selectedEntry.id) } },
                            onToggleHidden = onToggleHiddenEntry?.let { cb -> { hide -> cb(selectedEntry.id, hide) } },
                        )
                    }
                } else {
                    CalendarDayPaneList(
                        selectedDate = state.selectedDate,
                        today = today,
                        entries = state.selectedDayEntries,
                        attachmentCounts = state.attachmentCounts,
                        onWriteForDay = onWriteForDay,
                        onEntryClick = { entry -> viewModel.selectEntry(entry.id) },
                        onTagClick = onTagClick,
                    )
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .testTag("calendar_scroll_list"),
            contentPadding = PaddingValues(
                bottom = if (isWideLayout) 28.dp else 96.dp,
            ),
        ) {
            item(key = "calendar_header") {
                CalendarHeader(
                    month = state.displayedMonth,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onOpenPicker = { showMonthPicker = true },
                    onToday = viewModel::goToToday,
                )
            }
            item(key = "calendar_pager") {
                CalendarPagerCard(
                    pagerState = pagerState,
                    anchorMonth = anchorMonth,
                    weekStart = state.weekStart,
                    today = today,
                    selectedDate = state.selectedDate,
                    summariesCache = state.monthSummariesCache,
                    onSelectDate = viewModel::selectDate,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "day_panel_header") {
                Spacer(modifier = Modifier.height(16.dp))
                CalendarDayPanelHeader(
                    selectedDate = state.selectedDate,
                    today = today,
                    entryCount = state.selectedDayEntries.size,
                    onWriteForDay = onWriteForDay,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (state.selectedDate != null && state.selectedDayEntries.isNotEmpty()) {
                items(
                    items = state.selectedDayEntries,
                    key = { "cal_entry_${it.id}" },
                ) { entry ->
                    CalendarEntryCard(
                        entry = entry,
                        attachmentCounts = state.attachmentCounts[entry.id],
                        onClick = { onOpenEntry(entry.id) },
                        onTagClick = onTagClick,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarHeader(
    month: JournalYearMonth,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenPicker: () -> Unit,
    onToday: () -> Unit,
) {
    val monthLabel = remember(month) { month.formatMonthYear() }
    val pickerCd = stringResource(R.string.calendar_pick_month_year_cd, monthLabel)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPreviousMonth,
            modifier = Modifier.testTag("calendar_prev_month_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.calendar_prev_month_cd),
            )
        }
        Surface(
            onClick = onOpenPicker,
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) { contentDescription = pickerCd }
                .testTag("calendar_month_year_button"),
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(
            onClick = onNextMonth,
            modifier = Modifier.testTag("calendar_next_month_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.calendar_next_month_cd),
            )
        }
        TextButton(
            onClick = onToday,
            modifier = Modifier.testTag("calendar_today_button"),
        ) {
            Text(
                text = stringResource(R.string.calendar_today),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CalendarPagerCard(
    pagerState: PagerState,
    anchorMonth: JournalYearMonth,
    weekStart: WeekStart,
    today: CalendarDate,
    selectedDate: CalendarDate?,
    summariesCache: Map<JournalYearMonth, Map<String, CalendarDaySummary>>,
    onSelectDate: (CalendarDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = LocalBrandAccents.current.pageSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp)) {
            WeekdayHeaderRow(weekStart = weekStart)
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalPager(
                state = pagerState,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("calendar_month_pager"),
            ) { page ->
                val month = remember(anchorMonth, page) {
                    anchorMonth.plusMonths((page - PAGER_CENTER_PAGE).toLong())
                }
                val summaries = summariesCache[month].orEmpty()
                MonthGrid(
                    month = month,
                    weekStart = weekStart,
                    today = today,
                    selectedDate = selectedDate,
                    summaries = summaries,
                    onSelectDate = onSelectDate,
                )
            }
        }
    }
}

@Composable
private fun WeekdayHeaderRow(weekStart: WeekStart) {
    val highFontScale = LocalDensity.current.fontScale >= 1.55f
    val days = remember(weekStart) {
        if (weekStart == WeekStart.SUNDAY) {
            listOf(
                DayOfWeek.SUNDAY,
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY,
            )
        } else {
            DayOfWeek.entries
        }
    }
    val locale = Locale.getDefault()
    val style = if (highFontScale) TextStyle.NARROW else TextStyle.SHORT
    Row(modifier = Modifier.fillMaxWidth()) {
        for (day in days) {
            Text(
                text = day.getDisplayName(style, locale),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: JournalYearMonth,
    weekStart: WeekStart,
    today: CalendarDate,
    selectedDate: CalendarDate?,
    summaries: Map<String, CalendarDaySummary>,
    onSelectDate: (CalendarDate) -> Unit,
) {
    val cells = remember(month, weekStart) { month.buildMonthCells(weekStart) }
    val weeks = remember(cells) { cells.chunked(7) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (week in weeks) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (date in week) {
                    if (date == null) {
                        Spacer(modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp))
                    } else {
                        val iso = date.toIsoString()
                        CalendarDayCell(
                            date = date,
                            summary = summaries[iso],
                            isToday = date == today,
                            isSelected = date == selectedDate,
                            isFuture = date > today,
                            onClick = { onSelectDate(date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: CalendarDate,
    summary: CalendarDaySummary?,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    val dayAndMonth = remember(date) { date.formatDayAndMonth() }
    val count = summary?.entryCount ?: 0
    val roundedMood = summary?.roundedMood
    val cellCd = when {
        count > 0 && roundedMood != null -> {
            val moodLabel = stringResource(roundedMood.labelRes).lowercase(Locale.getDefault())
            pluralStringResource(R.plurals.calendar_day_cd_with_mood, count, dayAndMonth, count, moodLabel)
        }
        count > 0 -> {
            pluralStringResource(R.plurals.calendar_day_cd_no_mood, count, dayAndMonth, count)
        }
        else -> {
            stringResource(R.string.calendar_day_cd_empty, dayAndMonth)
        }
    }

    val reducedMotion = LocalReducedMotion.current
    val targetContainer = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        count > 0 -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0f)
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "cal_day_bg",
    )
    val border = when {
        isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        isToday -> BorderStroke(1.2.dp, accents.accentRibbon)
        else -> null
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        isToday -> accents.accentText
        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = border,
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = cellCd
                role = Role.Button
                selected = isSelected
            }
            .testTag("calendar_day_${date.toIsoString()}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = date.day.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isToday || isSelected || count > 0) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = textColor,
                maxLines = 1,
                softWrap = false,
            )
            if (count > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CalendarMoodIndicator(mood = roundedMood)
                    if (count > 1) {
                        Text(
                            text = if (count > 9) "9+" else count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CalendarDayPaneList(
    selectedDate: CalendarDate?,
    today: CalendarDate,
    entries: List<JournalEntry>,
    attachmentCounts: Map<Long, EntryAttachmentCounts>,
    onWriteForDay: (CalendarDate) -> Unit,
    onEntryClick: (JournalEntry) -> Unit,
    onTagClick: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("calendar_day_pane_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "pane_header") {
            CalendarDayPanelHeader(
                selectedDate = selectedDate,
                today = today,
                entryCount = entries.size,
                onWriteForDay = onWriteForDay,
            )
        }
        if (selectedDate != null) {
            items(items = entries, key = { "pane_cal_entry_${it.id}" }) { entry ->
                CalendarEntryCard(
                    entry = entry,
                    attachmentCounts = attachmentCounts[entry.id],
                    onClick = { onEntryClick(entry) },
                    onTagClick = onTagClick,
                )
            }
        }
    }
}

@Composable
private fun CalendarDayPanelHeader(
    selectedDate: CalendarDate?,
    today: CalendarDate,
    entryCount: Int,
    onWriteForDay: (CalendarDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        if (selectedDate == null) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                VeloraEmptyState(
                    illustration = VeloraIllustrationKind.EMPTY_CALENDAR,
                    title = stringResource(R.string.calendar_select_day_prompt),
                    illustrationSize = 116.dp,
                )
            }
            return
        }

        Text(
            text = selectedDate.formatFull(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag("calendar_selected_date_title"),
        )
        if (entryCount == 0) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                VeloraEmptyState(
                    illustration = VeloraIllustrationKind.EMPTY_CALENDAR,
                    title = stringResource(R.string.calendar_no_entries_for_day),
                    subtitle = if (selectedDate > today) {
                        stringResource(R.string.calendar_future_day_hint)
                    } else {
                        null
                    },
                    illustrationSize = 108.dp,
                    action = if (selectedDate <= today) {
                        {
                            VeloraGradientButton(
                                text = stringResource(R.string.calendar_write_for_day),
                                onClick = { onWriteForDay(selectedDate) },
                                leadingIcon = Icons.Rounded.Edit,
                                modifier = Modifier.testTag("calendar_write_for_day_button"),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        } else {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = pluralStringResource(R.plurals.calendar_day_entry_count, entryCount, entryCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (selectedDate <= today) {
                VeloraGradientButton(
                    text = stringResource(R.string.calendar_write_for_day),
                    onClick = { onWriteForDay(selectedDate) },
                    leadingIcon = Icons.Rounded.Edit,
                    modifier = Modifier.testTag("calendar_write_for_day_button"),
                )
            }
        }
    }
}

@Composable
private fun CalendarEntryCard(
    entry: JournalEntry,
    attachmentCounts: EntryAttachmentCounts?,
    onClick: () -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    val displayTitle = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
    val moodLabel = stringResource(entry.mood.labelRes)
    val cardCd = stringResource(R.string.entry_card_cd, displayTitle, moodLabel)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = accents.pageSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = cardCd }
            .testTag("calendar_entry_card_${entry.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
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
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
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

@Composable
private fun MonthYearPickerDialog(
    initialMonth: JournalYearMonth,
    onDismiss: () -> Unit,
    onConfirm: (JournalYearMonth) -> Unit,
) {
    var selectedYear by remember(initialMonth) { mutableIntStateOf(initialMonth.year) }
    var selectedMonth by remember(initialMonth) { mutableIntStateOf(initialMonth.month) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.calendar_picker_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { if (selectedYear > MIN_PICKER_YEAR) selectedYear-- },
                        enabled = selectedYear > MIN_PICKER_YEAR,
                        modifier = Modifier.testTag("calendar_picker_prev_year"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.calendar_picker_prev_year_cd),
                        )
                    }
                    Text(
                        text = selectedYear.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(
                        onClick = { if (selectedYear < MAX_PICKER_YEAR) selectedYear++ },
                        enabled = selectedYear < MAX_PICKER_YEAR,
                        modifier = Modifier.testTag("calendar_picker_next_year"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_picker_next_year_cd),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                for (row in 0 until 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (col in 0 until 3) {
                            val monthNum = row * 3 + col + 1
                            val isSelected = monthNum == selectedMonth
                            val label = remember(selectedYear, monthNum) {
                                JournalYearMonth(selectedYear, monthNum).formatShortMonth()
                            }
                            Surface(
                                onClick = { selectedMonth = monthNum },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                contentColor = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 4.dp)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("calendar_picker_month_$monthNum"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(JournalYearMonth(selectedYear, selectedMonth)) },
                modifier = Modifier.testTag("calendar_picker_confirm"),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("calendar_picker_cancel"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
