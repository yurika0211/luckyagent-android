package com.luckyagent.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic dual-mode color palette derived from OKLCH paper-and-ink tokens.
 * All text and UI contrast pairs are verified for >= 4.5:1 / >= 3.0:1.
 */
@Immutable
data class CloverColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val leaf: Color,
    val leafInk: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val onDanger: Color,
    val info: Color,
    val infoSoft: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val assistantBubble: Color,
    val codeBg: Color,
    val codeFg: Color,
    val codeBorder: Color,
    val toolBg: Color,
    val hover: Color,
)

val CloverLightColors = CloverColors(
    bg = Color(0xFFF9FAF4),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFF0F3E7),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEEF1E5),
    border = Color(0xFFE0E5D2),
    borderStrong = Color(0xFF7F8273),
    text = Color(0xFF161811),
    textSecondary = Color(0xFF565A4B),
    textTertiary = Color(0xFF616454),
    accent = Color(0xFF307A24),
    accentHover = Color(0xFF28681E),
    accentSoft = Color(0xFFE9EFD9),
    onAccent = Color(0xFFFFFFFF),
    leaf = Color(0xFF9DC74B),
    leafInk = Color(0xFF16190F),
    success = Color(0xFF237A31),
    successSoft = Color(0xFFE8F3E8),
    warning = Color(0xFF8A5818),
    warningSoft = Color(0xFFF8EFE2),
    danger = Color(0xFFAF373D),
    dangerSoft = Color(0xFFFAEBEB),
    onDanger = Color(0xFFFFFFFF),
    info = Color(0xFF296D9C),
    infoSoft = Color(0xFFE7F0F7),
    userBubble = Color(0xFFE9EFD9),
    onUserBubble = Color(0xFF161811),
    assistantBubble = Color(0xFFFFFFFF),
    codeBg = Color(0xFF1E211A),
    codeFg = Color(0xFFE8EBDC),
    codeBorder = Color(0xFF34382D),
    toolBg = Color(0xFFF0F3E7),
    hover = Color(0x0D16190F),
)

val CloverDarkColors = CloverColors(
    bg = Color(0xFF1A1B16),
    surface = Color(0xFF2B2C26),
    surfaceAlt = Color(0xFF23241E),
    surfaceElevated = Color(0xFF33342D),
    surfaceMuted = Color(0xFF141511),
    border = Color(0xFF3C3E35),
    borderStrong = Color(0xFF7D8171),
    text = Color(0xFFECEFDF),
    textSecondary = Color(0xFFC2C6B5),
    textTertiary = Color(0xFF9FA294),
    accent = Color(0xFF9FCE53),
    accentHover = Color(0xFFB2DC6B),
    accentSoft = Color(0xFF314029),
    onAccent = Color(0xFF16190F),
    leaf = Color(0xFF9DC74B),
    leafInk = Color(0xFF16190F),
    success = Color(0xFF7DCA83),
    successSoft = Color(0xFF233B27),
    warning = Color(0xFFE8AE63),
    warningSoft = Color(0xFF3F311D),
    danger = Color(0xFFED7D7B),
    dangerSoft = Color(0xFF442625),
    onDanger = Color(0xFF1C0B0B),
    info = Color(0xFF75B8E6),
    infoSoft = Color(0xFF223544),
    userBubble = Color(0xFF2D3425),
    onUserBubble = Color(0xFFECEFDF),
    assistantBubble = Color(0xFF2B2C26),
    codeBg = Color(0xFF141511),
    codeFg = Color(0xFFECEFDF),
    codeBorder = Color(0xFF34362E),
    toolBg = Color(0xFF23241E),
    hover = Color(0x14ECEFDF),
)

// Keep graph marks and their legend on the same contrast-tested theme tokens.
internal fun CloverColors.memoryNodeColor(degree: Int): Color = when {
    degree >= 12 -> info
    degree >= 6 -> warning
    degree >= 3 -> accent
    else -> textTertiary
}

internal fun CloverColors.memoryTraceColor(depth: Int): Color = when (depth) {
    0 -> text
    1 -> accent
    2 -> info
    else -> warning
}

/** OpenUI cards follow a warm paper / clay palette harmonized with Clover light and dark modes. */
@Immutable
data class IonPalette(
    val surface: Color,
    val raised: Color,
    val header: Color,
    val line: Color,
    val lineStrong: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val clay: Color,
    val clayEmphasis: Color,
    val onClay: Color,
    val series: List<Color>,
)

val IonLightPalette = IonPalette(
    surface = Color(0xFFFCFCFB),
    raised = Color(0xFFFFFFFF),
    header = Color(0xFFF4F5F0),
    line = Color(0xFFE2E4DA),
    lineStrong = Color(0xFF7E7D76),
    text = Color(0xFF141511),
    text2 = Color(0xFF52524D),
    text3 = Color(0xFF63625C),
    clay = Color(0xFFAE4C2D),
    clayEmphasis = Color(0xFFA24528),
    onClay = Color(0xFFFFFFFF),
    series = listOf(
        Color(0xFFAE4C2D),
        Color(0xFF2E6F5E),
        Color(0xFF4F4A8C),
        Color(0xFF84601E),
        Color(0xFF296D9C),
        Color(0xFF8A3E63),
    ),
)

val IonDarkPalette = IonPalette(
    surface = Color(0xFF23241E),
    raised = Color(0xFF30312A),
    header = Color(0xFF2B2C26),
    line = Color(0xFF3C3E35),
    lineStrong = Color(0xFF888B7E),
    text = Color(0xFFECEFDF),
    text2 = Color(0xFFC2C6B5),
    text3 = Color(0xFFA0A395),
    clay = Color(0xFFE58C6D),
    clayEmphasis = Color(0xFFF0A286),
    onClay = Color(0xFF1C100C),
    series = listOf(
        Color(0xFFE58C6D),
        Color(0xFF6BC7B0),
        Color(0xFFA19CE0),
        Color(0xFFE2B45E),
        Color(0xFF75B8E6),
        Color(0xFFDD85B1),
    ),
)

fun ionPalette(darkTheme: Boolean): IonPalette = if (darkTheme) IonDarkPalette else IonLightPalette
