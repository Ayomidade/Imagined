package com.ayomidade.journal.android.ui.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.RecordingState
import com.ayomidade.journal.android.media.VoiceNoteRecorderController
import com.ayomidade.journal.android.media.VoiceRecordingService
import com.ayomidade.journal.android.media.formatMediaDuration
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.security.secureModalBottomSheetProperties
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import java.io.File

/**
 * Recording sheet backed by [VoiceRecordingService] and the app-level [VoiceNoteRecorderController].
 * Starts the microphone foreground service only after the user explicitly taps Record.
 * Closing the sheet or locking the phone never discards an active recording.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRecorderSheet(
    controller: VoiceNoteRecorderController,
    targetEntryId: Long?,
    targetDraftKey: Long,
    isVaultNew: Boolean,
    onCompleted: (file: File, durationMs: Long, wasInterrupted: Boolean, reachedLimit: Boolean, lowSpaceStopped: Boolean) -> Unit,
    onError: (isLowSpace: Boolean) -> Unit,
    onJoinFailed: (sessionId: String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val state by controller.state.collectAsStateWithLifecycle()
    val levels = remember { mutableStateListOf<Float>() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accents = LocalBrandAccents.current
    val active = state as? RecordingState.Active

    DisposableEffect(controller) {
        controller.setSheetVisible(true)
        onDispose { controller.setSheetVisible(false) }
    }

    LaunchedEffect(active?.elapsedMs, active?.isPaused) {
        val current = active ?: return@LaunchedEffect
        if (!current.isPaused) {
            levels.add(current.amplitude.coerceIn(0.08f, 1f))
            if (levels.size > 32) levels.removeAt(0)
        }
    }

    LaunchedEffect(state) {
        when (val current = state) {
            is RecordingState.Completed -> {
                controller.consumeResult()
                onCompleted(
                    current.file,
                    current.durationMs,
                    current.wasInterrupted,
                    current.reachedLimit,
                    current.lowSpaceStopped,
                )
            }
            is RecordingState.JoinFailed -> {
                controller.consumeResult()
                onJoinFailed(current.sessionId)
            }
            is RecordingState.Error -> {
                controller.consumeResult()
                onError(current.isLowSpace)
            }
            else -> Unit
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        properties = secureModalBottomSheetProperties(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.media_recorder_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            val elapsedText = formatMediaDuration(active?.elapsedMs ?: 0L)
            val maxText = formatMediaDuration(MediaLimits.MAX_AUDIO_DURATION_MS)
            Text(
                text = stringResource(R.string.media_recorder_timer, elapsedText, maxText),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Medium),
                color = if (active?.isWarning == true) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.testTag("recorder_timer_text"),
            )

            if (active == null) {
                Text(
                    text = stringResource(R.string.media_recorder_hour_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("recorder_hour_hint"),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        VoiceRecordingService.startRecording(
                            context = context,
                            targetEntryId = targetEntryId,
                            targetDraftKey = targetDraftKey,
                            isVaultNew = isVaultNew,
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("recorder_start_button"),
                ) {
                    Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.media_recorder_start))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            } else {
                if (active.isWarning) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.media_recorder_warning),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                } else if (active.pausedByInterruption) {
                    Text(
                        text = stringResource(R.string.media_recorder_paused_interruption),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else if (active.isPaused) {
                    Text(
                        text = stringResource(R.string.media_recorder_paused),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.media_recorder_hour_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                LevelMeter(
                    levels = levels,
                    activeColor = if (active.isWarning) MaterialTheme.colorScheme.error else accents.accentRibbon,
                    inactiveColor = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            VoiceRecordingService.sendAction(context, VoiceRecordingService.ACTION_DISCARD)
                            controller.cancelAndDiscard()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("recorder_discard_button"),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.media_recorder_discard))
                    }

                    val isPaused = active.isPaused
                    OutlinedButton(
                        onClick = {
                            if (isPaused) {
                                VoiceRecordingService.sendAction(context, VoiceRecordingService.ACTION_RESUME)
                            } else {
                                VoiceRecordingService.sendAction(context, VoiceRecordingService.ACTION_PAUSE)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("recorder_pause_resume_button"),
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (isPaused) R.string.media_recorder_resume else R.string.media_recorder_pause,
                            ),
                        )
                    }
                }

                Button(
                    onClick = {
                        VoiceRecordingService.sendAction(context, VoiceRecordingService.ACTION_STOP)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("recorder_save_button"),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.media_recorder_save))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LevelMeter(
    levels: List<Float>,
    activeColor: androidx.compose.ui.graphics.Color,
    inactiveColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val barCount = 32
        val gap = size.width / (barCount * 2.4f)
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val centerY = size.height / 2f
        val startIndex = (barCount - levels.size).coerceAtLeast(0)
        for (i in 0 until barCount) {
            val levelIndex = i - startIndex
            val hasSample = levelIndex in levels.indices
            val fraction = if (hasSample) levels[levelIndex] else 0.1f
            val barHeight = (size.height * fraction).coerceAtLeast(4f)
            val left = i * (barWidth + gap)
            drawRoundRect(
                color = if (hasSample) activeColor else inactiveColor,
                topLeft = Offset(left, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
fun MicPermissionRationaleDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.media_mic_permission_title)) },
        text = { Text(stringResource(R.string.media_mic_permission_message)) },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("mic_permission_allow_button"),
            ) {
                Text(stringResource(R.string.media_mic_permission_allow))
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
fun MicPermissionDeniedDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = secureDialogProperties(),
        title = { Text(stringResource(R.string.media_mic_permission_title)) },
        text = { Text(stringResource(R.string.media_mic_permission_denied_message)) },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("mic_permission_settings_button"),
            ) {
                Text(stringResource(R.string.media_open_settings))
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
