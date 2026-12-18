package com.ayomidade.journal.android.ui.backup

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupDestination
import com.ayomidade.journal.android.backup.BackupDryRunResult
import com.ayomidade.journal.android.backup.MIN_PASSPHRASE_LENGTH
import com.ayomidade.journal.android.backup.PassphraseStrength
import com.ayomidade.journal.android.backup.evaluatePassphraseStrength
import com.ayomidade.journal.android.media.formatByteSize
import com.ayomidade.journal.android.model.formatBackupDateTime
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.ui.security.secureDialogProperties

@Composable
internal fun RunBackupPassphraseDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    val strength = remember(passphrase) { evaluatePassphraseStrength(passphrase) }
    val matches = passphrase == confirm
    val showMismatch = confirm.isNotEmpty() && !matches
    val canSubmit = passphrase.length >= MIN_PASSPHRASE_LENGTH && matches

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_run_passphrase_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_run_passphrase_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.backup_passphrase_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = passphrase.isNotEmpty() && passphrase.length < MIN_PASSPHRASE_LENGTH,
                    testTag = "backup_run_passphrase_input",
                )
                if (strength != PassphraseStrength.EMPTY) {
                    StrengthIndicator(strength = strength)
                }
                PassphraseField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = stringResource(R.string.backup_passphrase_confirm_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = showMismatch,
                    testTag = "backup_run_confirm_input",
                )
                if (showMismatch) {
                    Text(
                        text = stringResource(R.string.backup_passphrase_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(top = 2.dp).size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.backup_no_recovery_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(passphrase) },
                enabled = canSubmit,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_run_passphrase_confirm"),
            ) {
                Text(stringResource(R.string.backup_action_now))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun DryRunPassphraseDialog(
    @StringRes errorRes: Int?,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_dry_run_passphrase_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_dry_run_passphrase_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.backup_passphrase_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = errorRes != null,
                    testTag = "backup_dry_run_passphrase_input",
                )
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(passphrase) },
                enabled = passphrase.isNotEmpty(),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_dry_run_verify_button"),
            ) {
                Text(stringResource(R.string.backup_dry_run_action_verify))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun DryRunSuccessDialog(
    result: BackupDryRunResult,
    onDismiss: () -> Unit,
) {
    val dateRangeText = when {
        result.earliestDate == null || result.latestDate == null ->
            stringResource(R.string.backup_preview_dates_empty)
        result.earliestDate == result.latestDate ->
            result.earliestDate.formatMedium()
        else ->
            stringResource(
                R.string.backup_preview_dates_range,
                result.earliestDate.formatMedium(),
                result.latestDate.formatMedium(),
            )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        icon = {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(stringResource(R.string.backup_dry_run_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_dry_run_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_entries_label),
                            value = result.entryCount.toString(),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_tags_label),
                            value = result.tagCount.toString(),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_attachments_label),
                            value = if (result.attachmentCount == 0) {
                                stringResource(R.string.backup_preview_attachments_none)
                            } else {
                                pluralStringResource(
                                    R.plurals.backup_preview_attachments_value,
                                    result.attachmentCount,
                                    result.attachmentCount,
                                    formatByteSize(result.totalAttachmentBytes),
                                )
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_dates_label),
                            value = dateRangeText,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = stringResource(
                                R.string.backup_preview_created,
                                formatBackupDateTime(result.createdAt),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_dry_run_ok_button"),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}

@Composable
internal fun ConfirmRemoveDestinationDialog(
    destination: BackupDestination,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_dest_remove_title)) },
        text = {
            Text(
                text = stringResource(R.string.backup_dest_remove_message, destination.label),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_dest_remove_confirm"),
            ) {
                Text(stringResource(R.string.backup_dest_action_remove))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
