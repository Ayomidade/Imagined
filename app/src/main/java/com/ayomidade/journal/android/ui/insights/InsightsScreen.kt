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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.model.InsightsData
import com.ayomidade.journal.android.model.MoodTrendRange
import com.ayomidade.journal.android.model.StreakSummary
import com.ayomidade.journal.android.model.TagWithCount
import com.ayomidade.journal.android.ui.components.VeloraEmptyState
import com.ayomidade.journal.android.ui.components.VeloraIllustrationKind
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel,
    isWideLayout: Boolean,
    onBack: () -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenDay: (com.ayomidade.journal.android.model.CalendarDate) -> Unit = {},
    onOpenYearReview: (Int) -> Unit = {},
    onOpenShareCard: (Int) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedRange by viewModel.selectedRange.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val patternsState by viewModel.patternsState.collectAsStateWithLifecycle()
    val yearState by viewModel.yearState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.insights_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("insights_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                Tab(
                    selected = selectedTab == InsightsTab.OVERVIEW,
                    onClick = { viewModel.selectTab(InsightsTab.OVERVIEW) },
                    text = { Text(stringResource(R.string.insights_tab_overview)) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("insights_tab_overview"),
                )
                Tab(
                    selected = selectedTab == InsightsTab.PATTERNS,
                    onClick = { viewModel.selectTab(InsightsTab.PATTERNS) },
                    text = { Text(stringResource(R.string.insights_tab_patterns)) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("insights_tab_patterns"),
                )
                Tab(
                    selected = selectedTab == InsightsTab.YEAR,
                    onClick = { viewModel.selectTab(InsightsTab.YEAR) },
                    text = { Text(stringResource(R.string.insights_tab_year)) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("insights_tab_year"),
                )
            }
            when (selectedTab) {
                InsightsTab.OVERVIEW -> {
                    when (val current = state) {
                        InsightsUiState.Loading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.testTag("insights_loading"))
                            }
                        }
                        is InsightsUiState.Content -> {
                            if (current.data.allTimeCount == 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    VeloraEmptyState(
                                        illustration = VeloraIllustrationKind.EMPTY_JOURNAL,
                                        title = stringResource(R.string.insights_empty),
                                        illustrationSize = 160.dp,
                                        titleTestTag = "insights_empty_text",
                                    )
                                }
                            } else {
                                InsightsContentBody(
                                    data = current.data,
                                    showStreaks = current.showStreaks,
                                    selectedRange = selectedRange,
                                    isWideLayout = isWideLayout,
                                    onSelectRange = viewModel::selectRange,
                                    onTagClick = onTagClick,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
                InsightsTab.PATTERNS -> {
                    PatternsTabContent(
                        isLoading = patternsState.isLoading,
                        patternsEnabled = patternsState.patternsEnabled,
                        hiddenTypes = patternsState.hiddenTypes,
                        report = patternsState.report,
                        isWideLayout = isWideLayout,
                        onEnablePatterns = { viewModel.setPatternsEnabled(true) },
                        onHidePatternType = { viewModel.setPatternTypeHidden(it, true) },
                        onShowPatternType = { viewModel.setPatternTypeHidden(it, false) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                InsightsTab.YEAR -> {
                    YearTabContent(
                        state = yearState,
                        isWideLayout = isWideLayout,
                        onSelectYear = viewModel::selectYear,
                        onOpenDay = onOpenDay,
                        onOpenYearReview = onOpenYearReview,
                        onOpenShareCard = onOpenShareCard,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun InsightsContentBody(
    data: InsightsData,
    showStreaks: Boolean,
    selectedRange: MoodTrendRange,
    isWideLayout: Boolean,
    onSelectRange: (MoodTrendRange) -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cards: List<Pair<String, @Composable () -> Unit>> = buildList {
        if (showStreaks) {
            add("streaks" to { StreakCard(streaks = data.streaks) })
        }
        add("activity" to { ActivityCard(data = data) })
        add(
            "mood_trend" to {
                InsightsCard(
                    title = stringResource(R.string.insights_mood_trend_title),
                    testTag = "insights_mood_trend_card",
                ) {
                    MoodRangeSelector(
                        selected = selectedRange,
                        onSelect = onSelectRange,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    MoodTrendChart(
                        points = data.trendFor(selectedRange),
                        range = selectedRange,
                    )
                }
            },
        )
        add(
            "mood_dist" to {
                InsightsCard(
                    title = stringResource(R.string.insights_mood_dist_title),
                    testTag = "insights_mood_dist_card",
                ) {
                    MoodDistributionChart(moodCounts = data.moodCounts)
                }
            },
        )
        add(
            "weekday" to {
                InsightsCard(
                    title = stringResource(R.string.insights_weekday_title),
                    testTag = "insights_weekday_card",
                ) {
                    WeekdayBarChart(weekdayCounts = data.weekdayCounts)
                }
            },
        )
        add(
            "top_tags" to {
                TopTagsCard(
                    tags = data.topTags,
                    onTagClick = onTagClick,
                )
            },
        )
    }

    LazyColumn(
        modifier = modifier.testTag("insights_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isWideLayout) {
            val rows = cards.chunked(2)
            for (pair in rows) {
                val rowKey = pair.joinToString("_") { it.first }
                item(key = rowKey) {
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                    ) {
                        content()
                    }
                }
            }
        }
        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun InsightsCard(
    title: String,
    testTag: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreakCard(streaks: StreakSummary) {
    InsightsCard(
        title = stringResource(R.string.insights_streak_title),
        testTag = "insights_streak_card",
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (streaks.current > 0) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = pluralStringResource(
                            R.plurals.insights_days_count,
                            streaks.current,
                            streaks.current,
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("insights_streak_current"),
                    )
                }
                Text(
                    text = stringResource(R.string.insights_streak_current_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                Text(
                    text = pluralStringResource(
                        R.plurals.insights_days_count,
                        streaks.longest,
                        streaks.longest,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("insights_streak_longest"),
                )
                Text(
                    text = stringResource(R.string.insights_streak_longest_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (streaks.current == 0 && streaks.longest > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.insights_streak_lost),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("insights_streak_lost_message"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityCard(data: InsightsData) {
    val activeLanguage = com.ayomidade.journal.android.ui.theme.LocalAppLanguage.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val formatter = remember(activeLanguage, context) {
        NumberFormat.getIntegerInstance(
            com.ayomidade.journal.android.i18n.LanguageManager.resolveFormattingLocale(activeLanguage, context),
        )
    }
    InsightsCard(
        title = stringResource(R.string.insights_activity_title),
        testTag = "insights_activity_card",
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatBlock(
                value = formatter.format(data.thisWeekCount),
                label = stringResource(R.string.insights_this_week),
            )
            StatBlock(
                value = formatter.format(data.thisMonthCount),
                label = stringResource(R.string.insights_this_month),
            )
            StatBlock(
                value = formatter.format(data.allTimeCount),
                label = stringResource(R.string.insights_all_time),
            )
            StatBlock(
                value = formatter.format(data.totalWords),
                label = stringResource(R.string.insights_total_words),
            )
        }
    }
}

@Composable
private fun StatBlock(value: String, label: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopTagsCard(
    tags: List<TagWithCount>,
    onTagClick: (String) -> Unit,
) {
    InsightsCard(
        title = stringResource(R.string.insights_top_tags_title),
        testTag = "insights_top_tags_card",
    ) {
        if (tags.isEmpty()) {
            Text(
                text = stringResource(R.string.insights_top_tags_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (tag in tags) {
                    AssistChip(
                        onClick = { onTagClick(tag.name) },
                        label = { Text("${tag.name} (${tag.entryCount})") },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("insights_tag_${tag.normalizedName}"),
                    )
                }
            }
        }
    }
}
