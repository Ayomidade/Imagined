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
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.formatByteSize
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@Composable
internal fun SettingsStorageSection(
    attachmentCount: Int,
    usedBytes: Long,
    audioCount: Int = 0,
    audioBytes: Long = 0L,
    freeBytes: Long,
) {
    val mediaSubtitle = if (attachmentCount == 0) {
        stringResource(R.string.settings_storage_media_empty)
    } else {
        pluralStringResource(
            R.plurals.settings_storage_media_summary,
            attachmentCount,
            attachmentCount,
            formatByteSize(usedBytes),
        )
    }
    val audioSubtitle = if (audioCount == 0) {
        stringResource(R.string.settings_storage_voice_empty)
    } else {
        pluralStringResource(
            R.plurals.settings_storage_voice_summary,
            audioCount,
            audioCount,
            formatByteSize(audioBytes),
        )
    }
    val isLowSpace = freeBytes in 0L until MediaLimits.MIN_FREE_SPACE_BYTES

    SettingsSection(title = stringResource(R.string.settings_section_storage)) {
        StorageInfoRow(
            icon = Icons.Outlined.PermMedia,
            title = stringResource(R.string.settings_storage_media_title),
            subtitle = mediaSubtitle,
            warning = null,
            testTag = "settings_storage_media_row",
        )
        SettingsDivider()
        StorageInfoRow(
            icon = Icons.Outlined.Mic,
            title = stringResource(R.string.settings_storage_voice_title),
            subtitle = audioSubtitle,
            warning = null,
            testTag = "settings_storage_voice_row",
        )
        SettingsDivider()
        StorageInfoRow(
            icon = Icons.Outlined.Storage,
            title = stringResource(R.string.settings_storage_free_title),
            subtitle = stringResource(R.string.settings_storage_free_value, formatByteSize(freeBytes)),
            warning = if (isLowSpace) stringResource(R.string.media_low_space) else null,
            testTag = "settings_storage_free_row",
        )
    }
}

@Composable
private fun StorageInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    warning: String?,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (warning != null) MaterialTheme.colorScheme.error else LocalBrandAccents.current.accentText,
            modifier = Modifier.padding(top = 2.dp).size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (warning != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("${testTag}_warning"),
                )
            }
        }
    }
}
