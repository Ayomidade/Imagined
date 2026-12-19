package com.ayomidade.journal.android.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.year.YearInPixelsData
import com.ayomidade.journal.android.year.YearRecapRepository
import com.ayomidade.journal.android.year.YearReviewData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

sealed interface YearInPixelsUiState {
    data object Loading : YearInPixelsUiState
    data class Content(val data: YearInPixelsData) : YearInPixelsUiState
}

sealed interface YearReviewUiState {
    data object Loading : YearReviewUiState
    data class Content(val data: YearReviewData) : YearReviewUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class YearReviewViewModel(
    private val repository: YearRecapRepository,
    val year: Int,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) : ViewModel() {

    val uiState: StateFlow<YearReviewUiState> = repository.observeRevision()
        .mapLatest {
            val review = repository.loadYearReview(year = year, today = todayProvider())
            YearReviewUiState.Content(review) as YearReviewUiState
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = YearReviewUiState.Loading,
        )

    class Factory(
        private val repository: YearRecapRepository,
        private val year: Int,
        private val todayProvider: () -> CalendarDate = CalendarDate::today,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return YearReviewViewModel(
                repository = repository,
                year = year,
                todayProvider = todayProvider,
            ) as T
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class YearPixelsController(
    private val repository: YearRecapRepository,
    scope: kotlinx.coroutines.CoroutineScope,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
    initialYear: Int? = null,
) {
    private val _selectedYear = MutableStateFlow(initialYear ?: todayProvider().year)
    val selectedYear: StateFlow<Int> = _selectedYear.asStateFlow()

    val uiState: StateFlow<YearInPixelsUiState> = combine(
        repository.observeRevision(),
        _selectedYear,
    ) { _, year -> year }
        .mapLatest { year ->
            val data = repository.loadYearInPixels(year = year, today = todayProvider())
            YearInPixelsUiState.Content(data) as YearInPixelsUiState
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = YearInPixelsUiState.Loading,
        )

    fun selectYear(year: Int) {
        _selectedYear.value = year
    }
}
