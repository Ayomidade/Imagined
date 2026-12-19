package com.ayomidade.journal.android.year

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Localized text labels supplied to [YearRecapCardRenderer] so zero user-facing copy is hardcoded.
 */
data class RecapCardLabels(
    val title: String,
    val subtitle: String,
    val daysWrittenLabel: String,
    val longestStreakLabel: String,
    val averageMoodLabel: String,
    val entriesLabel: String,
    val footerText: String,
    val formatDaysValue: (Int) -> String,
    val formatStreakValue: (Int) -> String,
    val formatAverageMoodValue: (Double) -> String,
    val formatEntriesValue: (Int) -> String,
)

/**
 * Renders the privacy-by-construction recap card onto a bounded [Bitmap] using [Canvas]
 * and writes metadata-free PNG files exclusively into private cache (`recap_share/`).
 */
object YearRecapCardRenderer {

    const val SHARE_CACHE_DIR = "recap_share"
    private const val LITE_MODE_SCALE = 0.75f
    private const val MAX_BITMAP_BYTES = 10L * 1024L * 1024L

    fun computeRenderDimensions(
        format: RecapCardFormat,
        isLiteMode: Boolean,
    ): Pair<Int, Int> {
        val baseScale = if (isLiteMode) LITE_MODE_SCALE else 1f
        var w = (format.widthPx * baseScale).roundToInt().coerceAtLeast(360)
        var h = (format.heightPx * baseScale).roundToInt().coerceAtLeast(360)
        val estimatedBytes = w.toLong() * h.toLong() * 4L
        if (estimatedBytes > MAX_BITMAP_BYTES) {
            val factor = kotlin.math.sqrt(MAX_BITMAP_BYTES.toDouble() / estimatedBytes.toDouble())
            w = (w * factor).roundToInt().coerceAtLeast(360)
            h = (h * factor).roundToInt().coerceAtLeast(360)
        }
        return w to h
    }

    fun renderBitmap(
        data: RecapCardData,
        options: RecapCardOptions,
        labels: RecapCardLabels,
        isLiteMode: Boolean = false,
        overrideDimensions: Pair<Int, Int>? = null,
    ): Bitmap {
        val (width, height) = overrideDimensions ?: computeRenderDimensions(options.format, isLiteMode)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCard(canvas, width.toFloat(), height.toFloat(), data, options, labels)
        return bitmap
    }

    suspend fun renderToShareFile(
        context: Context,
        data: RecapCardData,
        options: RecapCardOptions,
        labels: RecapCardLabels,
        isLiteMode: Boolean,
    ): File = withContext(Dispatchers.Default) {
        val bitmap = renderBitmap(
            data = data,
            options = options,
            labels = labels,
            isLiteMode = isLiteMode,
        )
        try {
            withContext(Dispatchers.IO) {
                val dir = shareCacheDir(context)
                dir.mkdirs()
                val file = File(dir, "velora_year_${data.year}_${UUID.randomUUID().toString().take(8)}.png")
                FileOutputStream(file).use { out ->
                    // Fresh PNG encode strips all external EXIF/text metadata.
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                }
                file
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun shareCacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, SHARE_CACHE_DIR)

    fun clearShareCache(context: Context) {
        runCatching {
            val dir = shareCacheDir(context)
            if (dir.exists()) {
                dir.listFiles()?.forEach { child ->
                    if (child.isFile) {
                        child.delete()
                    } else {
                        child.deleteRecursively()
                    }
                }
            }
        }
    }

    fun deleteTempFile(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    private fun drawCard(
        canvas: Canvas,
        width: Float,
        height: Float,
        data: RecapCardData,
        options: RecapCardOptions,
        labels: RecapCardLabels,
    ) {
        val isStory = height > width * 1.2f
        val unit = min(width, height) / 1080f

        // Background: deep Velora ink
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_INK_ARGB
        }
        canvas.drawRect(0f, 0f, width, height, bgPaint)

        // Subtle warm glow accent in upper-right corner
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_AMBER_ARGB
            alpha = 26
        }
        canvas.drawCircle(width * 0.88f, height * 0.12f, min(width, height) * 0.34f, glowPaint)

        val outerPad = width * 0.08f
        val contentLeft = outerPad
        val contentRight = width - outerPad
        val contentWidth = contentRight - contentLeft

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_INK_SURFACE_ARGB
            style = Paint.Style.FILL
        }
        val frameStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33F7F2E8
            style = Paint.Style.STROKE
            strokeWidth = 2f * unit
        }
        val frameRect = RectF(
            outerPad * 0.65f,
            height * (if (isStory) 0.055f else 0.06f),
            width - outerPad * 0.65f,
            height * (if (isStory) 0.945f else 0.94f),
        )
        canvas.drawRoundRect(frameRect, 40f * unit, 40f * unit, framePaint)
        canvas.drawRoundRect(frameRect, 40f * unit, 40f * unit, frameStroke)

