package com.ayomidade.journal.android.year

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import com.ayomidade.journal.android.model.Mood
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Secondary non-color cue paired with each mood step so mood is never conveyed by color alone.
 */
enum class MoodPixelGlyph(val moodValue: Int?) {
    NONE(null),
    UNRATED_RING(null),
    BAR(1),
    TRIANGLE_DOWN(2),
    CIRCLE(3),
    DIAMOND(4),
    SPARK(5),
    ;

    companion object {
        fun forStep(step: Int?): MoodPixelGlyph = when (step) {
            1 -> BAR
            2 -> TRIANGLE_DOWN
            3 -> CIRCLE
            4 -> DIAMOND
            5 -> SPARK
            else -> NONE
        }
    }
}

/**
 * Five-step brand-tied palette (ink, amber, cream) with strictly increasing relative luminance
 * from step 1 (Rough) to step 5 (Bright), designed to remain distinguishable in light mode,
 * dark mode, and for color-blind users.
 */
object YearPixelPalette {

    // Light theme: deep ink -> muted indigo -> warm bronze -> rich amber -> bright sunlit amber
    const val LIGHT_STEP_1_ARGB: Int = 0xFF1B1E3D.toInt()
    const val LIGHT_STEP_2_ARGB: Int = 0xFF474E78.toInt()
    const val LIGHT_STEP_3_ARGB: Int = 0xFF8C6B3E.toInt()
    const val LIGHT_STEP_4_ARGB: Int = 0xFFCE922B.toInt()
    const val LIGHT_STEP_5_ARGB: Int = 0xFFFFD885.toInt()
    const val LIGHT_NO_MOOD_ENTRY_ARGB: Int = 0xFFD9D5E8.toInt()
    const val LIGHT_EMPTY_ARGB: Int = 0xFFEEEBF7.toInt()
    const val LIGHT_BORDER_ARGB: Int = 0xFFCFCBE0.toInt()
    const val LIGHT_TODAY_RING_ARGB: Int = 0xFF101126.toInt()

    // Dark theme: visible indigo-ink -> warm slate -> bronze -> luminous amber -> warm cream
    const val DARK_STEP_1_ARGB: Int = 0xFF2D3260.toInt()
    const val DARK_STEP_2_ARGB: Int = 0xFF565980.toInt()
    const val DARK_STEP_3_ARGB: Int = 0xFF967346.toInt()
    const val DARK_STEP_4_ARGB: Int = 0xFFD99B34.toInt()
    const val DARK_STEP_5_ARGB: Int = 0xFFFFF0C8.toInt()
    const val DARK_NO_MOOD_ENTRY_ARGB: Int = 0xFF282B4D.toInt()
    const val DARK_EMPTY_ARGB: Int = 0xFF181B36.toInt()
    const val DARK_BORDER_ARGB: Int = 0xFF3E426E.toInt()
    const val DARK_TODAY_RING_ARGB: Int = 0xFFFFB547.toInt()

    // Brand card colors (ink, amber, cream)
    const val CARD_INK_ARGB: Int = 0xFF101126.toInt()
    const val CARD_INK_SURFACE_ARGB: Int = 0xFF191C3B.toInt()
    const val CARD_AMBER_ARGB: Int = 0xFFFFB547.toInt()
    const val CARD_CREAM_ARGB: Int = 0xFFF7F2E8.toInt()
    const val CARD_CREAM_MUTED_ARGB: Int = 0xFFC9C3B8.toInt()

    val lightStepsArgb: List<Int> = listOf(
        LIGHT_STEP_1_ARGB,
        LIGHT_STEP_2_ARGB,
        LIGHT_STEP_3_ARGB,
        LIGHT_STEP_4_ARGB,
        LIGHT_STEP_5_ARGB,
    )

    val darkStepsArgb: List<Int> = listOf(
        DARK_STEP_1_ARGB,
        DARK_STEP_2_ARGB,
        DARK_STEP_3_ARGB,
        DARK_STEP_4_ARGB,
        DARK_STEP_5_ARGB,
    )

    /** Maps a nullable average mood (1.0..5.0) to a discrete step 1..5, or null for no mood. */
    fun stepFor(averageMood: Double?): Int? {
        if (averageMood == null || averageMood.isNaN()) return null
        return averageMood.roundToInt().coerceIn(1, 5)
    }

    fun moodForStep(step: Int?): Mood? = step?.let { Mood.fromValue(it.coerceIn(1, 5)) }

    fun argbForStep(step: Int?, hasEntriesWithoutMood: Boolean, isDark: Boolean): Int {
        if (step == null) {
            return if (hasEntriesWithoutMood) {
                if (isDark) DARK_NO_MOOD_ENTRY_ARGB else LIGHT_NO_MOOD_ENTRY_ARGB
            } else {
                if (isDark) DARK_EMPTY_ARGB else LIGHT_EMPTY_ARGB
            }
        }
        val steps = if (isDark) darkStepsArgb else lightStepsArgb
        return steps[(step - 1).coerceIn(0, 4)]
    }

    fun colorForStep(step: Int?, hasEntriesWithoutMood: Boolean, isDark: Boolean): Color =
        Color(argbForStep(step, hasEntriesWithoutMood, isDark))

    fun colorFor(averageMood: Double?, hasEntriesWithoutMood: Boolean, isDark: Boolean): Color =
        colorForStep(stepFor(averageMood), hasEntriesWithoutMood, isDark)

    fun borderColor(isDark: Boolean): Color =
        Color(if (isDark) DARK_BORDER_ARGB else LIGHT_BORDER_ARGB)

    fun todayRingColor(isDark: Boolean): Color =
        Color(if (isDark) DARK_TODAY_RING_ARGB else LIGHT_TODAY_RING_ARGB)

    fun glyphFor(averageMood: Double?, hasEntriesWithoutMood: Boolean): MoodPixelGlyph {
        val step = stepFor(averageMood)
        return when {
            step != null -> MoodPixelGlyph.forStep(step)
            hasEntriesWithoutMood -> MoodPixelGlyph.UNRATED_RING
            else -> MoodPixelGlyph.NONE
        }
    }

    fun glyphTintArgbForBackground(backgroundArgb: Int): Int {
        return if (relativeLuminance(backgroundArgb) >= 0.30) {
            CARD_INK_ARGB
        } else {
            CARD_CREAM_ARGB
        }
    }

    fun glyphTintFor(backgroundColor: Color): Color =
        Color(glyphTintArgbForBackground(backgroundColorToArgb(backgroundColor)))

    private fun backgroundColorToArgb(color: Color): Int {
        val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return AndroidColor.argb(a, r, g, b)
    }

    /** WCAG 2.1 relative luminance in 0.0..1.0. */
    fun relativeLuminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel(AndroidColor.red(argb))
        val g = channel(AndroidColor.green(argb))
        val b = channel(AndroidColor.blue(argb))
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** Perceptual lightness L* approximation (0..100) using CIE luminance. */
    fun perceptualLightness(argb: Int): Double {
        val y = relativeLuminance(argb)
        return if (y <= 216.0 / 24389.0) {
            y * (24389.0 / 27.0)
        } else {
            116.0 * y.pow(1.0 / 3.0) - 16.0
        }
    }

    /** Minimum absolute L* difference between adjacent steps in the chosen theme palette. */
    fun minAdjacentLightnessGap(isDark: Boolean): Double {
        val steps = if (isDark) darkStepsArgb else lightStepsArgb
        return steps.zipWithNext().minOf { (a, b) ->
            abs(perceptualLightness(b) - perceptualLightness(a))
        }
    }
}
