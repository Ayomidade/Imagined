package com.ayomidade.journal.android.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.CalendarDaySummary
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.JournalYearMonth
import com.ayomidade.journal.android.model.WeekStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CalendarUiState(
    val displayedMonth: JournalYearMonth = JournalYearMonth.current(),
    val selectedDate: CalendarDate? = null,
    val selectedEntryId: Long? = null,
    val weekStart: WeekStart = WeekStart.MONDAY,
    val monthSummariesCache: Map<JournalYearMonth, Map<String, CalendarDaySummary>> = emptyMap(),
    val selectedDayEntries: List<JournalEntry> = emptyList(),
    val selectedEntry: JournalEntry? = null,
    val selectedEntryAttachments: List<Attachment> = emptyList(),
    val attachmentCounts: Map<Long, EntryAttachmentCounts> = emptyMap(),
)

/**
 * Holds calendar month selection and selected day state across rotation and tab switches.
 * Uses lazy repository providers so the encrypted database is never opened while locked,
 * and clears all transient state in [resetOnLock].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val repositoryProvider: () -> JournalRepository,
    private val attachmentRepositoryProvider: () -> AttachmentRepository,
    private val settingsRepositoryProvider: () -> SettingsRepository,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CalendarUiState(displayedMonth = todayProvider().toYearMonth()),
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private val displayedMonthFlow = MutableStateFlow(todayProvider().toYearMonth())
    private val selectedDateFlow = MutableStateFlow<CalendarDate?>(null)
    private val selectedEntryIdFlow = MutableStateFlow<Long?>(null)

    private var activeJob: Job? = null

    fun activate() {
        if (activeJob != null) return
        val repository = repositoryProvider()
        val attachmentRepository = attachmentRepositoryProvider()
        val settingsRepository = settingsRepositoryProvider()

        activeJob = viewModelScope.launch {
            launch {
                settingsRepository.settings
                    .map { it.weekStart }
                    .distinctUntilChanged()
                    .collect { weekStart ->
                        _uiState.update { it.copy(weekStart = weekStart) }
                    }
            }
            launch {
                displayedMonthFlow.flatMapLatest { month ->
                    repository.observeMonthSummaries(month).map { summaries -> month to summaries }
                }.collect { (month, summaries) ->
                    _uiState.update { current ->
                        val updatedCache = LinkedHashMap<JournalYearMonth, Map<String, CalendarDaySummary>>(
                            current.monthSummariesCache,
                        )
                        updatedCache.remove(month)
                        updatedCache[month] = summaries
                        while (updatedCache.size > MAX_CACHED_MONTHS) {
                            val oldestKey = updatedCache.keys.first()
                            updatedCache.remove(oldestKey)
                        }
                        current.copy(monthSummariesCache = updatedCache)
                    }
                }
            }
            launch {
                selectedDateFlow.flatMapLatest { date ->
                    if (date == null) flowOf(emptyList()) else repository.observeEntriesForDate(date)
                }.collect { entries ->
                    _uiState.update { current ->
                        val resolvedSelected = current.selectedEntryId?.let { id ->
                            entries.firstOrNull { it.id == id }
                        }
                        current.copy(
                            selectedDayEntries = entries,
                            selectedEntry = resolvedSelected,
                            selectedEntryId = resolvedSelected?.id,
                        )
                    }
                }
            }
            launch {
                selectedEntryIdFlow.flatMapLatest { id ->
                    if (id == null) flowOf(emptyList()) else attachmentRepository.observeActiveForEntry(id)
                }.collect { attachments ->
                    _uiState.update { it.copy(selectedEntryAttachments = attachments) }
                }
            }
            launch {
                attachmentRepository.observeEntryAttachmentCounts().collect { counts ->
                    _uiState.update { it.copy(attachmentCounts = counts) }
                }
            }
        }
    }

    fun selectMonth(month: JournalYearMonth) {
        if (displayedMonthFlow.value == month) return
        displayedMonthFlow.value = month
        _uiState.update { it.copy(displayedMonth = month) }
    }

    fun previousMonth() {
        selectMonth(displayedMonthFlow.value.plusMonths(-1))
    }

    fun nextMonth() {
        selectMonth(displayedMonthFlow.value.plusMonths(1))
    }

    fun goToToday() {
        val today = todayProvider()
        val month = today.toYearMonth()
        displayedMonthFlow.value = month
        selectedDateFlow.value = today
        selectedEntryIdFlow.value = null
        _uiState.update {
            it.copy(
                displayedMonth = month,
                selectedDate = today,
                selectedEntryId = null,
                selectedEntry = null,
                selectedEntryAttachments = emptyList(),
            )
        }
    }

    fun selectDate(date: CalendarDate) {
        val month = date.toYearMonth()
        if (displayedMonthFlow.value != month) {
            displayedMonthFlow.value = month
        }
        selectedDateFlow.value = date
        selectedEntryIdFlow.value = null
        _uiState.update {
            it.copy(
                displayedMonth = month,
                selectedDate = date,
                selectedEntryId = null,
                selectedEntry = null,
                selectedEntryAttachments = emptyList(),
            )
        }
    }

    fun selectEntry(entryId: Long?) {
        selectedEntryIdFlow.value = entryId
        _uiState.update { current ->
            val found = entryId?.let { id -> current.selectedDayEntries.firstOrNull { it.id == id } }
            current.copy(
                selectedEntryId = found?.id,
                selectedEntry = found,
                selectedEntryAttachments = if (found == null) emptyList() else current.selectedEntryAttachments,
            )
        }
    }

    fun resetOnLock() {
        activeJob?.cancel()
        activeJob = null
        val currentMonth = todayProvider().toYearMonth()
        displayedMonthFlow.value = currentMonth
        selectedDateFlow.value = null
        selectedEntryIdFlow.value = null
        _uiState.value = CalendarUiState(displayedMonth = currentMonth)
    }

    companion object {
        private const val MAX_CACHED_MONTHS = 12

        fun factory(
            repositoryProvider: () -> JournalRepository,
            attachmentRepositoryProvider: () -> AttachmentRepository,
            settingsRepositoryProvider: () -> SettingsRepository,
            todayProvider: () -> CalendarDate = CalendarDate::today,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CalendarViewModel(
                    repositoryProvider = repositoryProvider,
                    attachmentRepositoryProvider = attachmentRepositoryProvider,
                    settingsRepositoryProvider = settingsRepositoryProvider,
                    todayProvider = todayProvider,
                )
            }
        }
    }
}
