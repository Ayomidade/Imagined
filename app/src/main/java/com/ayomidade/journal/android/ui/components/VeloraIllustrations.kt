package com.ayomidade.journal.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ayomidade.journal.android.ui.theme.LocalBrandAccents
import com.ayomidade.journal.android.ui.theme.LocalReducedMotion
import com.ayomidade.journal.android.ui.theme.VeloraAmber
import com.ayomidade.journal.android.ui.theme.VeloraBlue
import com.ayomidade.journal.android.ui.theme.VeloraCoral
import com.ayomidade.journal.android.ui.theme.VeloraLavender
import com.ayomidade.journal.android.ui.theme.VeloraPureWhite
import com.ayomidade.journal.android.ui.theme.VeloraPurple

enum class VeloraIllustrationKind {
    ONBOARDING_SPACE,
    ONBOARDING_CHAPTERS,
    ONBOARDING_PRIVACY,
    EMPTY_JOURNAL,
    EMPTY_SEARCH_IDLE,
    EMPTY_SEARCH_NONE,
    EMPTY_CALENDAR,
    EMPTY_TAGS,
}

/**
 * Lightweight native Compose artwork for onboarding and empty states.
 * Uses abstract flowing shapes, organic gradients, and subtle accents in the VELORA palette.
 */
@Composable
fun VeloraIllustration(
    kind: VeloraIllustrationKind,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    animate: Boolean = true,
) {
    val accents = LocalBrandAccents.current
    val reducedMotion = LocalReducedMotion.current
    val floatOffsetDp = if (animate && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "velora_illustration_float")
        val value by transition.animateFloat(
            initialValue = -4f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "float_y",
        )
        value.dp
    } else {
        0.dp
    }

    val isDark = accents.isDark || kind == VeloraIllustrationKind.ONBOARDING_SPACE ||
        kind == VeloraIllustrationKind.ONBOARDING_CHAPTERS ||
        kind == VeloraIllustrationKind.ONBOARDING_PRIVACY
    val cardFill = if (isDark) Color(0xFF1F234A) else Color(0xFFFFFFFF)
    val cardFillAlt = if (isDark) Color(0xFF282D5C) else Color(0xFFEEEAF9)
    val lineColor = if (isDark) VeloraLavender.copy(alpha = 0.45f) else accents.purple.copy(alpha = 0.30f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(size)
                .offset(y = floatOffsetDp),
        ) {
            when (kind) {
                VeloraIllustrationKind.ONBOARDING_SPACE -> drawPersonalSpace(isDark)
                VeloraIllustrationKind.ONBOARDING_CHAPTERS -> drawChapters(cardFill, cardFillAlt, lineColor, isDark)
                VeloraIllustrationKind.ONBOARDING_PRIVACY -> drawPrivacyShield(cardFill, isDark)
                VeloraIllustrationKind.EMPTY_JOURNAL -> drawEmptyJournal(cardFill, lineColor, isDark)
                VeloraIllustrationKind.EMPTY_SEARCH_IDLE -> drawSearchIdle(lineColor, isDark)
                VeloraIllustrationKind.EMPTY_SEARCH_NONE -> drawSearchNone(lineColor, isDark)
                VeloraIllustrationKind.EMPTY_CALENDAR -> drawEmptyCalendar(cardFill, lineColor, isDark)
                VeloraIllustrationKind.EMPTY_TAGS -> drawEmptyTags(cardFill, cardFillAlt, isDark)
            }
        }
        if (kind == VeloraIllustrationKind.ONBOARDING_SPACE) {
            VeloraPortraitAvatar(
                size = size * 0.48f,
                showGlowRing = true,
                decorative = true,
                modifier = Modifier.offset(y = floatOffsetDp * 0.65f),
            )
        }
    }
}

