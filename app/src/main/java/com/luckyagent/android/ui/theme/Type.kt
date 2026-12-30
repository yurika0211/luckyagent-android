package com.luckyagent.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.luckyagent.android.R

const val FONT_FAMILY_WENKAI = "wenkai"
const val FONT_FAMILY_SERIF = "serif"
const val FONT_FAMILY_SANS = "sans"
const val FONT_FAMILY_MONO = "mono"
const val DEFAULT_FONT_FAMILY = FONT_FAMILY_WENKAI

val CloverWenKaiFontFamily: FontFamily = FontFamily(
    Font(R.font.clover_wenkai_regular, weight = FontWeight.Normal),
    Font(R.font.clover_wenkai_medium, weight = FontWeight.Medium),
    Font(R.font.clover_wenkai_medium, weight = FontWeight.SemiBold),
    Font(R.font.clover_wenkai_medium, weight = FontWeight.Bold),
)

fun normalizeFontFamily(raw: String?): String = when (raw?.trim()?.lowercase()) {
    FONT_FAMILY_WENKAI -> FONT_FAMILY_WENKAI
    FONT_FAMILY_SERIF -> FONT_FAMILY_SERIF
    FONT_FAMILY_SANS -> FONT_FAMILY_SANS
    FONT_FAMILY_MONO -> FONT_FAMILY_MONO
    else -> DEFAULT_FONT_FAMILY
}

fun cloverFontFamilyLabel(id: String): String = when (normalizeFontFamily(id)) {
    FONT_FAMILY_WENKAI -> "温润文楷"
    FONT_FAMILY_SERIF -> "典雅衬线"
    FONT_FAMILY_SANS -> "现代无衬线"
    FONT_FAMILY_MONO -> "等宽字体"
    else -> "温润文楷"
}

private val CloverBaseTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 45.sp,
        lineHeight = 52.sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    ),
)

private val CloverWenKaiBaseTypography = CloverBaseTypography.copy(
    headlineSmall = CloverBaseTypography.headlineSmall.copy(
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = CloverBaseTypography.titleLarge.copy(
        lineHeight = 25.sp,
        letterSpacing = 0.1.sp,
    ),
    titleMedium = CloverBaseTypography.titleMedium.copy(
        lineHeight = 23.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = CloverBaseTypography.bodyLarge.copy(
        lineHeight = 25.sp,
        letterSpacing = 0.15.sp,
    ),
    bodyMedium = CloverBaseTypography.bodyMedium.copy(
        lineHeight = 21.sp,
        letterSpacing = 0.15.sp,
    ),
)

@Immutable
data class CloverProseTypography(
    val display: TextStyle,
    val heading1: TextStyle,
    val heading2: TextStyle,
    val heading3: TextStyle,
    val body: TextStyle,
    val bodyCompact: TextStyle,
    val code: TextStyle,
)

/**
 * Resolves the UI chrome typeface. WenKai mode applies the warm bundled WenKai
 * family across chrome; other reading families keep chrome on [FontFamily.SansSerif].
 */
fun cloverUiFontFamily(id: String): FontFamily =
    if (normalizeFontFamily(id) == FONT_FAMILY_WENKAI) CloverWenKaiFontFamily else FontFamily.SansSerif

/**
 * Resolves the user's prose reading typeface.
 */
fun cloverProseFontFamily(id: String): FontFamily = when (normalizeFontFamily(id)) {
    FONT_FAMILY_WENKAI -> CloverWenKaiFontFamily
    FONT_FAMILY_SERIF -> FontFamily.Serif
    FONT_FAMILY_SANS -> FontFamily.SansSerif
    FONT_FAMILY_MONO -> FontFamily.Monospace
    else -> CloverWenKaiFontFamily
}

private fun scaled(style: TextStyle, family: FontFamily, scale: Float): TextStyle = style.copy(
    fontFamily = family,
    fontSize = (style.fontSize.value * scale).sp,
    lineHeight = (style.lineHeight.value * scale).sp,
)

fun cloverTypography(
    fontScale: Float = 1f,
    fontFamily: FontFamily = CloverWenKaiFontFamily,
): Typography {
    val scale = fontScale.coerceIn(0.85f, 1.35f)
    val base = if (fontFamily == CloverWenKaiFontFamily) CloverWenKaiBaseTypography else CloverBaseTypography
    return base.copy(
        displayLarge = scaled(base.displayLarge, fontFamily, scale),
        displayMedium = scaled(base.displayMedium, fontFamily, scale),
        displaySmall = scaled(base.displaySmall, fontFamily, scale),
        headlineLarge = scaled(base.headlineLarge, fontFamily, scale),
        headlineMedium = scaled(base.headlineMedium, fontFamily, scale),
        headlineSmall = scaled(base.headlineSmall, fontFamily, scale),
        titleLarge = scaled(base.titleLarge, fontFamily, scale),
        titleMedium = scaled(base.titleMedium, fontFamily, scale),
        titleSmall = scaled(base.titleSmall, fontFamily, scale),
        bodyLarge = scaled(base.bodyLarge, fontFamily, scale),
        bodyMedium = scaled(base.bodyMedium, fontFamily, scale),
        bodySmall = scaled(base.bodySmall, fontFamily, scale),
        labelLarge = scaled(base.labelLarge, fontFamily, scale),
        labelMedium = scaled(base.labelMedium, fontFamily, scale),
        labelSmall = scaled(base.labelSmall, fontFamily, scale),
    )
}

fun cloverProseTypography(
    fontScale: Float = 1f,
    family: FontFamily = CloverWenKaiFontFamily,
): CloverProseTypography {
    val scale = fontScale.coerceIn(0.85f, 1.35f)
    val isWenKai = family == CloverWenKaiFontFamily
    return CloverProseTypography(
        display = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = if (isWenKai) 34.sp else 32.sp,
                letterSpacing = if (isWenKai) 0.sp else (-0.2).sp,
            ),
            family,
            scale,
        ),
        heading1 = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = if (isWenKai) 29.sp else 27.sp,
                letterSpacing = if (isWenKai) 0.1.sp else TextUnit.Unspecified,
            ),
            family,
            scale,
        ),
        heading2 = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = if (isWenKai) 25.sp else 23.sp,
                letterSpacing = if (isWenKai) 0.1.sp else TextUnit.Unspecified,
            ),
            family,
            scale,
        ),
        heading3 = scaled(
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                lineHeight = if (isWenKai) 22.sp else 21.sp,
            ),
            family,
            scale,
        ),
        body = scaled(
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = if (isWenKai) 26.5.sp else 25.sp,
                letterSpacing = if (isWenKai) 0.2.sp else TextUnit.Unspecified,
            ),
            family,
            scale,
        ),
        bodyCompact = scaled(
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = if (isWenKai) 22.sp else 21.sp,
                letterSpacing = if (isWenKai) 0.15.sp else TextUnit.Unspecified,
            ),
            family,
            scale,
        ),
        code = scaled(
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            ),
            FontFamily.Monospace,
            scale,
        ),
    )
}

fun TextStyle.tabularDigits(): TextStyle = copy(fontFeatureSettings = "tnum")
