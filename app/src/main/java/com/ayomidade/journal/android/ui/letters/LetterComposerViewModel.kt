package com.ayomidade.journal.android.ui.letters

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.AttachmentRepository
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.letters.LetterDateValidator
import com.ayomidade.journal.android.letters.LetterPreset
import com.ayomidade.journal.android.letters.LetterStatusEvaluator
import com.ayomidade.journal.android.media.MediaException
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.Draft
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

enum class LetterComposerStep {
    WRITE,
    SCHEDULE,
    REVIEW,
}

data class LetterComposerUiState(
    val isLoading: Boolean = true,
    val step: LetterComposerStep = LetterComposerStep.WRITE,
    val title: String = "",
    val body: String = "",
    val mood: Mood = Mood.STEADY,
    val entryDate: CalendarDate = CalendarDate.today(),
    val effectiveToday: CalendarDate = CalendarDate.today(),
    val openDate: CalendarDate = LetterPreset.ONE_YEAR.targetDate(CalendarDate.today()),
    val selectedPreset: LetterPreset? = LetterPreset.ONE_YEAR,
    val label: String = "",
    val attachments: List<Attachment> = emptyList(),
    val isProcessingMedia: Boolean = false,
    val isSealing: Boolean = false,
    val hasDraftContent: Boolean = false,
    val draftRestored: Boolean = false,
) {
    val canAdvanceFromWrite: Boolean
        get() = title.isNotBlank() || body.isNotBlank() || attachments.isNotEmpty()

    val isOpenDateValid: Boolean
        get() = LetterDateValidator.isValidNewOpenDate(openDate, effectiveToday)

    val hasAnyUnsavedContent: Boolean
        get() = title.isNotBlank() || body.isNotBlank() || attachments.isNotEmpty() || label.isNotBlank()
}

