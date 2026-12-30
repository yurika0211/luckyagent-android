package com.luckyagent.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalCloverColors = staticCompositionLocalOf { CloverLightColors }
val LocalCloverIsDark = staticCompositionLocalOf { false }
val LocalCloverProseTypography = staticCompositionLocalOf { cloverProseTypography() }
val LocalCloverFontFamilyId = staticCompositionLocalOf { DEFAULT_FONT_FAMILY }

private val LightColors = lightColorScheme(
    primary = CloverLightColors.accent,
    onPrimary = CloverLightColors.onAccent,
    primaryContainer = CloverLightColors.accentSoft,
    onPrimaryContainer = CloverLightColors.leafInk,
    secondary = CloverLightColors.accent,
    onSecondary = CloverLightColors.onAccent,
    secondaryContainer = CloverLightColors.accentSoft,
    onSecondaryContainer = CloverLightColors.leafInk,
    tertiary = CloverLightColors.info,
    onTertiary = CloverLightColors.onAccent,
    tertiaryContainer = CloverLightColors.infoSoft,
    onTertiaryContainer = CloverLightColors.text,
    background = CloverLightColors.bg,
    onBackground = CloverLightColors.text,
    surface = CloverLightColors.surface,
    onSurface = CloverLightColors.text,
    surfaceVariant = CloverLightColors.surfaceAlt,
    onSurfaceVariant = CloverLightColors.textSecondary,
    surfaceContainerLowest = CloverLightColors.surface,
    surfaceContainerLow = CloverLightColors.bg,
    surfaceContainer = CloverLightColors.surfaceAlt,
    surfaceContainerHigh = CloverLightColors.surfaceMuted,
    surfaceContainerHighest = CloverLightColors.border,
    outline = CloverLightColors.borderStrong,
    outlineVariant = CloverLightColors.border,
    error = CloverLightColors.danger,
    onError = CloverLightColors.onDanger,
    errorContainer = CloverLightColors.dangerSoft,
    onErrorContainer = CloverLightColors.danger,
)

private val DarkColors = darkColorScheme(
    primary = CloverDarkColors.accent,
    onPrimary = CloverDarkColors.onAccent,
    primaryContainer = CloverDarkColors.accentSoft,
    onPrimaryContainer = CloverDarkColors.text,
    secondary = CloverDarkColors.accent,
    onSecondary = CloverDarkColors.onAccent,
    secondaryContainer = CloverDarkColors.accentSoft,
    onSecondaryContainer = CloverDarkColors.text,
    tertiary = CloverDarkColors.info,
    onTertiary = Color(0xFF0B1922),
    tertiaryContainer = CloverDarkColors.infoSoft,
    onTertiaryContainer = CloverDarkColors.text,
    background = CloverDarkColors.bg,
    onBackground = CloverDarkColors.text,
    surface = CloverDarkColors.surface,
    onSurface = CloverDarkColors.text,
    surfaceVariant = CloverDarkColors.surfaceAlt,
    onSurfaceVariant = CloverDarkColors.textSecondary,
    surfaceContainerLowest = CloverDarkColors.surfaceMuted,
    surfaceContainerLow = CloverDarkColors.bg,
    surfaceContainer = CloverDarkColors.surfaceAlt,
    surfaceContainerHigh = CloverDarkColors.surface,
    surfaceContainerHighest = CloverDarkColors.surfaceElevated,
    outline = CloverDarkColors.borderStrong,
    outlineVariant = CloverDarkColors.border,
    error = CloverDarkColors.danger,
    onError = CloverDarkColors.onDanger,
    errorContainer = CloverDarkColors.dangerSoft,
    onErrorContainer = CloverDarkColors.danger,
)

fun cloverColorScheme(darkTheme: Boolean): ColorScheme = if (darkTheme) DarkColors else LightColors

fun normalizeThemeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "light" -> "light"
    "dark" -> "dark"
    else -> "system"
}

fun resolveDarkTheme(themeMode: String, systemDark: Boolean): Boolean = when (normalizeThemeMode(themeMode)) {
    "dark" -> true
    "light" -> false
    else -> systemDark
}

object CloverTheme {
    val colors: CloverColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCloverColors.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalCloverIsDark.current

    val prose: CloverProseTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalCloverProseTypography.current

    val fontFamilyId: String
        @Composable
        @ReadOnlyComposable
        get() = LocalCloverFontFamilyId.current
}

@Composable
fun CloverTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    fontFamily: String = DEFAULT_FONT_FAMILY,
    content: @Composable () -> Unit,
) {
    val normalizedFont = normalizeFontFamily(fontFamily)
    val cloverColors = if (darkTheme) CloverDarkColors else CloverLightColors
    val uiTypography = cloverTypography(fontScale, cloverUiFontFamily(normalizedFont))
    val proseTypography = cloverProseTypography(fontScale, cloverProseFontFamily(normalizedFont))
    CompositionLocalProvider(
        LocalCloverColors provides cloverColors,
        LocalCloverIsDark provides darkTheme,
        LocalCloverProseTypography provides proseTypography,
        LocalCloverFontFamilyId provides normalizedFont,
    ) {
        MaterialTheme(
            colorScheme = cloverColorScheme(darkTheme),
            typography = uiTypography,
            shapes = CloverShapes,
            content = content,
        )
    }
}
