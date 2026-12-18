package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.model.MoodTrendPoint
import com.ayomidade.journal.android.model.MoodTrendRange
import com.ayomidade.journal.android.model.WeekdayCount
import com.ayomidade.journal.android.ui.components.calendarColor
import com.ayomidade.journal.android.ui.components.icon
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodRangeSelector(
    selected: MoodTrendRange,
    onSelect: (MoodTrendRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    val options = listOf(
        MoodTrendRange.LAST_7_DAYS to stringResource(R.string.insights_range_7d),
        MoodTrendRange.LAST_30_DAYS to stringResource(R.string.insights_range_30d),
        MoodTrendRange.LAST_12_MONTHS to stringResource(R.string.insights_range_12m),
    )
    if (fontScale >= 1.45f) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (range, label) ->
                FilterChip(
                    selected = selected == range,
                    onClick = { onSelect(range) },
                    label = { Text(label) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("insights_range_${range.name.lowercase(Locale.ROOT)}"),
                )
            }
        }
    } else {
        SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (range, label) ->
                SegmentedButton(
                    selected = selected == range,
                    onClick = { onSelect(range) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier.testTag("insights_range_${range.name.lowercase(Locale.ROOT)}"),
                ) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun MoodTrendChart(
    points: List<MoodTrendPoint>,
    range: MoodTrendRange,
    modifier: Modifier = Modifier,
) {
    val populated = points.filter { it.averageMood != null }
    if (populated.isEmpty()) {
        Text(
            text = stringResource(R.string.insights_mood_trend_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 20.dp),
        )
        return
    }

    val rangeLabel = when (range) {
        MoodTrendRange.LAST_7_DAYS -> stringResource(R.string.insights_range_7d)
        MoodTrendRange.LAST_30_DAYS -> stringResource(R.string.insights_range_30d)
        MoodTrendRange.LAST_12_MONTHS -> stringResource(R.string.insights_range_12m)
    }
    val weightedSum = populated.sumOf { (it.averageMood ?: 0.0) * it.moodCount }
    val weightedCount = populated.sumOf { it.moodCount }.coerceAtLeast(1)
    val avgFormatted = String.format(Locale.getDefault(), "%.1f", weightedSum / weightedCount)
    val chartCd = stringResource(R.string.insights_mood_trend_cd, rangeLabel, avgFormatted, populated.size)

    val accents = LocalBrandAccents.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val lineColor = accents.purple
    val lineEndColor = accents.blue
    val dotHalo = MaterialTheme.colorScheme.surfaceContainerLow
    val moodColors = listOf(
        Mood.ROUGH.calendarColor(),
        Mood.LOW.calendarColor(),
        Mood.STEADY.calendarColor(),
        Mood.GOOD.calendarColor(),
        Mood.BRIGHT.calendarColor(),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = chartCd },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(24.dp)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (mood in listOf(Mood.BRIGHT, Mood.STEADY, Mood.ROUGH)) {
                    Icon(
                        imageVector = mood.icon(),
                        contentDescription = null,
                        tint = mood.calendarColor(),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val padTop = 12.dp.toPx()
                    val padBottom = 12.dp.toPx()
                    val padHorizontal = 8.dp.toPx()
                    val usableWidth = (size.width - padHorizontal * 2f).coerceAtLeast(1f)
                    val usableHeight = (size.height - padTop - padBottom).coerceAtLeast(1f)

                    fun yForMood(value: Double): Float {
                        val clamped = value.coerceIn(1.0, 5.0)
                        val fraction = ((clamped - 1.0) / 4.0).toFloat()
                        return padTop + usableHeight * (1f - fraction)
                    }

                    fun xForIndex(index: Int): Float {
                        if (points.size <= 1) return padHorizontal + usableWidth / 2f
                        return padHorizontal + usableWidth * (index.toFloat() / (points.size - 1).toFloat())
                    }

                    // Horizontal guide lines for 1, 2, 3, 4, 5
                    for (level in 1..5) {
                        val y = yForMood(level.toDouble())
                        drawLine(
                            color = if (level == 3) gridColor else gridColor.copy(alpha = 0.45f),
                            start = Offset(padHorizontal, y),
                            end = Offset(padHorizontal + usableWidth, y),
                            strokeWidth = if (level == 3) 1.2.dp.toPx() else 0.8.dp.toPx(),
                        )
                    }

                    val strokeBrush = Brush.horizontalGradient(
                        colors = listOf(lineColor, lineEndColor),
                        startX = padHorizontal,
                        endX = padHorizontal + usableWidth,
                    )

                    // Draw contiguous segments separated by null gaps
                    var segmentPath: Path? = null
                    var segmentCount = 0
                    fun flushSegment() {
                        val path = segmentPath
                        if (path != null && segmentCount >= 2) {
                            drawPath(
                                path = path,
                                brush = strokeBrush,
                                style = Stroke(
                                    width = 2.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                        segmentPath = null
                        segmentCount = 0
                    }

                    val coords = ArrayList<Pair<Offset, Double>>(populated.size)
                    points.forEachIndexed { index, point ->
                        val avg = point.averageMood
                        if (avg == null) {
                            flushSegment()
                        } else {
                            val pt = Offset(xForIndex(index), yForMood(avg))
                            coords.add(pt to avg)
                            if (segmentPath == null) {
                                segmentPath = Path().apply { moveTo(pt.x, pt.y) }
                            } else {
                                segmentPath?.lineTo(pt.x, pt.y)
                            }
                            segmentCount++
                        }
                    }
                    flushSegment()

                    // Draw dots for every recorded point (including isolated points surrounded by gaps)
                    val dotRadius = if (points.size > 20) 3.4.dp.toPx() else 4.6.dp.toPx()
                    val haloRadius = dotRadius + 1.8.dp.toPx()
                    for ((pt, avg) in coords) {
                        val bucket = (avg.roundToInt() - 1).coerceIn(0, 4)
                        drawCircle(color = dotHalo, radius = haloRadius, center = pt)
                        drawCircle(color = moodColors[bucket], radius = dotRadius, center = pt)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 30.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val labelIndices = when {
                points.size <= 7 -> points.indices.toList()
                points.size <= 12 -> listOf(0, 3, 6, 9, points.lastIndex)
                else -> listOf(0, 7, 14, 21, points.lastIndex)
            }
            for (idx in labelIndices) {
                Text(
                    text = points[idx].label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun MoodDistributionChart(
    moodCounts: Map<Mood, Int>,
    modifier: Modifier = Modifier,
) {
    val total = moodCounts.values.sum()
    if (total == 0) {
        Text(
            text = stringResource(R.string.insights_mood_dist_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 8.dp),
        )
        return
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val stripeColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (mood in listOf(Mood.BRIGHT, Mood.GOOD, Mood.STEADY, Mood.LOW, Mood.ROUGH)) {
            val count = moodCounts[mood] ?: 0
            val fraction = count.toFloat() / total.toFloat()
            val percent = (fraction * 100f).roundToInt()
            val tone = mood.calendarColor()
            val label = stringResource(mood.labelRes)
            val valueText = stringResource(R.string.insights_mood_dist_row_value, count, percent)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$label: $valueText"
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = mood.icon(),
                    contentDescription = null,
                    tint = tone,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(56.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(14.dp),
                ) {
                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColor, cornerRadius = radius)
                    if (count > 0) {
                        val barWidth = (size.width * fraction).coerceAtLeast(size.height)
                        drawRoundRect(
                            color = tone,
                            size = Size(barWidth, size.height),
                            cornerRadius = radius,
                        )
                        // Subtle hatch marks on odd moods so bars remain distinct beyond color alone
                        if (mood == Mood.LOW || mood == Mood.GOOD) {
                            val step = 8.dp.toPx()
                            var x = step
                            while (x < barWidth - 4.dp.toPx()) {
                                drawLine(
                                    color = stripeColor,
                                    start = Offset(x, size.height * 0.2f),
                                    end = Offset(x - 3.dp.toPx(), size.height * 0.8f),
                                    strokeWidth = 1.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                x += step
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(60.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun WeekdayBarChart(
    weekdayCounts: List<WeekdayCount>,
    modifier: Modifier = Modifier,
) {
    val maxCount = weekdayCounts.maxOfOrNull { it.count } ?: 0
    val locale = Locale.getDefault()
    val peak = weekdayCounts.maxByOrNull { it.count }
    val peakDayName = peak?.let {
        DayOfWeek.of(it.dayOfWeekIso).getDisplayName(TextStyle.FULL, locale)
    }.orEmpty()
    val cd = stringResource(R.string.insights_weekday_cd, peakDayName, peak?.count ?: 0)
    val accents = LocalBrandAccents.current
    val baseBarColor = accents.purple.copy(alpha = 0.55f)
    val peakBarColor = accents.blue
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val peakMarkerColor: Color = accents.amber

    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = cd },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (item in weekdayCounts) {
            val shortLabel = DayOfWeek.of(item.dayOfWeekIso).getDisplayName(TextStyle.NARROW, locale)
            val isPeak = maxCount > 0 && item.count == maxCount
            val fraction = if (maxCount > 0) item.count.toFloat() / maxCount.toFloat() else 0f
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = item.count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isPeak) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPeak) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(104.dp),
                ) {
                    val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    drawRoundRect(color = trackColor, cornerRadius = radius)
                    if (item.count > 0) {
                        val barHeight = (size.height * fraction).coerceAtLeast(10.dp.toPx())
                        val top = size.height - barHeight
                        drawRoundRect(
                            color = if (isPeak) peakBarColor else baseBarColor,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, barHeight),
                            cornerRadius = radius,
                        )
                        if (isPeak) {
                            drawCircle(
                                color = peakMarkerColor,
                                radius = 2.6.dp.toPx(),
                                center = Offset(size.width / 2f, top + 6.dp.toPx()),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isPeak) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPeak) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
