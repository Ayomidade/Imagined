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
import androidx.compose.ui.platform.LocalContext
import com.ayomidade.journal.android.model.ThemeMode

val AyomidadeLightColorScheme = lightColorScheme(
    primary = BrandInk,
    onPrimary = BrandPage,
    primaryContainer = InkContainerLight,
    onPrimaryContainer = BrandInk,
    secondary = AmberDeep,
    onSecondary = BrandPage,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = AmberOnContainerLight,
    tertiary = BrandAmber,
    onTertiary = BrandInk,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = AmberOnContainerLight,
    background = BrandCream,
    onBackground = BrandInk,
    surface = BrandCream,
    onSurface = BrandInk,
    surfaceVariant = CreamContainer,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = BrandPage,
    surfaceContainerLow = CreamContainerLow,
    surfaceContainer = CreamContainer,
    surfaceContainerHigh = CreamContainerHigh,
    surfaceContainerHighest = CreamContainerHighest,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    inverseSurface = BrandInk,
    inverseOnSurface = BrandCream,
    inversePrimary = BrandAmber,
)

val AyomidadeDarkColorScheme = darkColorScheme(
    primary = BrandAmber,
    onPrimary = BrandInk,
    primaryContainer = AmberContainerDark,
    onPrimaryContainer = AmberOnContainerDark,
    secondary = BrandAmber,
    onSecondary = BrandInk,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberOnContainerDark,
    tertiary = BrandAmber,
    onTertiary = BrandInk,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    background = BrandInk,
    onBackground = BrandCream,
    surface = BrandInk,
    onSurface = BrandCream,
    surfaceVariant = InkContainer,
    onSurfaceVariant = CreamMuted,
    surfaceContainerLowest = InkDeepest,
    surfaceContainerLow = InkContainerLow,
    surfaceContainer = InkContainer,
    surfaceContainerHigh = InkContainerHigh,
    surfaceContainerHighest = InkContainerHighest,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    inverseSurface = BrandCream,
    inverseOnSurface = BrandInk,
    inversePrimary = BrandInk,
)

@Immutable
data class BrandAccents(
    val accentRibbon: Color,
    val accentText: Color,
    val pageSurface: Color,
)

val LocalBrandAccents = staticCompositionLocalOf {
    BrandAccents(
        accentRibbon = BrandAmber,
        accentText = AmberDeep,
        pageSurface = BrandPage,
    )
}

/** True when the user has enabled system reduced motion (animator duration scale == 0). */
val LocalReducedMotion = staticCompositionLocalOf { false }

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
fun AyomidadeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> AyomidadeDarkColorScheme
        else -> AyomidadeLightColorScheme
    }
    val accents = if (useDynamic) {
        BrandAccents(
            accentRibbon = colorScheme.tertiary,
            accentText = colorScheme.primary,
            pageSurface = colorScheme.surfaceContainerLow,
        )
    } else if (darkTheme) {
        BrandAccents(
            accentRibbon = BrandAmber,
            accentText = BrandAmber,
            pageSurface = InkContainerLow,
        )
    } else {
        BrandAccents(
            accentRibbon = BrandAmber,
            accentText = AmberDeep,
            pageSurface = BrandPage,
        )
    }
    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }

    CompositionLocalProvider(
        LocalBrandAccents provides accents,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AyomidadeTypography,
            shapes = AyomidadeShapes,
            content = content,
        )
    }
}
