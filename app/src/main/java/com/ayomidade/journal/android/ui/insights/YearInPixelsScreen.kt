package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.year.MoodPixelGlyph
import com.ayomidade.journal.android.year.YearInPixelsData
import com.ayomidade.journal.android.year.YearPixelDay
import com.ayomidade.journal.android.year.YearPixelPalette
import com.ayomidade.journal.android.year.YearRecapCardRenderer
import com.ayomidade.journal.android.year.YearSummary
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun YearTabContent(
    state: YearInPixelsUiState,
    isWideLayout: Boolean,
    onSelectYear: (Int) -> Unit,
    onOpenDay: (CalendarDate) -> Unit,
    onOpenYearReview: (Int) -> Unit,
    onOpenShareCard: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        YearInPixelsUiState.Loading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.testTag("year_loading"))
            }
        }
        is YearInPixelsUiState.Content -> {
            YearInPixelsBody(
                data = state.data,
                isWideLayout = isWideLayout,
                onSelectYear = onSelectYear,
                onOpenDay = onOpenDay,
                onOpenYearReview = onOpenYearReview,
                onOpenShareCard = onOpenShareCard,
                modifier = modifier,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearInPixelsBody(
    data: YearInPixelsData,
    isWideLayout: Boolean,
    onSelectYear: (Int) -> Unit,
    onOpenDay: (CalendarDate) -> Unit,
    onOpenYearReview: (Int) -> Unit,
    onOpenShareCard: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val locale = remember(activeLang, context) {
        LanguageManager.resolveFormattingLocale(activeLang, context)
    }
    val isDark = LocalBrandAccents.current.isDark
    var showYearPicker by rememberSaveable { mutableStateOf(false) }
    var selectedDayIso by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedDay = remember(selectedDayIso, data) {
        selectedDayIso?.let { iso -> data.days.firstOrNull { it.date.toIsoString() == iso } }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("year_pixels_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "year_header_controls") {
            val containerMax = if (isWideLayout) 1040.dp else 640.dp
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = containerMax),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val pickerCd = stringResource(R.string.year_picker_cd, data.year)
                OutlinedButton(
                    onClick = { showYearPicker = true },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .semantics { contentDescription = pickerCd }
                        .testTag("year_picker_button"),
                ) {
                    Text(
                        text = stringResource(R.string.year_picker_label, data.year),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenYearReview(data.year) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("year_open_review_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.year_action_open_review))
                    }
                    Button(
                        onClick = { onOpenShareCard(data.year) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("year_share_card_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.year_action_share_card))
                    }
                }
            }
        }

        if (data.summary.isEmpty) {
            item(key = "year_empty_state") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VeloraEmptyState(
                        illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                        title = stringResource(R.string.year_empty_message),
                        illustrationSize = 148.dp,
                        titleTestTag = "year_empty_text",
                    )
                }
            }
        }

        item(key = "year_summary_card") {
            YearSummaryCard(
                summary = data.summary,
                locale = locale,
                isDark = isDark,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isWideLayout) 1040.dp else 640.dp),
            )
        }

        item(key = "year_grid_card") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isWideLayout) 1040.dp else 640.dp)
                    .testTag("year_grid_card"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val gridLabel = stringResource(R.string.year_month_grid_label, data.year)
                    Text(
                        text = gridLabel,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (isWideLayout) {
                        YearClassic12By31Grid(
                            data = data,
                            locale = locale,
                            isDark = isDark,
                            onDayClick = { day -> selectedDayIso = day.date.toIsoString() },
                        )
                    } else {
                        YearCompactMonthRowsGrid(
                            data = data,
                            locale = locale,
                            isDark = isDark,
                            onDayClick = { day -> selectedDayIso = day.date.toIsoString() },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    YearPixelLegend(isDark = isDark)
                }
            }
        }

        item(key = "year_bottom_spacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showYearPicker) {
        AlertDialog(
            onDismissRequest = { showYearPicker = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.year_picker_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (yearOption in data.availableYears) {
                        val selected = yearOption == data.year
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("year_picker_option_$yearOption"),
                            shape = MaterialTheme.shapes.small,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            onClick = {
                                showYearPicker = false
                                onSelectYear(yearOption)
                            },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = yearOption.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showYearPicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }

    if (selectedDay != null) {
        YearDayDetailDialog(
            day = selectedDay,
            locale = locale,
            isDark = isDark,
            onDismiss = { selectedDayIso = null },
            onOpenDay = {
                val targetDate = selectedDay.date
                selectedDayIso = null
                onOpenDay(targetDate)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearSummaryCard(
    summary: YearSummary,
    locale: Locale,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val noneLabel = stringResource(R.string.year_summary_none)
    val streakLabel = pluralStringResource(
        R.plurals.year_streak_days,
        summary.longestStreakDays,
        summary.longestStreakDays,
    )
    val commonMoodLabel = summary.mostCommonMood?.let { stringResource(it.labelRes) } ?: noneLabel
    val lightestMonthLabel = summary.lightestMonth?.let { m ->
        Month.of(m).getDisplayName(TextStyle.FULL, locale)
    } ?: noneLabel
    val a11ySummary = stringResource(
        R.string.year_summary_a11y,
        summary.year,
        summary.daysWritten,
        streakLabel,
        commonMoodLabel,
        lightestMonthLabel,
    )

    Surface(
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = a11ySummary }
            .testTag("year_summary_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.year_summary_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                YearMetricItem(
                    label = stringResource(R.string.year_summary_days_written),
                    value = summary.daysWritten.toString(),
                    testTag = "year_summary_days_written",
                )
                YearMetricItem(
                    label = stringResource(R.string.year_summary_longest_streak),
                    value = streakLabel,
                    testTag = "year_summary_longest_streak",
                )
                Column(modifier = Modifier.testTag("year_summary_common_mood")) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val mood = summary.mostCommonMood
                        if (mood != null) {
                            val bg = YearPixelPalette.colorForStep(mood.value, false, isDark)
                            val fg = YearPixelPalette.glyphTintFor(bg)
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                MoodPixelGlyphCanvas(
                                    glyph = MoodPixelGlyph.forStep(mood.value),
                                    tint = fg,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        Text(
                            text = commonMoodLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.year_summary_most_common_mood),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                YearMetricItem(
                    label = stringResource(R.string.year_summary_lightest_month),
                    value = lightestMonthLabel,
                    testTag = "year_summary_lightest_month",
                )
            }
        }
    }
}

@Composable
private fun YearMetricItem(
    label: String,
    value: String,
    testTag: String,
) {
    Column(modifier = Modifier.testTag(testTag)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Compact width layout: months displayed as aligned rows of days with a shared horizontal scroll
 * so every pixel stays crisp and tappable even on 320dp screens and at 200% font scale.
 */
@Composable
private fun YearCompactMonthRowsGrid(
    data: YearInPixelsData,
    locale: Locale,
    isDark: Boolean,
    onDayClick: (YearPixelDay) -> Unit,
) {
    val sharedScroll = rememberScrollState()
    val monthMap = remember(data) { data.days.groupBy { it.date.month } }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("year_compact_grid"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (month in 1..12) {
            val monthDays = monthMap[month].orEmpty()
            val monthShort = Month.of(month).getDisplayName(TextStyle.SHORT, locale)
            val monthFull = Month.of(month).getDisplayName(TextStyle.FULL, locale)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = monthFull }
                    .testTag("year_month_$month"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = monthShort,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.width(42.dp),
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(sharedScroll),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (day in monthDays) {
                        YearPixelCell(
                            day = day,
                            cellSize = 24.dp,
                            showGlyph = true,
                            isDark = isDark,
                            locale = locale,
                            onClick = { onDayClick(day) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Medium/Expanded width layout: classic 12 x 31 grid scaled dynamically to fit without scrolling.
 */
@Composable
private fun YearClassic12By31Grid(
    data: YearInPixelsData,
    locale: Locale,
    isDark: Boolean,
    onDayClick: (YearPixelDay) -> Unit,
) {
    val monthMap = remember(data) { data.days.groupBy { it.date.month } }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("year_expanded_grid"),
    ) {
        val dayNumColWidth = 28.dp
        val gap = 3.dp
        val availableForMonths = (maxWidth - dayNumColWidth - gap * 12).coerceAtLeast(180.dp)
        val cellWidth = (availableForMonths / 12f).coerceIn(14.dp, 64.dp)
        val cellHeight = (cellWidth * 0.68f).coerceIn(16.dp, 30.dp)
        val showGlyph = cellWidth >= 18.dp

        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            // Month headers row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.width(dayNumColWidth))
                for (month in 1..12) {
                    val monthShort = Month.of(month).getDisplayName(TextStyle.NARROW_STANDALONE, locale)
                        .ifBlank { Month.of(month).getDisplayName(TextStyle.SHORT, locale).take(3) }
                    val monthFull = Month.of(month).getDisplayName(TextStyle.FULL, locale)
                    Text(
                        text = if (cellWidth >= 34.dp) {
                            Month.of(month).getDisplayName(TextStyle.SHORT, locale)
                        } else {
                            monthShort
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .width(cellWidth)
                            .semantics { contentDescription = monthFull },
                    )
                }
            }

            // 31 day rows x 12 month columns
            for (dayOfMonth in 1..31) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(dayNumColWidth)
                            .padding(end = 4.dp),
                    )
                    for (month in 1..12) {
                        val day = monthMap[month]?.firstOrNull { it.date.day == dayOfMonth }
                        if (day != null) {
                            YearPixelCell(
                                day = day,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                showGlyph = showGlyph,
                                isDark = isDark,
                                locale = locale,
                                onClick = { onDayClick(day) },
                            )
                        } else {
                            Spacer(modifier = Modifier.size(width = cellWidth, height = cellHeight))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearPixelCell(
    day: YearPixelDay,
    cellSize: Dp,
    showGlyph: Boolean,
    isDark: Boolean,
    locale: Locale,
    onClick: () -> Unit,
) {
    YearPixelCell(
        day = day,
        cellWidth = cellSize,
        cellHeight = cellSize,
        showGlyph = showGlyph,
        isDark = isDark,
        locale = locale,
        onClick = onClick,
    )
}

@Composable
private fun YearPixelCell(
    day: YearPixelDay,
    cellWidth: Dp,
    cellHeight: Dp,
    showGlyph: Boolean,
    isDark: Boolean,
    locale: Locale,
    onClick: () -> Unit,
) {
    val bgColor = YearPixelPalette.colorFor(
        averageMood = day.averageMood,
        hasEntriesWithoutMood = day.hasEntriesWithoutMood,
        isDark = isDark,
    )
    val borderColor = if (day.isToday) {
        YearPixelPalette.todayRingColor(isDark)
    } else {
        YearPixelPalette.borderColor(isDark).copy(alpha = if (day.moodStep != null) 0.35f else 0.7f)
    }
    val dateText = remember(day.date, locale) {
        val formatter = DateTimeFormatter.ofPattern("d MMMM", locale)
        java.time.LocalDate.of(day.date.year, day.date.month, day.date.day).format(formatter)
    }
    val countText = pluralStringResource(R.plurals.year_entries_count, day.entryCount, day.entryCount)
    val baseCd = when {
        day.mood != null -> stringResource(
            R.string.year_cell_cd_rated,
            dateText,
            countText,
            stringResource(day.mood!!.labelRes).lowercase(locale),
        )
        day.hasEntriesWithoutMood -> stringResource(
            R.string.year_cell_cd_unrated,
            dateText,
            countText,
        )
        else -> stringResource(R.string.year_cell_cd_empty, dateText)
    }
    val todaySuffix = stringResource(R.string.year_cell_today_suffix)
    val cd = if (day.isToday) "$baseCd, $todaySuffix" else baseCd
    val shape = RoundedCornerShape(4.dp)

    Box(
        modifier = Modifier
            .size(width = cellWidth, height = cellHeight)
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (day.isToday) 2.dp else 0.75.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = cd }
            .testTag("year_cell_${day.date.toIsoString()}"),
        contentAlignment = Alignment.Center,
    ) {
        if (showGlyph && day.glyph != MoodPixelGlyph.NONE) {
            val glyphTint = YearPixelPalette.glyphTintFor(bgColor)
            MoodPixelGlyphCanvas(
                glyph = day.glyph,
                tint = glyphTint,
                modifier = Modifier.size((minOf(cellWidth, cellHeight) * 0.58f).coerceAtLeast(8.dp)),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun YearPixelLegend(
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("year_legend"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.year_legend_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (mood in Mood.entries) {
                LegendChip(
                    bgColor = YearPixelPalette.colorForStep(mood.value, false, isDark),
                    glyph = MoodPixelGlyph.forStep(mood.value),
                    label = stringResource(mood.labelRes),
                    isDark = isDark,
                )
            }
            LegendChip(
                bgColor = YearPixelPalette.colorForStep(null, true, isDark),
                glyph = MoodPixelGlyph.UNRATED_RING,
                label = stringResource(R.string.year_legend_no_mood),
                isDark = isDark,
            )
            LegendChip(
                bgColor = YearPixelPalette.colorForStep(null, false, isDark),
                glyph = MoodPixelGlyph.NONE,
                label = stringResource(R.string.year_legend_empty),
                isDark = isDark,
            )
        }
    }
}

@Composable
private fun LegendChip(
    bgColor: Color,
    glyph: MoodPixelGlyph,
    label: String,
    isDark: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(bgColor)
                .border(0.75.dp, YearPixelPalette.borderColor(isDark), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != MoodPixelGlyph.NONE) {
                MoodPixelGlyphCanvas(
                    glyph = glyph,
                    tint = YearPixelPalette.glyphTintFor(bgColor),
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun YearDayDetailDialog(
    day: YearPixelDay,
    locale: Locale,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onOpenDay: () -> Unit,
) {
    val dateTitle = remember(day.date, locale) {
        val formatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)
        java.time.LocalDate.of(day.date.year, day.date.month, day.date.day).format(formatter)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(dateTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!day.hasEntries) {
                    Text(
                        text = stringResource(R.string.year_day_sheet_no_entries),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = pluralStringResource(R.plurals.year_entries_count, day.entryCount, day.entryCount),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.testTag("year_day_detail_count"),
                    )
                    val avgMood = day.averageMood
                    val stepMood = day.mood
                    if (avgMood != null && stepMood != null) {
                        val bg = YearPixelPalette.colorForStep(stepMood.value, false, isDark)
                        val fg = YearPixelPalette.glyphTintFor(bg)
                        val moodName = stringResource(stepMood.labelRes)
                        val moodNum = YearRecapCardRenderer.formatAverageMood(avgMood, locale)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                MoodPixelGlyphCanvas(
                                    glyph = MoodPixelGlyph.forStep(stepMood.value),
                                    tint = fg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.year_day_sheet_avg_mood, moodNum, moodName),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.testTag("year_day_detail_mood"),
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.year_day_sheet_no_mood),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenDay,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("year_day_open_button"),
            ) {
                Text(stringResource(R.string.year_day_sheet_open_day))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
