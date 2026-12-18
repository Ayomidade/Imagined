package com.ayomidade.journal.android.ui.export

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.JournalRepository
import com.ayomidade.journal.android.export.ExportException
import com.ayomidade.journal.android.export.ExportFormat
import com.ayomidade.journal.android.export.ExportManager
import com.ayomidade.journal.android.export.ExportProgress
import com.ayomidade.journal.android.export.ExportRequest
import com.ayomidade.journal.android.export.ExportScope
import com.ayomidade.journal.android.model.CalendarDate
import com.ayomidade.journal.android.model.JournalEntry
import com.ayomidade.journal.android.model.TagWithCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ExportScopeOption {
    ALL,
    DATE_RANGE,
    TAG,
}

data class ExportUiState(
    val isLoading: Boolean = false,
    val singleEntryId: Long? = null,
    val singleEntry: JournalEntry? = null,
    val scopeOption: ExportScopeOption = ExportScopeOption.ALL,
    val startDate: CalendarDate? = null,
    val endDate: CalendarDate? = null,
    val selectedTag: TagWithCount? = null,
    val availableTags: List<TagWithCount> = emptyList(),
    val format: ExportFormat = ExportFormat.MARKDOWN,
    val includeHidden: Boolean = false,
    val reauthVerified: Boolean = false,
    val progress: ExportProgress? = null,
    val errorRes: Int? = null,
    val errorArg: Int? = null,
    val completedCount: Int? = null,
    val completedSkippedLetters: Int = 0,
    val wasCancelled: Boolean = false,
) {
    val isSingleEntryMode: Boolean get() = singleEntryId != null
    val isExporting: Boolean get() = progress != null
    val isSingleEntryHidden: Boolean get() = singleEntry?.hidden == true

    fun buildRequest(): ExportRequest? {
        val scope = if (singleEntryId != null) {
            ExportScope.SingleEntry(singleEntryId)
        } else {
            when (scopeOption) {
                ExportScopeOption.ALL -> ExportScope.All
                ExportScopeOption.DATE_RANGE -> {
                    val start = startDate ?: return null
                    val end = endDate ?: start
                    ExportScope.DateRange(startDate = start, endDate = end)
                }
                ExportScopeOption.TAG -> {
                    val tag = selectedTag ?: return null
                    ExportScope.Tag(
                        tagId = tag.id,
                        tagName = tag.name,
                        normalizedName = tag.normalizedName,
                    )
                }
            }
        }
        return ExportRequest(
            scope = scope,
            format = format,
            includeHidden = includeHidden,
        )
    }

    fun canStartExport(vaultUnlocked: Boolean): Boolean {
        if (isLoading || isExporting) return false
        if (isSingleEntryMode && singleEntry == null) return false
        if (isSingleEntryHidden && (!vaultUnlocked || !includeHidden)) return false
        if (includeHidden && !vaultUnlocked) return false
        return buildRequest() != null
    }
}

