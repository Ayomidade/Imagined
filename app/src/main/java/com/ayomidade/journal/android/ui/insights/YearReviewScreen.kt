package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.i18n.LanguageManager
import com.ayomidade.journal.android.ui.theme.LocalAppLanguage
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.year.YearPixelPalette
import com.ayomidade.journal.android.year.YearReviewData
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

private const val REVIEW_SLIDE_COUNT = 9

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearReviewScreen(
    viewModel: YearReviewViewModel,
    onBack: () -> Unit,
    onOpenShareCard: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.year_review_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("year_review_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onOpenShareCard(viewModel.year) },
                        modifier = Modifier.testTag("year_review_top_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.year_action_share_card),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        when (val current = state) {
            YearReviewUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.testTag("year_review_loading"))
                }
            }
            is YearReviewUiState.Content -> {
                YearReviewPagerBody(
                    review = current.data,
                    onOpenShareCard = { onOpenShareCard(current.data.year) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }
}

@Composable
fun YearReviewPagerBody(
    review: YearReviewData,
    onOpenShareCard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val locale = remember(activeLang, context) {
        LanguageManager.resolveFormattingLocale(activeLang, context)
    }
    val pagerState = rememberPagerState(pageCount = { REVIEW_SLIDE_COUNT })
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Slide progress indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(REVIEW_SLIDE_COUNT) { idx ->
                    val active = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .size(width = if (active) 20.dp else 8.dp, height = 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                    )
                }
            }
            Text(
                text = stringResource(
                    R.string.year_review_slide_indicator,
                    pagerState.currentPage + 1,
                    REVIEW_SLIDE_COUNT,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("year_review_indicator"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .testTag("year_review_pager"),
        ) { page ->
            YearReviewSlideContent(
                page = page,
                review = review,
                locale = locale,
                onOpenShareCard = onOpenShareCard,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    if (pagerState.currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }
                },
                enabled = pagerState.currentPage > 0,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("year_review_prev_button"),
            ) {
                Text(stringResource(R.string.year_review_prev))
            }

            if (pagerState.currentPage < REVIEW_SLIDE_COUNT - 1) {
                Button(
                    onClick = {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("year_review_next_button"),
                ) {
                    Text(stringResource(R.string.year_review_next))
                }
            } else {
                Button(
                    onClick = onOpenShareCard,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("year_review_share_button"),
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
}

@Composable
private fun YearReviewSlideContent(
    page: Int,
    review: YearReviewData,
    locale: Locale,
    onOpenShareCard: () -> Unit,
) {
    val accents = LocalBrandAccents.current
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = review.year.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = accents.accentText,
            )
            Spacer(modifier = Modifier.height(16.dp))

            when (page) {
                0 -> StatSlideBody(
                    icon = Icons.Rounded.CalendarMonth,
                    title = stringResource(R.string.year_review_days_title),
                    value = pluralStringResource(R.plurals.year_streak_days, review.daysWritten, review.daysWritten),
                    caption = stringResource(R.string.year_review_days_caption),
                )
                1 -> StatSlideBody(
                    icon = Icons.Rounded.EditNote,
                    title = stringResource(R.string.year_review_entries_title),
                    value = pluralStringResource(R.plurals.year_entries_count, review.entryCount, review.entryCount),
                    caption = stringResource(R.string.year_review_entries_caption),
                )
                2 -> StatSlideBody(
                    icon = Icons.Rounded.LocalFireDepartment,
                    title = stringResource(R.string.year_review_streak_title),
                    value = pluralStringResource(
                        R.plurals.year_streak_days,
                        review.longestStreakDays,
                        review.longestStreakDays,
                    ),
                    caption = stringResource(R.string.year_review_streak_caption, review.year),
                )
                3 -> {
                    val monthName = review.lightestMonth?.let {
                        Month.of(it).getDisplayName(TextStyle.FULL, locale)
                    }
                    StatSlideBody(
                        icon = Icons.Rounded.WbSunny,
                        title = stringResource(R.string.year_review_lightest_month_title),
                        value = monthName ?: stringResource(R.string.year_summary_none),
                        caption = if (monthName != null) {
                            stringResource(R.string.year_review_lightest_month_caption)
                        } else {
                            stringResource(R.string.year_review_lightest_month_empty)
                        },
                    )
                }
                4 -> {
                    val dayName = review.mostConsistentWeekdayIso?.let {
                        DayOfWeek.of(it).getDisplayName(TextStyle.FULL, locale)
                    }
                    StatSlideBody(
                        icon = Icons.Rounded.CalendarMonth,
                        title = stringResource(R.string.year_review_weekday_title),
                        value = dayName ?: stringResource(R.string.year_summary_none),
                        caption = if (dayName != null) {
                            stringResource(R.string.year_review_weekday_caption)
                        } else {
                            stringResource(R.string.year_review_weekday_empty)
                        },
                    )
                }
                5 -> MoodTrendSlideBody(
                    year = review.year,
                    monthlyTrend = review.monthlyMoodTrend,
                    locale = locale,
                    isDark = accents.isDark,
                )
                6 -> StatSlideBody(
                    icon = Icons.Rounded.MarkEmailRead,
                    title = stringResource(R.string.year_review_letters_title),
                    value = pluralStringResource(
                        R.plurals.year_review_letters_value,
                        review.lettersOpenedCount,
                        review.lettersOpenedCount,
                    ),
                    caption = stringResource(R.string.year_review_letters_caption, review.year),
                )
                7 -> StatSlideBody(
                    icon = Icons.Rounded.Security,
                    title = stringResource(R.string.year_review_backups_title),
                    value = pluralStringResource(
                        R.plurals.year_review_backups_value,
                        review.backupsMadeCount,
                        review.backupsMadeCount,
                    ),
                    caption = stringResource(R.string.year_review_backups_caption, review.year),
                )
                else -> ClosingSlideBody(onOpenShareCard = onOpenShareCard)
            }
        }
    }
}

@Composable
private fun StatSlideBody(
    icon: ImageVector,
    title: String,
    value: String,
    caption: String,
) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
    }
    Spacer(modifier = Modifier.height(18.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = value,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = caption,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MoodTrendSlideBody(
    year: Int,
    monthlyTrend: List<Double?>,
    locale: Locale,
    isDark: Boolean,
) {
    val hasAny = monthlyTrend.any { it != null }
    Text(
        text = stringResource(R.string.year_review_trend_title, year),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(16.dp))
    if (!hasAny) {
        Text(
            text = stringResource(R.string.year_review_trend_empty, year),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        return
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val cd = stringResource(R.string.year_review_trend_cd, year)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = cd }
            .testTag("year_review_trend_canvas"),
    ) {
        val padX = 12.dp.toPx()
        val padY = 16.dp.toPx()
        val w = (size.width - padX * 2f).coerceAtLeast(1f)
        val h = (size.height - padY * 2f).coerceAtLeast(1f)

        // Subtle horizontal guide lines for mood levels 1, 3, 5
        for (level in listOf(1f, 3f, 5f)) {
            val y = padY + (5f - level) / 4f * h
            drawLine(
                color = guideColor.copy(alpha = 0.5f),
                start = Offset(padX, y),
                end = Offset(size.width - padX, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val path = Path()
        var started = false
        val points = ArrayList<Pair<Offset, Double>>(12)
        for (idx in 0 until 12) {
            val value = monthlyTrend.getOrNull(idx) ?: continue
            val x = padX + (idx / 11f) * w
            val y = padY + ((5.0 - value.coerceIn(1.0, 5.0)) / 4.0).toFloat() * h
            val pt = Offset(x, y)
            points.add(pt to value)
            if (!started) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
        }
        if (points.size >= 2) {
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        for ((pt, value) in points) {
            drawCircle(
                color = YearPixelPalette.colorFor(value, false, isDark),
                radius = 5.dp.toPx(),
                center = pt,
            )
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = Month.JANUARY.getDisplayName(TextStyle.SHORT, locale),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = Month.JUNE.getDisplayName(TextStyle.SHORT, locale),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = Month.DECEMBER.getDisplayName(TextStyle.SHORT, locale),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = stringResource(R.string.year_review_trend_caption),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ClosingSlideBody(
    onOpenShareCard: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(28.dp),
        )
    }
    Spacer(modifier = Modifier.height(18.dp))
    Text(
        text = stringResource(R.string.year_review_closing_title),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.year_review_closing_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(22.dp))
    OutlinedButton(
        onClick = onOpenShareCard,
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag("year_review_closing_share_button"),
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
