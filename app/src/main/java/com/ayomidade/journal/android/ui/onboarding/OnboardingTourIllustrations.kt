package com.ayomidade.journal.android.ui.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.ui.theme.LocalLiteMode
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraAmber
import com.ayomidade.journal.android.ui.theme.VeloraBlue
import com.ayomidade.journal.android.ui.theme.VeloraTextDark
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraMidnight
import com.ayomidade.journal.android.ui.theme.VeloraPurple

enum class TourCardIllustration {
    WRITE,
    FIND,
    PATTERNS,
    LETTERS,
    SAFE,
    PRIVATE,
}

/**
 * Draws lightweight, brand-palette geometric illustrations for the 6-card onboarding tour.
 * Uses plain Compose Canvas shapes only (zero bundled image assets) and honors reduced motion.
 */
@Composable
fun OnboardingTourIllustration(
    kind: TourCardIllustration,
    size: Dp = 180.dp,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current || LocalLiteMode.current
    val pulse = if (!reducedMotion) {
        val transition = rememberInfiniteTransition(label = "tour_pulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "tour_pulse_phase",
        )
        value
    } else {
        0.5f
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val floatY = (pulse - 0.5f) * h * 0.03f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VeloraPurple.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = w * 0.5f,
            ),
            radius = w * 0.5f,
            center = Offset(w * 0.5f, h * 0.5f),
        )

        when (kind) {
            TourCardIllustration.WRITE -> drawWriteCard(w, h, floatY)
            TourCardIllustration.FIND -> drawFindCard(w, h, floatY)
            TourCardIllustration.PATTERNS -> drawPatternsCard(w, h, floatY)
            TourCardIllustration.LETTERS -> drawLettersCard(w, h, floatY)
            TourCardIllustration.SAFE -> drawSafeCard(w, h, floatY)
            TourCardIllustration.PRIVATE -> drawPrivateCard(w, h, floatY)
        }
    }
}

