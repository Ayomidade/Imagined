package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.patterns.MonthComparisonPattern
import com.ayomidade.journal.android.patterns.RecoveryPattern
import com.ayomidade.journal.android.patterns.TagMoodPattern
import com.ayomidade.journal.android.patterns.TimeOfDayBucketKind
import com.ayomidade.journal.android.patterns.TimeOfDayMoodPattern
import com.ayomidade.journal.android.patterns.WeekdayMoodPattern
import com.ayomidade.journal.android.patterns.WritingRhythmPattern
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun formatMoodOneDecimal(value: Double): String {
    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val formatter = remember(activeLanguage, context) {
        val locale = com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context)
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    return formatter.format(value)
}

@Composable
internal fun TagComparisonBarChart(
    pattern: TagMoodPattern,
    modifier: Modifier = Modifier,
) {
    val withColor = MaterialTheme.colorScheme.primary
    val withoutColor = MaterialTheme.colorScheme.outline
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val withLabel = stringResource(R.string.patterns_tag_chart_with)
    val withoutLabel = stringResource(R.string.patterns_tag_chart_without)
    val withText = formatMoodOneDecimal(pattern.withTagMean)
    val withoutText = formatMoodOneDecimal(pattern.withoutTagMean)
    val cd = stringResource(
        R.string.patterns_tag_chart_cd,
        pattern.tagName,
        withText,
        pattern.withTagCount,
        withoutText,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalMoodBarRow(
            label = withLabel,
            value = pattern.withTagMean,
            valueLabel = withText,
            barColor = withColor,
            trackColor = trackColor,
            solid = true,
        )
        HorizontalMoodBarRow(
            label = withoutLabel,
            value = pattern.withoutTagMean,
            valueLabel = withoutText,
            barColor = withoutColor,
            trackColor = trackColor,
            solid = false,
        )
    }
}

@Composable
private fun HorizontalMoodBarRow(
    label: String,
    value: Double,
    valueLabel: String,
    barColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
    solid: Boolean,
) {
    val fraction = ((value - 1.0) / 4.0).coerceIn(0.05, 1.0).toFloat()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.28f),
        )
        Canvas(
            modifier = Modifier
                .weight(0.56f)
                .height(14.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = radius,
            )
            val fillWidth = (size.width * fraction).coerceAtLeast(size.height)
            if (solid) {
                drawRoundRect(
                    color = barColor,
                    size = Size(fillWidth, size.height),
                    cornerRadius = radius,
                )
            } else {
                drawRoundRect(
                    color = barColor,
                    size = Size(fillWidth, size.height),
                    cornerRadius = radius,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
                    ),
                )
            }
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.16f),
        )
    }
}

