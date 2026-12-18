package com.ayomidade.journal.android.ui.backup

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupEstimate
import com.ayomidade.journal.android.backup.BackupException
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.BackupProgress
import com.ayomidade.journal.android.backup.BackupStage
import com.ayomidade.journal.android.backup.MIN_PASSPHRASE_LENGTH
import com.ayomidade.journal.android.backup.ParsedBackup
import com.ayomidade.journal.android.backup.RestoreMode
import com.ayomidade.journal.android.backup.findBackupException
import com.ayomidade.journal.android.model.CalendarDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BackupDialogState {
    data object Hidden : BackupDialogState
    data class ExportPassphrase(val estimate: BackupEstimate? = null) : BackupDialogState
    data class RestorePassphrase(
        val uri: Uri,
        val isFreshInstall: Boolean,
        @StringRes val errorRes: Int? = null,
    ) : BackupDialogState

    data class RestorePreview(
        val parsed: ParsedBackup,
        val isFreshInstall: Boolean,
        val hasEnoughSpace: Boolean = true,
    ) : BackupDialogState

    data class ConfirmReplace(val parsed: ParsedBackup) : BackupDialogState
    data class ConfirmUndoRestore(val snapshotAt: Long, val entryCount: Int) : BackupDialogState
    data object ConfirmDeleteSnapshot : BackupDialogState
    data class Working(val progress: BackupProgress) : BackupDialogState
    data class Error(@StringRes val messageRes: Int) : BackupDialogState
}

sealed interface BackupUiEvent {
    data class LaunchCreateDocument(val suggestedFileName: String) : BackupUiEvent
    data object LaunchOpenDocument : BackupUiEvent
    data class LaunchShare(val uri: Uri) : BackupUiEvent
    data class ShowSnackbar(
        @StringRes val messageRes: Int,
        val showUndoAction: Boolean = false,
    ) : BackupUiEvent

    data object OnboardingRestoreCompleted : BackupUiEvent
}

/**
 * Manages the interactive state machine for backup export, restore inspection/apply, and Replace undo.
 * Passphrase buffers are cleared as soon as work starts, cancels, or the ViewModel is cleared.
 */