class ExportViewModel(
    private val singleEntryId: Long?,
    private val journalRepository: JournalRepository,
    private val exportManager: ExportManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ExportUiState(
            isLoading = singleEntryId != null,
            singleEntryId = singleEntryId,
        ),
    )
    val uiState: StateFlow<ExportUiState> = _uiState.asStateFlow()

    private var exportJob: Job? = null
    private var activeExportIncludedHidden: Boolean = false
    private var visibleTagsCache: List<TagWithCount> = emptyList()
    private var allTagsCache: List<TagWithCount> = emptyList()

    init {
        if (singleEntryId != null) {
            viewModelScope.launch {
                val entry = journalRepository.getEntry(singleEntryId)
                _uiState.update { it.copy(isLoading = false, singleEntry = entry) }
            }
        } else {
            viewModelScope.launch {
                journalRepository.observeTagsWithCounts().collect { visible ->
                    visibleTagsCache = visible
                    refreshDisplayedTags()
                }
            }
            viewModelScope.launch {
                journalRepository.observeAllTagsWithCounts().collect { all ->
                    allTagsCache = all
                    refreshDisplayedTags()
                }
            }
        }
    }

    private fun refreshDisplayedTags() {
        _uiState.update { state ->
            val tags = if (state.includeHidden) allTagsCache else visibleTagsCache
            val keptSelected = state.selectedTag?.let { sel ->
                tags.firstOrNull { it.id == sel.id }
            }
            state.copy(availableTags = tags, selectedTag = keptSelected)
        }
    }

    fun onVaultLockChanged(vaultUnlocked: Boolean) {
        if (!vaultUnlocked) {
            if (_uiState.value.isExporting && activeExportIncludedHidden) {
                cancelExport()
                _uiState.update {
                    it.copy(
                        includeHidden = false,
                        reauthVerified = false,
                        wasCancelled = false,
                        errorRes = R.string.export_error_vault_locked,
                    )
                }
            } else if (_uiState.value.includeHidden) {
                _uiState.update { it.copy(includeHidden = false) }
            }
            refreshDisplayedTags()
        }
    }

    fun selectScopeOption(option: ExportScopeOption) {
        _uiState.update { it.copy(scopeOption = option) }
    }

    fun setDateRange(start: CalendarDate?, end: CalendarDate?) {
        _uiState.update {
            it.copy(
                scopeOption = ExportScopeOption.DATE_RANGE,
                startDate = start,
                endDate = end ?: start,
            )
        }
    }

    fun selectTag(tag: TagWithCount) {
        _uiState.update { it.copy(scopeOption = ExportScopeOption.TAG, selectedTag = tag) }
    }

    fun selectFormat(format: ExportFormat) {
        _uiState.update { it.copy(format = format) }
    }

    fun setIncludeHidden(include: Boolean, vaultUnlocked: Boolean) {
        val next = include && vaultUnlocked
        _uiState.update { it.copy(includeHidden = next) }
        refreshDisplayedTags()
    }

    fun markReauthenticated() {
        _uiState.update { it.copy(reauthVerified = true) }
    }

    fun clearReauth() {
        _uiState.update { it.copy(reauthVerified = false) }
    }

    fun suggestedFileName(): String? {
        val request = _uiState.value.buildRequest() ?: return null
        return exportManager.suggestedFileName(request)
    }

    fun startExportToUri(uri: Uri) {
        val state = _uiState.value
        val request = state.buildRequest()
        val verified = state.reauthVerified
        // Consume re-authentication immediately so every export requires fresh verification.
        _uiState.update { it.copy(reauthVerified = false) }
        if (request == null || !verified) {
            _uiState.update { it.copy(errorRes = R.string.export_error_auth) }
            return
        }
        exportJob?.cancel()
        activeExportIncludedHidden = request.includeHidden
        exportJob = viewModelScope.launch {
            try {
                val outcome = exportManager.exportToUri(
                    uri = uri,
                    request = request,
                    reauthVerified = true,
                    onProgress = { progress ->
                        _uiState.update { it.copy(progress = progress) }
                    },
                )
                _uiState.update {
                    it.copy(
                        progress = null,
                        completedCount = outcome.entryCount,
                        completedSkippedLetters = outcome.skippedSealedLetters,
                        errorRes = null,
                        errorArg = null,
                        wasCancelled = false,
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        progress = null,
                        wasCancelled = it.errorRes == null,
                    )
                }
            } catch (e: ExportException) {
                val (resId, arg) = mapError(e)
                _uiState.update {
                    it.copy(
                        progress = null,
                        errorRes = resId,
                        errorArg = arg,
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        progress = null,
                        errorRes = R.string.export_error_io,
                    )
                }
            } finally {
                activeExportIncludedHidden = false
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
    }

    fun dismissError() {
        _uiState.update { it.copy(errorRes = null, errorArg = null) }
    }

    fun consumeCancelled() {
        _uiState.update { it.copy(wasCancelled = false) }
    }

    fun consumeCompleted() {
        _uiState.update { it.copy(completedCount = null, completedSkippedLetters = 0) }
    }

    fun showError(messageRes: Int) {
        _uiState.update { it.copy(errorRes = messageRes, errorArg = null) }
    }

    override fun onCleared() {
        exportJob?.cancel()
        super.onCleared()
    }

    private fun mapError(error: ExportException): Pair<Int, Int?> = when (error) {
        is ExportException.AuthRequired -> R.string.export_error_auth to null
        is ExportException.VaultLocked -> R.string.export_error_vault_locked to null
        is ExportException.SealedLetter -> R.string.export_error_sealed_letter to null
        is ExportException.EmptySelection -> if (error.skippedSealedLetters > 0) {
            val res = if (error.skippedSealedLetters == 1) {
                R.string.export_error_empty_skipped_letters
            } else {
                R.string.export_error_empty_skipped_letters_plural
            }
            res to error.skippedSealedLetters
        } else {
            R.string.export_error_empty to null
        }
        is ExportException.InsufficientSpace -> R.string.export_error_space to null
        is ExportException.Cancelled -> R.string.export_cancelled_snackbar to null
        is ExportException.IoError -> R.string.export_error_io to null
    }

    companion object {
        fun factory(
            singleEntryId: Long?,
            journalRepository: JournalRepository,
            exportManager: ExportManager,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ExportViewModel(singleEntryId, journalRepository, exportManager)
            }
        }
    }
}