private fun DrawScope.drawSoftAura(
    center: Offset,
    radius: Float,
    color: Color,
    isDark: Boolean,
) {
    val alpha = if (isDark) 0.38f else 0.18f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

private fun DrawScope.drawPersonalSpace(isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.42f

    drawSoftAura(Offset(w * 0.34f, h * 0.36f), r * 1.15f, VeloraPurple, isDark)
    drawSoftAura(Offset(w * 0.68f, h * 0.66f), r * 1.0f, VeloraBlue, isDark)

    // Flowing organic ribbon behind the portrait medallion
    val ribbon = Path().apply {
        moveTo(w * 0.08f, h * 0.64f)
        cubicTo(w * 0.28f, h * 0.20f, w * 0.66f, h * 0.88f, w * 0.92f, h * 0.34f)
    }
    drawPath(
        path = ribbon,
        brush = Brush.linearGradient(
            colors = listOf(
                VeloraCoral.copy(alpha = 0.0f),
                VeloraPurple.copy(alpha = 0.72f),
                VeloraBlue.copy(alpha = 0.72f),
                VeloraAmber.copy(alpha = 0.0f),
            ),
        ),
        style = Stroke(width = r * 0.09f, cap = StrokeCap.Round),
    )

    // Concentric orbital rings
    drawCircle(
        brush = Brush.sweepGradient(
            listOf(
                VeloraLavender.copy(alpha = 0.55f),
                Color.Transparent,
                VeloraBlue.copy(alpha = 0.55f),
                Color.Transparent,
                VeloraLavender.copy(alpha = 0.55f),
            ),
        ),
        radius = r * 0.84f,
        center = c,
        style = Stroke(width = 2.4f),
    )
    drawArc(
        color = VeloraAmber.copy(alpha = 0.65f),
        startAngle = 205f,
        sweepAngle = 72f,
        useCenter = false,
        topLeft = Offset(c.x - r * 1.02f, c.y - r * 1.02f),
        size = Size(r * 2.04f, r * 2.04f),
        style = Stroke(width = 3f, cap = StrokeCap.Round),
    )

    // Accent sparks
    drawCircle(VeloraAmber, radius = r * 0.065f, center = Offset(w * 0.78f, h * 0.24f))
    drawCircle(VeloraCoral, radius = r * 0.048f, center = Offset(w * 0.20f, h * 0.30f))
    drawCircle(VeloraLavender, radius = r * 0.042f, center = Offset(w * 0.80f, h * 0.74f))
    drawCircle(VeloraBlue, radius = r * 0.036f, center = Offset(w * 0.22f, h * 0.76f))
}

private fun DrawScope.drawChapters(
    cardFill: Color,
    cardFillAlt: Color,
    lineColor: Color,
    isDark: Boolean,
) {
    val w = size.width
    val h = size.height
    val r = minOf(w, h) * 0.42f

    drawSoftAura(Offset(w * 0.5f, h * 0.52f), r * 1.25f, VeloraBlue, isDark)
    drawSoftAura(Offset(w * 0.32f, h * 0.34f), r * 0.9f, VeloraPurple, isDark)

    // Back tilted page
    rotate(degrees = -13f, pivot = Offset(w * 0.44f, h * 0.54f)) {
        val pageSize = Size(w * 0.46f, h * 0.54f)
        val topLeft = Offset(w * 0.18f, h * 0.24f)
        drawRoundRect(
            color = cardFillAlt,
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(r * 0.18f),
        )
        drawRoundRect(
            brush = Brush.linearGradient(listOf(VeloraCoral.copy(alpha = 0.7f), VeloraPurple.copy(alpha = 0.5f))),
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(r * 0.18f),
            style = Stroke(width = 2.5f),
        )
    }

    // Middle tilted page
    rotate(degrees = 11f, pivot = Offset(w * 0.58f, h * 0.54f)) {
        val pageSize = Size(w * 0.46f, h * 0.54f)
        val topLeft = Offset(w * 0.36f, h * 0.24f)
        drawRoundRect(
            color = cardFillAlt,
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(r * 0.18f),
        )
        drawRoundRect(
            brush = Brush.linearGradient(listOf(VeloraAmber.copy(alpha = 0.75f), VeloraBlue.copy(alpha = 0.55f))),
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(r * 0.18f),
            style = Stroke(width = 2.5f),
        )
    }

    // Front featured chapter card
    val frontW = w * 0.48f
    val frontH = h * 0.56f
    val frontLeft = (w - frontW) / 2f
    val frontTop = h * 0.22f
    drawRoundRect(
        color = cardFill,
        topLeft = Offset(frontLeft, frontTop),
        size = Size(frontW, frontH),
        cornerRadius = CornerRadius(r * 0.20f),
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(VeloraPurple, VeloraBlue, VeloraLavender),
            start = Offset(frontLeft, frontTop),
            end = Offset(frontLeft + frontW, frontTop + frontH),
        ),
        topLeft = Offset(frontLeft, frontTop),
        size = Size(frontW, frontH),
        cornerRadius = CornerRadius(r * 0.20f),
        style = Stroke(width = 3.2f),
    )

    // Bookmark ribbon on front card
    val ribbonPath = Path().apply {
        val rx = frontLeft + frontW * 0.68f
        val rw = frontW * 0.14f
        val ry = frontTop
        val rh = frontH * 0.22f
        moveTo(rx, ry)
        lineTo(rx + rw, ry)
        lineTo(rx + rw, ry + rh)
        lineTo(rx + rw / 2f, ry + rh * 0.72f)
        lineTo(rx, ry + rh)
        close()
    }
    drawPath(
        path = ribbonPath,
        brush = Brush.verticalGradient(listOf(VeloraAmber, VeloraCoral)),
    )

    // Soft editorial lines
    val lx = frontLeft + frontW * 0.16f
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(VeloraLavender, VeloraBlue)),
        topLeft = Offset(lx, frontTop + frontH * 0.26f),
        size = Size(frontW * 0.36f, 7f),
        cornerRadius = CornerRadius(4f),
    )
    val lineWidths = listOf(0.66f, 0.56f, 0.62f, 0.38f)
    lineWidths.forEachIndexed { idx, frac ->
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(lx, frontTop + frontH * (0.44f + idx * 0.11f)),
            size = Size(frontW * frac, 5.5f),
            cornerRadius = CornerRadius(3f),
        )
    }

    drawCircle(VeloraAmber, radius = r * 0.055f, center = Offset(w * 0.86f, h * 0.24f))
    drawCircle(VeloraLavender, radius = r * 0.045f, center = Offset(w * 0.14f, h * 0.32f))
    drawCircle(VeloraCoral, radius = r * 0.04f, center = Offset(w * 0.84f, h * 0.74f))
}

