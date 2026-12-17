package com.ayomidade.journal.android.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.backup.BackupReminderPolicy
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.DayGroup
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Empty(val pendingDraft: Draft?) : HomeUiState
    data class Content(
        val dayGroups: List<DayGroup>,
        val pendingDraft: Draft?,
        val selectedEntry: JournalEntry?,
        val selectedEntryAttachments: List<Attachment>,
        val attachmentCounts: Map<Long, EntryAttachmentCounts>,
        val showBackupReminder: Boolean,
    ) : HomeUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
    private val settingsRepository: SettingsRepository,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val selectedEntryId = MutableStateFlow<Long?>(null)

    private val visibleDraftFlow = repository.observeLatestDraft().flatMapLatest { draft ->
        if (draft == null) {
            flowOf(null)
        } else {
            attachmentRepository.observeActiveCountForDraft(draft.key).map { count ->
                draft.takeIf { it.hasMeaningfulContent || count > 0 }
            }
        }
    }

    private val selectedAttachmentsFlow = selectedEntryId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else attachmentRepository.observeActiveForEntry(id)
    }

    private val mediaTupleFlow = combine(
        visibleDraftFlow,
        attachmentRepository.observeEntryAttachmentCounts(),
        selectedAttachmentsFlow,
    ) { draft, counts, selectedAttachments ->
        Triple(draft, counts, selectedAttachments)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeEntries(),
        settingsRepository.settings,
        selectedEntryId,
        mediaTupleFlow,
    ) { entries, settings, selectedId, (visibleDraft, counts, selectedAttachments) ->
        if (entries.isEmpty()) {
            HomeUiState.Empty(pendingDraft = visibleDraft)
        } else {
            val groups = entries
                .groupBy { it.entryDate }
                .entries
                .sortedByDescending { it.key }
                .map { (date, dayEntries) -> DayGroup(date = date, entries = dayEntries) }
            val selected = selectedId?.let { id -> entries.firstOrNull { it.id == id } }
            val showReminder = BackupReminderPolicy.shouldShowReminder(
                currentEntryCount = entries.size,
                lastBackupAt = settings.lastBackupAt,
                lastBackupEntryCount = settings.lastBackupEntryCount,
                dismissedUntilMillis = settings.backupReminderDismissedUntil,
                nowMillis = clockMillis(),
            )
            HomeUiState.Content(
                dayGroups = groups,
                pendingDraft = visibleDraft,
                selectedEntry = selected,
                selectedEntryAttachments = if (selected != null) selectedAttachments else emptyList(),
                attachmentCounts = counts,
                showBackupReminder = showReminder,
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

    fun dismissBackupReminder() {
        viewModelScope.launch {
            settingsRepository.dismissBackupReminderUntil(
                BackupReminderPolicy.dismissUntilMillis(clockMillis()),
            )
        }
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            attachmentRepository: AttachmentRepository,
            settingsRepository: SettingsRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repository, attachmentRepository, settingsRepository) }
        }
    }
}
