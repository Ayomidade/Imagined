package com.ayomidade.journal.android.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ayomidade.journal.android.year.MoodPixelGlyph

@Composable
internal fun MoodPixelGlyphCanvas(
    glyph: MoodPixelGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawMoodPixelGlyph(glyph = glyph, tint = tint, center = center, radius = size.minDimension * 0.36f)
    }
}

internal fun DrawScope.drawMoodPixelGlyph(
    glyph: MoodPixelGlyph,
    tint: Color,
    center: Offset,
    radius: Float,
) {
    val r = radius.coerceAtLeast(1f)
    when (glyph) {
        MoodPixelGlyph.BAR -> {
            drawRect(
                color = tint,
                topLeft = Offset(center.x - r, center.y - r * 0.35f),
                size = Size(r * 2f, r * 0.7f),
            )
        }
        MoodPixelGlyph.TRIANGLE_DOWN -> {
            val path = Path().apply {
                moveTo(center.x - r, center.y - r * 0.65f)
                lineTo(center.x + r, center.y - r * 0.65f)
                lineTo(center.x, center.y + r * 0.9f)
                close()
            }
            drawPath(path = path, color = tint)
        }
        MoodPixelGlyph.CIRCLE -> {
            drawCircle(color = tint, radius = r * 0.78f, center = center)
        }
        MoodPixelGlyph.DIAMOND -> {
            val path = Path().apply {
                moveTo(center.x, center.y - r)
                lineTo(center.x + r, center.y)
                lineTo(center.x, center.y + r)
                lineTo(center.x - r, center.y)
                close()
            }
            drawPath(path = path, color = tint)
        }
        MoodPixelGlyph.SPARK -> {
            val thick = r * 0.42f
            drawRect(
                color = tint,
                topLeft = Offset(center.x - thick, center.y - r),
                size = Size(thick * 2f, r * 2f),
            )
            drawRect(
                color = tint,
                topLeft = Offset(center.x - r, center.y - thick),
                size = Size(r * 2f, thick * 2f),
            )
        }
        MoodPixelGlyph.UNRATED_RING -> {
            drawCircle(
                color = tint,
                radius = r * 0.58f,
                center = center,
                style = Stroke(width = (r * 0.30f).coerceAtLeast(1f)),
            )
        }
        MoodPixelGlyph.NONE -> Unit
    }
}
