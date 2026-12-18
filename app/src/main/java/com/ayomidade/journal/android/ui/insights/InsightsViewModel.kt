package com.ayomidade.journal.android.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.InsightsData
import com.ayomidade.journal.android.model.MoodTrendRange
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

sealed interface InsightsUiState {
    data object Loading : InsightsUiState
    data class Content(
        val data: InsightsData,
        val showStreaks: Boolean,
    ) : InsightsUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    private val insightsRepository: InsightsRepository,
    settingsRepository: SettingsRepository,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) : ViewModel() {

    private val _selectedRange = MutableStateFlow(MoodTrendRange.LAST_30_DAYS)
    val selectedRange: StateFlow<MoodTrendRange> = _selectedRange.asStateFlow()

    private val prefsFlow = settingsRepository.settings
        .map { it.weekStart to it.showStreaks }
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

    fun selectRange(range: MoodTrendRange) {
        _selectedRange.value = range
    }

    class Factory(
        private val insightsRepository: InsightsRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return InsightsViewModel(insightsRepository, settingsRepository) as T
        }
    }
}
