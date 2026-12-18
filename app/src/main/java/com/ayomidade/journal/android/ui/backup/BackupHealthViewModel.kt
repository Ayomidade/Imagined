package com.ayomidade.journal.android.ui.backup

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.AddDestinationResult
import com.ayomidade.journal.android.backup.BackupAllResult
import com.ayomidade.journal.android.backup.BackupDestination
import com.ayomidade.journal.android.backup.BackupDestinationManager
import com.ayomidade.journal.android.backup.BackupDryRunResult
import com.ayomidade.journal.android.backup.BackupException
import com.ayomidade.journal.android.backup.BackupHealthEvaluator
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.backup.BackupProgress
import com.ayomidade.journal.android.backup.BackupStage
import com.ayomidade.journal.android.backup.MIN_PASSPHRASE_LENGTH
import com.ayomidade.journal.android.backup.RelinkDestinationResult
import com.ayomidade.journal.android.backup.findBackupException
import com.ayomidade.journal.android.data.local.BackupDestinationRepository
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.security.BackupPassphraseStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupHealthUiState(
    val destinations: List<BackupDestination> = emptyList(),
    val health: BackupHealthSnapshot = BackupHealthSnapshot(),
    val hasRememberedPassphrase: Boolean = false,
    val lastManualBackupAt: Long? = null,
)

sealed interface BackupHealthDialog {
    data object Hidden : BackupHealthDialog
    data class RunPassphrase(
        val destinationId: Long?,
        val hasRememberedPassphrase: Boolean,
    ) : BackupHealthDialog

    data class DryRunPassphrase(
        val uri: Uri,
        @StringRes val errorRes: Int? = null,
    ) : BackupHealthDialog

    data class DryRunSuccess(val result: BackupDryRunResult) : BackupHealthDialog
    data class ConfirmRemove(val destination: BackupDestination) : BackupHealthDialog
    data class Working(val progress: BackupProgress) : BackupHealthDialog
    data class Error(@StringRes val messageRes: Int) : BackupHealthDialog
}

sealed interface BackupHealthEvent {
    data object LaunchAddFolder : BackupHealthEvent
    data class LaunchLinkCloudFile(val suggestedName: String) : BackupHealthEvent
    data object LaunchRelinkFolder : BackupHealthEvent
    data class LaunchRelinkCloudFile(val suggestedName: String) : BackupHealthEvent
    data object LaunchDryRunPicker : BackupHealthEvent
    data class ShowMessage(@StringRes val messageRes: Int, val argInt: Int? = null) : BackupHealthEvent
}

