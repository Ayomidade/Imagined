package com.ayomidade.journal.android.ui.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.backup.BackupHealthLevel
import com.ayomidade.journal.android.backup.BackupHealthSnapshot
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

@Composable
fun BackupReminderCard(
    health: BackupHealthSnapshot,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    val isAttention = health.hasAttentionNeeded
    val isNotProtected = health.level == BackupHealthLevel.NOT_PROTECTED
    val messageRes = when {
        isAttention -> R.string.backup_reminder_attention_message
        isNotProtected -> R.string.backup_reminder_not_protected_message
        else -> R.string.backup_reminder_partly_message
    }
    val actionRes = R.string.backup_reminder_open_health
    val borderColor = if (isAttention || isNotProtected) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
    }
    val badgeBg = if (isAttention || isNotProtected) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
    }
    val badgeFg = if (isAttention || isNotProtected) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = accents.pageSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_backup_reminder_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(badgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isAttention || isNotProtected) Icons.Outlined.WarningAmber else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 2.dp, end = 4.dp),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("home_backup_reminder_dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.backup_reminder_dismiss_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            VeloraGradientButton(
                text = stringResource(actionRes),
                onClick = onAction,
                minHeight = 48.dp,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .testTag("home_backup_reminder_action"),
            )
        }
    }
}
