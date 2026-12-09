package com.luckyagent.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class CloverColors(
    val isDark: Boolean,
    val bg: Color,
    val bgSide: Color,
    val surface: Color,
    val surface2: Color,
    val userBubble: Color,
    val assistantBubble: Color,
    val line: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val leaf: Color,
    val leafInk: Color,
    val hover: Color,
    val error: Color,
    val warning: Color,
    val info: Color,
    val codeBg: Color,
    val codeFg: Color,
    val toolBg: Color,
    val graphLow: Color,
    val graphMid: Color,
    val graphHigh: Color,
    val graphHub: Color,
    val graphTraceColors: List<Color>,
) {
    fun graphTraceColor(depth: Int): Color =
        graphTraceColors[depth.coerceIn(0, graphTraceColors.lastIndex)]
}

val LightCloverColors = CloverColors(
    isDark = false,
    bg = CloverBg,
    bgSide = CloverBgSide,
    surface = CloverSurface,
    surface2 = CloverSurface2,
    userBubble = CloverUserBubble,
    assistantBubble = CloverAssistantBubble,
    line = CloverLine,
    text = CloverText,
    text2 = CloverText2,
    text3 = CloverText3,
    accent = CloverAccent,
    accentHover = CloverAccentHover,
    accentSoft = CloverAccentSoft,
    leaf = CloverLeaf,
    leafInk = CloverLeafInk,
    hover = CloverHover,
    error = CloverError,
    warning = CloverWarning,
    info = CloverInfo,
    codeBg = CloverCodeBg,
    codeFg = CloverCodeFg,
    toolBg = CloverToolBg,
    graphLow = CloverGraphLow,
    graphMid = CloverGraphMid,
    graphHigh = CloverGraphHigh,
    graphHub = CloverGraphHub,
    graphTraceColors = CloverGraphTraceLight,
)

val DarkCloverColors = CloverColors(
    isDark = true,
    bg = CloverDarkBg,
    bgSide = CloverDarkBgSide,
    surface = CloverDarkSurface,
    surface2 = CloverDarkSurface2,
    userBubble = CloverDarkUserBubble,
    assistantBubble = CloverDarkAssistantBubble,
    line = CloverDarkLine,
    text = CloverDarkText,
    text2 = CloverDarkText2,
    text3 = CloverDarkText3,
    accent = CloverDarkAccent,
    accentHover = CloverDarkAccentHover,
    accentSoft = CloverDarkAccentSoft,
    leaf = CloverDarkAccent,
    leafInk = CloverLeafInk,
    hover = CloverDarkHover,
    error = CloverDarkError,
    warning = CloverDarkWarning,
    info = CloverDarkInfo,
    codeBg = CloverDarkCodeBg,
    codeFg = CloverDarkCodeFg,
    toolBg = CloverDarkToolBg,
    graphLow = CloverDarkGraphLow,
    graphMid = CloverDarkGraphMid,
    graphHigh = CloverDarkGraphHigh,
    graphHub = CloverDarkGraphHub,
    graphTraceColors = CloverGraphTraceDark,
)

internal val LocalCloverColors = staticCompositionLocalOf { LightCloverColors }

@Composable
@ReadOnlyComposable
fun cloverColors(): CloverColors = LocalCloverColors.current

private val CloverShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
)

private val LightColors = lightColorScheme(
    primary = CloverAccent,
    onPrimary = Color.White,
    primaryContainer = CloverAccentSoft,
    onPrimaryContainer = CloverLeafInk,
    secondary = CloverAccent,
    onSecondary = Color.White,
    secondaryContainer = CloverAccentSoft,
    onSecondaryContainer = CloverAccent,
    tertiary = CloverAccent,
    tertiaryContainer = CloverAccentSoft,
    onTertiaryContainer = CloverAccent,
    outlineVariant = CloverLine,
    background = CloverBg,
    onBackground = CloverText,
    surface = CloverSurface,
    onSurface = CloverText,
    surfaceVariant = CloverSurface2,
    onSurfaceVariant = CloverText2,
    outline = CloverLine,
    error = CloverError,
)

private val DarkColors = darkColorScheme(
    primary = CloverDarkAccent,
    onPrimary = CloverLeafInk,
    primaryContainer = CloverDarkAccentSoft,
    onPrimaryContainer = Color.White,
    secondary = CloverDarkAccent,
    onSecondary = CloverLeafInk,
    secondaryContainer = CloverDarkAccentSoft,
    onSecondaryContainer = CloverDarkAccent,
    tertiary = CloverDarkAccent,
    tertiaryContainer = CloverDarkAccentSoft,
    onTertiaryContainer = CloverDarkAccent,
    outlineVariant = CloverDarkLine,
    background = CloverDarkBg,
    onBackground = CloverDarkText,
    surface = CloverDarkSurface,
    onSurface = CloverDarkText,
    surfaceVariant = CloverDarkSurface2,
    onSurfaceVariant = CloverDarkText2,
    outline = CloverDarkLine,
    error = CloverDarkError,
)

@Composable
fun CloverTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontScale: Float = 1f,
    fontFamily: String = "sans",
    content: @Composable () -> Unit,
) {
    val semanticColors = if (darkTheme) DarkCloverColors else LightCloverColors
    CompositionLocalProvider(LocalCloverColors provides semanticColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = cloverTypography(fontScale, cloverFontFamily(fontFamily)),
            shapes = CloverShapes,
            content = content,
        )
    }
}
