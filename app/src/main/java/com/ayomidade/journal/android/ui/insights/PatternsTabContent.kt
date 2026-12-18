package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.patterns.PatternConfidence
import com.ayomidade.journal.android.patterns.PatternType
import com.ayomidade.journal.android.patterns.PatternsReport
import com.ayomidade.journal.android.patterns.TagPatternDirection
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import com.ayomidade.journal.android.ui.security.LocalAllowScreenshots
import com.ayomidade.journal.android.ui.security.secureModalBottomSheetProperties
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PatternsTabContent(
    isLoading: Boolean,
    patternsEnabled: Boolean,
    hiddenTypes: Set<PatternType>,
    report: PatternsReport?,
    isWideLayout: Boolean,
    onEnablePatterns: () -> Unit,
    onHidePatternType: (PatternType) -> Unit,
    onShowPatternType: (PatternType) -> Unit,
    modifier: Modifier = Modifier,
) {
    var explanationType by remember { mutableStateOf<PatternType?>(null) }

    if (!patternsEnabled) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                VeloraEmptyState(
                    illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                    title = stringResource(R.string.patterns_disabled_title),
                    subtitle = stringResource(R.string.patterns_disabled_body),
                    illustrationSize = 140.dp,
                    titleTestTag = "patterns_disabled_title",
                )
                Button(
                    onClick = onEnablePatterns,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("patterns_enable_button"),
                ) {
                    Text(stringResource(R.string.patterns_disabled_action))
                }
            }
        }
        return
    }

    if (isLoading || report == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(modifier = Modifier.testTag("patterns_loading"))
        }
        return
    }

    if (!report.hasEnoughData) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (report.showGentleSupportNote) {
                    GentleSupportCard()
                }
                VeloraEmptyState(
                    illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                    title = stringResource(R.string.patterns_empty_title),
                    subtitle = stringResource(R.string.patterns_empty_body),
                    illustrationSize = 140.dp,
                    titleTestTag = "patterns_empty_title",
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.patterns_empty_progress_entries,
                            report.ratedEntryCount,
                            report.ratedEntryCount,
                            report.minRatedEntriesRequired,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = {
                            (report.ratedEntryCount.toFloat() / report.minRatedEntriesRequired.toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = pluralStringResource(
                            R.plurals.patterns_empty_progress_days,
                            report.ratedDistinctDays,
                            report.ratedDistinctDays,
                            report.minRatedDaysRequired,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = {
                            (report.ratedDistinctDays.toFloat() / report.minRatedDaysRequired.toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = remember(activeLanguage, context) {
        com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context)
    }
    val intFormatter = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val cards = buildList<Pair<String, @Composable () -> Unit>> {
        if (PatternType.TAGS !in hiddenTypes && (report.tagLifts.isNotEmpty() || report.tagWeighs.isNotEmpty())) {
            val allTags = report.tagLifts + report.tagWeighs
            val topConfidence = if (allTags.any { it.confidence == PatternConfidence.STEADY_PATTERN }) {
                PatternConfidence.STEADY_PATTERN
            } else {
                PatternConfidence.EARLY_SIGNAL
            }
            add(
                "tags" to {
                    PatternCardShell(
                        type = PatternType.TAGS,
                        title = stringResource(R.string.patterns_card_tags_title),
                        basedOnCount = report.ratedEntryCount,
                        confidence = topConfidence,
                        onHowItWorks = { explanationType = PatternType.TAGS },
                        onHide = { onHidePatternType(PatternType.TAGS) },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            for (tagPattern in allTags) {
                                val textRes = when (tagPattern.direction) {
                                    TagPatternDirection.LIFTS ->
                                        if (tagPattern.confidence == PatternConfidence.STEADY_PATTERN) {
                                            R.string.patterns_tag_lift_steady
                                        } else {
                                            R.string.patterns_tag_lift_early
                                        }
                                    TagPatternDirection.WEIGHS ->
                                        if (tagPattern.confidence == PatternConfidence.STEADY_PATTERN) {
                                            R.string.patterns_tag_weigh_steady
                                        } else {
                                            R.string.patterns_tag_weigh_early
                                        }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(textRes, tagPattern.tagName, tagPattern.withTagCount),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    TagComparisonBarChart(pattern = tagPattern)
                                }
                            }
                        }
                    }
                },
            )
        }
        report.weekdays?.takeIf { PatternType.WEEKDAYS !in hiddenTypes }?.let { wk ->
            add(
                "weekdays" to {
                    val lightName = DayOfWeek.of(wk.lightest.dayOfWeekIso).getDisplayName(TextStyle.FULL, locale)
                    val toughName = DayOfWeek.of(wk.toughest.dayOfWeekIso).getDisplayName(TextStyle.FULL, locale)
                    PatternCardShell(
                        type = PatternType.WEEKDAYS,
                        title = stringResource(R.string.patterns_card_weekdays_title),
                        basedOnCount = wk.totalRatedEntries,
                        confidence = wk.confidence,
                        onHowItWorks = { explanationType = PatternType.WEEKDAYS },
                        onHide = { onHidePatternType(PatternType.WEEKDAYS) },
                    ) {
                        Text(
                            text = if (wk.isEven) {
                                stringResource(R.string.patterns_weekdays_even)
                            } else {
                                stringResource(R.string.patterns_weekdays_summary, lightName, toughName)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        WeekdayMoodChart(pattern = wk)
                    }
                },
            )
        }
        report.timeOfDay?.takeIf { PatternType.TIME_OF_DAY !in hiddenTypes }?.let { tod ->
            add(
                "time_of_day" to {
                    PatternCardShell(
                        type = PatternType.TIME_OF_DAY,
                        title = stringResource(R.string.patterns_card_time_of_day_title),
                        basedOnCount = tod.totalRatedEntries,
                        confidence = tod.confidence,
                        onHowItWorks = { explanationType = PatternType.TIME_OF_DAY },
                        onHide = { onHidePatternType(PatternType.TIME_OF_DAY) },
                    ) {
                        Text(
                            text = if (tod.isEven || tod.highest == null || tod.lowest == null) {
                                stringResource(R.string.patterns_time_even)
                            } else {
                                stringResource(
                                    R.string.patterns_time_summary,
                                    timeBucketLabel(tod.highest.kind).lowercase(locale),
                                    timeBucketLabel(tod.lowest.kind).lowercase(locale),
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TimeOfDayChart(pattern = tod)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.patterns_time_zone_note, tod.zoneIdLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
        report.writingRhythm?.takeIf { PatternType.WRITING_RHYTHM !in hiddenTypes }?.let { rhythm ->
            add(
                "writing_rhythm" to {
                    PatternCardShell(
                        type = PatternType.WRITING_RHYTHM,
                        title = stringResource(R.string.patterns_card_rhythm_title),
                        basedOnCount = rhythm.totalRatedEntries,
                        confidence = rhythm.confidence,
                        onHowItWorks = { explanationType = PatternType.WRITING_RHYTHM },
                        onHide = { onHidePatternType(PatternType.WRITING_RHYTHM) },
                    ) {
                        if (rhythm.busyWeekAvgMood != null && rhythm.quieterWeekAvgMood != null) {
                            Text(
                                text = stringResource(
                                    R.string.patterns_rhythm_weeks_summary,
                                    formatMoodOneDecimal(rhythm.busyWeekAvgMood),
                                    formatMoodOneDecimal(rhythm.quieterWeekAvgMood),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        if (rhythm.lighterDayAvgWords != null && rhythm.tougherDayAvgWords != null) {
                            Text(
                                text = stringResource(
                                    R.string.patterns_rhythm_length_summary,
                                    intFormatter.format(rhythm.lighterDayAvgWords.roundToInt()),
                                    intFormatter.format(rhythm.tougherDayAvgWords.roundToInt()),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        WritingRhythmChart(pattern = rhythm)
                    }
                },
            )
        }
        report.recovery?.takeIf { PatternType.RECOVERY !in hiddenTypes }?.let { rec ->
            add(
                "recovery" to {
                    val approxDays = rec.averageDays.roundToInt().coerceAtLeast(1)
                    PatternCardShell(
                        type = PatternType.RECOVERY,
                        title = stringResource(R.string.patterns_card_recovery_title),
                        basedOnCount = rec.totalRatedEntries,
                        confidence = rec.confidence,
                        onHowItWorks = { explanationType = PatternType.RECOVERY },
                        onHide = { onHidePatternType(PatternType.RECOVERY) },
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.patterns_recovery_summary,
                                approxDays,
                                approxDays,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.patterns_recovery_detail,
                                rec.episodeCount,
                                rec.shortestDays,
                                rec.longestDays,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        RecoveryChart(pattern = rec)
                    }
                },
            )
        }
        report.monthComparison?.takeIf { PatternType.MONTH_COMPARISON !in hiddenTypes }?.let { mc ->
            add(
                "month_comparison" to {
                    val curMonthName = mc.currentMonth.formatMonthYear(locale)
                    val prevMonthName = mc.previousMonth.formatMonthYear(locale)
                    val summary = when {
                        mc.currentAvgMood != null && mc.previousAvgMood != null ->
                            stringResource(
                                R.string.patterns_months_summary_both,
                                curMonthName,
                                formatMoodOneDecimal(mc.currentAvgMood),
                                mc.currentEntries,
                                mc.currentDaysWritten,
                                formatMoodOneDecimal(mc.previousAvgMood),
                                prevMonthName,
                                mc.previousEntries,
                                mc.previousDaysWritten,
                            )
                        mc.currentAvgMood != null ->
                            stringResource(
                                R.string.patterns_months_summary_current_only,
                                curMonthName,
                                mc.currentEntries,
                                mc.currentDaysWritten,
                                prevMonthName,
                            )
                        else ->
                            stringResource(
                                R.string.patterns_months_summary_prev_only,
                                curMonthName,
                                prevMonthName,
                                formatMoodOneDecimal(mc.previousAvgMood ?: 0.0),
                                mc.previousDaysWritten,
                            )
                    }
                    PatternCardShell(
                        type = PatternType.MONTH_COMPARISON,
                        title = stringResource(R.string.patterns_card_months_title),
                        basedOnCount = mc.totalRatedEntries,
                        confidence = mc.confidence,
                        onHowItWorks = { explanationType = PatternType.MONTH_COMPARISON },
                        onHide = { onHidePatternType(PatternType.MONTH_COMPARISON) },
                    ) {
                        Text(text = summary, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(12.dp))
                        MonthComparisonChart(pattern = mc)
                    }
                },
            )
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("patterns_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (report.showGentleSupportNote) {
            item(key = "gentle_support") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = if (isWideLayout) 1040.dp else 640.dp)) {
                    GentleSupportCard()
                }
            }
        }
        if (cards.isEmpty()) {
            item(key = "all_hidden") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .testTag("patterns_all_hidden_card"),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.patterns_all_hidden_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.patterns_all_hidden_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (isWideLayout) {
            val rows = cards.chunked(2)
            for (pair in rows) {
                item(key = pair.joinToString("_") { it.first }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 1040.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(modifier = Modifier.weight(1f)) { pair[0].second() }
                        if (pair.size == 2) {
                            Box(modifier = Modifier.weight(1f)) { pair[1].second() }
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            for ((key, content) in cards) {
                item(key = key) {
                    Box(modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp)) {
                        content()
                    }
                }
            }
        }

        if (hiddenTypes.isNotEmpty()) {
            item(key = "hidden_section") {
                HiddenPatternsCard(
                    hiddenTypes = hiddenTypes,
                    onRestore = onShowPatternType,
                    modifier = Modifier.widthIn(max = if (isWideLayout) 1040.dp else 640.dp),
                )
            }
        }
        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    explanationType?.let { type ->
        val allowScreenshots = LocalAllowScreenshots.current
        ModalBottomSheet(
            onDismissRequest = { explanationType = null },
            properties = secureModalBottomSheetProperties(allowScreenshots),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp)
                    .testTag("patterns_how_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = patternTypeTitle(type),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(R.string.patterns_how_disclaimer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.patterns_how_formula_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = patternTypeExplanation(type),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.patterns_how_confidence_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.patterns_how_confidence_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { explanationType = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatternCardShell(
    type: PatternType,
    title: String,
    basedOnCount: Int,
    confidence: PatternConfidence,
    onHowItWorks: () -> Unit,
    onHide: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pattern_card_${type.storageKey}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (confidence == PatternConfidence.STEADY_PATTERN) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (confidence == PatternConfidence.STEADY_PATTERN) {
                                R.string.patterns_confidence_steady
                            } else {
                                R.string.patterns_confidence_early
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (confidence == PatternConfidence.STEADY_PATTERN) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.patterns_based_on_entries,
                    basedOnCount,
                    basedOnCount,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = onHowItWorks,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pattern_how_${type.storageKey}"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.patterns_how_it_works_button))
                }
                TextButton(
                    onClick = onHide,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pattern_hide_${type.storageKey}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.patterns_hide_button))
                }
            }
        }
    }
}

@Composable
private fun GentleSupportCard() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("patterns_wellbeing_support_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.patterns_wellbeing_support),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
private fun HiddenPatternsCard(
    hiddenTypes: Set<PatternType>,
    onRestore: (PatternType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("patterns_hidden_section"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.patterns_hidden_section_title),
                style = MaterialTheme.typography.titleSmall,
            )
            for (type in PatternType.entries.filter { it in hiddenTypes }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = patternTypeTitle(type),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { onRestore(type) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pattern_restore_${type.storageKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.patterns_show_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun patternTypeTitle(type: PatternType): String = when (type) {
    PatternType.TAGS -> stringResource(R.string.patterns_card_tags_title)
    PatternType.WEEKDAYS -> stringResource(R.string.patterns_card_weekdays_title)
    PatternType.TIME_OF_DAY -> stringResource(R.string.patterns_card_time_of_day_title)
    PatternType.WRITING_RHYTHM -> stringResource(R.string.patterns_card_rhythm_title)
    PatternType.RECOVERY -> stringResource(R.string.patterns_card_recovery_title)
    PatternType.MONTH_COMPARISON -> stringResource(R.string.patterns_card_months_title)
}

@Composable
private fun patternTypeExplanation(type: PatternType): String = when (type) {
    PatternType.TAGS -> stringResource(R.string.patterns_tag_how_body)
    PatternType.WEEKDAYS -> stringResource(R.string.patterns_weekdays_how_body)
    PatternType.TIME_OF_DAY -> stringResource(R.string.patterns_time_how_body)
    PatternType.WRITING_RHYTHM -> stringResource(R.string.patterns_rhythm_how_body)
    PatternType.RECOVERY -> stringResource(R.string.patterns_recovery_how_body)
    PatternType.MONTH_COMPARISON -> stringResource(R.string.patterns_months_how_body)
}