        // Accent bar
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_AMBER_ARGB
        }
        var cursorY = frameRect.top + (if (isStory) 88f else 56f) * unit
        canvas.drawRoundRect(
            RectF(contentLeft, cursorY, contentLeft + 76f * unit, cursorY + 8f * unit),
            4f * unit,
            4f * unit,
            accentPaint,
        )
        cursorY += (if (isStory) 94f else 68f) * unit

        // Year headline
        val yearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_AMBER_ARGB
            textSize = (if (isStory) 116f else 84f) * unit
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(data.year.toString(), contentLeft, cursorY, yearPaint)
        cursorY += (if (isStory) 56f else 42f) * unit

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_CREAM_ARGB
            textSize = (if (isStory) 48f else 36f) * unit
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(labels.title, contentLeft, cursorY, titlePaint)
        cursorY += (if (isStory) 38f else 28f) * unit

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = YearPixelPalette.CARD_CREAM_MUTED_ARGB
            textSize = (if (isStory) 28f else 22f) * unit
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(labels.subtitle, contentLeft, cursorY, subtitlePaint)
        cursorY += (if (isStory) 54f else 36f) * unit

        // Collect selected metric tiles strictly matching RecapCardOptions
        val metricItems = ArrayList<Pair<String, String>>(4)
        if (options.showDaysWritten) {
            metricItems.add(labels.daysWrittenLabel to labels.formatDaysValue(data.daysWritten))
        }
        if (options.showLongestStreak) {
            metricItems.add(labels.longestStreakLabel to labels.formatStreakValue(data.longestStreakDays))
        }
        if (options.showAverageMood && data.averageMoodOverall != null) {
            metricItems.add(labels.averageMoodLabel to labels.formatAverageMoodValue(data.averageMoodOverall))
        }
        if (options.showEntryCounts) {
            metricItems.add(labels.entriesLabel to labels.formatEntriesValue(data.entryCount))
        }

        val footerReserve = if (options.showFooter) (if (isStory) 96f else 66f) * unit else 40f * unit
        val metricsReserve = when {
            metricItems.isEmpty() -> 0f
            metricItems.size <= 2 -> (if (isStory) 190f else 132f) * unit
            else -> (if (isStory) 365f else 238f) * unit
        }
        val availableBottom = frameRect.bottom - footerReserve

        // Optional pixel grid
        if (options.showPixelGrid) {
            val maxGridHeight = (availableBottom - cursorY - metricsReserve - 24f * unit)
                .coerceAtLeast(180f * unit)
            val drawnGridBottom = drawPixelGrid(
                canvas = canvas,
                left = contentLeft,
                top = cursorY,
                width = contentWidth,
                maxHeight = maxGridHeight,
                data = data,
                unit = unit,
            )
            cursorY = drawnGridBottom + (if (isStory) 48f else 28f) * unit
        } else {
            cursorY += (if (isStory) 40f else 20f) * unit
        }

        // Optional metric tiles (2-column layout)
        if (metricItems.isNotEmpty()) {
            val tileGap = 20f * unit
            val tileWidth = (contentWidth - tileGap) / 2f
            val tileHeight = (if (isStory) 144f else 104f) * unit
            val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x1AFFF0C8
                style = Paint.Style.FILL
            }
            val tileBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x33FFB547
                style = Paint.Style.STROKE
                strokeWidth = 2f * unit
            }
            val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = YearPixelPalette.CARD_CREAM_ARGB
                textSize = (if (isStory) 48f else 36f) * unit
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = YearPixelPalette.CARD_CREAM_MUTED_ARGB
                textSize = (if (isStory) 24f else 20f) * unit
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            metricItems.forEachIndexed { index, (label, value) ->
                val col = index % 2
                val row = index / 2
                val x = contentLeft + col * (tileWidth + tileGap)
                val y = cursorY + row * (tileHeight + tileGap)
                val rect = RectF(x, y, x + tileWidth, y + tileHeight)
                canvas.drawRoundRect(rect, 22f * unit, 22f * unit, tileBg)
                canvas.drawRoundRect(rect, 22f * unit, 22f * unit, tileBorder)
                canvas.drawText(
                    ellipsize(value, valuePaint, tileWidth - 36f * unit),
                    x + 24f * unit,
                    y + tileHeight * 0.50f,
                    valuePaint,
                )
                canvas.drawText(
                    ellipsize(label, labelPaint, tileWidth - 36f * unit),
                    x + 24f * unit,
                    y + tileHeight * 0.78f,
                    labelPaint,
                )
            }
        }

        // Optional footer ("Made with Velora")
        if (options.showFooter) {
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = YearPixelPalette.CARD_CREAM_MUTED_ARGB
                textSize = (if (isStory) 26f else 21f) * unit
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x26F7F2E8
                strokeWidth = 1.5f * unit
            }
            val footerBaseline = frameRect.bottom - (if (isStory) 40f else 26f) * unit
            canvas.drawLine(
                contentLeft,
                footerBaseline - (if (isStory) 44f else 32f) * unit,
                contentRight,
                footerBaseline - (if (isStory) 44f else 32f) * unit,
                dividerPaint,
            )
            canvas.drawText(labels.footerText, width / 2f, footerBaseline, footerPaint)
        }
    }

    private fun drawPixelGrid(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        maxHeight: Float,
        data: RecapCardData,
        unit: Float,
    ): Float {
        val cols = 12
        val maxRows = 31
        val cellGap = 4f * unit
        val maxCellW = (width - cellGap * (cols - 1)) / cols
        val maxCellH = (maxHeight - cellGap * (maxRows - 1)) / maxRows
        val cellSize = min(maxCellW, maxCellH).coerceAtLeast(6f * unit)
        val gridWidth = cellSize * cols + cellGap * (cols - 1)
        val gridHeight = cellSize * maxRows + cellGap * (maxRows - 1)
        val startX = left + (width - gridWidth) / 2f
        val startY = top + (maxHeight - gridHeight).coerceAtLeast(0f) / 2f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val corner = (cellSize * 0.22f).coerceAtLeast(2f * unit)

        var dayIndex = 0
        for (monthIdx in 0 until 12) {
            val length = data.monthLengths.getOrElse(monthIdx) { 30 }
            for (dayIdx in 0 until length) {
                val step = data.dayMoodSteps.getOrNull(dayIndex)
                val hasUnrated = data.dayHasUnratedEntry.getOrNull(dayIndex) ?: false
                dayIndex++

                val x = startX + monthIdx * (cellSize + cellGap)
                val y = startY + dayIdx * (cellSize + cellGap)
                val argb = YearPixelPalette.argbForStep(
                    step = step,
                    hasEntriesWithoutMood = hasUnrated,
                    isDark = true,
                )
                fillPaint.color = argb
                canvas.drawRoundRect(RectF(x, y, x + cellSize, y + cellSize), corner, corner, fillPaint)

                if (cellSize >= 13f * unit && step != null) {
                    val glyph = MoodPixelGlyph.forStep(step)
                    glyphPaint.color = YearPixelPalette.glyphTintArgbForBackground(argb)
                    drawGlyphOnCanvas(canvas, glyph, x + cellSize / 2f, y + cellSize / 2f, cellSize * 0.22f, glyphPaint)
                }
            }
        }
        return startY + gridHeight
    }

    private fun drawGlyphOnCanvas(
        canvas: Canvas,
        glyph: MoodPixelGlyph,
        cx: Float,
        cy: Float,
        r: Float,
        paint: Paint,
    ) {
        when (glyph) {
            MoodPixelGlyph.BAR -> {
                canvas.drawRect(cx - r, cy - r * 0.35f, cx + r, cy + r * 0.35f, paint)
            }
            MoodPixelGlyph.TRIANGLE_DOWN -> {
                val path = Path().apply {
                    moveTo(cx - r, cy - r * 0.65f)
                    lineTo(cx + r, cy - r * 0.65f)
                    lineTo(cx, cy + r * 0.9f)
                    close()
                }
                canvas.drawPath(path, paint)
            }
            MoodPixelGlyph.CIRCLE -> {
                canvas.drawCircle(cx, cy, r * 0.8f, paint)
            }
            MoodPixelGlyph.DIAMOND -> {
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                canvas.drawPath(path, paint)
            }
            MoodPixelGlyph.SPARK -> {
                val thick = r * 0.42f
                canvas.drawRect(cx - thick, cy - r, cx + thick, cy + r, paint)
                canvas.drawRect(cx - r, cy - thick, cx + r, cy + thick, paint)
            }
            MoodPixelGlyph.UNRATED_RING -> {
                canvas.drawCircle(cx, cy, r * 0.5f, paint)
            }
            MoodPixelGlyph.NONE -> Unit
        }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val suffix = "..."
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
            end--
        }
        return if (end <= 0) suffix else text.substring(0, end) + suffix
    }

    fun formatAverageMood(avg: Double, locale: Locale = Locale.getDefault()): String {
        val formatter = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
        return formatter.format(avg)
    }
}
