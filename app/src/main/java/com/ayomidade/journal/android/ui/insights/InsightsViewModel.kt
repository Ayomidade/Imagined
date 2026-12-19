package com.ayomidade.journal.android.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsData
import com.ayomidade.journal.android.model.MoodTrendRange
import com.ayomidade.journal.android.model.WeekStart
import com.ayomidade.journal.android.patterns.PatternType
import com.ayomidade.journal.android.patterns.PatternsReport
import com.ayomidade.journal.android.patterns.PatternsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class InsightsTab {
    OVERVIEW,
    PATTERNS,
    YEAR,
}

sealed interface InsightsUiState {
    data object Loading : InsightsUiState
    data class Content(
        val data: InsightsData,
        val showStreaks: Boolean,
    ) : InsightsUiState
}

data class PatternsUiState(
    val isLoading: Boolean = true,
    val patternsEnabled: Boolean = true,
    val hiddenTypes: Set<PatternType> = emptySet(),
    val report: PatternsReport? = null,
)

private data class PatternsPrefs(
    val weekStart: WeekStart,
    val patternsEnabled: Boolean,
    val hiddenTypes: Set<PatternType>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    private val insightsRepository: InsightsRepository,
    private val settingsRepository: SettingsRepository,
    private val patternsRepository: PatternsRepository? = null,
    private val yearRecapRepository: com.ayomidade.journal.android.year.YearRecapRepository? = null,
    initialTab: InsightsTab = InsightsTab.OVERVIEW,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(initialTab)
    val selectedTab: StateFlow<InsightsTab> = _selectedTab.asStateFlow()

    private val yearPixelsController = yearRecapRepository?.let { repo ->
        YearPixelsController(
            repository = repo,
            scope = viewModelScope,
            todayProvider = todayProvider,
        )
    }

    val yearState: StateFlow<YearInPixelsUiState> = yearPixelsController?.uiState
        ?: MutableStateFlow(
            YearInPixelsUiState.Content(
                com.ayomidade.journal.android.year.YearRecapCalculator.buildYearInPixels(
                    year = todayProvider().year,
                    aggregates = emptyList(),
                    today = todayProvider(),
                    availableYears = emptyList(),
                ),
            ) as YearInPixelsUiState,
        ).asStateFlow()

    private val _selectedRange = MutableStateFlow(MoodTrendRange.LAST_30_DAYS)
    val selectedRange: StateFlow<MoodTrendRange> = _selectedRange.asStateFlow()

    private val prefsFlow = settingsRepository.settings
        .map { it.weekStart to it.showStreaks }
        .distinctUntilChanged()

    private val patternsPrefsFlow = settingsRepository.settings
        .map { PatternsPrefs(it.weekStart, it.patternsEnabled, it.hiddenPatternTypes) }
        .distinctUntilChanged()

    val uiState: StateFlow<InsightsUiState> = combine(
        insightsRepository.observeRevision(),
        prefsFlow,
    ) { revision, (weekStart, showStreaks) ->
        Triple(revision, weekStart, showStreaks)
    }
        .mapLatest { (revision, weekStart, showStreaks) ->
            val today = todayProvider()
            val data = if (revision.entryCount == 0) {
                InsightsData()
            } else {
                insightsRepository.loadInsights(today = today, weekStart = weekStart)
            }
            InsightsUiState.Content(data = data, showStreaks = showStreaks) as InsightsUiState
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = InsightsUiState.Loading,
        )

    val patternsState: StateFlow<PatternsUiState> = if (patternsRepository == null) {
        MutableStateFlow(PatternsUiState(isLoading = false, patternsEnabled = false)).asStateFlow()
    } else {
        combine(
            patternsRepository.observeRevision(),
            patternsPrefsFlow,
        ) { revision, prefs ->
            revision to prefs
        }
            .mapLatest { (revision, prefs) ->
                if (!prefs.patternsEnabled) {
                    PatternsUiState(
                        isLoading = false,
                        patternsEnabled = false,
                        hiddenTypes = prefs.hiddenTypes,
                        report = null,
                    )
                } else {
                    val report = patternsRepository.loadPatterns(
                        revision = revision,
                        today = todayProvider(),
                        weekStart = prefs.weekStart,
                    )
                    PatternsUiState(
                        isLoading = false,
                        patternsEnabled = true,
                        hiddenTypes = prefs.hiddenTypes,
                        report = report,
                    )
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PatternsUiState(isLoading = true),
            )
    }

    fun selectTab(tab: InsightsTab) {
        _selectedTab.value = tab
    }

    fun selectRange(range: MoodTrendRange) {
        _selectedRange.value = range
    }

    fun setPatternsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPatternsEnabled(enabled)
        }
    }

    fun setPatternTypeHidden(type: PatternType, hidden: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPatternTypeHidden(type, hidden)
        }
    }

    fun selectYear(year: Int) {
        yearPixelsController?.selectYear(year)
    }

    class Factory(
        private val insightsRepository: InsightsRepository,
        private val settingsRepository: SettingsRepository,
        private val patternsRepository: PatternsRepository? = null,
        private val yearRecapRepository: com.ayomidade.journal.android.year.YearRecapRepository? = null,
        private val initialTab: InsightsTab = InsightsTab.OVERVIEW,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return InsightsViewModel(
                insightsRepository = insightsRepository,
                settingsRepository = settingsRepository,
                patternsRepository = patternsRepository,
                yearRecapRepository = yearRecapRepository,
                initialTab = initialTab,
            ) as T
        }
    }
}
