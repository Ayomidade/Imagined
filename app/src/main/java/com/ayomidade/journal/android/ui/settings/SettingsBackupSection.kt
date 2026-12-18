package com.ayomidade.journal.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.AutoBackupFrequency
import com.ayomidade.journal.android.backup.BackupHealthLevel
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.backup.BackupReminderPolicy
import com.ayomidade.journal.android.model.UserSettings
import com.ayomidade.journal.android.model.formatBackupDateTime
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@Composable
internal fun SettingsBackupSection(
    settings: UserSettings,
    currentEntryCount: Int,
    hasSafetySnapshot: Boolean,
    onBackupNow: () -> Unit,
    onRestoreFromBackup: () -> Unit,
    onUndoRestore: () -> Unit,
    onDeleteSafetySnapshot: () -> Unit,
    onOpenExport: () -> Unit = {},
    backupHealth: BackupHealthSnapshot = BackupHealthSnapshot(),
    onOpenBackupHealth: () -> Unit = {},
    onOpenAutoBackup: () -> Unit = {},
) {
    val lastBackupAt = settings.lastBackupAt
    val statusText = if (lastBackupAt == null) {
        stringResource(R.string.backup_status_never)
    } else {
        val formatted = formatBackupDateTime(lastBackupAt)
        val added = BackupReminderPolicy.entriesAddedSince(currentEntryCount, settings.lastBackupEntryCount)
        if (added == 0) {
            stringResource(R.string.backup_status_up_to_date, formatted)
        } else {
            pluralStringResource(R.plurals.backup_status_with_new, added, formatted, added)
        }
    }

    SettingsSection(title = stringResource(R.string.settings_section_backup)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("settings_backup_status"),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = LocalBrandAccents.current.accentText,
                modifier = Modifier.padding(top = 2.dp).size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.backup_status_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val healthSubtitle = when {
            backupHealth.hasAttentionNeeded -> stringResource(R.string.settings_backup_health_subtitle_attention)
            backupHealth.level == BackupHealthLevel.PROTECTED -> stringResource(R.string.settings_backup_health_subtitle_protected)
            backupHealth.level == BackupHealthLevel.PARTLY_PROTECTED -> stringResource(R.string.settings_backup_health_subtitle_partly)
            else -> stringResource(R.string.settings_backup_health_subtitle_not)
        }
        val autoSubtitle = if (!settings.autoBackupEnabled) {
            stringResource(R.string.settings_auto_backup_subtitle_off)
        } else {
            when (settings.autoBackupFrequency) {
                AutoBackupFrequency.DAILY -> stringResource(R.string.settings_auto_backup_subtitle_daily)
                AutoBackupFrequency.WEEKLY -> stringResource(R.string.settings_auto_backup_subtitle_weekly)
                AutoBackupFrequency.AFTER_ENTRIES -> stringResource(
                    R.string.settings_auto_backup_subtitle_entries,
                    settings.autoBackupEntryInterval,
                )
            }
        }
        SettingsDivider()
        SettingsActionRow(
            icon = Icons.Outlined.CloudDone,
            title = stringResource(R.string.settings_backup_health_title),
            subtitle = healthSubtitle,
            onClick = onOpenBackupHealth,
            testTag = "settings_backup_health_row",
        )
        SettingsDivider()
        SettingsActionRow(
            icon = Icons.Outlined.Schedule,
            title = stringResource(R.string.settings_auto_backup_title),
            subtitle = autoSubtitle,
            onClick = onOpenAutoBackup,
            testTag = "settings_auto_backup_row",
        )
        SettingsDivider()
        SettingsActionRow(
            icon = Icons.Outlined.Backup,
            title = stringResource(R.string.backup_action_now),
            subtitle = stringResource(R.string.backup_action_now_subtitle),
            onClick = onBackupNow,
            testTag = "settings_backup_now_row",
        )
        SettingsDivider()
        SettingsActionRow(
            icon = Icons.Outlined.Restore,
            title = stringResource(R.string.backup_action_restore),
            subtitle = stringResource(R.string.backup_action_restore_subtitle),
            onClick = onRestoreFromBackup,
            testTag = "settings_restore_backup_row",
        )
        SettingsDivider()
        SettingsActionRow(
            icon = Icons.Outlined.FileDownload,
            title = stringResource(R.string.settings_export_title),
            subtitle = stringResource(R.string.settings_export_subtitle),
            onClick = onOpenExport,
            testTag = "settings_export_row",
        )
        val snapshotAt = settings.safetySnapshotAt
        if (hasSafetySnapshot && snapshotAt != null) {
            SettingsDivider()
            SettingsActionRow(
                icon = Icons.Outlined.History,
                title = stringResource(R.string.backup_action_undo),
                subtitle = pluralStringResource(
                    R.plurals.backup_action_undo_subtitle,
                    settings.safetySnapshotEntryCount,
                    formatBackupDateTime(snapshotAt),
                    settings.safetySnapshotEntryCount,
                ),
                onClick = onUndoRestore,
                testTag = "settings_undo_restore_row",
            )
            SettingsDivider()
            SettingsActionRow(
                icon = Icons.Outlined.DeleteOutline,
                title = stringResource(R.string.backup_action_delete_snapshot),
                subtitle = stringResource(R.string.backup_action_delete_snapshot_subtitle),
                onClick = onDeleteSafetySnapshot,
                testTag = "settings_delete_snapshot_row",
            )
        }
    }
}
