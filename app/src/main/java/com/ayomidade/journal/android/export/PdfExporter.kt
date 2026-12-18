package com.ayomidade.journal.android.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.ayomidade.journal.android.model.Mood
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Generates a paginated A4 PDF using Android's built-in PdfDocument and StaticLayout.
 * Supports wrapped long text, system fonts, emoji, RTL scripts, downsampled photos, and
 * voice-note placeholders without any external PDF library.
 */
object PdfExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 48f
    private const val MARGIN_TOP = 54f
    private const val MARGIN_BOTTOM = 56f
    private const val CONTENT_WIDTH = (PAGE_WIDTH - (MARGIN_X * 2)).toInt()
    private const val MAX_IMAGE_HEIGHT = 340f
    private const val MAX_DECODE_DIM_PX = 1200

    internal suspend fun writePdf(
        output: OutputStream,
        totalEntries: Int,
        earliestDate: String?,
        latestDate: String?,
        exportDateIso: String,
        forEachEntry: suspend (consumer: suspend (ExportEntryBundle) -> Unit) -> Unit,
        mediaExists: (String) -> Boolean,
        openMedia: (String) -> InputStream,
        onProgress: (ExportProgress) -> Unit,
        checkCancelled: () -> Unit,
    ): ExportOutcome {
        val document = PdfDocument()
        var processedEntries = 0
        var renderedAttachments = 0

        val coverTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 17, 38)
            textSize = 36f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val coverSubtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 78, 109)
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val coverMetaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 42, 62)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 95, 122)
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 17, 38)
            textSize = 16f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 30, 44)
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(112, 82, 32)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        val notePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(78, 82, 108)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 124, 146)
            textSize = 9f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(218, 220, 232)
            strokeWidth = 0.8f
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(196, 138, 44)
            strokeWidth = 2.5f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var currentPage: PdfDocument.Page? = null
        var currentCanvas: Canvas? = null
        var pageNumber = 0
        var cursorY = MARGIN_TOP
        val bottomLimit = PAGE_HEIGHT - MARGIN_BOTTOM

        fun finishCurrentPage(drawFooter: Boolean) {
            val page = currentPage ?: return
            if (drawFooter && pageNumber > 1) {
                page.canvas.drawText(
                    (pageNumber - 1).toString(),
                    PAGE_WIDTH - MARGIN_X,
                    PAGE_HEIGHT - 28f,
                    footerPaint,
                )
            }
            document.finishPage(page)
            currentPage = null
            currentCanvas = null
        }

        fun startNewPage(): Canvas {
            finishCurrentPage(drawFooter = true)
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            currentCanvas = page.canvas
            cursorY = MARGIN_TOP
            return page.canvas
        }

        fun ensureSpace(height: Float): Canvas {
            val canvas = currentCanvas
            if (canvas == null || cursorY + height > bottomLimit) {
                return startNewPage()
            }
            return canvas
        }

        fun drawWrappedText(text: String, paint: TextPaint, extraAfter: Float = 0f) {
            if (text.isEmpty()) {
                cursorY += extraAfter
                return
            }
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, CONTENT_WIDTH)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2.5f, 1.15f)
                .setIncludePad(false)
                .build()

            for (line in 0 until layout.lineCount) {
                val lineTop = layout.getLineTop(line)
                val lineBottom = layout.getLineBottom(line)
                val lineHeight = (lineBottom - lineTop).toFloat().coerceAtLeast(1f)
                val canvas = ensureSpace(lineHeight)
                canvas.save()
                canvas.translate(MARGIN_X, cursorY - lineTop)
                canvas.clipRect(0f, lineTop.toFloat(), CONTENT_WIDTH.toFloat(), lineBottom.toFloat())
                layout.draw(canvas)
                canvas.restore()
                cursorY += lineHeight
            }
            cursorY += extraAfter
        }

        fun drawPhoto(uuid: String) {
            if (!mediaExists(uuid)) {
                drawWrappedText("Attachment missing", notePaint, extraAfter = 6f)
                return
            }
            val bitmap = decodeDownsampledBitmap(uuid, openMedia)
            if (bitmap == null) {
                drawWrappedText("Attachment missing", notePaint, extraAfter = 6f)
                return
            }
            try {
                val srcW = bitmap.width.coerceAtLeast(1).toFloat()
                val srcH = bitmap.height.coerceAtLeast(1).toFloat()
                val scale = minOf(CONTENT_WIDTH.toFloat() / srcW, MAX_IMAGE_HEIGHT / srcH, 1f)
                val drawW = srcW * scale
                val drawH = srcH * scale
                val canvas = ensureSpace(drawH + 8f)
                val dest = RectF(MARGIN_X, cursorY, MARGIN_X + drawW, cursorY + drawH)
                canvas.drawBitmap(bitmap, null, dest, bitmapPaint)
                cursorY += drawH + 10f
                renderedAttachments++
            } finally {
                bitmap.recycle()
            }
        }

        try {
            // Cover page (page 1)
            val coverCanvas = startNewPage()
            coverCanvas.drawLine(MARGIN_X, 240f, MARGIN_X + 64f, 240f, accentPaint)
            coverCanvas.drawText("VELORA", MARGIN_X, 290f, coverTitlePaint)
            coverCanvas.drawText("Personal journal export", MARGIN_X, 318f, coverSubtitlePaint)

            val dateRangeText = when {
                earliestDate == null || latestDate == null -> "No entries"
                earliestDate == latestDate -> earliestDate
                else -> "$earliestDate to $latestDate"
            }
            val countText = if (totalEntries == 1) "1 entry" else "$totalEntries entries"
            coverCanvas.drawText("Date range: $dateRangeText", MARGIN_X, 384f, coverMetaPaint)
            coverCanvas.drawText("Included: $countText", MARGIN_X, 406f, coverMetaPaint)
            coverCanvas.drawText("Exported on: $exportDateIso", MARGIN_X, 428f, coverMetaPaint)
            coverCanvas.drawText(
                "This file is not encrypted.",
                MARGIN_X,
                PAGE_HEIGHT - 64f,
                metaPaint,
            )
            finishCurrentPage(drawFooter = false)

            // Entry pages
            forEachEntry { entry ->
                checkCancelled()
                // Keep entry header together with at least the start of its content.
                ensureSpace(64f)
                if (cursorY > MARGIN_TOP + 1f) {
                    currentCanvas?.drawLine(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY, dividerPaint)
                    cursorY += 16f
                }

                val moodText = MarkdownExporter.moodLabel(Mood.fromValue(entry.moodValue))
                drawWrappedText("${entry.entryDate}   |   $moodText", metaPaint, extraAfter = 3f)

                val displayTitle = entry.title.ifBlank { "Untitled" }
                drawWrappedText(displayTitle, titlePaint, extraAfter = 4f)

                if (entry.tags.isNotEmpty()) {
                    val tagsLine = entry.tags.joinToString("   ") { "#$it" }
                    drawWrappedText(tagsLine, tagPaint, extraAfter = 6f)
                } else {
                    cursorY += 2f
                }

                if (entry.body.isNotEmpty()) {
                    drawWrappedText(entry.body, bodyPaint, extraAfter = 8f)
                }

                for (att in entry.attachments) {
                    checkCancelled()
                    if (att.isPhoto) {
                        drawPhoto(att.uuid)
                    } else if (att.isAudio) {
                        val label = "Voice note, ${MarkdownExporter.formatVoiceNoteDuration(att.durationMs)}"
                        drawWrappedText(label, notePaint, extraAfter = 6f)
                        renderedAttachments++
                    }
                }

                cursorY += 10f
                processedEntries++
                onProgress(
                    ExportProgress(
                        stage = ExportStage.WRITING_ENTRIES,
                        processed = processedEntries,
                        total = totalEntries,
                    ),
                )
            }

            finishCurrentPage(drawFooter = true)
            checkCancelled()
            onProgress(ExportProgress(stage = ExportStage.FINALIZING, processed = processedEntries, total = totalEntries))
            BufferedOutputStream(output, 65_536).use { buffered ->
                document.writeTo(buffered)
                buffered.flush()
            }
        } finally {
            runCatching { finishCurrentPage(drawFooter = false) }
            runCatching { document.close() }
        }

        return ExportOutcome(
            entryCount = processedEntries,
            attachmentCount = renderedAttachments,
            format = ExportFormat.PDF,
        )
    }

    private fun decodeDownsampledBitmap(
        uuid: String,
        openMedia: (String) -> InputStream,
    ): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openMedia(uuid).use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return@runCatching null

        var sampleSize = 1
        while (rawW / (sampleSize * 2) >= MAX_DECODE_DIM_PX || rawH / (sampleSize * 2) >= MAX_DECODE_DIM_PX) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        openMedia(uuid).use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        }
    }.getOrNull()
}
