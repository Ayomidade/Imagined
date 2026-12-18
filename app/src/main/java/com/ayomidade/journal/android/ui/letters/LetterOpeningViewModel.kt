package com.ayomidade.journal.android.ui.letters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.letters.ElapsedSpan
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LetterOpeningStage {
    LOADING,
    NOT_FOUND,
    MOOD_CHECK,
    REVEAL,
}

data class LetterOpeningUiState(
    val stage: LetterOpeningStage = LetterOpeningStage.LOADING,
    val entry: JournalEntry? = null,
    val attachments: List<Attachment> = emptyList(),
    val selectedMoodNow: Mood = Mood.STEADY,
    val elapsedSpan: ElapsedSpan? = null,
    val isOpening: Boolean = false,
)

class LetterOpeningViewModel(
    private val entryId: Long,
    private val openedEarly: Boolean,
    private val repository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
    private val settingsRepository: SettingsRepository,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LetterOpeningUiState())
    val uiState: StateFlow<LetterOpeningUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            attachmentRepository.observeActiveForEntry(entryId).collect { list ->
                _uiState.update { it.copy(attachments = list) }
            }
        }
        viewModelScope.launch {
            val now = clockMillis()
            settingsRepository.updateLetterHighWaterMark(now)
            val settings = settingsRepository.settings.first()
            val effectiveToday = LetterStatusEvaluator.effectiveDate(
                nowUtcMillis = now,
                highWaterMarkUtcMillis = settings.letterHighWaterMarkUtcMillis,
            )
            val loaded = repository.getEntry(entryId)
            if (loaded == null) {
                _uiState.update { it.copy(stage = LetterOpeningStage.NOT_FOUND) }
                return@launch
            }
            val elapsed = LetterStatusEvaluator.elapsedSince(loaded.entryDate, effectiveToday)
            val stage = if (loaded.openedAt != null) {
                LetterOpeningStage.REVEAL
            } else {
                LetterOpeningStage.MOOD_CHECK
            }
            _uiState.update {
                it.copy(
                    stage = stage,
                    entry = loaded,
                    selectedMoodNow = loaded.moodNow ?: Mood.STEADY,
                    elapsedSpan = elapsed,
                )
            }
        }
    }

    fun selectMoodNow(mood: Mood) {
        _uiState.update { it.copy(selectedMoodNow = mood) }
    }

    fun confirmOpen(includeMood: Boolean) {
        val current = _uiState.value
        if (current.isOpening || current.stage != LetterOpeningStage.MOOD_CHECK) return
        _uiState.update { it.copy(isOpening = true) }
        viewModelScope.launch {
            val moodToSave = if (includeMood) current.selectedMoodNow else null
            val now = clockMillis()
            val ok = repository.openLetter(
                entryId = entryId,
                moodNow = moodToSave,
                openedEarly = openedEarly,
                openedAtMillis = now,
            )
            if (!ok) {
                val existing = repository.getEntry(entryId)
                if (existing != null && existing.openedAt != null) {
                    _uiState.update {
                        it.copy(
                            isOpening = false,
                            entry = existing,
                            stage = LetterOpeningStage.REVEAL,
                        )
                    }
                } else {
                    _uiState.update { it.copy(isOpening = false, stage = LetterOpeningStage.NOT_FOUND) }
                }
                return@launch
            }
            val updated = repository.getEntry(entryId)
            val settings = settingsRepository.settings.first()
            val effectiveToday = LetterStatusEvaluator.effectiveDate(
                nowUtcMillis = now,
                highWaterMarkUtcMillis = settings.letterHighWaterMarkUtcMillis,
            )
            val elapsed = updated?.let { LetterStatusEvaluator.elapsedSince(it.entryDate, effectiveToday) }
            _uiState.update {
                it.copy(
                    isOpening = false,
                    entry = updated,
                    elapsedSpan = elapsed,
                    stage = if (updated != null) LetterOpeningStage.REVEAL else LetterOpeningStage.NOT_FOUND,
                )
            }
        }
    }

    companion object {
        fun factory(
            entryId: Long,
            openedEarly: Boolean,
            repository: JournalRepository,
            attachmentRepository: AttachmentRepository,
            settingsRepository: SettingsRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LetterOpeningViewModel(
                    entryId = entryId,
                    openedEarly = openedEarly,
                    repository = repository,
                    attachmentRepository = attachmentRepository,
                    settingsRepository = settingsRepository,
                )
            }
        }
    }
}
