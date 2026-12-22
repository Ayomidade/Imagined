package com.ayomidade.journal.android.ui.editor

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.MediaLimits
import com.ayomidade.journal.android.media.MediaStore
import com.ayomidade.journal.android.media.PlaybackState
import com.ayomidade.journal.android.media.VoiceNoteRecorderController
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.security.AppLockManager
import com.ayomidade.journal.android.ui.media.MicPermissionDeniedDialog
import com.ayomidade.journal.android.ui.media.MicPermissionRationaleDialog
import com.ayomidade.journal.android.ui.security.securePopupProperties
import com.ayomidade.journal.android.ui.media.PhotoAttachmentGrid
import com.ayomidade.journal.android.ui.media.VoiceNotePlayerRow
import com.ayomidade.journal.android.ui.media.VoiceRecorderSheet
import java.io.File
import android.provider.MediaStore as AndroidMediaStore

@Composable
internal fun EditorAttachmentSection(
    attachments: List<Attachment>,
    isProcessing: Boolean,
    photoColumns: Int,
    bitmapCache: MediaBitmapCache,
    mediaStore: MediaStore,
    voiceRecorderController: VoiceNoteRecorderController,
    targetEntryId: Long?,
    targetDraftKey: Long,
    isVaultNew: Boolean,
    appLockManager: AppLockManager,
    playbackState: PlaybackState,
    onPhotosSelected: (List<Uri>) -> Unit,
    onCameraPhotoCaptured: (File) -> Unit,
    onCameraPhotoCancelled: (File) -> Unit,
    onVoiceNoteRecorded: (File, Long, Boolean, Boolean, Boolean) -> Unit,
    onStopPlayback: () -> Unit,
    onTogglePlay: (Attachment) -> Unit,
    onSeek: (String, Long) -> Unit,
    onSkipBackward: ((String) -> Unit)? = null,
    onSkipForward: ((String) -> Unit)? = null,
    onCycleSpeed: (() -> Unit)? = null,
    onPhotoClick: (photos: List<Attachment>, index: Int) -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onShowMessage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val count = attachments.size
    val remaining = (MediaLimits.MAX_ATTACHMENTS_PER_ENTRY - count).coerceAtLeast(0)
    val atLimit = remaining == 0

    var showAddMenu by remember { mutableStateOf(false) }
    var showRecorderSheet by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }
    var showMicDenied by remember { mutableStateOf(false) }
    var hasRequestedMic by rememberSaveable { mutableStateOf(false) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    val singlePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        appLockManager.isExternalPickerActive = false
        if (uri != null) onPhotosSelected(listOf(uri))
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MediaLimits.MAX_ATTACHMENTS_PER_ENTRY),
    ) { uris ->
        appLockManager.isExternalPickerActive = false
        if (uris.isNotEmpty()) onPhotosSelected(uris)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        appLockManager.isExternalPickerActive = false
        val path = pendingCameraPath
        pendingCameraPath = null
        if (path != null) {
            val file = File(path)
            if (success) {
                onCameraPhotoCaptured(file)
            } else {
                onCameraPhotoCancelled(file)
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStopPlayback()
            showRecorderSheet = true
        } else {
            showMicDenied = true
        }
    }

    fun launchPhotoPicker() {
        if (atLimit) {
            onShowMessage(R.string.media_limit_reached)
            return
        }
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES) {
            onShowMessage(R.string.media_low_space)
            return
        }
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        appLockManager.isExternalPickerActive = true
        try {
            if (remaining == 1) {
                singlePhotoPicker.launch(request)
            } else {
                multiPhotoPicker.launch(request)
            }
        } catch (_: ActivityNotFoundException) {
            appLockManager.isExternalPickerActive = false
            onShowMessage(R.string.media_unreadable_photo)
        }
    }

    fun launchCamera() {
        if (atLimit) {
            onShowMessage(R.string.media_limit_reached)
            return
        }
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES ||
            mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES
        ) {
            onShowMessage(R.string.media_low_space)
            return
        }
        val captureIntent = Intent(AndroidMediaStore.ACTION_IMAGE_CAPTURE)
        if (context.packageManager.resolveActivity(captureIntent, 0) == null) {
            onShowMessage(R.string.media_camera_unavailable)
            return
        }
        val tempFile = mediaStore.createCameraTempFile()
        pendingCameraPath = tempFile.absolutePath
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile,
        )
        appLockManager.isExternalPickerActive = true
        try {
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            appLockManager.isExternalPickerActive = false
            pendingCameraPath = null
            onCameraPhotoCancelled(tempFile)
            onShowMessage(R.string.media_camera_unavailable)
        }
    }

    fun requestRecordVoice() {
        if (atLimit) {
            onShowMessage(R.string.media_limit_reached)
            return
        }
        if (mediaStore.getFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES ||
            mediaStore.getCacheFreeSpaceBytes() < MediaLimits.MIN_FREE_SPACE_BYTES
        ) {
            onShowMessage(R.string.media_low_space)
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStopPlayback()
            showRecorderSheet = true
            return
        }
        val shouldShowRationale = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        if (hasRequestedMic && !shouldShowRationale) {
            showMicDenied = true
        } else {
            showMicRationale = true
        }
    }

    if (showMicRationale) {
        MicPermissionRationaleDialog(
            onAllow = {
                showMicRationale = false
                hasRequestedMic = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { showMicRationale = false },
        )
    }

    if (showMicDenied) {
        MicPermissionDeniedDialog(
            onOpenSettings = {
                showMicDenied = false
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appLockManager.isExternalPickerActive = true
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    appLockManager.isExternalPickerActive = false
                }
            },
            onDismiss = { showMicDenied = false },
        )
    }

    if (showRecorderSheet) {
        VoiceRecorderSheet(
            controller = voiceRecorderController,
            targetEntryId = targetEntryId,
            targetDraftKey = targetDraftKey,
            isVaultNew = isVaultNew,
            onCompleted = { file, durationMs, wasInterrupted, reachedLimit, lowSpaceStopped ->
                showRecorderSheet = false
                onVoiceNoteRecorded(file, durationMs, wasInterrupted, reachedLimit, lowSpaceStopped)
            },
            onError = { isLowSpace ->
                showRecorderSheet = false
                onShowMessage(if (isLowSpace) R.string.media_low_space else R.string.media_recorder_error)
            },
            onJoinFailed = { _ ->
                showRecorderSheet = false
                onShowMessage(R.string.media_recorder_join_failed)
            },
            onDismiss = { showRecorderSheet = false },
        )
    }

    val photos = remember(attachments) { attachments.filter { it.isPhoto } }
    val voiceNotes = remember(attachments) { attachments.filter { it.isAudio } }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.media_section_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.media_counter, count, MediaLimits.MAX_ATTACHMENTS_PER_ENTRY),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("editor_attachment_counter"),
                )
            }

            Box {
                OutlinedButton(
                    onClick = { showAddMenu = true },
                    enabled = !atLimit && !isProcessing,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("editor_add_attachment_button"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_add))
                }

                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                    properties = securePopupProperties(),
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.media_add_photo_library)) },
                        leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            launchPhotoPicker()
                        },
                        modifier = Modifier.testTag("editor_add_photo_library"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.media_add_take_photo)) },
                        leadingIcon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            launchCamera()
                        },
                        modifier = Modifier.testTag("editor_add_take_photo"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.media_add_record_voice)) },
                        leadingIcon = { Icon(Icons.Outlined.Mic, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            requestRecordVoice()
                        },
                        modifier = Modifier.testTag("editor_add_record_voice"),
                    )
                }
            }
        }

        if (atLimit) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.media_limit_reached),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("editor_attachment_limit_message"),
            )
        }

        if (isProcessing) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.media_processing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (photos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            PhotoAttachmentGrid(
                photos = photos,
                columns = photoColumns,
                bitmapCache = bitmapCache,
                onPhotoClick = { index -> onPhotoClick(photos, index) },
                onRemovePhoto = onRemoveAttachment,
            )
        }

        if (voiceNotes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                voiceNotes.forEachIndexed { index, note ->
                    VoiceNotePlayerRow(
                        attachment = note,
                        playbackState = playbackState,
                        onTogglePlay = { onTogglePlay(note) },
                        onSeek = { pos -> onSeek(note.uuid, pos) },
                        onSkipBackward = onSkipBackward?.let { cb -> { cb(note.uuid) } },
                        onSkipForward = onSkipForward?.let { cb -> { cb(note.uuid) } },
                        onCycleSpeed = onCycleSpeed,
                        onRemove = { onRemoveAttachment(note) },
                        index = index,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
