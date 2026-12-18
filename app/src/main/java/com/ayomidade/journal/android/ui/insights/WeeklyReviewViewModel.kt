package com.ayomidade.journal.android.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.patterns.PatternsRepository
import com.ayomidade.journal.android.patterns.WeeklyReviewHistory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

sealed interface WeeklyReviewUiState {
    data object Loading : WeeklyReviewUiState
    data class Content(
        val history: WeeklyReviewHistory,
    ) : WeeklyReviewUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReviewViewModel(
    private val patternsRepository: PatternsRepository,
    settingsRepository: SettingsRepository,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) : ViewModel() {

    private val prefsFlow = settingsRepository.settings
        .map { it.weekStart to it.appLanguage }
        .distinctUntilChanged()

    val uiState: StateFlow<WeeklyReviewUiState> = combine(
        patternsRepository.observeRevision(),
        prefsFlow,
    ) { revision, prefs ->
        revision to prefs
    }
        .mapLatest { (revision, prefs) ->
            val (weekStart, appLanguage) = prefs
            val history = patternsRepository.loadWeeklyReviewHistory(
                revision = revision,
                today = todayProvider(),
                weekStart = weekStart,
                language = appLanguage,
            )
            WeeklyReviewUiState.Content(history) as WeeklyReviewUiState
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = WeeklyReviewUiState.Loading,
        )

    class Factory(
        private val patternsRepository: PatternsRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WeeklyReviewViewModel(patternsRepository, settingsRepository) as T
        }
    }
}
