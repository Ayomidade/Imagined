package com.ayomidade.journal.android.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.ayomidade.journal.android.model.ThemeMode

val VeloraLightColorScheme = lightColorScheme(
    primary = PurpleDeepLight,
    onPrimary = VeloraPureWhite,
    primaryContainer = PurpleContainerLight,
    onPrimaryContainer = PurpleOnContainerLight,
    secondary = BlueDeepLight,
    onSecondary = VeloraPureWhite,
    secondaryContainer = BlueContainerLight,
    onSecondaryContainer = BlueOnContainerLight,
    tertiary = AmberDeepLight,
    onTertiary = VeloraPureWhite,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberOnContainerLight,
    background = VeloraSurfaceLight,
    onBackground = VeloraMidnight,
    surface = VeloraSurfaceLight,
    onSurface = VeloraMidnight,
    surfaceVariant = LightContainer,
    onSurfaceVariant = VeloraTextMutedLight,
    surfaceContainerLowest = VeloraPageLight,
    surfaceContainerLow = LightContainerLow,
    surfaceContainer = LightContainer,
    surfaceContainerHigh = LightContainerHigh,
    surfaceContainerHighest = LightContainerHighest,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    inverseSurface = VeloraMidnight,
    inverseOnSurface = VeloraTextDark,
    inversePrimary = VeloraLavender,
)

val VeloraDarkColorScheme = darkColorScheme(
    primary = VeloraLavender,
    onPrimary = VeloraMidnight,
    primaryContainer = PurpleContainerDark,
    onPrimaryContainer = PurpleOnContainerDark,
    secondary = Color(0xFF7CB2FF),
    onSecondary = Color(0xFF071B40),
    secondaryContainer = BlueContainerDark,
    onSecondaryContainer = BlueOnContainerDark,
    tertiary = VeloraAmber,
    onTertiary = Color(0xFF2B1900),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    background = VeloraMidnight,
    onBackground = VeloraTextDark,
    surface = VeloraMidnight,
    onSurface = VeloraTextDark,
    surfaceVariant = MidnightContainer,
    onSurfaceVariant = VeloraTextMutedDark,
    surfaceContainerLowest = MidnightDeepest,
    surfaceContainerLow = MidnightContainerLow,
    surfaceContainer = MidnightContainer,
    surfaceContainerHigh = MidnightContainerHigh,
    surfaceContainerHighest = MidnightContainerHighest,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    inverseSurface = VeloraTextDark,
    inverseOnSurface = VeloraMidnight,
    inversePrimary = VeloraPurple,
)

@Immutable
data class BrandAccents(
    val accentRibbon: Color,
    val accentText: Color,
    val pageSurface: Color,
    val purple: Color,
    val blue: Color,
    val coral: Color,
    val amber: Color,
    val lavender: Color,
    val midnight: Color,
    val isDark: Boolean,
) {
    val brandGradientColors: List<Color>
        get() = listOf(purple, blue)

    val expressiveRuleColors: List<Color>
        get() = listOf(purple, blue, amber)
}

val LocalBrandAccents = staticCompositionLocalOf {
    BrandAccents(
        accentRibbon = VeloraAmber,
        accentText = PurpleDeepLight,
        pageSurface = VeloraPageLight,
        purple = VeloraPurple,
        blue = VeloraBlue,
        coral = VeloraCoral,
        amber = VeloraAmber,
        lavender = VeloraLavender,
        midnight = VeloraMidnight,
        isDark = false,
    )
}

/** True when the user has enabled system reduced motion (animator duration scale == 0). */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** True when Lite mode is active (auto-enabled on low-RAM phones or manually toggled). */
val LocalLiteMode = staticCompositionLocalOf { false }

/** Active effective language for typography, prompt packs, and locale-aware formatting. */
val LocalAppLanguage = staticCompositionLocalOf { com.ayomidade.journal.android.i18n.AppLanguage.EN }

fun isReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

@Composable
fun shouldUseDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun VeloraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    liteMode: Boolean = false,
    appLanguage: com.ayomidade.journal.android.i18n.AppLanguage = com.ayomidade.journal.android.i18n.AppLanguage.SYSTEM,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val effectiveLanguage = remember(appLanguage, context, configuration) {
        com.ayomidade.journal.android.i18n.LanguageManager.resolveEffectiveLanguage(appLanguage, context)
    }
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> VeloraDarkColorScheme
        else -> VeloraLightColorScheme
    }
    val accents = if (useDynamic) {
        BrandAccents(
            accentRibbon = VeloraAmber,
            accentText = colorScheme.primary,
            pageSurface = colorScheme.surfaceContainerLow,
            purple = colorScheme.primary,
            blue = colorScheme.secondary,
            coral = colorScheme.error,
            amber = VeloraAmber,
            lavender = colorScheme.primaryContainer,
            midnight = colorScheme.surfaceContainerLowest,
            isDark = darkTheme,
        )
    } else if (darkTheme) {
        BrandAccents(
            accentRibbon = VeloraAmber,
            accentText = VeloraLavender,
            pageSurface = MidnightContainerLow,
            purple = VeloraPurple,
            blue = VeloraBlue,
            coral = VeloraCoral,
            amber = VeloraAmber,
            lavender = VeloraLavender,
            midnight = VeloraMidnight,
            isDark = true,
        )
    } else {
        BrandAccents(
            accentRibbon = VeloraAmber,
            accentText = PurpleDeepLight,
            pageSurface = VeloraPageLight,
            purple = PurpleDeepLight,
            blue = BlueDeepLight,
            coral = VeloraCoral,
            amber = VeloraAmber,
            lavender = VeloraLavender,
            midnight = VeloraMidnight,
            isDark = false,
        )
    }
    val reducedMotion = remember(context, liteMode) { isReducedMotionEnabled(context) || liteMode }
    val typography = remember(effectiveLanguage) {
        veloraTypographyFor(effectiveLanguage.usesSystemDiacriticFonts)
    }

    CompositionLocalProvider(
        LocalBrandAccents provides accents,
        LocalReducedMotion provides reducedMotion,
        LocalLiteMode provides liteMode,
        LocalAppLanguage provides effectiveLanguage,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = VeloraShapes,
            content = content,
        )
    }
}
