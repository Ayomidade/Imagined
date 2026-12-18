package com.ayomidade.journal.android.ui.backup

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.security.AppLockManager

/**
 * Registers Storage Access Framework and Share launchers and renders the active backup/restore dialog.
 * Temporarily marks AppLockManager.isExternalPickerActive while a system picker is open so the app
 * does not lock before returning from file selection.
 */
@Composable
fun BackupFlowHost(
    viewModel: BackupViewModel,
    appLockManager: AppLockManager,
    onShowSnackbar: (messageRes: Int, showUndoAction: Boolean) -> Unit,
    onOnboardingRestoreCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val dialogState by viewModel.dialogState.collectAsStateWithLifecycle()
    val latestShowSnackbar by rememberUpdatedState(onShowSnackbar)
    val latestOnboardingCompleted by rememberUpdatedState(onOnboardingRestoreCompleted)

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onCreateDocumentResult(uri)
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onOpenDocumentResult(uri)
    }

    val shareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        appLockManager.isExternalPickerActive = false
        viewModel.onShareCompleted()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BackupUiEvent.LaunchCreateDocument -> {
                    appLockManager.isExternalPickerActive = true
                    try {
                        createDocumentLauncher.launch(event.suggestedFileName)
                    } catch (_: ActivityNotFoundException) {
                        appLockManager.isExternalPickerActive = false
                        viewModel.onExternalActivityMissing()
                    }
                }
                BackupUiEvent.LaunchOpenDocument -> {
                    appLockManager.isExternalPickerActive = true
                    try {
                        openDocumentLauncher.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        appLockManager.isExternalPickerActive = false
                        viewModel.onExternalActivityMissing()
                    }
                }
                is BackupUiEvent.LaunchShare -> {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        clipData = ClipData.newRawUri(
                            context.getString(R.string.app_name),
                            event.uri,
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(
                        sendIntent,
                        context.getString(R.string.backup_share_chooser_title),
                    )
                    appLockManager.isExternalPickerActive = true
                    try {
                        shareLauncher.launch(chooser)
                    } catch (_: ActivityNotFoundException) {
                        appLockManager.isExternalPickerActive = false
                        viewModel.onExternalActivityMissing()
                    }
                }
                is BackupUiEvent.ShowSnackbar -> {
                    latestShowSnackbar(event.messageRes, event.showUndoAction)
                }
                BackupUiEvent.OnboardingRestoreCompleted -> {
                    latestOnboardingCompleted()
                }
            }
        }
    }

    when (val state = dialogState) {
        BackupDialogState.Hidden -> Unit
        is BackupDialogState.ExportPassphrase -> ExportPassphraseDialog(
            estimate = state.estimate,
            onSaveToDevice = viewModel::onExportSaveToDevice,
            onShare = viewModel::onExportShare,
            onDismiss = viewModel::dismissDialog,
        )
        is BackupDialogState.RestorePassphrase -> RestorePassphraseDialog(
            errorRes = state.errorRes,
            onSubmit = { pass ->
                viewModel.onSubmitRestorePassphrase(state.uri, pass, state.isFreshInstall)
            },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupDialogState.RestorePreview -> RestorePreviewDialog(
            parsed = state.parsed,
            isFreshInstall = state.isFreshInstall,
            hasEnoughSpace = state.hasEnoughSpace,
            onFreshRestore = { viewModel.onConfirmFreshRestore(state.parsed) },
            onMerge = { viewModel.onChooseMerge(state.parsed) },
            onReplace = { viewModel.onChooseReplace(state.parsed) },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupDialogState.ConfirmReplace -> ConfirmReplaceDialog(
            onConfirm = { viewModel.onConfirmReplace(state.parsed) },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupDialogState.ConfirmUndoRestore -> ConfirmUndoRestoreDialog(
            snapshotAt = state.snapshotAt,
            entryCount = state.entryCount,
            onConfirm = viewModel::onConfirmUndoRestore,
            onDismiss = viewModel::dismissDialog,
        )
        BackupDialogState.ConfirmDeleteSnapshot -> ConfirmDeleteSnapshotDialog(
            onConfirm = viewModel::onConfirmDeleteSnapshot,
            onDismiss = viewModel::dismissDialog,
        )
        is BackupDialogState.Working -> BackupWorkingDialog(
            progress = state.progress,
            onCancel = viewModel::cancelActiveOperation,
        )
        is BackupDialogState.Error -> BackupErrorDialog(
            messageRes = state.messageRes,
            onDismiss = viewModel::dismissDialog,
        )
    }
}
