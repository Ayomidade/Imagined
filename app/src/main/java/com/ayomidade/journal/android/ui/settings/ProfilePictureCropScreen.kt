package com.ayomidade.journal.android.ui.settings

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.media.ProfilePictureProcessor
import com.ayomidade.journal.android.ui.components.VeloraGradientButton
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraMidnight
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraTextMutedDark
import kotlin.math.min

/**
 * Plain Compose circular crop screen supporting drag pan, pinch zoom, and accessible zoom controls.
 * Produces normalized crop parameters passed directly to [ProfilePictureProcessor.cropToSquare256].
 */
@Composable
fun ProfilePictureCropScreen(
    sourceBitmap: Bitmap?,
    isSaving: Boolean,
    errorMessageRes: Int?,
    onCancel: () -> Unit,
    onSave: (panXFraction: Float, panYFraction: Float, zoom: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = !isSaving, onBack = onCancel)

    var zoom by remember(sourceBitmap) { mutableFloatStateOf(1f) }
    var panXFraction by remember(sourceBitmap) { mutableFloatStateOf(0f) }
    var panYFraction by remember(sourceBitmap) { mutableFloatStateOf(0f) }

    val imageBitmap = remember(sourceBitmap) {
        sourceBitmap?.takeUnless { it.isRecycled }?.asImageBitmap()
    }
    val previewCd = stringResource(R.string.profile_picture_crop_preview_cd)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VeloraMidnight)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onCancel,
                enabled = !isSaving,
                modifier = Modifier.testTag("profile_crop_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = VeloraTextDark,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.profile_picture_crop_title),
                style = MaterialTheme.typography.titleLarge,
                color = VeloraTextDark,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    zoom = 1f
                    panXFraction = 0f
                    panYFraction = 0f
                },
                enabled = !isSaving && (zoom != 1f || panXFraction != 0f || panYFraction != 0f),
                modifier = Modifier.testTag("profile_crop_reset_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.profile_picture_crop_reset_cd),
                    tint = VeloraTextDark,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.profile_picture_crop_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = VeloraTextMutedDark,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))

            if (imageBitmap != null && sourceBitmap != null) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 360.dp)
                        .height(300.dp)
                        .clipToBounds()
                        .background(Color.Black)
                        .semantics { contentDescription = previewCd }
                        .testTag("profile_crop_preview"),
                    contentAlignment = Alignment.Center,
                ) {
                    val density = LocalDensity.current
                    val containerW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val containerH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                    val circleDiameter = min(containerW, containerH) * 0.78f
                    val circleRadius = circleDiameter / 2f

                    val imgAspect = sourceBitmap.width.toFloat() / sourceBitmap.height.toFloat().coerceAtLeast(1f)
                    val baseW = if (imgAspect >= 1f) circleDiameter * imgAspect else circleDiameter
                    val baseH = if (imgAspect >= 1f) circleDiameter else circleDiameter / imgAspect
                    val maxShiftX = ((baseW * zoom - circleDiameter) / 2f).coerceAtLeast(0f)
                    val maxShiftY = ((baseH * zoom - circleDiameter) / 2f).coerceAtLeast(0f)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(sourceBitmap) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    if (isSaving) return@detectTransformGestures
                                    val newZoom = (zoom * gestureZoom).coerceIn(
                                        ProfilePictureProcessor.MIN_ZOOM,
                                        ProfilePictureProcessor.MAX_ZOOM,
                                    )
                                    val curBaseW = if (imgAspect >= 1f) circleDiameter * imgAspect else circleDiameter
                                    val curBaseH = if (imgAspect >= 1f) circleDiameter else circleDiameter / imgAspect
                                    val newMaxX = ((curBaseW * newZoom - circleDiameter) / 2f).coerceAtLeast(0f)
                                    val newMaxY = ((curBaseH * newZoom - circleDiameter) / 2f).coerceAtLeast(0f)
                                    val curPxX = panXFraction * maxShiftX
                                    val curPxY = panYFraction * maxShiftY
                                    panXFraction = if (newMaxX > 0.5f) {
                                        ((curPxX + pan.x) / newMaxX).coerceIn(-1f, 1f)
                                    } else {
                                        0f
                                    }
                                    panYFraction = if (newMaxY > 0.5f) {
                                        ((curPxY + pan.y) / newMaxY).coerceIn(-1f, 1f)
                                    } else {
                                        0f
                                    }
                                    zoom = newZoom
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val widthDp = with(density) { baseW.toDp() }
                        val heightDp = with(density) { baseH.toDp() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = widthDp, height = heightDp)
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panXFraction * maxShiftX
                                    translationY = panYFraction * maxShiftY
                                },
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val ovalPath = Path().apply {
                                addOval(
                                    Rect(
                                        left = cx - circleRadius,
                                        top = cy - circleRadius,
                                        right = cx + circleRadius,
                                        bottom = cy + circleRadius,
                                    ),
                                )
                            }
                            clipPath(path = ovalPath, clipOp = ClipOp.Difference) {
                                drawRect(color = VeloraMidnight.copy(alpha = 0.72f))
                            }
                            drawCircle(
                                color = VeloraLavender.copy(alpha = 0.85f),
                                radius = circleRadius,
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    IconButton(
                        onClick = {
                            zoom = (zoom - 0.25f).coerceIn(
                                ProfilePictureProcessor.MIN_ZOOM,
                                ProfilePictureProcessor.MAX_ZOOM,
                            )
                            if (zoom == ProfilePictureProcessor.MIN_ZOOM) {
                                panXFraction = 0f
                                panYFraction = 0f
                            }
                        },
                        enabled = !isSaving && zoom > ProfilePictureProcessor.MIN_ZOOM,
                        modifier = Modifier.testTag("profile_crop_zoom_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.profile_picture_crop_zoom_out_cd),
                            tint = VeloraTextDark,
                        )
                    }
                    Text(
                        text = stringResource(R.string.profile_picture_crop_zoom_label, (zoom * 100f).toInt()),
                        style = MaterialTheme.typography.labelLarge,
                        color = VeloraTextDark,
                    )
                    IconButton(
                        onClick = {
                            zoom = (zoom + 0.25f).coerceIn(
                                ProfilePictureProcessor.MIN_ZOOM,
                                ProfilePictureProcessor.MAX_ZOOM,
                            )
                        },
                        enabled = !isSaving && zoom < ProfilePictureProcessor.MAX_ZOOM,
                        modifier = Modifier.testTag("profile_crop_zoom_in_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.profile_picture_crop_zoom_in_cd),
                            tint = VeloraTextDark,
                        )
                    }
                }
            } else {
                CircularProgressIndicator(color = VeloraLavender)
            }

            if (errorMessageRes != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(errorMessageRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.profile_picture_privacy_line),
                style = MaterialTheme.typography.bodySmall,
                color = VeloraTextMutedDark,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 400.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !isSaving,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 50.dp)
                    .testTag("profile_crop_cancel_button"),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = VeloraTextDark,
                )
            }
            VeloraGradientButton(
                text = stringResource(R.string.profile_picture_crop_save),
                onClick = { onSave(panXFraction, panYFraction, zoom) },
                enabled = imageBitmap != null && !isSaving,
                isLoading = isSaving,
                modifier = Modifier
                    .weight(1f)
                    .testTag("profile_crop_save_button"),
            )
        }
    }
}
