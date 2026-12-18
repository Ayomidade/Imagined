package com.ayomidade.journal.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.security.PinHasher
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import kotlin.math.roundToInt

@Composable
fun PinDotsIndicator(
    enteredLength: Int,
    modifier: Modifier = Modifier,
    totalLength: Int = PinHasher.PIN_LENGTH,
    isError: Boolean = false,
    shakeTrigger: Int = 0,
    filledColor: Color = MaterialTheme.colorScheme.primary,
    emptyBorderColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
    errorColor: Color = MaterialTheme.colorScheme.error,
) {
    val reducedMotion = LocalReducedMotion.current
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0 && !reducedMotion) {
            val offsets = listOf(-14f, 14f, -10f, 10f, -5f, 0f)
            for (target in offsets) {
                offsetX.animateTo(target, animationSpec = tween(durationMillis = 40))
            }
        }
    }

    val description = stringResource(R.string.pin_dots_cd, enteredLength, totalLength)
    Row(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .testTag("pin_dots_indicator"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(totalLength) { index ->
            val filled = index < enteredLength
            val targetColor = when {
                isError -> errorColor
                filled -> filledColor
                else -> Color.Transparent
            }
            val dotColor by animateColorAsState(
                targetValue = targetColor,
                animationSpec = if (reducedMotion) snap() else spring(),
                label = "pin_dot_$index",
            )
            val borderColor = when {
                isError -> errorColor
                filled -> filledColor
                else -> emptyBorderColor
            }
            val dotScale by animateFloatAsState(
                targetValue = if (filled && !reducedMotion) 1.15f else 1f,
                animationSpec = if (reducedMotion) {
                    snap()
                } else {
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                },
                label = "pin_dot_scale_$index",
            )
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(width = 1.5.dp, color = borderColor, shape = CircleShape),
            )
        }
    }
}

@Composable
fun PinKeypad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showBiometric: Boolean = false,
    onBiometricClick: (() -> Unit)? = null,
    keySize: Dp = 68.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val safeKeySize = keySize.coerceAtLeast(48.dp)
    val rowSpacing = if (safeKeySize < 56.dp) 8.dp else 14.dp
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
    )
    Column(
        modifier = modifier.widthIn(max = 288.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(rowSpacing),
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (digit in row) {
                    DigitKey(
                        digit = digit,
                        enabled = enabled,
                        size = safeKeySize,
                        containerColor = containerColor,
                        contentColor = contentColor,
                        borderColor = borderColor,
                        onClick = { onDigit(digit) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBiometric && onBiometricClick != null) {
                val cd = stringResource(R.string.pin_biometric_cd)
                Surface(
                    onClick = onBiometricClick,
                    enabled = enabled,
                    shape = CircleShape,
                    color = Color.Transparent,
                    contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(safeKeySize)
                        .testTag("pin_key_biometric")
                        .semantics { contentDescription = cd },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.size(safeKeySize))
            }

            DigitKey(
                digit = '0',
                enabled = enabled,
                size = safeKeySize,
                containerColor = containerColor,
                contentColor = contentColor,
                borderColor = borderColor,
                onClick = { onDigit('0') },
            )

            val backspaceCd = stringResource(R.string.pin_backspace_cd)
            Surface(
                onClick = onBackspace,
                enabled = enabled,
                shape = CircleShape,
                color = Color.Transparent,
                contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.35f),
                modifier = Modifier
                    .size(safeKeySize)
                    .testTag("pin_key_backspace")
                    .semantics { contentDescription = backspaceCd },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DigitKey(
    digit: Char,
    enabled: Boolean,
    size: Dp,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    val label = digit.toString()
    val cd = stringResource(R.string.pin_digit_cd, label)
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.45f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, borderColor.copy(alpha = if (enabled) 0.8f else 0.3f)),
        modifier = Modifier
            .size(size)
            .veloraPressScale(interactionSource, reducedMotion, pressedScale = 0.93f)
            .testTag("pin_key_$digit")
            .semantics { contentDescription = cd },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
