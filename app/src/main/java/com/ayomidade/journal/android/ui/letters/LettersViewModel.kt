package com.ayomidade.journal.android.ui.letters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.letters.LetterItem
import com.ayomidade.journal.android.letters.LetterState
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LettersUiState(
    val isLoading: Boolean = true,
    val readyLetters: List<LetterItem> = emptyList(),
    val sealedLetters: List<LetterItem> = emptyList(),
    val openedLetters: List<LetterItem> = emptyList(),
    val effectiveToday: CalendarDate = CalendarDate.today(),
) {
    val isEmpty: Boolean
        get() = !isLoading && readyLetters.isEmpty() && sealedLetters.isEmpty() && openedLetters.isEmpty()
}

class LettersViewModel(
    private val repository: JournalRepository,
    private val settingsRepository: SettingsRepository,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    val uiState: StateFlow<LettersUiState> = combine(
        repository.observeLetterSummaries(),
        settingsRepository.settings,
    ) { rows, settings ->
        val nowMillis = clockMillis()
        val effectiveDate = LetterStatusEvaluator.effectiveDate(
            nowUtcMillis = nowMillis,
            highWaterMarkUtcMillis = settings.letterHighWaterMarkUtcMillis,
        )
        val items = rows.map { row ->
            val entryDate = CalendarDate.parseOrToday(row.entryDate)
            val sealedUntil = CalendarDate.parseOrNull(row.sealedUntil) ?: entryDate
            val state = LetterStatusEvaluator.stateFor(
                openedAt = row.openedAt,
                sealedUntil = CalendarDate.parseOrNull(row.sealedUntil),
                effectiveDate = effectiveDate,
            )
            LetterItem(
                id = row.id,
                uuid = row.uuid,
                entryDate = entryDate,
                sealedUntil = sealedUntil,
                sealedAt = row.sealedAt,
                openedAt = row.openedAt,
                openedEarly = row.openedEarly,
                label = row.label,
                state = state,
                daysRemaining = LetterStatusEvaluator.daysRemaining(sealedUntil, effectiveDate),
                updatedAt = row.updatedAt,
            )
        }
        LettersUiState(
            isLoading = false,
            readyLetters = items.filter { it.state == LetterState.READY },
            sealedLetters = items.filter { it.state == LetterState.SEALED },
            openedLetters = items.filter { it.state == LetterState.OPENED }.sortedByDescending { it.openedAt ?: 0L },
            effectiveToday = effectiveDate,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LettersUiState(),
    )

    init {
        viewModelScope.launch {
            settingsRepository.updateLetterHighWaterMark(clockMillis())
        }
    }

    fun postponeLetter(
        entryId: Long,
        newSealedUntil: CalendarDate,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val today = uiState.value.effectiveToday
            val ok = repository.postponeLetter(entryId, newSealedUntil, today = today)
            onResult(ok)
        }
    }

    fun deleteLetter(
        entryId: Long,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ok = repository.deleteLetter(entryId)
            onResult(ok)
        }
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            settingsRepository: SettingsRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LettersViewModel(
                    repository = repository,
                    settingsRepository = settingsRepository,
                )
            }
        }
    }
}