private fun DrawScope.drawPrivacyShield(cardFill: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.42f

    drawSoftAura(c, r * 1.25f, VeloraPurple, isDark)
    drawSoftAura(Offset(w * 0.64f, h * 0.62f), r * 0.85f, VeloraBlue, isDark)

    // Protective outer ring
    drawCircle(
        color = VeloraLavender.copy(alpha = 0.22f),
        radius = r * 0.96f,
        center = c,
        style = Stroke(width = 2f),
    )
    drawArc(
        brush = Brush.sweepGradient(listOf(VeloraPurple, VeloraBlue, VeloraAmber, VeloraPurple)),
        startAngle = 140f,
        sweepAngle = 260f,
        useCenter = false,
        topLeft = Offset(c.x - r * 0.80f, c.y - r * 0.80f),
        size = Size(r * 1.60f, r * 1.60f),
        style = Stroke(width = 3f, cap = StrokeCap.Round),
    )

    // Soft rounded shield silhouette
    val shield = Path().apply {
        moveTo(c.x, h * 0.19f)
        cubicTo(w * 0.68f, h * 0.22f, w * 0.75f, h * 0.30f, w * 0.74f, h * 0.49f)
        cubicTo(w * 0.73f, h * 0.67f, w * 0.60f, h * 0.77f, c.x, h * 0.82f)
        cubicTo(w * 0.40f, h * 0.77f, w * 0.27f, h * 0.67f, w * 0.26f, h * 0.49f)
        cubicTo(w * 0.25f, h * 0.30f, w * 0.32f, h * 0.22f, c.x, h * 0.19f)
        close()
    }
    drawPath(path = shield, color = cardFill)
    drawPath(
        path = shield,
        brush = Brush.linearGradient(
            colors = listOf(VeloraLavender, VeloraPurple, VeloraBlue),
            start = Offset(c.x, h * 0.19f),
            end = Offset(c.x, h * 0.82f),
        ),
        style = Stroke(width = 3.5f, join = StrokeJoin.Round),
    )

    // Minimal lock emblem inside the shield
    val shackleW = r * 0.34f
    val shackleH = r * 0.32f
    drawArc(
        color = VeloraLavender,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(c.x - shackleW / 2f, c.y - shackleH * 0.92f),
        size = Size(shackleW, shackleH),
        style = Stroke(width = (r * 0.085f).coerceAtLeast(4f), cap = StrokeCap.Round),
    )
    val bodyW = r * 0.50f
    val bodyH = r * 0.40f
    drawRoundRect(
        brush = Brush.linearGradient(listOf(VeloraPurple, VeloraBlue)),
        topLeft = Offset(c.x - bodyW / 2f, c.y - bodyH * 0.34f),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(r * 0.10f),
    )
    drawCircle(
        color = VeloraAmber,
        radius = r * 0.065f,
        center = Offset(c.x, c.y + bodyH * 0.12f),
    )

    drawCircle(VeloraAmber, radius = r * 0.048f, center = Offset(w * 0.20f, h * 0.28f))
    drawCircle(VeloraLavender, radius = r * 0.042f, center = Offset(w * 0.82f, h * 0.34f))
}