private fun DrawScope.drawWriteCard(w: Float, h: Float, floatY: Float) {
    // Notebook page
    val pageLeft = w * 0.18f
    val pageTop = h * 0.18f + floatY
    val pageW = w * 0.64f
    val pageH = h * 0.64f
    drawRoundRect(
        color = VeloraTextDark.copy(alpha = 0.94f),
        topLeft = Offset(pageLeft, pageTop),
        size = Size(pageW, pageH),
        cornerRadius = CornerRadius(w * 0.08f),
    )
    // Header line
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(VeloraPurple, VeloraBlue)),
        topLeft = Offset(pageLeft + pageW * 0.14f, pageTop + pageH * 0.16f),
        size = Size(pageW * 0.48f, h * 0.045f),
        cornerRadius = CornerRadius(h * 0.02f),
    )
    // Text lines
    for (i in 0..2) {
        val y = pageTop + pageH * (0.34f + i * 0.13f)
        drawRoundRect(
            color = VeloraMidnight.copy(alpha = 0.22f),
            topLeft = Offset(pageLeft + pageW * 0.14f, y),
            size = Size(pageW * (if (i == 2) 0.50f else 0.72f), h * 0.028f),
            cornerRadius = CornerRadius(h * 0.014f),
        )
    }
    // Mood pill & voice waveform bar
    drawCircle(
        color = VeloraAmber,
        radius = w * 0.06f,
        center = Offset(pageLeft + pageW * 0.22f, pageTop + pageH * 0.80f),
    )
    val bars = listOf(0.05f, 0.10f, 0.07f, 0.12f, 0.06f)
    bars.forEachIndexed { idx, bh ->
        val bx = pageLeft + pageW * (0.45f + idx * 0.08f)
        val by = pageTop + pageH * 0.80f
        drawLine(
            color = VeloraPurple,
            start = Offset(bx, by - h * bh * 0.5f),
            end = Offset(bx, by + h * bh * 0.5f),
            strokeWidth = w * 0.024f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawFindCard(w: Float, h: Float, floatY: Float) {
    val gridLeft = w * 0.16f
    val gridTop = h * 0.22f + floatY
    val cell = w * 0.13f
    val gap = w * 0.04f
    val colors = listOf(
        VeloraPurple.copy(alpha = 0.65f),
        VeloraTextDark.copy(alpha = 0.35f),
        VeloraAmber,
        VeloraBlue.copy(alpha = 0.75f),
    )
    for (r in 0..2) {
        for (c in 0..3) {
            drawRoundRect(
                color = colors[(r * 4 + c) % colors.size],
                topLeft = Offset(gridLeft + c * (cell + gap), gridTop + r * (cell + gap)),
                size = Size(cell, cell),
                cornerRadius = CornerRadius(w * 0.03f),
            )
        }
    }
    // Magnifier ring
    val center = Offset(w * 0.63f, h * 0.62f - floatY * 0.5f)
    val radius = w * 0.16f
    drawCircle(
        color = VeloraMidnight,
        radius = radius,
        center = center,
    )
    drawCircle(
        color = VeloraLavender,
        radius = radius,
        center = center,
        style = Stroke(width = w * 0.04f),
    )
    drawLine(
        color = VeloraAmber,
        start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
        end = Offset(center.x + radius * 1.28f, center.y + radius * 1.28f),
        strokeWidth = w * 0.048f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawPatternsCard(w: Float, h: Float, floatY: Float) {
    val heights = listOf(0.24f, 0.42f, 0.34f, 0.56f, 0.46f)
    val barW = w * 0.09f
    val gap = w * 0.048f
    val startX = w * 0.17f
    val baseline = h * 0.78f + floatY
    heights.forEachIndexed { idx, frac ->
        val bh = h * frac
        val tint = when (idx) {
            3 -> VeloraAmber
            4 -> VeloraBlue
            else -> VeloraPurple.copy(alpha = 0.75f)
        }
        drawRoundRect(
            color = tint,
            topLeft = Offset(startX + idx * (barW + gap), baseline - bh),
            size = Size(barW, bh),
            cornerRadius = CornerRadius(w * 0.035f),
        )
    }
    val linePath = Path().apply {
        moveTo(startX + barW / 2f, baseline - h * 0.30f)
        lineTo(startX + (barW + gap) * 1 + barW / 2f, baseline - h * 0.49f)
        lineTo(startX + (barW + gap) * 2 + barW / 2f, baseline - h * 0.41f)
        lineTo(startX + (barW + gap) * 3 + barW / 2f, baseline - h * 0.63f)
        lineTo(startX + (barW + gap) * 4 + barW / 2f, baseline - h * 0.54f)
    }
    drawPath(
        path = linePath,
        color = VeloraTextDark,
        style = Stroke(width = w * 0.025f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawLettersCard(w: Float, h: Float, floatY: Float) {
    val left = w * 0.14f
    val top = h * 0.30f + floatY
    val envW = w * 0.72f
    val envH = h * 0.44f
    drawRoundRect(
        color = VeloraTextDark.copy(alpha = 0.94f),
        topLeft = Offset(left, top),
        size = Size(envW, envH),
        cornerRadius = CornerRadius(w * 0.06f),
    )
    val flap = Path().apply {
        moveTo(left, top + envH * 0.12f)
        lineTo(left + envW / 2f, top + envH * 0.58f)
        lineTo(left + envW, top + envH * 0.12f)
    }
    drawPath(
        path = flap,
        color = VeloraPurple.copy(alpha = 0.42f),
        style = Stroke(width = w * 0.028f, cap = StrokeCap.Round),
    )
    // Wax seal
    val sealCenter = Offset(left + envW / 2f, top + envH * 0.56f)
    drawCircle(
        color = VeloraAmber,
        radius = w * 0.09f,
        center = sealCenter,
    )
    drawCircle(
        color = VeloraMidnight,
        radius = w * 0.032f,
        center = sealCenter,
    )
}

private fun DrawScope.drawSafeCard(w: Float, h: Float, floatY: Float) {
    val cx = w * 0.5f
    val cy = h * 0.5f + floatY
    val shield = Path().apply {
        moveTo(cx, cy - h * 0.32f)
        lineTo(cx + w * 0.28f, cy - h * 0.20f)
        lineTo(cx + w * 0.24f, cy + h * 0.12f)
        quadraticTo(cx + w * 0.16f, cy + h * 0.28f, cx, cy + h * 0.34f)
        quadraticTo(cx - w * 0.16f, cy + h * 0.28f, cx - w * 0.24f, cy + h * 0.12f)
        lineTo(cx - w * 0.28f, cy - h * 0.20f)
        close()
    }
    drawPath(
        path = shield,
        brush = Brush.verticalGradient(listOf(VeloraPurple, VeloraBlue)),
    )
    drawRoundRect(
        color = VeloraTextDark,
        topLeft = Offset(cx - w * 0.11f, cy - h * 0.02f),
        size = Size(w * 0.22f, h * 0.17f),
        cornerRadius = CornerRadius(w * 0.035f),
    )
    drawArc(
        color = VeloraTextDark,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(cx - w * 0.07f, cy - h * 0.14f),
        size = Size(w * 0.14f, h * 0.18f),
        style = Stroke(width = w * 0.035f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawPrivateCard(w: Float, h: Float, floatY: Float) {
    val cx = w * 0.5f
    val cy = h * 0.5f + floatY
    // Outer orbit ring
    drawCircle(
        color = VeloraLavender.copy(alpha = 0.35f),
        radius = w * 0.34f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.02f),
    )
    // Inner glowing disc
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(VeloraAmber, VeloraPurple),
            center = Offset(cx - w * 0.06f, cy - h * 0.06f),
            radius = w * 0.24f,
        ),
        radius = w * 0.22f,
        center = Offset(cx, cy),
    )
    // Orbit dots
    drawCircle(color = VeloraTextDark, radius = w * 0.036f, center = Offset(cx + w * 0.34f, cy))
    drawCircle(color = VeloraBlue, radius = w * 0.044f, center = Offset(cx - w * 0.24f, cy - h * 0.24f))
    // Check mark inside core
    val check = Path().apply {
        moveTo(cx - w * 0.09f, cy + h * 0.01f)
        lineTo(cx - w * 0.02f, cy + h * 0.08f)
        lineTo(cx + w * 0.10f, cy - h * 0.06f)
    }
    drawPath(
        path = check,
        color = VeloraMidnight,
        style = Stroke(width = w * 0.042f, cap = StrokeCap.Round),
    )
}
