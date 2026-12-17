package com.ayomidade.journal.android.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Mood
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SaveStatus {
    IDLE,
    SAVING,
    SAVED,
    DRAFT_RESTORED,
}

data class EditorUiState(
    val isLoading: Boolean = true,
    val entryId: Long? = null,
    val title: String = "",
    val body: String = "",
    val mood: Mood = Mood.STEADY,
    val entryDate: CalendarDate = CalendarDate.today(),
    val tags: List<String> = emptyList(),
    val tagInput: String = "",
    val allKnownTags: List<String> = emptyList(),
    val saveStatus: SaveStatus = SaveStatus.IDLE,
    val isCommitting: Boolean = false,
) {
    val isEditing: Boolean get() = entryId != null
}

private data class EditorSnapshot(
    val title: String,
    val body: String,
    val mood: Mood,
    val entryDate: CalendarDate,
    val tags: List<String>,
)

class EditorViewModel(
    private val entryId: Long?,
    private val repository: JournalRepository,
    private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState(entryId = entryId))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var baseline: EditorSnapshot? = null
    private var autosaveJob: Job? = null
    private var suppressFlush: Boolean = false

    init {
        viewModelScope.launch {
            repository.observeAllTagNames().collect { known ->
                _uiState.update { it.copy(allKnownTags = known) }
            }
        }
        viewModelScope.launch {
            val existing = entryId?.let { repository.getEntry(it) }
            val draft = repository.getDraft(entryId)
            val defaultDate = CalendarDate.today()

            val base = if (existing != null) {
                EditorSnapshot(
                    title = existing.title,
                    body = existing.body,
                    mood = existing.mood,
                    entryDate = existing.entryDate,
                    tags = existing.tags,
                )
            } else {
                EditorSnapshot(
                    title = "",
                    body = "",
                    mood = Mood.STEADY,
                    entryDate = defaultDate,
                    tags = emptyList(),
                )
            }
            baseline = base

            val useDraft = draft != null && (existing != null || draft.hasMeaningfulContent)
            if (useDraft && draft != null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        title = draft.title,
                        body = draft.body,
                        mood = draft.mood,
                        entryDate = draft.entryDate,
                        tags = draft.tags,
                        saveStatus = SaveStatus.DRAFT_RESTORED,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        title = base.title,
                        body = base.body,
                        mood = base.mood,
                        entryDate = base.entryDate,
                        tags = base.tags,
                        saveStatus = SaveStatus.IDLE,
                    )
                }
            }
        }
    }

    fun onTitleChange(value: String) {
        _uiState.update { it.copy(title = value) }
        scheduleAutosave()
    }

    fun onBodyChange(value: String) {
        _uiState.update { it.copy(body = value) }
        scheduleAutosave()
    }

    fun onMoodChange(mood: Mood) {
        _uiState.update { it.copy(mood = mood) }
        scheduleAutosave()
    }

    fun onDateChange(date: CalendarDate) {
        _uiState.update { it.copy(entryDate = date) }
        scheduleAutosave()
    }

    fun onTagInputChange(value: String) {
        _uiState.update { it.copy(tagInput = value) }
    }

    fun onAddTag(raw: String) {
        val clean = JournalRepository.normalizeSingleTag(raw) ?: return
        _uiState.update { state ->
            val updated = JournalRepository.normalizeTagList(state.tags + clean)
            state.copy(tags = updated, tagInput = "")
        }
        scheduleAutosave()
    }

    fun onRemoveTag(tag: String) {
        _uiState.update { state ->
            state.copy(tags = state.tags.filterNot { it.equals(tag, ignoreCase = true) })
        }
        scheduleAutosave()
    }

    fun saveEntry(
        onSaved: (Long) -> Unit,
        onEmpty: () -> Unit,
    ) {
        val current = _uiState.value
        if (current.isLoading || current.isCommitting) return

        val pendingTag = JournalRepository.normalizeSingleTag(current.tagInput)
        val mergedTags = JournalRepository.normalizeTagList(
            if (pendingTag != null) current.tags + pendingTag else current.tags,
        )

        if (current.title.isBlank() && current.body.isBlank()) {
            onEmpty()
            return
        }

        autosaveJob?.cancel()
        suppressFlush = true
        _uiState.update { it.copy(isCommitting = true, tags = mergedTags, tagInput = "") }

        viewModelScope.launch {
            val savedId = if (current.entryId == null) {
                repository.createEntry(
                    title = current.title,
                    body = current.body,
                    mood = current.mood,
                    entryDate = current.entryDate,
                    tags = mergedTags,
                )
            } else {
                repository.updateEntry(
                    entryId = current.entryId,
                    title = current.title,
                    body = current.body,
                    mood = current.mood,
                    entryDate = current.entryDate,
                    tags = mergedTags,
                )
                current.entryId
            }
            _uiState.update { it.copy(isCommitting = false, saveStatus = SaveStatus.SAVED) }
            onSaved(savedId)
        }
    }

    fun markDeletedExternally() {
        autosaveJob?.cancel()
        suppressFlush = true
    }

    /**
     * Immediately flushes any dirty draft onto the application coroutine scope so leaving the
     * screen or locking the app on background never loses recent typing.
     * Returns true if a non-empty draft was queued to save.
     */
    fun flushDraftOnLeave(): Boolean {
        autosaveJob?.cancel()
        val state = _uiState.value
        if (suppressFlush || state.isLoading || state.isCommitting) return false

        val snapshot = state.toSnapshot()
        val base = baseline ?: return false
        val isDirty = snapshot != base
        val hasContent = snapshot.title.isNotBlank() ||
            snapshot.body.isNotBlank() ||
            snapshot.tags.isNotEmpty()

        return if (isDirty && (state.entryId != null || hasContent)) {
            applicationScope.launch {
                repository.saveDraft(
                    entryId = state.entryId,
                    title = snapshot.title,
                    body = snapshot.body,
                    mood = snapshot.mood,
                    entryDate = snapshot.entryDate,
                    tags = snapshot.tags,
                )
            }
            true
        } else if (!isDirty || (state.entryId == null && !hasContent)) {
            applicationScope.launch {
                repository.deleteDraft(state.entryId)
            }
            false
        } else {
            false
        }
    }

    override fun onCleared() {
        flushDraftOnLeave()
        super.onCleared()
    }

    private fun scheduleAutosave() {
        val state = _uiState.value
        if (state.isLoading || suppressFlush) return
        val base = baseline ?: return
        val snapshot = state.toSnapshot()

        autosaveJob?.cancel()
        val isDirty = snapshot != base
        if (!isDirty) {
            _uiState.update { it.copy(saveStatus = SaveStatus.IDLE) }
            autosaveJob = viewModelScope.launch {
                repository.deleteDraft(state.entryId)
            }
            return
        }

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            val latest = _uiState.value
            if (suppressFlush) return@launch
            val latestSnap = latest.toSnapshot()
            val hasContent = latestSnap.title.isNotBlank() ||
                latestSnap.body.isNotBlank() ||
                latestSnap.tags.isNotEmpty()
            if (latestSnap != base && (latest.entryId != null || hasContent)) {
                repository.saveDraft(
                    entryId = latest.entryId,
                    title = latestSnap.title,
                    body = latestSnap.body,
                    mood = latestSnap.mood,
                    entryDate = latestSnap.entryDate,
                    tags = latestSnap.tags,
                )
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            } else {
                repository.deleteDraft(latest.entryId)
                _uiState.update { it.copy(saveStatus = SaveStatus.IDLE) }
            }
        }
    }

    private fun EditorUiState.toSnapshot(): EditorSnapshot {
        val pendingTag = JournalRepository.normalizeSingleTag(tagInput)
        val mergedTags = JournalRepository.normalizeTagList(
            if (pendingTag != null) tags + pendingTag else tags,
        )
        return EditorSnapshot(
            title = title,
            body = body,
            mood = mood,
            entryDate = entryDate,
            tags = mergedTags,
        )
    }

    companion object {
        private const val AUTOSAVE_DEBOUNCE_MS = 1_800L

        fun factory(
            entryId: Long?,
            repository: JournalRepository,
            applicationScope: CoroutineScope,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { EditorViewModel(entryId, repository, applicationScope) }
        }
    }
}
