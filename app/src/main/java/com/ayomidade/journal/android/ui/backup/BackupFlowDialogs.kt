package com.ayomidade.journal.android.ui.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupEstimate
import com.ayomidade.journal.android.backup.BackupProgress
import com.ayomidade.journal.android.backup.BackupStage
import com.ayomidade.journal.android.backup.MIN_PASSPHRASE_LENGTH
import com.ayomidade.journal.android.backup.ParsedBackup
import com.ayomidade.journal.android.backup.PassphraseStrength
import com.ayomidade.journal.android.backup.evaluatePassphraseStrength
import com.ayomidade.journal.android.media.formatByteSize
import com.ayomidade.journal.android.model.formatBackupDateTime
import com.ayomidade.journal.android.model.formatMedium
import com.ayomidade.journal.android.ui.security.NoClipboardSelection
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@Composable
fun ExportPassphraseDialog(
    estimate: BackupEstimate? = null,
    onSaveToDevice: (String) -> Unit,
    onShare: (String) -> Unit,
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
        title = { Text(stringResource(R.string.backup_export_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_export_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (estimate != null) {
                    Text(
                        text = stringResource(
                            R.string.backup_estimate_size,
                            formatByteSize(estimate.estimatedTotalBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("backup_export_estimate_text"),
                    )
                    if (!estimate.hasEnoughSpace) {
                        Text(
                            text = stringResource(R.string.media_low_space),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("backup_export_low_space_text"),
                        )
                    }
                }

                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.backup_passphrase_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    isError = passphrase.isNotEmpty() && passphrase.length < MIN_PASSPHRASE_LENGTH,
                    testTag = "backup_export_passphrase_input",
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
                    testTag = "backup_export_confirm_input",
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
                            modifier = Modifier.testTag("backup_no_recovery_warning_text"),
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onSaveToDevice(passphrase) },
                        enabled = canSubmit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("backup_export_save_button"),
                    ) {
                        Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_export_save_device))
                    }
                    OutlinedButton(
                        onClick = { onShare(passphrase) },
                        enabled = canSubmit && (estimate?.hasEnoughSpace != false),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("backup_export_share_button"),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_export_share))
                    }
                }
            }
        },
        confirmButton = {},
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
internal fun StrengthIndicator(strength: PassphraseStrength) {
    val accents = LocalBrandAccents.current
    val (fraction, color, labelRes) = when (strength) {
        PassphraseStrength.EMPTY -> return
        PassphraseStrength.TOO_SHORT -> Triple(
            0.25f,
            MaterialTheme.colorScheme.error,
            R.string.backup_passphrase_strength_too_short,
        )
        PassphraseStrength.FAIR -> Triple(
            0.55f,
            accents.accentRibbon,
            R.string.backup_passphrase_strength_fair,
        )
        PassphraseStrength.GOOD -> Triple(
            0.8f,
            MaterialTheme.colorScheme.primary,
            R.string.backup_passphrase_strength_good,
        )
        PassphraseStrength.STRONG -> Triple(
            1.0f,
            MaterialTheme.colorScheme.primary,
            R.string.backup_passphrase_strength_strong,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinearProgressIndicator(
            progress = { fraction },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = if (strength == PassphraseStrength.TOO_SHORT) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
internal fun PassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    isError: Boolean,
    testTag: String,
) {
    NoClipboardSelection {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            isError = isError,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
            ),
            trailingIcon = {
                IconButton(onClick = onToggleVisible) {
                    Icon(
                        imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(
                            if (visible) R.string.backup_passphrase_hide_cd else R.string.backup_passphrase_show_cd,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag(testTag),
        )
    }
}

@Composable
fun RestorePassphraseDialog(
    errorRes: Int?,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_restore_passphrase_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_restore_passphrase_subtitle),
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
                    testTag = "backup_restore_passphrase_input",
                )
                if (errorRes != null) {
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("backup_restore_passphrase_error"),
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
                    .testTag("backup_restore_passphrase_continue"),
            ) {
                Text(stringResource(R.string.backup_restore_continue))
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
fun RestorePreviewDialog(
    parsed: ParsedBackup,
    isFreshInstall: Boolean,
    hasEnoughSpace: Boolean = true,
    onFreshRestore: () -> Unit,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit,
) {
    val preview = parsed.preview
    val dateRangeText = when {
        preview.earliestDate == null || preview.latestDate == null ->
            stringResource(R.string.backup_preview_dates_empty)
        preview.earliestDate == preview.latestDate ->
            preview.earliestDate.formatMedium()
        else ->
            stringResource(
                R.string.backup_preview_dates_range,
                preview.earliestDate.formatMedium(),
                preview.latestDate.formatMedium(),
            )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_preview_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                            value = preview.entryCount.toString(),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_tags_label),
                            value = preview.tagCount.toString(),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PreviewRow(
                            label = stringResource(R.string.backup_preview_attachments_label),
                            value = if (preview.attachmentCount == 0) {
                                stringResource(R.string.backup_preview_attachments_none)
                            } else {
                                pluralStringResource(
                                    R.plurals.backup_preview_attachments_value,
                                    preview.attachmentCount,
                                    preview.attachmentCount,
                                    formatByteSize(preview.totalAttachmentBytes),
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
                                formatBackupDateTime(preview.createdAt),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!hasEnoughSpace) {
                    Text(
                        text = stringResource(R.string.media_low_space),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("backup_preview_low_space_text"),
                    )
                }

                if (isFreshInstall) {
                    Button(
                        onClick = onFreshRestore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("backup_restore_fresh_confirm"),
                    ) {
                        Text(stringResource(R.string.backup_restore_fresh_cta))
                    }
                } else {
                    RestoreModeOption(
                        title = stringResource(R.string.backup_mode_merge),
                        subtitle = stringResource(R.string.backup_mode_merge_subtitle),
                        destructive = false,
                        onClick = onMerge,
                        testTag = "backup_restore_merge_button",
                    )
                    RestoreModeOption(
                        title = stringResource(R.string.backup_mode_replace),
                        subtitle = stringResource(R.string.backup_mode_replace_subtitle),
                        destructive = true,
                        onClick = onReplace,
                        testTag = "backup_restore_replace_button",
                    )
                }
            }
        },
        confirmButton = {},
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
internal fun PreviewRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RestoreModeOption(
    title: String,
    subtitle: String,
    destructive: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (destructive) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        },
        border = BorderStroke(
            1.dp,
            if (destructive) MaterialTheme.colorScheme.error.copy(alpha = 0.5f) else LocalBrandAccents.current.accentRibbon,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .testTag(testTag),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (destructive) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (destructive) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
fun ConfirmReplaceDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keyword = stringResource(R.string.backup_confirm_replace_keyword)
    var typed by remember { mutableStateOf("") }
    val matches = typed == keyword

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_confirm_replace_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.backup_confirm_replace_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.backup_confirm_replace_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("backup_confirm_replace_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = matches,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_confirm_replace_button"),
            ) {
                Text(stringResource(R.string.backup_mode_replace))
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
fun ConfirmUndoRestoreDialog(
    snapshotAt: Long,
    entryCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val formattedDate = formatBackupDateTime(snapshotAt)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_confirm_undo_title)) },
        text = {
            Text(
                text = pluralStringResource(
                    R.plurals.backup_confirm_undo_message,
                    entryCount,
                    formattedDate,
                    entryCount,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("backup_confirm_undo_button"),
            ) {
                Text(stringResource(R.string.backup_action_undo))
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
fun ConfirmDeleteSnapshotDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_confirm_delete_snapshot_title)) },
        text = {
            Text(
                text = stringResource(R.string.backup_confirm_delete_snapshot_message),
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
                    .testTag("backup_confirm_delete_snapshot_button"),
            ) {
                Text(stringResource(R.string.action_delete))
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
fun BackupWorkingDialog(
    progress: BackupProgress,
    onCancel: () -> Unit,
) {
    val messageRes = when (progress.stage) {
        BackupStage.PREPARING_KEY -> R.string.backup_stage_preparing_key
        BackupStage.WRITING_BACKUP -> R.string.backup_stage_writing
        BackupStage.VERIFYING_BACKUP -> R.string.backup_stage_verifying
        BackupStage.READING_BACKUP -> R.string.backup_stage_reading
        BackupStage.STAGING_MEDIA -> R.string.backup_stage_staging_media
        BackupStage.SAVING_SNAPSHOT -> R.string.backup_stage_saving_snapshot
        BackupStage.RESTORING -> R.string.backup_stage_restoring
        BackupStage.UNDOING_RESTORE -> R.string.backup_stage_undoing
    }
    AlertDialog(
        onDismissRequest = { if (progress.isCancellable) onCancel() },
        properties = secureDialogProperties(
            dismissOnBackPress = progress.isCancellable,
            dismissOnClickOutside = false,
        ),
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(messageRes),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("backup_working_text"),
                    )
                }
                if (progress.totalBytes > 0L) {
                    val fraction = (progress.bytesProcessed.toFloat() / progress.totalBytes.toFloat())
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("backup_working_progress"),
                    )
                    Text(
                        text = stringResource(
                            R.string.backup_progress_bytes,
                            formatByteSize(progress.bytesProcessed),
                            formatByteSize(progress.totalBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("backup_working_bytes"),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = if (progress.isCancellable) {
            {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("backup_working_cancel_button"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        } else {
            null
        },
    )
}

@Composable
fun BackupErrorDialog(
    messageRes: Int,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.backup_error_title)) },
        text = {
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("backup_error_text"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
    )
}