class BackupHealthViewModel(
    private val destinationRepository: BackupDestinationRepository,
    private val destinationManager: BackupDestinationManager,
    private val backupManager: BackupManager,
    private val settingsRepository: SettingsRepository,
    private val passphraseStore: BackupPassphraseStore,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    val uiState: StateFlow<BackupHealthUiState> = combine(
        destinationRepository.observeAll(),
        settingsRepository.settings,
        passphraseStore.hasSavedPassphrase,
    ) { destinations, settings, hasSaved ->
        val health = BackupHealthEvaluator.evaluate(
            destinations = destinations,
            lastManualBackupAt = settings.lastBackupAt,
            nowMillis = clockMillis(),
        )
        BackupHealthUiState(
            destinations = destinations,
            health = health,
            hasRememberedPassphrase = hasSaved,
            lastManualBackupAt = settings.lastBackupAt,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BackupHealthUiState(hasRememberedPassphrase = passphraseStore.hasPassphrase()),
    )

    private val _dialog = MutableStateFlow<BackupHealthDialog>(BackupHealthDialog.Hidden)
    val dialog: StateFlow<BackupHealthDialog> = _dialog.asStateFlow()

    private val _events = MutableSharedFlow<BackupHealthEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BackupHealthEvent> = _events.asSharedFlow()

    private var pendingRelinkId: Long? = null
    private var activeJob: Job? = null

    fun onAddFolderClicked() {
        _events.tryEmit(BackupHealthEvent.LaunchAddFolder)
    }

    fun onLinkCloudFileClicked() {
        _events.tryEmit(BackupHealthEvent.LaunchLinkCloudFile(BackupManager.DEFAULT_CLOUD_FILE_NAME))
    }

    fun onRelinkClicked(destination: BackupDestination) {
        pendingRelinkId = destination.id
        when (destination.type) {
            com.ayomidade.journal.android.backup.BackupDestinationType.LOCAL_FOLDER ->
                _events.tryEmit(BackupHealthEvent.LaunchRelinkFolder)
            com.ayomidade.journal.android.backup.BackupDestinationType.CLOUD_FILE ->
                _events.tryEmit(BackupHealthEvent.LaunchRelinkCloudFile(BackupManager.DEFAULT_CLOUD_FILE_NAME))
        }
    }

    fun onFolderPicked(uri: Uri?, fallbackLabel: String, isRelink: Boolean) {
        if (uri == null) {
            if (isRelink) pendingRelinkId = null
            return
        }
        viewModelScope.launch {
            if (isRelink) {
                val id = pendingRelinkId ?: return@launch
                pendingRelinkId = null
                handleRelinkResult(destinationManager.relinkDestination(id, uri, fallbackLabel))
            } else {
                handleAddResult(destinationManager.addFolder(uri, fallbackLabel))
            }
        }
    }

    fun onCloudFilePicked(uri: Uri?, fallbackLabel: String, isRelink: Boolean) {
        if (uri == null) {
            if (isRelink) pendingRelinkId = null
            return
        }
        viewModelScope.launch {
            if (isRelink) {
                val id = pendingRelinkId ?: return@launch
                pendingRelinkId = null
                handleRelinkResult(destinationManager.relinkDestination(id, uri, fallbackLabel))
            } else {
                handleAddResult(destinationManager.linkCloudFile(uri, fallbackLabel))
            }
        }
    }

    private suspend fun handleAddResult(result: AddDestinationResult) {
        when (result) {
            is AddDestinationResult.Added ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_dest_added_snackbar))
            is AddDestinationResult.Duplicate ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_dest_duplicate_snackbar))
            AddDestinationResult.PermissionDenied ->
                _dialog.value = BackupHealthDialog.Error(R.string.backup_dest_permission_denied)
        }
    }

    private suspend fun handleRelinkResult(result: RelinkDestinationResult) {
        when (result) {
            is RelinkDestinationResult.Updated ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_dest_relinked_snackbar))
            RelinkDestinationResult.Duplicate ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_dest_duplicate_snackbar))
            RelinkDestinationResult.PermissionDenied ->
                _dialog.value = BackupHealthDialog.Error(R.string.backup_dest_permission_denied)
            RelinkDestinationResult.NotFound -> Unit
        }
    }

    fun onToggleEnabled(destination: BackupDestination, enabled: Boolean) {
        viewModelScope.launch {
            destinationManager.setEnabled(destination.id, enabled)
        }
    }

    fun onChangeKeepCount(destination: BackupDestination, newCount: Int) {
        viewModelScope.launch {
            destinationManager.setKeepCount(destination.id, newCount)
        }
    }

    fun onRequestRemove(destination: BackupDestination) {
        _dialog.value = BackupHealthDialog.ConfirmRemove(destination)
    }

    fun onConfirmRemove(destination: BackupDestination) {
        _dialog.value = BackupHealthDialog.Hidden
        viewModelScope.launch {
            destinationManager.removeDestination(destination.id)
            _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_dest_removed_snackbar))
        }
    }

    fun onBackUpNowClicked(destinationId: Long? = null) {
        val current = uiState.value
        if (destinationId == null && current.health.enabledDestinationCount == 0) {
            _events.tryEmit(BackupHealthEvent.ShowMessage(R.string.backup_health_no_enabled_dest))
            return
        }
        val hasSaved = passphraseStore.hasPassphrase()
        if (hasSaved) {
            runWithRememberedPassphrase(destinationId)
        } else {
            _dialog.value = BackupHealthDialog.RunPassphrase(
                destinationId = destinationId,
                hasRememberedPassphrase = false,
            )
        }
    }

    fun onSubmitRunPassphrase(destinationId: Long?, passphrase: String) {
        if (passphrase.length < MIN_PASSPHRASE_LENGTH) return
        val chars = passphrase.toCharArray()
        startBackupRun(destinationId, chars)
    }

    private fun runWithRememberedPassphrase(destinationId: Long?) {
        if (activeJob?.isActive == true) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { passphraseStore.loadPassphrase() }
            if (saved == null || saved.isEmpty()) {
                saved?.fill('\u0000')
                _dialog.value = BackupHealthDialog.RunPassphrase(
                    destinationId = destinationId,
                    hasRememberedPassphrase = false,
                )
            } else {
                startBackupRun(destinationId, saved)
            }
        }
    }

    private fun startBackupRun(destinationId: Long?, passphrase: CharArray) {
        if (activeJob?.isActive == true) {
            passphrase.fill('\u0000')
            return
        }
        activeJob = viewModelScope.launch {
            _dialog.value = BackupHealthDialog.Working(BackupProgress(BackupStage.PREPARING_KEY))
            try {
                val result = if (destinationId == null) {
                    destinationManager.backUpToAllEnabled(passphrase) { progress ->
                        _dialog.value = BackupHealthDialog.Working(progress)
                    }
                } else {
                    destinationManager.backUpToDestination(destinationId, passphrase) { progress ->
                        _dialog.value = BackupHealthDialog.Working(progress)
                    }
                }
                _dialog.value = BackupHealthDialog.Hidden
                emitRunSummary(result)
            } catch (e: CancellationException) {
                passphrase.fill('\u0000')
                _dialog.value = BackupHealthDialog.Hidden
                _events.tryEmit(BackupHealthEvent.ShowMessage(R.string.backup_cancelled_snackbar))
                throw e
            } catch (e: Throwable) {
                passphrase.fill('\u0000')
                _dialog.value = BackupHealthDialog.Error(mapError(e))
            }
        }
    }

    private suspend fun emitRunSummary(result: BackupAllResult) {
        when {
            result.outcomes.isEmpty() ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_health_no_enabled_dest))
            result.anyNeedsAttention ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_run_needs_attention_snackbar))
            result.anyFailed && result.anySucceeded ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_run_partial_snackbar))
            result.anyFailed ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_run_failed_snackbar))
            result.unverifiedCount > 0 ->
                _events.emit(BackupHealthEvent.ShowMessage(R.string.backup_run_saved_unverified_snackbar))
            else ->
                _events.emit(
                    BackupHealthEvent.ShowMessage(
                        R.string.backup_run_verified_snackbar,
                        result.verifiedCount,
                    ),
                )
        }
    }

    fun onTestBackupClicked() {
        _events.tryEmit(BackupHealthEvent.LaunchDryRunPicker)
    }

    fun onDryRunFilePicked(uri: Uri?) {
        if (uri == null) return
        _dialog.value = BackupHealthDialog.DryRunPassphrase(uri = uri, errorRes = null)
    }

    fun onSubmitDryRunPassphrase(uri: Uri, passphrase: String) {
        if (passphrase.isEmpty() || activeJob?.isActive == true) return
        val chars = passphrase.toCharArray()
        activeJob = viewModelScope.launch {
            _dialog.value = BackupHealthDialog.Working(BackupProgress(BackupStage.PREPARING_KEY))
            try {
                val result = backupManager.dryRunVerify(uri, chars) { progress ->
                    _dialog.value = BackupHealthDialog.Working(progress)
                }
                _dialog.value = BackupHealthDialog.DryRunSuccess(result)
            } catch (e: CancellationException) {
                chars.fill('\u0000')
                _dialog.value = BackupHealthDialog.Hidden
                _events.tryEmit(BackupHealthEvent.ShowMessage(R.string.backup_cancelled_snackbar))
                throw e
            } catch (e: Throwable) {
                chars.fill('\u0000')
                if (e.findBackupException() is BackupException.WrongPassphrase) {
                    _dialog.value = BackupHealthDialog.DryRunPassphrase(
                        uri = uri,
                        errorRes = R.string.backup_error_wrong_passphrase,
                    )
                } else {
                    _dialog.value = BackupHealthDialog.Error(mapError(e))
                }
            }
        }
    }

    fun onExternalActivityMissing() {
        pendingRelinkId = null
        _dialog.value = BackupHealthDialog.Error(R.string.backup_error_no_app)
    }

    fun cancelActiveOperation() {
        val current = _dialog.value
        if (current is BackupHealthDialog.Working && current.progress.isCancellable) {
            activeJob?.cancel()
        }
    }

    fun dismissDialog() {
        if (_dialog.value is BackupHealthDialog.Working) return
        _dialog.value = BackupHealthDialog.Hidden
    }

    @StringRes
    private fun mapError(error: Throwable): Int = when (error.findBackupException()) {
        is BackupException.WrongPassphrase -> R.string.backup_error_wrong_passphrase
        is BackupException.CorruptFile -> R.string.backup_error_corrupt
        is BackupException.UnsupportedVersion -> R.string.backup_error_unsupported_version
        is BackupException.MissingMedia -> R.string.backup_error_missing_media
        is BackupException.InsufficientSpace -> R.string.media_low_space
        is BackupException.Cancelled -> R.string.backup_cancelled_snackbar
        is BackupException.IoError, null -> R.string.backup_error_io
    }

    override fun onCleared() {
        activeJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(
            destinationRepository: BackupDestinationRepository,
            destinationManager: BackupDestinationManager,
            backupManager: BackupManager,
            settingsRepository: SettingsRepository,
            passphraseStore: BackupPassphraseStore,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                BackupHealthViewModel(
                    destinationRepository = destinationRepository,
                    destinationManager = destinationManager,
                    backupManager = backupManager,
                    settingsRepository = settingsRepository,
                    passphraseStore = passphraseStore,
                )
            }
        }
    }
}