class BackupViewModel(
    private val backupManagerProvider: () -> BackupManager,
) : ViewModel() {

    private val _dialogState = MutableStateFlow<BackupDialogState>(BackupDialogState.Hidden)
    val dialogState: StateFlow<BackupDialogState> = _dialogState.asStateFlow()

    private val _events = MutableSharedFlow<BackupUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BackupUiEvent> = _events.asSharedFlow()

    private var pendingExportPassphrase: CharArray? = null
    private var pendingRestoreIsFreshInstall: Boolean = false
    private var activeJob: Job? = null
    private var cancelledByLock: Boolean = false

    fun startExport() {
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.ExportPassphrase(estimate = null)
        viewModelScope.launch {
            val estimate = runCatching { backupManagerProvider().estimateExport() }.getOrNull()
            if (estimate != null && _dialogState.value is BackupDialogState.ExportPassphrase) {
                _dialogState.value = BackupDialogState.ExportPassphrase(estimate = estimate)
            }
        }
    }

    fun startRestore(isFreshInstall: Boolean) {
        clearPendingPassphrase()
        pendingRestoreIsFreshInstall = isFreshInstall
        _events.tryEmit(BackupUiEvent.LaunchOpenDocument)
    }

    fun promptUndoRestore(snapshotAt: Long, entryCount: Int) {
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.ConfirmUndoRestore(snapshotAt, entryCount)
    }

    fun promptDeleteSnapshot() {
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.ConfirmDeleteSnapshot
    }

    fun onConfirmDeleteSnapshot() {
        if (activeJob?.isActive == true) return
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            try {
                backupManagerProvider().deleteSafetySnapshot()
                _dialogState.value = BackupDialogState.Hidden
                _events.emit(BackupUiEvent.ShowSnackbar(R.string.backup_snapshot_deleted_snackbar))
            } catch (e: CancellationException) {
                _dialogState.value = BackupDialogState.Hidden
                throw e
            } catch (e: Throwable) {
                _dialogState.value = BackupDialogState.Error(mapError(e))
            }
        }
    }

    fun cancelActiveOperation() {
        val current = _dialogState.value
        if (current is BackupDialogState.Working && current.progress.isCancellable) {
            cancelledByLock = false
            activeJob?.cancel()
        }
    }

    fun onAppLocked() {
        cancelledByLock = true
        activeJob?.cancel()
        activeJob = null
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.Hidden
    }

    fun dismissDialog() {
        val current = _dialogState.value
        if (current is BackupDialogState.Working) return
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.Hidden
        if (current is BackupDialogState.RestorePreview || current is BackupDialogState.ConfirmReplace) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { backupManagerProvider().clearStagedRestore() }
            }
        }
    }

    fun onExportSaveToDevice(passphrase: String) {
        if (passphrase.length < MIN_PASSPHRASE_LENGTH) return
        clearPendingPassphrase()
        pendingExportPassphrase = passphrase.toCharArray()
        val fileName = BackupManager.suggestedBackupFileName(CalendarDate.today())
        _dialogState.value = BackupDialogState.Hidden
        _events.tryEmit(BackupUiEvent.LaunchCreateDocument(fileName))
    }

    fun onCreateDocumentResult(uri: Uri?) {
        val passphrase = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri == null || passphrase == null) {
            passphrase?.fill('\u0000')
            return
        }
        if (activeJob?.isActive == true) {
            passphrase.fill('\u0000')
            return
        }
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            _dialogState.value = BackupDialogState.Working(BackupProgress(BackupStage.PREPARING_KEY))
            try {
                backupManagerProvider().exportToUri(uri, passphrase) { progress ->
                    _dialogState.value = BackupDialogState.Working(progress)
                }
                _dialogState.value = BackupDialogState.Hidden
                _events.emit(BackupUiEvent.ShowSnackbar(R.string.backup_saved_snackbar))
            } catch (e: CancellationException) {
                passphrase.fill('\u0000')
                _dialogState.value = BackupDialogState.Hidden
                if (!cancelledByLock) {
                    _events.tryEmit(BackupUiEvent.ShowSnackbar(R.string.backup_cancelled_snackbar))
                }
                throw e
            } catch (e: Throwable) {
                passphrase.fill('\u0000')
                _dialogState.value = BackupDialogState.Error(mapError(e))
            }
        }
    }

    fun onExportShare(passphrase: String) {
        if (passphrase.length < MIN_PASSPHRASE_LENGTH || activeJob?.isActive == true) return
        val passChars = passphrase.toCharArray()
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            _dialogState.value = BackupDialogState.Working(BackupProgress(BackupStage.PREPARING_KEY))
            try {
                val (uri, _) = backupManagerProvider().exportForShare(passChars) { progress ->
                    _dialogState.value = BackupDialogState.Working(progress)
                }
                _dialogState.value = BackupDialogState.Hidden
                _events.emit(BackupUiEvent.LaunchShare(uri))
                _events.emit(BackupUiEvent.ShowSnackbar(R.string.backup_saved_snackbar))
            } catch (e: CancellationException) {
                passChars.fill('\u0000')
                _dialogState.value = BackupDialogState.Hidden
                if (!cancelledByLock) {
                    _events.tryEmit(BackupUiEvent.ShowSnackbar(R.string.backup_cancelled_snackbar))
                }
                throw e
            } catch (e: Throwable) {
                passChars.fill('\u0000')
                _dialogState.value = BackupDialogState.Error(mapError(e))
            }
        }
    }

    fun onShareCompleted() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { backupManagerProvider().cleanupShareCache() }
        }
    }

    fun onOpenDocumentResult(uri: Uri?) {
        if (uri == null) return
        _dialogState.value = BackupDialogState.RestorePassphrase(
            uri = uri,
            isFreshInstall = pendingRestoreIsFreshInstall,
            errorRes = null,
        )
    }

    fun onSubmitRestorePassphrase(uri: Uri, passphrase: String, isFreshInstall: Boolean) {
        if (passphrase.isEmpty() || activeJob?.isActive == true) return
        val passChars = passphrase.toCharArray()
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            _dialogState.value = BackupDialogState.Working(BackupProgress(BackupStage.PREPARING_KEY))
            try {
                val parsed = backupManagerProvider().inspectBackup(uri, passChars) { progress ->
                    _dialogState.value = BackupDialogState.Working(progress)
                }
                val hasSpace = withContext(Dispatchers.IO) {
                    backupManagerProvider().hasEnoughSpaceForRestore(parsed.preview)
                }
                _dialogState.value = BackupDialogState.RestorePreview(
                    parsed = parsed,
                    isFreshInstall = isFreshInstall,
                    hasEnoughSpace = hasSpace,
                )
            } catch (e: CancellationException) {
                passChars.fill('\u0000')
                _dialogState.value = BackupDialogState.Hidden
                if (!cancelledByLock) {
                    _events.tryEmit(BackupUiEvent.ShowSnackbar(R.string.backup_cancelled_snackbar))
                }
                throw e
            } catch (e: Throwable) {
                passChars.fill('\u0000')
                val backupError = e.findBackupException()
                if (backupError is BackupException.WrongPassphrase) {
                    _dialogState.value = BackupDialogState.RestorePassphrase(
                        uri = uri,
                        isFreshInstall = isFreshInstall,
                        errorRes = R.string.backup_error_wrong_passphrase,
                    )
                } else {
                    _dialogState.value = BackupDialogState.Error(mapError(e))
                }
            }
        }
    }

    fun onChooseMerge(parsed: ParsedBackup) {
        applyRestoreInternal(
            parsed = parsed,
            mode = RestoreMode.MERGE,
            applyTheme = false,
            recordAsLastBackup = false,
            isFreshInstall = false,
        )
    }

    fun onConfirmFreshRestore(parsed: ParsedBackup) {
        applyRestoreInternal(
            parsed = parsed,
            mode = RestoreMode.MERGE,
            applyTheme = true,
            recordAsLastBackup = true,
            isFreshInstall = true,
        )
    }

    fun onChooseReplace(parsed: ParsedBackup) {
        _dialogState.value = BackupDialogState.ConfirmReplace(parsed)
    }

    fun onConfirmReplace(parsed: ParsedBackup) {
        applyRestoreInternal(
            parsed = parsed,
            mode = RestoreMode.REPLACE,
            applyTheme = true,
            recordAsLastBackup = true,
            isFreshInstall = false,
        )
    }

    fun onConfirmUndoRestore() {
        if (activeJob?.isActive == true) return
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            _dialogState.value = BackupDialogState.Working(
                BackupProgress(BackupStage.UNDOING_RESTORE, isCancellable = false),
            )
            try {
                val result = backupManagerProvider().undoLastRestore { progress ->
                    _dialogState.value = BackupDialogState.Working(progress)
                }
                _dialogState.value = BackupDialogState.Hidden
                if (result != null) {
                    _events.emit(BackupUiEvent.ShowSnackbar(R.string.backup_undone_snackbar))
                }
            } catch (e: CancellationException) {
                _dialogState.value = BackupDialogState.Hidden
                throw e
            } catch (e: Throwable) {
                _dialogState.value = BackupDialogState.Error(mapError(e, R.string.backup_error_restore_failed))
            }
        }
    }

    fun onExternalActivityMissing() {
        clearPendingPassphrase()
        _dialogState.value = BackupDialogState.Error(R.string.backup_error_no_app)
    }

    private fun applyRestoreInternal(
        parsed: ParsedBackup,
        mode: RestoreMode,
        applyTheme: Boolean,
        recordAsLastBackup: Boolean,
        isFreshInstall: Boolean,
    ) {
        if (activeJob?.isActive == true) return
        cancelledByLock = false
        activeJob = viewModelScope.launch {
            val initialStage = if (mode == RestoreMode.REPLACE) {
                BackupStage.SAVING_SNAPSHOT
            } else {
                BackupStage.RESTORING
            }
            _dialogState.value = BackupDialogState.Working(
                BackupProgress(initialStage, isCancellable = false),
            )
            try {
                backupManagerProvider().applyRestore(
                    parsed = parsed,
                    mode = mode,
                    applyTheme = applyTheme,
                    recordAsLastBackup = recordAsLastBackup,
                    onProgress = { progress -> _dialogState.value = BackupDialogState.Working(progress) },
                )
                _dialogState.value = BackupDialogState.Hidden
                if (isFreshInstall) {
                    _events.emit(BackupUiEvent.OnboardingRestoreCompleted)
                }
                _events.emit(
                    BackupUiEvent.ShowSnackbar(
                        messageRes = R.string.backup_restored_snackbar,
                        showUndoAction = (mode == RestoreMode.REPLACE),
                    ),
                )
            } catch (e: CancellationException) {
                _dialogState.value = BackupDialogState.Hidden
                throw e
            } catch (e: Throwable) {
                _dialogState.value = BackupDialogState.Error(
                    mapError(e, R.string.backup_error_restore_failed),
                )
            }
        }
    }

    @StringRes
    private fun mapError(
        error: Throwable,
        fallback: Int = R.string.backup_error_io,
    ): Int = when (error.findBackupException()) {
        is BackupException.WrongPassphrase -> R.string.backup_error_wrong_passphrase
        is BackupException.CorruptFile -> R.string.backup_error_corrupt
        is BackupException.UnsupportedVersion -> R.string.backup_error_unsupported_version
        is BackupException.MissingMedia -> R.string.backup_error_missing_media
        is BackupException.InsufficientSpace -> R.string.media_low_space
        is BackupException.Cancelled -> R.string.backup_cancelled_snackbar
        is BackupException.IoError -> R.string.backup_error_io
        null -> fallback
    }

    private fun clearPendingPassphrase() {
        pendingExportPassphrase?.fill('\u0000')
        pendingExportPassphrase = null
    }

    override fun onCleared() {
        cancelledByLock = true
        activeJob?.cancel()
        clearPendingPassphrase()
        super.onCleared()
    }

    companion object {
        fun factory(backupManagerProvider: () -> BackupManager): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { BackupViewModel(backupManagerProvider) }
            }
    }
}
