package com.ayomidade.journal.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalLiteMode
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.SpaceGroteskFontFamily
import com.ayomidade.journal.android.ui.theme.VeloraAmber
import com.ayomidade.journal.android.ui.theme.VeloraBlue
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraMidnight
import com.ayomidade.journal.android.ui.theme.VeloraPureWhite
import com.ayomidade.journal.android.ui.theme.VeloraPurple
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Applies a subtle tactile scale-down while pressed, disabled when reduced motion is active.
 */
fun Modifier.veloraPressScale(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean = false,
    pressedScale: Float = 0.965f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) pressedScale else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh)
        },
        label = "velora_press_scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Deep Midnight ambient backdrop with restrained Purple, Electric Blue, and subtle Amber light.
 * Optionally drifts softly when [animated] is true and reduced motion is off.
 */
fun Modifier.veloraAmbientBackground(
    animated: Boolean = false,
): Modifier = composed {
    if (LocalLiteMode.current) {
        return@composed this.background(VeloraMidnight)
    }
    val reducedMotion = LocalReducedMotion.current
    val phase = if (animated && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "velora_ambient")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "velora_ambient_phase",
        )
        value
    } else {
        0.35f
    }

    this
        .background(VeloraMidnight)
        .drawBehind {
            val w = size.width
            val h = size.height
            val maxDim = size.maxDimension
            val driftX = (phase - 0.5f) * w * 0.08f
            val driftY = (phase - 0.5f) * h * 0.06f

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VeloraPurple.copy(alpha = 0.34f),
                        VeloraPurple.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.22f + driftX, h * 0.16f + driftY),
                    radius = maxDim * 0.68f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VeloraBlue.copy(alpha = 0.24f),
                        VeloraBlue.copy(alpha = 0.06f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.84f - driftX, h * 0.78f - driftY),
                    radius = maxDim * 0.62f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VeloraAmber.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.78f + driftX * 0.5f, h * 0.12f),
                    radius = maxDim * 0.42f,
                ),
            )
        }
}

/**
 * Restrained ambient wash behind the dashboard header that keeps the timeline surface calm.
 */
fun Modifier.veloraHeaderGlow(
    isDark: Boolean,
    purple: Color,
    blue: Color,
    amber: Color,
): Modifier = composed {
    if (LocalLiteMode.current) {
        return@composed this
    }
    drawBehind {
        val w = size.width
        val h = size.height
        val primaryAlpha = if (isDark) 0.22f else 0.10f
        val secondaryAlpha = if (isDark) 0.14f else 0.07f
        val warmAlpha = if (isDark) 0.09f else 0.05f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(purple.copy(alpha = primaryAlpha), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.05f),
                radius = w * 0.72f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(blue.copy(alpha = secondaryAlpha), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.20f),
                radius = w * 0.58f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(amber.copy(alpha = warmAlpha), Color.Transparent),
                center = Offset(w * 0.60f, -h * 0.20f),
                radius = w * 0.45f,
            ),
        )
    }
}

/**
 * Renders the supplied VELORA portrait inside a circular frame with an optional soft gradient halo.
 * Reserved for signature brand moments (splash, lock screen, onboarding page 1, and About).
 */
@Composable
fun VeloraPortraitAvatar(
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    showGlowRing: Boolean = true,
    decorative: Boolean = false,
) {
    val cd = if (decorative) null else stringResource(R.string.brand_portrait_cd)
    val effectiveGlow = showGlowRing && !LocalLiteMode.current
    val ringWidth = (size * 0.032f).coerceIn(2.dp, 3.5.dp)
    val innerPadding = if (effectiveGlow) ringWidth + 2.dp else 0.dp
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (effectiveGlow) {
                    Modifier.drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    VeloraPurple.copy(alpha = 0.42f),
                                    VeloraBlue.copy(alpha = 0.18f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = this.size.minDimension * 0.76f,
                            ),
                            radius = this.size.minDimension * 0.76f,
                        )
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .then(
                    if (effectiveGlow) {
                        Modifier
                            .background(
                                Brush.sweepGradient(
                                    colors = listOf(
                                        VeloraPurple,
                                        VeloraBlue,
                                        VeloraLavender,
                                        VeloraAmber,
                                        VeloraPurple,
                                    ),
                                ),
                            )
                            .padding(ringWidth)
                            .clip(CircleShape)
                            .background(VeloraMidnight)
                            .padding(innerPadding - ringWidth)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.velora_portrait),
                contentDescription = cd,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape),
            )
        }
    }
}

/**
 * Lightweight abstract VELORA emblem inspired by a personal orbital universe and expressive ribbon.
 * Used across headers, navigation rail, and secondary screens without repeating the literal portrait.
 */