class LetterComposerViewModel(
    private val repository: JournalRepository,
    private val attachmentRepository: AttachmentRepository,
    private val settingsRepository: SettingsRepository,
    private val mediaStore: MediaStore,
    private val applicationScope: CoroutineScope,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LetterComposerUiState())
    val uiState: StateFlow<LetterComposerUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    private var autosaveJob: Job? = null
    private var suppressFlush: Boolean = false

    init {
        viewModelScope.launch {
            attachmentRepository.observeActiveForEditor(
                entryId = null,
                isVaultNew = false,
                draftKeyOverride = Draft.NEW_LETTER_KEY,
            ).collect { list ->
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
            val draft = repository.getLetterDraft()
            val draftAttachmentCount = attachmentRepository
                .observeActiveCountForDraft(Draft.NEW_LETTER_KEY)
                .first()
            val defaultOpenDate = LetterPreset.ONE_YEAR.targetDate(effectiveToday)
            val restore = draft != null && (draft.hasMeaningfulContent || draftAttachmentCount > 0)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    title = if (restore && draft != null) draft.title else "",
                    body = if (restore && draft != null) draft.body else "",
                    mood = if (restore && draft != null) draft.mood else Mood.STEADY,
                    entryDate = effectiveToday,
                    effectiveToday = effectiveToday,
                    openDate = defaultOpenDate,
                    selectedPreset = LetterPreset.ONE_YEAR,
                    hasDraftContent = restore,
                    draftRestored = restore,
                )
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

    fun insertPrompt(promptText: String) {
        _uiState.update { state ->
            state.copy(body = WritingPrompts.insertPrompt(state.body, promptText))
        }
        scheduleAutosave()
    }

    fun selectPreset(preset: LetterPreset) {
        val today = _uiState.value.effectiveToday
        _uiState.update {
            it.copy(
                selectedPreset = preset,
                openDate = preset.targetDate(today),
            )
        }
    }

    fun selectCustomOpenDate(date: CalendarDate) {
        if (!LetterDateValidator.isValidNewOpenDate(date, _uiState.value.effectiveToday)) return
        _uiState.update {
            it.copy(
                selectedPreset = null,
                openDate = date,
            )
        }
    }

    fun onLabelChange(value: String) {
        _uiState.update {
            it.copy(label = value.take(com.ayomidade.journal.android.letters.LetterConstants.MAX_LABEL_LENGTH))
        }
    }

    fun goToStep(step: LetterComposerStep) {
        val current = _uiState.value
        if (step != LetterComposerStep.WRITE && !current.canAdvanceFromWrite) {
            _messages.tryEmit(R.string.letter_composer_empty_error)
            return
        }
        if (step == LetterComposerStep.REVIEW && !current.isOpenDateValid) {
            _messages.tryEmit(R.string.letter_composer_date_bounds)
            return
        }
        _uiState.update { it.copy(step = step) }
    }

    fun goBackStep(): Boolean {
        val current = _uiState.value
        return when (current.step) {
            LetterComposerStep.REVIEW -> {
                _uiState.update { it.copy(step = LetterComposerStep.SCHEDULE) }
                true
            }
            LetterComposerStep.SCHEDULE -> {
                _uiState.update { it.copy(step = LetterComposerStep.WRITE) }
                true
            }
            LetterComposerStep.WRITE -> false
        }
    }

    fun onPhotosSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingMedia = true) }
            try {
                val result = attachmentRepository.addPhotosFromUris(
                    entryId = null,
                    uris = uris,
                    isVaultNew = false,
                    draftKeyOverride = Draft.NEW_LETTER_KEY,
                )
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
                attachmentRepository.addPhotoFromCameraFile(
                    entryId = null,
                    tempFile = tempFile,
                    isVaultNew = false,
                    draftKeyOverride = Draft.NEW_LETTER_KEY,
                )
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
                attachmentRepository.addVoiceNoteFromTempFile(
                    entryId = null,
                    tempFile = tempFile,
                    durationMs = durationMs,
                    isVaultNew = false,
                    draftKeyOverride = Draft.NEW_LETTER_KEY,
                )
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

    fun sealLetter(
        onSealed: (entryId: Long, openDate: CalendarDate, shouldPromptNotifications: Boolean) -> Unit,
    ) {
        val current = _uiState.value
        if (current.isLoading || current.isSealing) return
        if (!current.canAdvanceFromWrite) {
            _messages.tryEmit(R.string.letter_composer_empty_error)
            _uiState.update { it.copy(step = LetterComposerStep.WRITE) }
            return
        }
        if (!current.isOpenDateValid) {
            _messages.tryEmit(R.string.letter_composer_date_bounds)
            _uiState.update { it.copy(step = LetterComposerStep.SCHEDULE) }
            return
        }
        autosaveJob?.cancel()
        suppressFlush = true
        _uiState.update { it.copy(isSealing = true) }
        viewModelScope.launch {
            try {
                val id = repository.createSealedLetter(
                    title = current.title,
                    body = current.body,
                    mood = current.mood,
                    entryDate = current.entryDate,
                    sealedUntil = current.openDate,
                    label = current.label,
                    today = current.effectiveToday,
                )
                val settings = settingsRepository.settings.first()
                val shouldPrompt = !settings.hasSeenLetterNotificationPrompt
                _uiState.update { it.copy(isSealing = false) }
                onSealed(id, current.openDate, shouldPrompt)
            } catch (_: Exception) {
                suppressFlush = false
                _uiState.update { it.copy(isSealing = false) }
                _messages.tryEmit(R.string.letter_composer_date_bounds)
            }
        }
    }

    fun markNotificationPromptSeen() {
        applicationScope.launch {
            settingsRepository.markLetterNotificationPromptSeen()
        }
    }

    fun saveDraftAndLeave(onDone: () -> Unit) {
        flushDraftOnLeave()
        onDone()
    }

    fun discardDraft(onDone: () -> Unit) {
        autosaveJob?.cancel()
        suppressFlush = true
        viewModelScope.launch {
            repository.deleteLetterDraft()
            onDone()
        }
    }

    private fun scheduleAutosave() {
        val state = _uiState.value
        if (state.isLoading || suppressFlush) return
        autosaveJob?.cancel()
        if (!state.hasAnyUnsavedContent) {
            autosaveJob = viewModelScope.launch {
                repository.deleteLetterDraft()
            }
            return
        }
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            if (suppressFlush) return@launch
            persistDraftImmediately()
        }
    }

    private suspend fun persistDraftImmediately() {
        val state = _uiState.value
        if (suppressFlush) return
        repository.saveLetterDraft(
            title = state.title,
            body = state.body,
            mood = state.mood,
            entryDate = state.entryDate,
        )
    }

    fun flushDraftOnLeave() {
        autosaveJob?.cancel()
        val state = _uiState.value
        if (suppressFlush || state.isLoading || state.isSealing) return
        if (state.title.isNotBlank() || state.body.isNotBlank() || state.attachments.isNotEmpty()) {
            applicationScope.launch {
                repository.saveLetterDraft(
                    title = state.title,
                    body = state.body,
                    mood = state.mood,
                    entryDate = state.entryDate,
                )
            }
        } else {
            applicationScope.launch {
                repository.deleteLetterDraft()
            }
        }
    }

    override fun onCleared() {
        flushDraftOnLeave()
        super.onCleared()
    }

    private fun mapMediaError(error: MediaException): Int = when (error) {
        is MediaException.LimitReached -> R.string.media_limit_reached
        is MediaException.LowSpace -> R.string.media_low_space
        is MediaException.TooLarge -> R.string.media_photo_too_large
        is MediaException.UnreadablePhoto -> R.string.media_unreadable_photo
        else -> R.string.media_unreadable_photo
    }

    companion object {
        private const val AUTOSAVE_DEBOUNCE_MS = 650L

        fun factory(
            repository: JournalRepository,
            attachmentRepository: AttachmentRepository,
            settingsRepository: SettingsRepository,
            mediaStore: MediaStore,
            applicationScope: CoroutineScope,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LetterComposerViewModel(
                    repository = repository,
                    attachmentRepository = attachmentRepository,
                    settingsRepository = settingsRepository,
                    mediaStore = mediaStore,
                    applicationScope = applicationScope,
                )
            }
        }
    }
}
