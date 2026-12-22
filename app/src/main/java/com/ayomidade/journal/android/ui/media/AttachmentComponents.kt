package com.ayomidade.journal.android.ui.media

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.media.PlaybackState
import com.ayomidade.journal.android.media.formatMediaDuration
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents

/**
 * Non-lazy photo grid safe to place inside a vertically scrolling Column.
 */
@Composable
fun PhotoAttachmentGrid(
    photos: List<Attachment>,
    columns: Int,
    bitmapCache: MediaBitmapCache,
    onPhotoClick: (index: Int) -> Unit,
    onRemovePhoto: ((Attachment) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (photos.isEmpty()) return
    val safeColumns = columns.coerceAtLeast(1)
    val rows = remember(photos, safeColumns) { photos.chunked(safeColumns) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEachIndexed { colIndex, attachment ->
                    val globalIndex = rowIndex * safeColumns + colIndex
                    EncryptedPhotoThumbnail(
                        attachment = attachment,
                        index = globalIndex,
                        total = photos.size,
                        bitmapCache = bitmapCache,
                        onClick = { onPhotoClick(globalIndex) },
                        onRemove = onRemovePhoto?.let { handler -> { handler(attachment) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                val emptySlots = safeColumns - rowItems.size
                repeat(emptySlots) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun EncryptedPhotoThumbnail(
    attachment: Attachment,
    index: Int,
    total: Int,
    bitmapCache: MediaBitmapCache,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(attachment.uuid) {
        mutableStateOf<Bitmap?>(bitmapCache.getCachedThumbnail(attachment.uuid))
    }
    var loadFailed by remember(attachment.uuid) { mutableStateOf(attachment.isFileMissing) }

    LaunchedEffect(attachment.uuid, attachment.isFileMissing) {
        if (attachment.isFileMissing) {
            loadFailed = true
            bitmap = null
            return@LaunchedEffect
        }
        val loaded = bitmapCache.loadThumbnail(attachment.uuid)
        bitmap = loaded
        loadFailed = loaded == null
    }

    val cd = if (loadFailed) {
        stringResource(R.string.media_photo_missing_cd)
    } else {
        stringResource(R.string.media_photo_cd, index + 1, total)
    }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                role = Role.Image,
                onClickLabel = cd,
                onClick = onClick,
            )
            .semantics { contentDescription = cd }
            .testTag("photo_thumb_${index}"),
    ) {
        val currentBitmap = bitmap
        when {
            loadFailed -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.media_file_missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            currentBitmap != null -> {
                Image(
                    bitmap = currentBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(22.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        if (onRemove != null) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("photo_remove_${index}"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.68f),
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.media_remove_cd),
                            tint = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceNotePlayerRow(
    attachment: Attachment,
    playbackState: PlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onRemove: (() -> Unit)? = null,
    onSkipBackward: (() -> Unit)? = null,
    onSkipForward: (() -> Unit)? = null,
    onCycleSpeed: (() -> Unit)? = null,
    index: Int = 0,
    modifier: Modifier = Modifier,
) {
    val accents = LocalBrandAccents.current
    val isActive = playbackState.activeUuid == attachment.uuid
    val isPlaying = isActive && playbackState.isPlaying
    val isLoading = isActive && playbackState.isLoading
    val isMissingOrError = attachment.isFileMissing || playbackState.errorUuid == attachment.uuid
    val totalDuration = (if (isActive && playbackState.durationMs > 0L) playbackState.durationMs else attachment.durationMs ?: 0L)
        .coerceAtLeast(1L)
    val currentPos = if (isActive) playbackState.positionMs.coerceIn(0L, totalDuration) else 0L

    var isScrubbing by remember(attachment.uuid) { mutableStateOf(false) }
    var scrubFraction by remember(attachment.uuid) { mutableFloatStateOf(0f) }
    val sliderValue = if (isScrubbing) scrubFraction else (currentPos.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    val seekCd = stringResource(R.string.media_voice_seek_cd)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("voice_note_row_$index"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onTogglePlay,
                enabled = !isMissingOrError && !isLoading,
                modifier = Modifier.testTag("voice_note_play_$index"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isMissingOrError) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        accents.accentRibbon
                    },
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onTertiary,
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.media_voice_pause_cd else R.string.media_voice_play_cd,
                                ),
                                tint = if (isMissingOrError) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onTertiary
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.media_voice_note_label),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!isMissingOrError) {
                        val shownTime = if (isActive || isScrubbing) {
                            val posMs = if (isScrubbing) (scrubFraction * totalDuration).toLong() else currentPos
                            "${formatMediaDuration(posMs)} / ${formatMediaDuration(attachment.durationMs ?: totalDuration)}"
                        } else {
                            formatMediaDuration(attachment.durationMs ?: 0L)
                        }
                        Text(
                            text = shownTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isMissingOrError) {
                    Text(
                        text = stringResource(R.string.media_file_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Slider(
                        value = sliderValue,
                        onValueChange = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                        },
                        onValueChangeFinished = {
                            isScrubbing = false
                            if (isActive) {
                                onSeek((scrubFraction * totalDuration).toLong())
                            }
                        },
                        enabled = isActive && !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = seekCd }
                            .testTag("voice_note_slider_$index"),
                    )
                    if (isActive && (onSkipBackward != null || onSkipForward != null || onCycleSpeed != null)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (onSkipBackward != null) {
                                val backCd = stringResource(R.string.media_voice_back_15_cd)
                                TextButton(
                                    onClick = onSkipBackward,
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = backCd }
                                        .testTag("voice_note_back15_$index"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FastRewind,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = stringResource(R.string.media_voice_back_15_label),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            if (onSkipForward != null) {
                                val fwdCd = stringResource(R.string.media_voice_fwd_15_cd)
                                TextButton(
                                    onClick = onSkipForward,
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = fwdCd }
                                        .testTag("voice_note_fwd15_$index"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.media_voice_fwd_15_label),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.FastForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            if (onCycleSpeed != null) {
                                val speedLabel = playbackState.speedLabel
                                val speedCd = stringResource(R.string.media_voice_speed_cd, speedLabel)
                                TextButton(
                                    onClick = onCycleSpeed,
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = speedCd }
                                        .testTag("voice_note_speed_$index"),
                                ) {
                                    Text(
                                        text = speedLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("voice_note_remove_$index"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.media_remove_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact indicator on timeline cards showing attachment counts without rendering thumbnails.
 */
@Composable
fun TimelineAttachmentIndicator(
    photoCount: Int,
    audioCount: Int,
    modifier: Modifier = Modifier,
) {
    if (photoCount <= 0 && audioCount <= 0) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (photoCount > 0) {
            val cd = stringResource(R.string.media_timeline_photos_cd, photoCount)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd },
            ) {
                Icon(
                    imageVector = Icons.Outlined.Photo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = photoCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (audioCount > 0) {
            val cd = stringResource(R.string.media_timeline_audio_cd, audioCount)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd },
            ) {
                Icon(
                    imageVector = Icons.Outlined.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = audioCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