private fun DrawScope.drawEmptyJournal(cardFill: Color, lineColor: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.42f

    drawSoftAura(Offset(w * 0.48f, h * 0.48f), r * 1.2f, VeloraPurple, isDark)
    drawSoftAura(Offset(w * 0.66f, h * 0.36f), r * 0.72f, VeloraAmber, isDark)

    // Warm rising orb
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(VeloraAmber, VeloraCoral.copy(alpha = 0.85f)),
            center = Offset(w * 0.64f, h * 0.32f),
            radius = r * 0.30f,
        ),
        radius = r * 0.22f,
        center = Offset(w * 0.64f, h * 0.32f),
    )

    // Open blank journal sheet
    rotate(degrees = -5f, pivot = c) {
        val pw = w * 0.54f
        val ph = h * 0.48f
        val pl = (w - pw) / 2f
        val pt = h * 0.30f
        drawRoundRect(
            color = cardFill,
            topLeft = Offset(pl, pt),
            size = Size(pw, ph),
            cornerRadius = CornerRadius(r * 0.18f),
        )
        drawRoundRect(
            brush = Brush.linearGradient(listOf(VeloraPurple, VeloraBlue)),
            topLeft = Offset(pl, pt),
            size = Size(pw, ph),
            cornerRadius = CornerRadius(r * 0.18f),
            style = Stroke(width = 3f),
        )
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(VeloraPurple, VeloraAmber)),
            topLeft = Offset(pl + pw * 0.16f, pt + ph * 0.28f),
            size = Size(pw * 0.42f, 6f),
            cornerRadius = CornerRadius(3f),
        )
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(pl + pw * 0.16f, pt + ph * 0.50f),
            size = Size(pw * 0.66f, 5f),
            cornerRadius = CornerRadius(3f),
        )
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(pl + pw * 0.16f, pt + ph * 0.66f),
            size = Size(pw * 0.48f, 5f),
            cornerRadius = CornerRadius(3f),
        )
    }

    // Flowing expressive pen stroke below
    val wave = Path().apply {
        moveTo(w * 0.14f, h * 0.80f)
        cubicTo(w * 0.36f, h * 0.68f, w * 0.64f, h * 0.90f, w * 0.86f, h * 0.74f)
    }
    drawPath(
        path = wave,
        brush = Brush.horizontalGradient(listOf(VeloraPurple, VeloraBlue, VeloraAmber)),
        style = Stroke(width = 4f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawSearchIdle(lineColor: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w * 0.46f, h * 0.45f)
    val r = minOf(w, h) * 0.26f

    drawSoftAura(c, r * 2.1f, VeloraBlue, isDark)
    drawSoftAura(Offset(w * 0.66f, h * 0.34f), r * 1.4f, VeloraPurple, isDark)

    // Constellation dots & connecting line
    val p1 = Offset(w * 0.20f, h * 0.34f)
    val p2 = Offset(w * 0.46f, h * 0.45f)
    val p3 = Offset(w * 0.74f, h * 0.30f)
    val p4 = Offset(w * 0.32f, h * 0.72f)
    drawLine(lineColor, p1, p2, strokeWidth = 2f)
    drawLine(lineColor, p2, p3, strokeWidth = 2f)
    drawLine(lineColor, p2, p4, strokeWidth = 2f)
    drawCircle(VeloraLavender, radius = 5.5f, center = p1)
    drawCircle(VeloraAmber, radius = 7f, center = p3)
    drawCircle(VeloraCoral, radius = 5.5f, center = p4)

    // Magnifying lens
    drawCircle(
        brush = Brush.linearGradient(listOf(VeloraPurple.copy(alpha = 0.22f), VeloraBlue.copy(alpha = 0.16f))),
        radius = r,
        center = c,
    )
    drawCircle(
        brush = Brush.linearGradient(listOf(VeloraLavender, VeloraBlue)),
        radius = r,
        center = c,
        style = Stroke(width = 4.5f),
    )
    drawLine(
        brush = Brush.linearGradient(listOf(VeloraBlue, VeloraPurple)),
        start = Offset(c.x + r * 0.72f, c.y + r * 0.72f),
        end = Offset(c.x + r * 1.42f, c.y + r * 1.42f),
        strokeWidth = 7f,
        cap = StrokeCap.Round,
    )
    drawCircle(VeloraPureWhite.copy(alpha = 0.75f), radius = 4.5f, center = p2)
}

private fun DrawScope.drawSearchNone(lineColor: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.34f

    drawSoftAura(c, r * 1.6f, VeloraPurple, isDark)

    drawArc(
        brush = Brush.sweepGradient(listOf(VeloraLavender.copy(alpha = 0.65f), VeloraCoral.copy(alpha = 0.55f), Color.Transparent)),
        startAngle = 200f,
        sweepAngle = 230f,
        useCenter = false,
        topLeft = Offset(c.x - r, c.y - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = 4f, cap = StrokeCap.Round),
    )
    drawArc(
        color = lineColor,
        startAngle = 40f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(c.x - r * 0.62f, c.y - r * 0.62f),
        size = Size(r * 1.24f, r * 1.24f),
        style = Stroke(width = 3f, cap = StrokeCap.Round),
    )
    drawCircle(VeloraCoral.copy(alpha = 0.85f), radius = 6f, center = Offset(c.x + r * 0.55f, c.y - r * 0.45f))
    drawCircle(VeloraBlue.copy(alpha = 0.75f), radius = 5f, center = Offset(c.x - r * 0.58f, c.y + r * 0.48f))
    drawCircle(VeloraAmber.copy(alpha = 0.8f), radius = 4f, center = c)
}

private fun DrawScope.drawEmptyCalendar(cardFill: Color, lineColor: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.38f

    drawSoftAura(c, r * 1.4f, VeloraBlue, isDark)
    drawSoftAura(Offset(w * 0.68f, h * 0.30f), r * 0.8f, VeloraAmber, isDark)

    rotate(degrees = 4f, pivot = c) {
        val cw = w * 0.56f
        val ch = h * 0.52f
        val cl = (w - cw) / 2f
        val ct = (h - ch) / 2f + h * 0.03f
        drawRoundRect(
            color = cardFill,
            topLeft = Offset(cl, ct),
            size = Size(cw, ch),
            cornerRadius = CornerRadius(r * 0.22f),
        )
        drawRoundRect(
            brush = Brush.linearGradient(listOf(VeloraPurple, VeloraBlue)),
            topLeft = Offset(cl, ct),
            size = Size(cw, ch),
            cornerRadius = CornerRadius(r * 0.22f),
            style = Stroke(width = 3f),
        )
        // Top header bar
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(VeloraPurple.copy(alpha = 0.8f), VeloraBlue.copy(alpha = 0.8f))),
            topLeft = Offset(cl, ct),
            size = Size(cw, ch * 0.26f),
            cornerRadius = CornerRadius(r * 0.22f),
        )
        // Minimal unwritten day lines
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(cl + cw * 0.18f, ct + ch * 0.48f),
            size = Size(cw * 0.64f, 5f),
            cornerRadius = CornerRadius(3f),
        )
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(cl + cw * 0.18f, ct + ch * 0.66f),
            size = Size(cw * 0.40f, 5f),
            cornerRadius = CornerRadius(3f),
        )
        drawCircle(VeloraAmber, radius = 6f, center = Offset(cl + cw * 0.76f, ct + ch * 0.69f))
    }
}

