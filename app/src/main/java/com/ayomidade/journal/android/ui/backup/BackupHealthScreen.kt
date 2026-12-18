package com.ayomidade.journal.android.ui.backup

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupDestination
import com.ayomidade.journal.android.backup.BackupDestinationStatus
import com.ayomidade.journal.android.backup.BackupDestinationType
import com.ayomidade.journal.android.backup.BackupHealthLevel
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.backup.BackupManager
import com.ayomidade.journal.android.media.formatByteSize
import com.ayomidade.journal.android.model.formatBackupDateTime
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupHealthScreen(
    viewModel: BackupHealthViewModel,
    appLockManager: AppLockManager,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val defaultFolderLabel = stringResource(R.string.backup_dest_default_folder_label)
    val defaultCloudLabel = stringResource(R.string.backup_dest_default_cloud_label)

    val addFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onFolderPicked(uri, defaultFolderLabel, isRelink = false)
    }

    val relinkFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onFolderPicked(uri, defaultFolderLabel, isRelink = true)
    }

    val linkCloudLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onCloudFilePicked(uri, defaultCloudLabel, isRelink = false)
    }

    val relinkCloudLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onCloudFilePicked(uri, defaultCloudLabel, isRelink = true)
    }

    val dryRunLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        viewModel.onDryRunFilePicked(uri)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                BackupHealthEvent.LaunchAddFolder -> launchSaf(appLockManager, viewModel) {
                    addFolderLauncher.launch(null)
                }
                BackupHealthEvent.LaunchRelinkFolder -> launchSaf(appLockManager, viewModel) {
                    relinkFolderLauncher.launch(null)
                }
                is BackupHealthEvent.LaunchLinkCloudFile -> launchSaf(appLockManager, viewModel) {
                    linkCloudLauncher.launch(event.suggestedName)
                }
                is BackupHealthEvent.LaunchRelinkCloudFile -> launchSaf(appLockManager, viewModel) {
                    relinkCloudLauncher.launch(event.suggestedName)
                }
                BackupHealthEvent.LaunchDryRunPicker -> launchSaf(appLockManager, viewModel) {
                    dryRunLauncher.launch(arrayOf("*/*"))
                }
                is BackupHealthEvent.ShowMessage -> {
                    val text = if (event.argInt != null) {
                        context.getString(event.messageRes, event.argInt)
                    } else {
                        context.getString(event.messageRes)
                    }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(text, duration = SnackbarDuration.Short)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_health_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("backup_health_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("backup_health_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "health_summary_card") {
                    HealthStatusCard(health = uiState.health)
                }

                item(key = "copy_summary_row") {
                    CopySummaryCard(health = uiState.health)
                }

                item(key = "health_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.backup_health_actions_heading),
                            style = MaterialTheme.typography.labelLarge,
                            color = LocalBrandAccents.current.accentText,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        VeloraGradientButton(
                            text = stringResource(R.string.backup_action_now),
                            onClick = { viewModel.onBackUpNowClicked(null) },
                            leadingIcon = Icons.Outlined.Backup,
                            minHeight = 48.dp,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_health_run_all_button"),
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = viewModel::onAddFolderClicked,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("backup_health_add_folder_button"),
                            ) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_health_add_folder))
                            }
                            OutlinedButton(
                                onClick = viewModel::onLinkCloudFileClicked,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("backup_health_link_cloud_button"),
                            ) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_health_link_cloud))
                            }
                            OutlinedButton(
                                onClick = viewModel::onTestBackupClicked,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("backup_health_test_button"),
                            ) {
                                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_health_test_backup))
                            }
                        }
                        Text(
                            text = stringResource(R.string.backup_health_cloud_picker_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                item(key = "destinations_heading") {
                    Text(
                        text = stringResource(R.string.backup_health_destinations_heading),
                        style = MaterialTheme.typography.labelLarge,
                        color = LocalBrandAccents.current.accentText,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }

                if (uiState.destinations.isEmpty()) {
                    item(key = "destinations_empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LocalBrandAccents.current.pageSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.backup_health_destinations_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(
                        items = uiState.destinations,
                        key = { it.id },
                    ) { destination ->
                        DestinationCard(
                            destination = destination,
                            onToggleEnabled = { enabled -> viewModel.onToggleEnabled(destination, enabled) },
                            onChangeKeepCount = { count -> viewModel.onChangeKeepCount(destination, count) },
                            onRelink = { viewModel.onRelinkClicked(destination) },
                            onRunOne = { viewModel.onBackUpNowClicked(destination.id) },
                            onRemove = { viewModel.onRequestRemove(destination) },
                        )
                    }
                }

                item(key = "one_off_hint") {
                    Text(
                        text = stringResource(R.string.backup_health_one_off_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    when (val active = dialog) {
        BackupHealthDialog.Hidden -> Unit
        is BackupHealthDialog.RunPassphrase -> RunBackupPassphraseDialog(
            onSubmit = { pass -> viewModel.onSubmitRunPassphrase(active.destinationId, pass) },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupHealthDialog.DryRunPassphrase -> DryRunPassphraseDialog(
            errorRes = active.errorRes,
            onSubmit = { pass -> viewModel.onSubmitDryRunPassphrase(active.uri, pass) },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupHealthDialog.DryRunSuccess -> DryRunSuccessDialog(
            result = active.result,
            onDismiss = viewModel::dismissDialog,
        )
        is BackupHealthDialog.ConfirmRemove -> ConfirmRemoveDestinationDialog(
            destination = active.destination,
            onConfirm = { viewModel.onConfirmRemove(active.destination) },
            onDismiss = viewModel::dismissDialog,
        )
        is BackupHealthDialog.Working -> BackupWorkingDialog(
            progress = active.progress,
            onCancel = viewModel::cancelActiveOperation,
        )
        is BackupHealthDialog.Error -> BackupErrorDialog(
            messageRes = active.messageRes,
            onDismiss = viewModel::dismissDialog,
        )
    }
}

private inline fun launchSaf(
    appLockManager: AppLockManager,
    viewModel: BackupHealthViewModel,
    block: () -> Unit,
) {
    appLockManager.isExternalPickerActive = true
    try {
        block()
    } catch (_: ActivityNotFoundException) {
        appLockManager.isExternalPickerActive = false
        viewModel.onExternalActivityMissing()
    }
}

@Composable
private fun HealthStatusCard(health: BackupHealthSnapshot) {
    val (icon, titleRes, bodyRes, container, content, border) = when (health.level) {
        BackupHealthLevel.PROTECTED -> StatusVisual(
            icon = Icons.Outlined.VerifiedUser,
            titleRes = R.string.backup_health_level_protected,
            bodyRes = R.string.backup_health_protected_body,
            container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            content = MaterialTheme.colorScheme.onPrimaryContainer,
            border = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        )
        BackupHealthLevel.PARTLY_PROTECTED -> StatusVisual(
            icon = Icons.Outlined.Shield,
            titleRes = R.string.backup_health_level_partly,
            bodyRes = R.string.backup_health_partly_body,
            container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
            content = MaterialTheme.colorScheme.onTertiaryContainer,
            border = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f),
        )
        BackupHealthLevel.NOT_PROTECTED -> StatusVisual(
            icon = Icons.Outlined.WarningAmber,
            titleRes = R.string.backup_health_level_not,
            bodyRes = R.string.backup_health_not_body,
            container = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            content = MaterialTheme.colorScheme.onErrorContainer,
            border = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = container,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_health_status_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = content,
                    modifier = Modifier.testTag("backup_health_status_title"),
                )
            }
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
            if (health.hasAttentionNeeded) {
                Text(
                    text = stringResource(R.string.backup_health_attention_banner),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CopySummaryCard(health: BackupHealthSnapshot) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LocalBrandAccents.current.pageSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_copy_summary_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.backup_copy_summary_heading),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CopyIndicator(label = stringResource(R.string.backup_copy_phone), present = health.hasPhoneCopy)
                CopyIndicator(label = stringResource(R.string.backup_copy_folder), present = health.hasFolderCopy)
                CopyIndicator(label = stringResource(R.string.backup_copy_cloud), present = health.hasCloudCopy)
            }
        }
    }
}

@Composable
private fun CopyIndicator(label: String, present: Boolean) {
    val description = stringResource(
        if (present) R.string.backup_copy_present_cd else R.string.backup_copy_missing_cd,
        label,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = description
        },
    ) {
        Icon(
            imageVector = if (present) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (present) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (present) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DestinationCard(
    destination: BackupDestination,
    onToggleEnabled: (Boolean) -> Unit,
    onChangeKeepCount: (Int) -> Unit,
    onRelink: () -> Unit,
    onRunOne: () -> Unit,
    onRemove: () -> Unit,
) {
    val typeIcon = when (destination.type) {
        BackupDestinationType.LOCAL_FOLDER -> Icons.Outlined.Folder
        BackupDestinationType.CLOUD_FILE -> Icons.Outlined.CloudUpload
    }
    val typeLabel = stringResource(
        when (destination.type) {
            BackupDestinationType.LOCAL_FOLDER -> R.string.backup_dest_type_folder
            BackupDestinationType.CLOUD_FILE -> R.string.backup_dest_type_cloud
        },
    )
    val enabledCd = stringResource(R.string.backup_dest_enabled_cd, destination.label)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LocalBrandAccents.current.pageSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (destination.lastStatus == BackupDestinationStatus.NEEDS_ATTENTION) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_dest_card_${destination.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = typeIcon,
                    contentDescription = null,
                    tint = LocalBrandAccents.current.accentText,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = destination.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier
                        .semantics { contentDescription = enabledCd }
                        .testTag("backup_dest_switch_${destination.id}"),
                )
            }

            DestinationStatusChip(status = destination.lastStatus)

            val lastSuccessAt = destination.lastSuccessAt
            val lastSavedText = when {
                lastSuccessAt == null -> stringResource(R.string.backup_dest_never_saved)
                destination.lastSizeBytes != null -> stringResource(
                    R.string.backup_dest_last_saved,
                    formatBackupDateTime(lastSuccessAt),
                    formatByteSize(destination.lastSizeBytes),
                )
                else -> stringResource(
                    R.string.backup_dest_last_saved_no_size,
                    formatBackupDateTime(lastSuccessAt),
                )
            }
            Text(
                text = lastSavedText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (destination.type == BackupDestinationType.CLOUD_FILE) {
                Text(
                    text = stringResource(R.string.backup_dest_cloud_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (destination.lastStatus == BackupDestinationStatus.SAVED_UNVERIFIED) {
                Text(
                    text = stringResource(R.string.backup_dest_unverified_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }

            if (destination.lastStatus == BackupDestinationStatus.NEEDS_ATTENTION) {
                Text(
                    text = stringResource(R.string.backup_dest_attention_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (destination.type == BackupDestinationType.LOCAL_FOLDER) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.backup_dest_keep_count_label, destination.keepCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onChangeKeepCount(destination.keepCount - 1) },
                            enabled = destination.keepCount > BackupDestination.MIN_KEEP_COUNT,
                            modifier = Modifier.testTag("backup_dest_keep_minus_${destination.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Remove,
                                contentDescription = stringResource(R.string.backup_dest_keep_decrease_cd),
                            )
                        }
                        IconButton(
                            onClick = { onChangeKeepCount(destination.keepCount + 1) },
                            enabled = destination.keepCount < BackupDestination.MAX_KEEP_COUNT,
                            modifier = Modifier.testTag("backup_dest_keep_plus_${destination.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = stringResource(R.string.backup_dest_keep_increase_cd),
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (destination.lastStatus == BackupDestinationStatus.NEEDS_ATTENTION) {
                    Button(
                        onClick = onRelink,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("backup_dest_relink_${destination.id}"),
                    ) {
                        Text(stringResource(R.string.backup_dest_action_relink))
                    }
                } else {
                    TextButton(
                        onClick = onRunOne,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("backup_dest_run_${destination.id}"),
                    ) {
                        Text(stringResource(R.string.backup_dest_action_run_one))
                    }
                    TextButton(
                        onClick = onRelink,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.backup_dest_action_relink))
                    }
                }
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("backup_dest_remove_${destination.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.backup_dest_action_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationStatusChip(status: BackupDestinationStatus) {
    val (icon, labelRes, bg, fg) = when (status) {
        BackupDestinationStatus.VERIFIED -> ChipStyle(
            Icons.Outlined.CheckCircle,
            R.string.backup_dest_status_verified,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        BackupDestinationStatus.SAVED_UNVERIFIED -> ChipStyle(
            Icons.Outlined.Info,
            R.string.backup_dest_status_unverified,
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        BackupDestinationStatus.FAILED -> ChipStyle(
            Icons.Outlined.ErrorOutline,
            R.string.backup_dest_status_failed,
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            MaterialTheme.colorScheme.onErrorContainer,
        )
        BackupDestinationStatus.NEEDS_ATTENTION -> ChipStyle(
            Icons.Outlined.WarningAmber,
            R.string.backup_dest_status_attention,
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
            MaterialTheme.colorScheme.onErrorContainer,
        )
        BackupDestinationStatus.NEVER_RUN -> ChipStyle(
            Icons.Outlined.Schedule,
            R.string.backup_dest_status_never,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = fg,
        )
    }
}

private data class StatusVisual(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int,
    val container: Color,
    val content: Color,
    val border: Color,
)

private data class ChipStyle(
    val icon: ImageVector,
    val labelRes: Int,
    val background: Color,
    val foreground: Color,
)
