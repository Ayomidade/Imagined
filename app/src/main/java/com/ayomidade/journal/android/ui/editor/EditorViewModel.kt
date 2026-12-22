package com.ayomidade.journal.android.ui.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.TemplateRepository
import com.ayomidade.journal.android.media.MediaException
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
import com.ayomidade.journal.android.model.JournalTemplate
import com.ayomidade.journal.android.model.Mood
import com.ayomidade.journal.android.prompts.WritingPrompts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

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
    val attachments: List<Attachment> = emptyList(),
    val isProcessingMedia: Boolean = false,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val templates: List<JournalTemplate> = emptyList(),
) {
    val isEditing: Boolean get() = entryId != null
    val hasUnsavedDraftAttachments: Boolean get() = attachments.any { it.draftKey != null }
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
    private val initialDate: CalendarDate? = null,
    private val initialPrompt: String? = null,
    private val repository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
    private val mediaStore: MediaStore,
    private val applicationScope: CoroutineScope,
    private val templateRepository: TemplateRepository? = null,
    private val isVaultEntry: Boolean = false,
) : ViewModel() {

    internal val isVaultNew: Boolean = isVaultEntry && entryId == null

    private val _uiState = MutableStateFlow(
        EditorUiState(
            entryId = entryId,
            entryDate = initialDate ?: CalendarDate.today(),
            isHidden = isVaultEntry,
        ),
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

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
            attachmentRepository.observeActiveForEditor(entryId, isVaultNew = isVaultNew).collect { list ->
                _uiState.update { it.copy(attachments = list) }
            }
        }
        if (templateRepository != null) {
            viewModelScope.launch {
                templateRepository.observeTemplates().collect { list ->
                    _uiState.update { it.copy(templates = list) }
                }
            }
        }
        if (entryId != null) {
            viewModelScope.launch {
                repository.observeEntry(entryId).collect { entry ->
                    _uiState.update {
                        it.copy(
                            isPinned = entry?.isPinned == true,
                            isHidden = entry?.hidden ?: it.isHidden,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            val existing = entryId?.let { repository.getEntry(it) }
            val draft = repository.getDraft(entryId, isVaultNew = isVaultNew)
            val draftAttachmentCount = attachmentRepository
                .observeActiveCountForDraft(Draft.keyFor(entryId, isVault = isVaultNew))
                .first()
            val defaultDate = initialDate ?: CalendarDate.today()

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
            val useDraft = draft != null && (existing != null || draft.hasMeaningfulContent || draftAttachmentCount > 0)
            if (useDraft && draft != null) {
                baseline = base
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        title = draft.title,
                        body = draft.body,
                        mood = draft.mood,
                        entryDate = draft.entryDate,
                        tags = draft.tags,
                        isPinned = existing?.isPinned == true,
                        isHidden = existing?.hidden ?: isVaultEntry,
                        saveStatus = SaveStatus.DRAFT_RESTORED,
                    )
                }
            } else {
                val prefilledBody = if (entryId == null && !initialPrompt.isNullOrBlank()) {
                    WritingPrompts.insertPrompt("", initialPrompt)
                } else {
                    base.body
                }
                baseline = base.copy(body = prefilledBody)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        title = base.title,
                        body = prefilledBody,
                        mood = base.mood,
                        entryDate = base.entryDate,
                        tags = base.tags,
                        isPinned = existing?.isPinned == true,
                        isHidden = existing?.hidden ?: isVaultEntry,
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

    fun insertPrompt(promptText: String) {
        _uiState.update { state ->
            state.copy(body = WritingPrompts.insertPrompt(state.body, promptText))
        }
        scheduleAutosave()
    }

    fun insertTemplate(templateBody: String) {
        _uiState.update { state ->
            state.copy(body = WritingPrompts.insertTemplate(state.body, templateBody))
        }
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

        if (current.title.isBlank() && current.body.isBlank() && current.attachments.isEmpty()) {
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
                    hidden = isVaultEntry,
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

    fun onPhotosSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingMedia = true) }
            try {
                val result = attachmentRepository.addPhotosFromUris(entryId, uris, isVaultNew = isVaultNew)
                if (result.addedCount > 0) {
                    persistDraftImmediately()
                }
                when {
                    result.limitReached -> _messages.tryEmit(R.string.media_limit_reached)
                    result.skippedUnreadable > 0 -> _messages.tryEmit(
                        if (result.addedCount == 0 && uris.size == 1) {
                            R.string.media_unreadable_photo
                        } else {
                            R.string.media_some_photos_skipped
                        },
                    )
                }
            } catch (e: MediaException) {
                _messages.tryEmit(mapMediaError(e))
            } catch (_: Exception) {
                _messages.tryEmit(R.string.media_unreadable_photo)
            } finally {
                _uiState.update { it.copy(isProcessingMedia = false) }
            }
        }
    }

    fun onCameraPhotoCaptured(tempFile: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingMedia = true) }
            try {
                attachmentRepository.addPhotoFromCameraFile(entryId, tempFile, isVaultNew = isVaultNew)
                persistDraftImmediately()
            } catch (e: MediaException) {
                _messages.tryEmit(mapMediaError(e))
            } catch (_: Exception) {
                _messages.tryEmit(R.string.media_camera_error)
            } finally {
                _uiState.update { it.copy(isProcessingMedia = false) }
            }
        }
    }

    fun onCameraPhotoCancelled(tempFile: File) {
        applicationScope.launch(Dispatchers.IO) {
            mediaStore.overwriteAndDelete(tempFile)
        }
    }

    fun onVoiceNoteRecorded(
        tempFile: File,
        durationMs: Long,
        wasInterrupted: Boolean,
        reachedLimit: Boolean,
        lowSpaceStopped: Boolean = false,
    ) {
        applicationScope.launch {
            _uiState.update { it.copy(isProcessingMedia = true) }
            try {
                attachmentRepository.addVoiceNoteFromTempFile(entryId, tempFile, durationMs, isVaultNew = isVaultNew)
                persistDraftImmediately()
                when {
                    lowSpaceStopped -> _messages.tryEmit(R.string.media_recorder_saved_low_space)
                    reachedLimit -> _messages.tryEmit(R.string.media_recorder_saved_limit)
                    wasInterrupted -> _messages.tryEmit(R.string.media_recorder_saved_interrupted)
                }
            } catch (e: MediaException) {
                _messages.tryEmit(mapMediaError(e))
            } catch (_: Exception) {
                _messages.tryEmit(R.string.media_recorder_error)
            } finally {
                _uiState.update { it.copy(isProcessingMedia = false) }
            }
        }
    }

    private suspend fun persistDraftImmediately() {
        val state = _uiState.value
        val snapshot = state.toSnapshot()
        repository.saveDraft(
            entryId = state.entryId,
            title = snapshot.title,
            body = snapshot.body,
            mood = snapshot.mood,
            entryDate = snapshot.entryDate,
            tags = snapshot.tags,
            isVaultNew = isVaultNew,
        )
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
    }

    private fun mapMediaError(error: MediaException): Int = when (error) {
        is MediaException.LimitReached -> R.string.media_limit_reached
        is MediaException.LowSpace -> R.string.media_low_space
        is MediaException.TooLarge -> R.string.media_photo_too_large
        is MediaException.UnreadablePhoto -> R.string.media_unreadable_photo
        else -> R.string.media_unreadable_photo
    }

    /**
     * Immediately flushes any dirty draft onto the application coroutine scope so leaving the
     * screen or locking the app on background never loses recent typing or attached media.
     * Returns true if a non-empty draft was queued to save.
     */
    fun flushDraftOnLeave(): Boolean {
        autosaveJob?.cancel()
        val state = _uiState.value
        if (suppressFlush || state.isLoading || state.isCommitting) return false

        val snapshot = state.toSnapshot()
        val base = baseline ?: return false
        val hasDraftAttachments = state.hasUnsavedDraftAttachments
        val isDirty = snapshot != base || hasDraftAttachments
        val hasContent = snapshot.title.isNotBlank() ||
            snapshot.body.isNotBlank() ||
            snapshot.tags.isNotEmpty() ||
            hasDraftAttachments

        return if (isDirty && (state.entryId != null || hasContent)) {
            applicationScope.launch {
                repository.saveDraft(
                    entryId = state.entryId,
                    title = snapshot.title,
                    body = snapshot.body,
                    mood = snapshot.mood,
                    entryDate = snapshot.entryDate,
                    tags = snapshot.tags,
                    isVaultNew = isVaultNew,
                )
            }
            true
        } else if (!hasDraftAttachments && (!isDirty || (state.entryId == null && !hasContent))) {
            applicationScope.launch {
                repository.deleteDraft(state.entryId, isVaultNew = isVaultNew)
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
        val hasDraftAttachments = state.hasUnsavedDraftAttachments
        val isDirty = snapshot != base || hasDraftAttachments
        if (!isDirty) {
            _uiState.update { it.copy(saveStatus = SaveStatus.IDLE) }
            autosaveJob = viewModelScope.launch {
                repository.deleteDraft(state.entryId, isVaultNew = isVaultNew)
            }
            return
        }

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            val latest = _uiState.value
            if (suppressFlush) return@launch
            val latestSnap = latest.toSnapshot()
            val latestDraftAttachments = latest.hasUnsavedDraftAttachments
            val hasContent = latestSnap.title.isNotBlank() ||
                latestSnap.body.isNotBlank() ||
                latestSnap.tags.isNotEmpty() ||
                latestDraftAttachments
            if ((latestSnap != base || latestDraftAttachments) && (latest.entryId != null || hasContent)) {
                repository.saveDraft(
                    entryId = latest.entryId,
                    title = latestSnap.title,
                    body = latestSnap.body,
                    mood = latestSnap.mood,
                    entryDate = latestSnap.entryDate,
                    tags = latestSnap.tags,
                    isVaultNew = isVaultNew,
                )
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            } else if (!latestDraftAttachments) {
                repository.deleteDraft(latest.entryId, isVaultNew = isVaultNew)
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
            initialDate: CalendarDate? = null,
            repository: JournalRepository,
            attachmentRepository: AttachmentRepository,
            mediaStore: MediaStore,
            applicationScope: CoroutineScope,
            initialPrompt: String? = null,
            templateRepository: TemplateRepository? = null,
            isVaultEntry: Boolean = false,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                EditorViewModel(
                    entryId = entryId,
                    initialDate = initialDate,
                    initialPrompt = initialPrompt,
                    repository = repository,
                    attachmentRepository = attachmentRepository,
                    mediaStore = mediaStore,
                    applicationScope = applicationScope,
                    templateRepository = templateRepository,
                    isVaultEntry = isVaultEntry,
                )
            }
        }
    }
}