@Composable
fun VeloraEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    framed: Boolean = false,
    decorative: Boolean = true,
) {
    val cd = if (decorative) null else stringResource(R.string.brand_mark_cd)
    val semanticsModifier = if (cd != null) {
        modifier.semantics { contentDescription = cd }
    } else {
        modifier
    }

    val containerModifier = if (framed) {
        semanticsModifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF1A1D42), VeloraMidnight),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        VeloraLavender.copy(alpha = 0.45f),
                        VeloraBlue.copy(alpha = 0.25f),
                    ),
                ),
                shape = RoundedCornerShape(size * 0.28f),
            )
    } else {
        semanticsModifier.size(size)
    }

    Box(modifier = containerModifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(if (framed) size * 0.72f else size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(w, h) * 0.44f

            // Soft inner aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VeloraPurple.copy(alpha = 0.45f),
                        VeloraBlue.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r * 1.15f,
                ),
                radius = r * 1.15f,
            )

            // Outer expressive orbital arc
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        VeloraPurple,
                        VeloraBlue,
                        VeloraLavender,
                        VeloraPurple,
                    ),
                ),
                startAngle = -35f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                style = Stroke(width = (r * 0.22f).coerceAtLeast(2.2f), cap = StrokeCap.Round),
            )

            // Inner stylized V ribbon arc
            val innerPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - r * 0.44f, cy - r * 0.22f)
                quadraticTo(cx - r * 0.14f, cy + r * 0.18f, cx, cy + r * 0.48f)
                quadraticTo(cx + r * 0.18f, cy + r * 0.08f, cx + r * 0.46f, cy - r * 0.30f)
            }
            drawPath(
                path = innerPath,
                brush = Brush.linearGradient(
                    colors = listOf(VeloraLavender, VeloraPureWhite, VeloraAmber),
                    start = Offset(cx - r * 0.4f, cy - r * 0.2f),
                    end = Offset(cx + r * 0.4f, cy - r * 0.3f),
                ),
                style = Stroke(width = (r * 0.20f).coerceAtLeast(2f), cap = StrokeCap.Round),
            )

            // Warm amber spark
            val angleRad = -55.0 * PI / 180.0
            val sx = cx + (r * 0.92f * cos(angleRad)).toFloat()
            val sy = cy + (r * 0.92f * sin(angleRad)).toFloat()
            drawCircle(
                color = VeloraAmber,
                radius = (r * 0.15f).coerceAtLeast(1.8f),
                center = Offset(sx, sy),
            )
        }
    }
}

@Composable
fun VeloraWordmark(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.app_name).uppercase(Locale.ROOT),
    fontSize: TextUnit = 20.sp,
    letterSpacing: TextUnit = 3.2.sp,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    Text(
        text = text,
        style = TextStyle(
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
        ),
        color = color,
        maxLines = 1,
        modifier = modifier,
    )
}

/**
 * Primary VELORA call-to-action button with selective Purple-to-Blue gradient and press feedback.
 */
@Composable
fun VeloraGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    leadingIcon: ImageVector? = null,
    minHeight: Dp = 50.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val accents = LocalBrandAccents.current
    val liteMode = LocalLiteMode.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val activeBrush = Brush.horizontalGradient(
        colors = listOf(accents.purple, accents.blue),
    )
    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val contentColor = if (enabled) {
        VeloraPureWhite
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    }

    Box(
        modifier = modifier
            .veloraPressScale(interactionSource, reducedMotion)
            .defaultMinSize(minWidth = 64.dp, minHeight = minHeight.coerceAtLeast(48.dp))
            .clip(shape)
            .then(
                when {
                    !enabled -> Modifier.background(disabledColor)
                    liteMode -> Modifier.background(accents.purple)
                    else -> Modifier.background(activeBrush)
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = VeloraPureWhite),
                enabled = enabled && !isLoading,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = contentColor,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Floating action button styled with the VELORA diagonal Purple-to-Blue gradient.
 */
@Composable
fun VeloraGradientFab(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.Edit,
    size: Dp = 56.dp,
    cornerRadius: Dp = 18.dp,
) {
    val accents = LocalBrandAccents.current
    val liteMode = LocalLiteMode.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(cornerRadius)
    val safeSize = size.coerceAtLeast(48.dp)

    Box(
        modifier = modifier
            .veloraPressScale(interactionSource, reducedMotion, pressedScale = 0.94f)
            .size(safeSize)
            .then(
                if (liteMode) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = shape,
                        ambientColor = accents.purple,
                        spotColor = accents.blue,
                    )
                },
            )
            .clip(shape)
            .then(
                if (liteMode) {
                    Modifier.background(accents.purple)
                } else {
                    Modifier.background(
                        Brush.linearGradient(
                            colors = listOf(accents.purple, accents.blue),
                        ),
                    )
                },
            )
            .border(
                width = 1.dp,
                color = VeloraPureWhite.copy(alpha = 0.22f),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = VeloraPureWhite),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VeloraPureWhite,
            modifier = Modifier.size(24.dp),
        )
    }
}
