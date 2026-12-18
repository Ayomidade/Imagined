package com.ayomidade.journal.android.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.backup.BackupDestination
import com.ayomidade.journal.android.backup.BackupHealthEvaluator
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.backup.BackupReminderPolicy
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.insights.InsightsRepository
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.DayGroup
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.EntryAttachmentCounts
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.TimelineInsightsPreview
import com.ayomidade.journal.android.prompts.WritingPrompt
import com.ayomidade.journal.android.prompts.WritingPrompts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Empty(
        val pendingDraft: Draft?,
        val promptOfTheDay: WritingPrompt? = null,
    ) : HomeUiState

    data class Content(
        val dayGroups: List<DayGroup>,
        val pendingDraft: Draft?,
        val selectedEntry: JournalEntry?,
        val selectedEntryAttachments: List<Attachment>,
        val attachmentCounts: Map<Long, EntryAttachmentCounts>,
        val showBackupReminder: Boolean,
        val backupHealth: BackupHealthSnapshot = BackupHealthSnapshot(),
        val pinnedEntries: List<JournalEntry> = emptyList(),
        val onThisDayEntries: List<JournalEntry> = emptyList(),
        val promptOfTheDay: WritingPrompt? = null,
        val insightsPreview: TimelineInsightsPreview? = null,
        val showStreaks: Boolean = true,
        val today: CalendarDate = CalendarDate.today(),
    ) : HomeUiState
}

private data class HomeFeatureBundle(
    val pinnedEntries: List<JournalEntry>,
    val onThisDayEntries: List<JournalEntry>,
    val insightsPreview: TimelineInsightsPreview?,
    val backupDestinations: List<BackupDestination>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
    private val settingsRepository: SettingsRepository,
    private val insightsRepository: InsightsRepository,
    private val backupDestinationRepository: BackupDestinationRepository? = null,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val todayProvider: () -> CalendarDate = CalendarDate::today,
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

    private val onThisDayFlow = settingsRepository.settings
        .map { it.showOnThisDay }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) repository.observeOnThisDay(todayProvider()) else flowOf(emptyList())
        }

    private val insightsPreviewFlow = combine(
        insightsRepository.observeRevision(),
        settingsRepository.settings.map { it.weekStart }.distinctUntilChanged(),
    ) { revision, weekStart ->
        revision to weekStart
    }.mapLatest { (revision, weekStart) ->
        if (revision.entryCount == 0) {
            null
        } else {
            insightsRepository.loadTimelinePreview(today = todayProvider(), weekStart = weekStart)
        }
    }

    private val backupDestinationsFlow = backupDestinationRepository?.observeAll() ?: flowOf(emptyList())

    private val featureTupleFlow = combine(
        repository.observePinnedEntries(),
        onThisDayFlow,
        insightsPreviewFlow,
        backupDestinationsFlow,
    ) { pinned, onThisDay, preview, destinations ->
        HomeFeatureBundle(
            pinnedEntries = pinned,
            onThisDayEntries = onThisDay,
            insightsPreview = preview,
            backupDestinations = destinations,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeEntries(),
        settingsRepository.settings,
        selectedEntryId,
        mediaTupleFlow,
        featureTupleFlow,
    ) { entries, settings, selectedId, (visibleDraft, counts, selectedAttachments), features ->
        val today = todayProvider()
        val prompt = if (settings.showPromptOfTheDay) WritingPrompts.promptOfTheDay(today) else null
        if (entries.isEmpty()) {
            HomeUiState.Empty(
                pendingDraft = visibleDraft,
                promptOfTheDay = prompt,
            )
        } else {
            val groups = entries
                .groupBy { it.entryDate }
                .entries
                .sortedByDescending { it.key }
                .map { (date, dayEntries) -> DayGroup(date = date, entries = dayEntries) }
            val selected = selectedId?.let { id -> entries.firstOrNull { it.id == id } }
            val now = clockMillis()
            val backupHealth = BackupHealthEvaluator.evaluate(
                destinations = features.backupDestinations,
                lastManualBackupAt = settings.lastBackupAt,
                nowMillis = now,
            )
            val showReminder = BackupReminderPolicy.shouldShowForHealth(
                currentEntryCount = entries.size,
                health = backupHealth,
                dismissedUntilMillis = settings.backupReminderDismissedUntil,
                nowMillis = now,
            )
            HomeUiState.Content(
                dayGroups = groups,
                pendingDraft = visibleDraft,
                selectedEntry = selected,
                selectedEntryAttachments = if (selected != null) selectedAttachments else emptyList(),
                attachmentCounts = counts,
                showBackupReminder = showReminder,
                backupHealth = backupHealth,
                pinnedEntries = features.pinnedEntries,
                onThisDayEntries = if (settings.showOnThisDay) features.onThisDayEntries else emptyList(),
                promptOfTheDay = prompt,
                insightsPreview = features.insightsPreview,
                showStreaks = settings.showStreaks,
                today = today,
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
            insightsRepository: InsightsRepository,
            backupDestinationRepository: BackupDestinationRepository? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    repository = repository,
                    attachmentRepository = attachmentRepository,
                    settingsRepository = settingsRepository,
                    insightsRepository = insightsRepository,
                    backupDestinationRepository = backupDestinationRepository,
                )
            }
        }
    }
}
