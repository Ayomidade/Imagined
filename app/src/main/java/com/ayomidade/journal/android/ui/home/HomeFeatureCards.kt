package com.ayomidade.journal.android.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MailLock
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.insights.OnThisDayMatcher
import com.ayomidade.journal.android.letters.LetterSummaryCounts
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.TimelineInsightsPreview
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.prompts.PromptTheme
import com.ayomidade.journal.android.prompts.WritingPrompt
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion

@Composable
fun PinnedSectionHeader(
    pinnedCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp, start = 4.dp, end = 4.dp)
            .testTag("home_pinned_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.PushPin,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.pin_section_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.pin_section_count, pinnedCount, JournalRepository.MAX_PINNED_ENTRIES),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun OnThisDayCard(
    entries: List<JournalEntry>,
    today: CalendarDate,
    onOpenEntry: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val visible = if (expanded || entries.size <= 3) entries else entries.take(3)
    val accents = LocalBrandAccents.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_on_this_day_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accents.amber.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.on_this_day_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            visible.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                val years = OnThisDayMatcher.yearsAgo(entry.entryDate, today)
                val yearsLabel = pluralStringResource(R.plurals.on_this_day_years_ago, years, years)
                val isLeapNote = OnThisDayMatcher.isLeapFallback(entry.entryDate, today)
                val title = entry.title.ifBlank { stringResource(R.string.entry_untitled) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .clickable { onOpenEntry(entry.id) }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                        .testTag("on_this_day_entry_${entry.id}"),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = yearsLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        if (isLeapNote) {
                            Text(
                                text = stringResource(
                                    R.string.on_this_day_leap_note,
                                    entry.entryDate.formatMedium(),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.body.isNotBlank()) {
                        Text(
                            text = entry.body.replace('\n', ' ').trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (entries.size > 3) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("on_this_day_toggle_expand"),
                ) {
                    Text(
                        text = if (expanded) {
                            stringResource(R.string.on_this_day_show_less)
                        } else {
                            stringResource(R.string.on_this_day_show_all, entries.size)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun PromptOfTheDayCard(
    prompt: WritingPrompt,
    onWriteWithPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_prompt_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, accents.purple.copy(alpha = 0.30f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.prompt_of_the_day_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                ) {
                    val themeLabel = if (prompt.theme == PromptTheme.EVERYDAY_LIFE) {
                        stringResource(R.string.prompt_theme_everyday_life)
                    } else {
                        prompt.theme.label
                    }
                    Text(
                        text = themeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = prompt.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
                onClick = { onWriteWithPrompt(prompt.text) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .align(Alignment.End)
                    .testTag("home_prompt_write_button"),
            ) {
                Text(stringResource(R.string.prompt_of_the_day_cta))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightsSummaryCard(
    preview: TimelineInsightsPreview,
    showStreaks: Boolean,
    onOpenInsights: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cd = stringResource(R.string.insights_card_cd)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .testTag("home_insights_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        onClick = onOpenInsights,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.insights_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.insights_card_open),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showStreaks) {
                    val streakText = pluralStringResource(
                        R.plurals.insights_days_count,
                        preview.currentStreak,
                        preview.currentStreak,
                    )
                    MetricSnippet(
                        label = stringResource(R.string.insights_streak_current_label),
                        value = streakText,
                        highlight = preview.currentStreak > 0,
                    )
                }
                MetricSnippet(
                    label = stringResource(R.string.insights_this_week),
                    value = preview.thisWeekCount.toString(),
                )
                MetricSnippet(
                    label = stringResource(R.string.insights_this_month),
                    value = preview.thisMonthCount.toString(),
                )
                MetricSnippet(
                    label = stringResource(R.string.insights_all_time),
                    value = preview.allTimeCount.toString(),
                )
            }
        }
    }
}

@Composable
private fun MetricSnippet(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (highlight) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun LettersToFutureCard(
    counts: LetterSummaryCounts,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasReady = counts.readyCount > 0
    val subtitle = when {
        hasReady && counts.readyCount == 1 -> stringResource(R.string.letters_card_subtitle_ready)
        hasReady -> stringResource(R.string.letters_card_subtitle_ready_plural, counts.readyCount)
        counts.sealedCount > 0 -> if (counts.sealedCount == 1) {
            stringResource(R.string.letters_card_subtitle_sealed_one)
        } else {
            stringResource(R.string.letters_card_subtitle_sealed_plural, counts.sealedCount)
        }
        counts.openedCount > 0 -> if (counts.openedCount == 1) {
            stringResource(R.string.letters_card_subtitle_opened_one)
        } else {
            stringResource(R.string.letters_card_subtitle_opened_plural, counts.openedCount)
        }
        else -> stringResource(R.string.letters_card_subtitle_empty)
    }
    val cd = stringResource(R.string.letters_card_cd)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .testTag("home_letters_card"),
        shape = MaterialTheme.shapes.medium,
        color = if (hasReady) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (hasReady) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (hasReady) Icons.Rounded.MarkEmailUnread else Icons.Rounded.MailLock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.letters_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasReady) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun PatternsHomeCard(
    report: com.ayomidade.journal.android.patterns.PatternsReport,
    hiddenTypes: Set<com.ayomidade.journal.android.patterns.PatternType>,
    onOpenPatterns: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeLanguage = LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = remember(activeLanguage, context) {
        LanguageManager.resolveFormattingLocale(activeLanguage, context)
    }
    val summary = when {
        com.ayomidade.journal.android.patterns.PatternType.TAGS !in hiddenTypes && report.tagLifts.isNotEmpty() ->
            stringResource(R.string.home_patterns_card_tag_summary, report.tagLifts.first().tagName)
        com.ayomidade.journal.android.patterns.PatternType.WEEKDAYS !in hiddenTypes &&
            report.weekdays != null && !report.weekdays.isEven -> {
            val dayName = java.time.DayOfWeek.of(report.weekdays.lightest.dayOfWeekIso)
                .getDisplayName(java.time.format.TextStyle.FULL, locale)
            stringResource(R.string.home_patterns_card_weekday_summary, dayName)
        }
        else -> stringResource(R.string.home_patterns_card_default_summary, report.ratedEntryCount)
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("home_patterns_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        onClick = onOpenPatterns,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_patterns_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.home_patterns_card_cta),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun WeeklyReviewHomeCard(
    week: com.ayomidade.journal.android.patterns.WeeklyReviewData,
    onOpenWeeklyReview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("home_weekly_review_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        onClick = onOpenWeeklyReview,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_weekly_review_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (week.isEmpty) {
                        stringResource(R.string.home_weekly_review_empty)
                    } else {
                        pluralStringResource(
                            R.plurals.home_weekly_review_days,
                            week.daysWritten,
                            week.daysWritten,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.home_weekly_review_cta),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun YearReviewHomeCard(
    year: Int,
    onOpenYearReview: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("home_year_review_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, accents.amber.copy(alpha = 0.55f)),
        onClick = { onOpenYearReview(year) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_year_review_card_title, year),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.home_year_review_card_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.home_year_review_card_cta),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun HomeLoadingSkeleton(modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val alpha = if (reducedMotion) {
        0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "home_skeleton")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "home_skeleton_alpha",
        )
        value
    }
    val blockColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)
    val cd = stringResource(R.string.home_loading_cd)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(blockColor),
        )
        repeat(4) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.32f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(blockColor),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(blockColor),
            )
        }
    }
}