private fun DrawScope.drawEmptyTags(cardFill: Color, cardFillAlt: Color, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = minOf(w, h) * 0.38f

    drawSoftAura(c, r * 1.45f, VeloraPurple, isDark)
    drawSoftAura(Offset(w * 0.64f, h * 0.64f), r * 0.9f, VeloraCoral, isDark)

    val pills = listOf(
        Triple(-12f, Offset(w * 0.18f, h * 0.30f), VeloraAmber),
        Triple(8f, Offset(w * 0.34f, h * 0.46f), VeloraBlue),
        Triple(-4f, Offset(w * 0.22f, h * 0.60f), VeloraPurple),
    )
    pills.forEachIndexed { idx, (angle, topLeft, accent) ->
        val pw = w * (0.48f + idx * 0.04f)
        val ph = h * 0.17f
        rotate(degrees = angle, pivot = Offset(topLeft.x + pw / 2f, topLeft.y + ph / 2f)) {
            drawRoundRect(
                color = if (idx == 1) cardFill else cardFillAlt,
                topLeft = topLeft,
                size = Size(pw, ph),
                cornerRadius = CornerRadius(ph / 2f),
            )
            drawRoundRect(
                color = accent,
                topLeft = topLeft,
                size = Size(pw, ph),
                cornerRadius = CornerRadius(ph / 2f),
                style = Stroke(width = 2.8f),
            )
            drawCircle(
                color = accent,
                radius = ph * 0.20f,
                center = Offset(topLeft.x + ph * 0.48f, topLeft.y + ph / 2f),
            )
        }
    }
}

/**
 * Reusable calm empty-state layout combining a custom VELORA illustration, headline, subtitle,
 * and optional call-to-action button.
 */
@Composable
fun VeloraEmptyState(
    illustration: VeloraIllustrationKind,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    illustrationSize: Dp = 152.dp,
    titleTestTag: String? = null,
    subtitleTestTag: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.widthIn(max = 340.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VeloraIllustration(
            kind = illustration,
            size = illustrationSize,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = if (titleTestTag != null) Modifier.testTag(titleTestTag) else Modifier,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = if (subtitleTestTag != null) Modifier.testTag(subtitleTestTag) else Modifier,
            )
        }
        if (action != null) {
            Spacer(modifier = Modifier.height(22.dp))
            action()
        }
    }
}
