package com.ayomidade.journal.android.ui.media

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.MediaBitmapCache
import com.ayomidade.journal.android.model.Attachment
import com.ayomidade.journal.android.ui.security.secureDialogProperties
import com.ayomidade.journal.android.ui.theme.BrandCream
import com.ayomidade.journal.android.ui.theme.InkDeepest

/**
 * Full-screen swipeable photo viewer with pinch-to-zoom and double-tap zoom.
 * Intentionally provides NO share or export action to keep private photos inside the app.
 */
@Composable
fun PhotoViewerScreen(
    photos: List<Attachment>,
    initialIndex: Int,
    bitmapCache: MediaBitmapCache,
    onDeletePhoto: (Attachment) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val clampedInitial = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(initialPage = clampedInitial, pageCount = { photos.size })
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    val currentPhoto = photos.getOrNull(pagerState.currentPage)

    if (showDeleteDialog && currentPhoto != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            properties = secureDialogProperties(),
            title = { Text(stringResource(R.string.media_viewer_delete_title)) },
            text = { Text(stringResource(R.string.media_viewer_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeletePhoto(currentPhoto)
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("photo_viewer_confirm_delete"),
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(InkDeepest)
            .safeDrawingPadding()
            .testTag("photo_viewer_screen"),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            key = { index -> photos[index].uuid },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val attachment = photos[page]
            ZoomablePhotoPage(
                attachment = attachment,
                bitmapCache = bitmapCache,
                isActivePage = pagerState.currentPage == page,
                onZoomChanged = { zoomed ->
                    if (pagerState.currentPage == page) {
                        isCurrentPageZoomed = zoomed
                    }
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(InkDeepest.copy(alpha = 0.65f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("photo_viewer_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = BrandCream,
                )
            }

            Text(
                text = stringResource(R.string.media_viewer_counter, pagerState.currentPage + 1, photos.size),
                style = MaterialTheme.typography.titleMedium,
                color = BrandCream,
                modifier = Modifier.testTag("photo_viewer_counter"),
            )

            IconButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.testTag("photo_viewer_delete_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = BrandCream,
                )
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    attachment: Attachment,
    bitmapCache: MediaBitmapCache,
    isActivePage: Boolean,
    onZoomChanged: (Boolean) -> Unit,
) {
    var bitmap by remember(attachment.uuid) {
        mutableStateOf<Bitmap?>(bitmapCache.getCachedFullPhoto(attachment.uuid))
    }
    var loadFailed by remember(attachment.uuid) { mutableStateOf(attachment.isFileMissing) }
    var scale by remember(attachment.uuid) { mutableFloatStateOf(1f) }
    var offset by remember(attachment.uuid) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(attachment.uuid, attachment.isFileMissing) {
        if (attachment.isFileMissing) {
            loadFailed = true
            bitmap = null
            return@LaunchedEffect
        }
        val loaded = bitmapCache.loadFullPhoto(attachment.uuid)
        bitmap = loaded
        loadFailed = loaded == null
    }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && scale != 1f) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    fun clampOffset(raw: Offset, currentScale: Float): Offset {
        if (currentScale <= 1f || containerSize == IntSize.Zero) return Offset.Zero
        val maxX = (containerSize.width * (currentScale - 1f)) / 2f
        val maxY = (containerSize.height * (currentScale - 1f)) / 2f
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(attachment.uuid) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            scale = 2.5f
                            offset = Offset.Zero
                            onZoomChanged(true)
                        }
                    },
                )
            }
            .pointerInput(attachment.uuid) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (pointerCount >= 2 || scale > 1.01f) {
                            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = clampOffset(offset + panChange, nextScale)
                            onZoomChanged(nextScale > 1.01f)
                            if (pointerCount >= 2 || nextScale > 1.01f) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val currentBitmap = bitmap
        when {
            loadFailed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = BrandCream.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.media_file_missing),
                        style = MaterialTheme.typography.bodyLarge,
                        color = BrandCream,
                    )
                }
            }
            currentBitmap != null -> {
                Image(
                    bitmap = currentBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            }
            else -> {
                CircularProgressIndicator(color = BrandCream)
            }
        }
    }
}