@Composable
internal fun WeekdayMoodChart(
    pattern: WeekdayMoodPattern,
    modifier: Modifier = Modifier,
) {
    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = remember(activeLanguage, context) {
        com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context)
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val lowColor = MaterialTheme.colorScheme.tertiary
    val neutralColor = MaterialTheme.colorScheme.secondaryContainer
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val lightName = DayOfWeek.of(pattern.lightest.dayOfWeekIso).getDisplayName(TextStyle.FULL, locale)
    val toughName = DayOfWeek.of(pattern.toughest.dayOfWeekIso).getDisplayName(TextStyle.FULL, locale)
    val cd = if (pattern.isEven) {
        stringResource(R.string.patterns_weekdays_even_cd)
    } else {
        stringResource(
            R.string.patterns_weekdays_chart_cd,
            lightName,
            formatMoodOneDecimal(pattern.lightest.averageMood),
            toughName,
            formatMoodOneDecimal(pattern.toughest.averageMood),
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp),
        ) {
            val count = pattern.dayStats.size.coerceAtLeast(1)
            val gap = 10.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(8f)
            pattern.dayStats.forEachIndexed { idx, stat ->
                val x = idx * (barWidth + gap)
                val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = radius,
                )
                val frac = ((stat.averageMood - 1.0) / 4.0).coerceIn(0.08, 1.0).toFloat()
                val h = size.height * frac
                val top = size.height - h
                val isLight = !pattern.isEven && stat.dayOfWeekIso == pattern.lightest.dayOfWeekIso
                val isTough = !pattern.isEven && stat.dayOfWeekIso == pattern.toughest.dayOfWeekIso
                val fill = when {
                    isLight -> primaryColor
                    isTough -> lowColor
                    else -> neutralColor
                }
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(x, top),
                    size = Size(barWidth, h),
                    cornerRadius = radius,
                )
                if (isLight) {
                    drawCircle(
                        color = primaryColor,
                        radius = 3.dp.toPx(),
                        center = Offset(x + barWidth / 2f, (top - 6.dp.toPx()).coerceAtLeast(3.dp.toPx())),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            for (stat in pattern.dayStats) {
                val shortLabel = DayOfWeek.of(stat.dayOfWeekIso).getDisplayName(TextStyle.NARROW, locale)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (!pattern.isEven &&
                            (stat.dayOfWeekIso == pattern.lightest.dayOfWeekIso ||
                                stat.dayOfWeekIso == pattern.toughest.dayOfWeekIso)
                        ) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = formatMoodOneDecimal(stat.averageMood),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun timeBucketLabel(kind: TimeOfDayBucketKind): String = when (kind) {
    TimeOfDayBucketKind.MORNING -> stringResource(R.string.patterns_time_morning)
    TimeOfDayBucketKind.AFTERNOON -> stringResource(R.string.patterns_time_afternoon)
    TimeOfDayBucketKind.EVENING -> stringResource(R.string.patterns_time_evening)
    TimeOfDayBucketKind.NIGHT -> stringResource(R.string.patterns_time_night)
}

@Composable
internal fun TimeOfDayChart(
    pattern: TimeOfDayMoodPattern,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.primary
    val otherColor = MaterialTheme.colorScheme.secondaryContainer
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val summaryText = if (pattern.isEven || pattern.highest == null || pattern.lowest == null) {
        stringResource(R.string.patterns_time_even)
    } else {
        stringResource(
            R.string.patterns_time_summary,
            timeBucketLabel(pattern.highest.kind).lowercase(Locale.getDefault()),
            timeBucketLabel(pattern.lowest.kind).lowercase(Locale.getDefault()),
        )
    }
    val cd = stringResource(R.string.patterns_time_chart_cd, pattern.zoneIdLabel, summaryText)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (bucket in pattern.buckets) {
            val avg = bucket.averageMood
            val isTop = !pattern.isEven && pattern.highest?.kind == bucket.kind
            HorizontalMoodBarRow(
                label = timeBucketLabel(bucket.kind),
                value = avg ?: 1.0,
                valueLabel = if (avg != null) formatMoodOneDecimal(avg) else stringResource(R.string.weekly_review_mood_none),
                barColor = if (isTop) barColor else otherColor,
                trackColor = trackColor,
                solid = avg != null,
            )
        }
    }
}

@Composable
internal fun WritingRhythmChart(
    pattern: WritingRhythmPattern,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.outline
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val cd = stringResource(R.string.patterns_rhythm_chart_cd)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (pattern.busyWeekAvgMood != null && pattern.quieterWeekAvgMood != null) {
            HorizontalMoodBarRow(
                label = stringResource(R.string.patterns_rhythm_busy_label),
                value = pattern.busyWeekAvgMood,
                valueLabel = formatMoodOneDecimal(pattern.busyWeekAvgMood),
                barColor = primaryColor,
                trackColor = trackColor,
                solid = true,
            )
            HorizontalMoodBarRow(
                label = stringResource(R.string.patterns_rhythm_quiet_label),
                value = pattern.quieterWeekAvgMood,
                valueLabel = formatMoodOneDecimal(pattern.quieterWeekAvgMood),
                barColor = secondaryColor,
                trackColor = trackColor,
                solid = false,
            )
        }
        if (pattern.lighterDayAvgWords != null && pattern.tougherDayAvgWords != null) {
            val maxWords = maxOf(pattern.lighterDayAvgWords, pattern.tougherDayAvgWords, 1.0)
            WordLengthBarRow(
                label = stringResource(R.string.patterns_rhythm_lighter_label),
                value = pattern.lighterDayAvgWords,
                maxValue = maxWords,
                barColor = primaryColor,
                trackColor = trackColor,
            )
            WordLengthBarRow(
                label = stringResource(R.string.patterns_rhythm_tougher_label),
                value = pattern.tougherDayAvgWords,
                maxValue = maxWords,
                barColor = secondaryColor,
                trackColor = trackColor,
            )
        }
    }
}

@Composable
private fun WordLengthBarRow(
    label: String,
    value: Double,
    maxValue: Double,
    barColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
) {
    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val intFormatter = remember(activeLanguage, context) {
        NumberFormat.getIntegerInstance(
            com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context),
        )
    }
    val fraction = (value / maxValue).coerceIn(0.06, 1.0).toFloat()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.28f),
        )
        Canvas(
            modifier = Modifier
                .weight(0.56f)
                .height(14.dp),
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
            val fillWidth = (size.width * fraction).coerceAtLeast(size.height)
            drawRoundRect(color = barColor, size = Size(fillWidth, size.height), cornerRadius = radius)
        }
        Text(
            text = intFormatter.format(kotlin.math.round(value)),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.16f),
        )
    }
}

