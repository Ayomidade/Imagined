package com.ayomidade.journal.android.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.DayGroup
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Empty(val pendingDraft: Draft?) : HomeUiState
    data class Content(
        val dayGroups: List<DayGroup>,
        val pendingDraft: Draft?,
        val selectedEntry: JournalEntry?,
    ) : HomeUiState
}

class HomeViewModel(
    private val repository: JournalRepository,
) : ViewModel() {

    private val selectedEntryId = MutableStateFlow<Long?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeEntries(),
        repository.observeLatestDraft(),
        selectedEntryId,
    ) { entries, draft, selectedId ->
        val visibleDraft = draft?.takeIf { it.hasMeaningfulContent }
        if (entries.isEmpty()) {
            HomeUiState.Empty(pendingDraft = visibleDraft)
        } else {
            val groups = entries
                .groupBy { it.entryDate }
                .entries
                .sortedByDescending { it.key }
                .map { (date, dayEntries) -> DayGroup(date = date, entries = dayEntries) }
            val selected = selectedId?.let { id -> entries.firstOrNull { it.id == id } }
            HomeUiState.Content(
                dayGroups = groups,
                pendingDraft = visibleDraft,
                selectedEntry = selected,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState.Loading,
    )

    fun selectEntry(entryId: Long?) {
        selectedEntryId.value = entryId
    }

    fun discardDraft(draft: Draft) {
        viewModelScope.launch {
            repository.deleteDraft(draft.entryId)
        }
    }

    companion object {
        fun factory(repository: JournalRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repository) }
        }
    }
}
