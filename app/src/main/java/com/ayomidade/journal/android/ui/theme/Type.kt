package com.ayomidade.journal.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ayomidade.journal.android.R

/**
 * Bundled offline VELORA typography:
 * - Space Grotesk for expressive display headings and titles.
 * - Inter for crisp, legible interface copy and controls.
 * - Lora for warm, comfortable long-form journal reading and writing.
 */
val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold),
)

val LoraFontFamily = FontFamily(
    Font(R.font.lora, FontWeight.Normal),
    Font(R.font.lora, FontWeight.Medium),
    Font(R.font.lora, FontWeight.SemiBold),
)

/** Reading and writing text styles rendered in Lora for distraction-free comfort. */
val JournalReadingTitleStyle = TextStyle(
    fontFamily = LoraFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 26.sp,
    lineHeight = 35.sp,
    letterSpacing = (-0.2).sp,
)

val JournalReadingBodyStyle = TextStyle(
    fontFamily = LoraFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 17.sp,
    lineHeight = 30.sp,
    letterSpacing = 0.1.sp,
)

val JournalPreviewBodyStyle = TextStyle(
    fontFamily = LoraFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 15.sp,
    lineHeight = 23.sp,
    letterSpacing = 0.1.sp,
)

val VeloraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.15).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = JournalReadingBodyStyle,
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.15.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.35.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

/**
 * Returns typography using system Roboto/Noto fonts when displaying languages whose extended
 * diacritics (such as Yoruba/Igbo dot-below vowels and Hausa hooked letters) are not included
 * in the subsetted offline display fonts. Prevents mixed glyph heights and baselines.
 */
fun veloraTypographyFor(useSystemFonts: Boolean): Typography {
    if (!useSystemFonts) return VeloraTypography
    val sans = FontFamily.SansSerif
    val serif = FontFamily.Serif
    return VeloraTypography.copy(
        displaySmall = VeloraTypography.displaySmall.copy(fontFamily = sans),
        headlineLarge = VeloraTypography.headlineLarge.copy(fontFamily = sans),
        headlineMedium = VeloraTypography.headlineMedium.copy(fontFamily = sans),
        headlineSmall = VeloraTypography.headlineSmall.copy(fontFamily = sans),
        titleLarge = VeloraTypography.titleLarge.copy(fontFamily = sans),
        titleMedium = VeloraTypography.titleMedium.copy(fontFamily = sans),
        titleSmall = VeloraTypography.titleSmall.copy(fontFamily = sans),
        bodyLarge = VeloraTypography.bodyLarge.copy(fontFamily = serif),
        bodyMedium = VeloraTypography.bodyMedium.copy(fontFamily = sans),
        bodySmall = VeloraTypography.bodySmall.copy(fontFamily = sans),
        labelLarge = VeloraTypography.labelLarge.copy(fontFamily = sans),
        labelMedium = VeloraTypography.labelMedium.copy(fontFamily = sans),
        labelSmall = VeloraTypography.labelSmall.copy(fontFamily = sans),
    )
}

fun journalReadingTitleStyleFor(useSystemFonts: Boolean): TextStyle =
    if (useSystemFonts) JournalReadingTitleStyle.copy(fontFamily = FontFamily.Serif) else JournalReadingTitleStyle

fun journalReadingBodyStyleFor(useSystemFonts: Boolean): TextStyle =
    if (useSystemFonts) JournalReadingBodyStyle.copy(fontFamily = FontFamily.Serif) else JournalReadingBodyStyle

fun journalPreviewBodyStyleFor(useSystemFonts: Boolean): TextStyle =
    if (useSystemFonts) JournalPreviewBodyStyle.copy(fontFamily = FontFamily.Serif) else JournalPreviewBodyStyle