@Composable
internal fun RecoveryChart(
    pattern: RecoveryPattern,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val cd = stringResource(
        R.string.patterns_recovery_chart_cd,
        formatMoodOneDecimal(pattern.averageDays),
        pattern.episodeCount,
    )
    val bars = pattern.recentEpisodeDays
    val maxDays = (bars.maxOrNull() ?: 1).coerceAtLeast(1)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
        ) {
            if (bars.isEmpty()) return@Canvas
            val gap = 8.dp.toPx()
            val barW = ((size.width - gap * (bars.size - 1)) / bars.size).coerceAtLeast(6f)
            bars.forEachIndexed { idx, days ->
                val x = idx * (barW + gap)
                val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = radius,
                )
                val h = (size.height * (days.toFloat() / maxDays.toFloat())).coerceAtLeast(8.dp.toPx())
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(x, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = radius,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            for (days in bars) {
                Text(
                    text = days.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun MonthComparisonChart(
    pattern: MonthComparisonPattern,
    modifier: Modifier = Modifier,
) {
    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = remember(activeLanguage, context) {
        com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context)
    }
    val curLabel = pattern.currentMonth.formatShortMonth(locale)
    val prevLabel = pattern.previousMonth.formatShortMonth(locale)
    val curColor = MaterialTheme.colorScheme.primary
    val prevColor = MaterialTheme.colorScheme.outline
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val cd = stringResource(R.string.patterns_months_chart_cd, curLabel, prevLabel)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (pattern.currentAvgMood != null || pattern.previousAvgMood != null) {
            Text(
                text = stringResource(R.string.patterns_months_avg_mood),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalMoodBarRow(
                label = curLabel,
                value = pattern.currentAvgMood ?: 1.0,
                valueLabel = pattern.currentAvgMood?.let { formatMoodOneDecimal(it) } ?: "-",
                barColor = curColor,
                trackColor = trackColor,
                solid = pattern.currentAvgMood != null,
            )
            HorizontalMoodBarRow(
                label = prevLabel,
                value = pattern.previousAvgMood ?: 1.0,
                valueLabel = pattern.previousAvgMood?.let { formatMoodOneDecimal(it) } ?: "-",
                barColor = prevColor,
                trackColor = trackColor,
                solid = false,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ComparisonMetric(
                label = stringResource(R.string.patterns_months_days),
                current = "$curLabel: ${pattern.currentDaysWritten}",
                previous = "$prevLabel: ${pattern.previousDaysWritten}",
                modifier = Modifier.weight(1f),
            )
            ComparisonMetric(
                label = stringResource(R.string.patterns_months_entries),
                current = "$curLabel: ${pattern.currentEntries}",
                previous = "$prevLabel: ${pattern.previousEntries}",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ComparisonMetric(
    label: String,
    current: String,
    previous: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = current,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = previous,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
