package com.luckyagent.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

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
 * Resolves the user's prose reading typeface from bundled Android system families.
 * UI chrome stays pinned to [FontFamily.SansSerif] regardless of this choice.
 */
fun cloverProseFontFamily(id: String): FontFamily = when (id.trim().lowercase()) {
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}

private fun scaled(style: TextStyle, family: FontFamily, scale: Float): TextStyle = style.copy(
    fontFamily = family,
    fontSize = (style.fontSize.value * scale).sp,
    lineHeight = (style.lineHeight.value * scale).sp,
)

fun cloverTypography(fontScale: Float = 1f): Typography {
    val scale = fontScale.coerceIn(0.85f, 1.35f)
    val family = FontFamily.SansSerif
    return CloverBaseTypography.copy(
        displayLarge = scaled(CloverBaseTypography.displayLarge, family, scale),
        displayMedium = scaled(CloverBaseTypography.displayMedium, family, scale),
        displaySmall = scaled(CloverBaseTypography.displaySmall, family, scale),
        headlineLarge = scaled(CloverBaseTypography.headlineLarge, family, scale),
        headlineMedium = scaled(CloverBaseTypography.headlineMedium, family, scale),
        headlineSmall = scaled(CloverBaseTypography.headlineSmall, family, scale),
        titleLarge = scaled(CloverBaseTypography.titleLarge, family, scale),
        titleMedium = scaled(CloverBaseTypography.titleMedium, family, scale),
        titleSmall = scaled(CloverBaseTypography.titleSmall, family, scale),
        bodyLarge = scaled(CloverBaseTypography.bodyLarge, family, scale),
        bodyMedium = scaled(CloverBaseTypography.bodyMedium, family, scale),
        bodySmall = scaled(CloverBaseTypography.bodySmall, family, scale),
        labelLarge = scaled(CloverBaseTypography.labelLarge, family, scale),
        labelMedium = scaled(CloverBaseTypography.labelMedium, family, scale),
        labelSmall = scaled(CloverBaseTypography.labelSmall, family, scale),
    )
}

fun cloverProseTypography(
    fontScale: Float = 1f,
    family: FontFamily = FontFamily.SansSerif,
): CloverProseTypography {
    val scale = fontScale.coerceIn(0.85f, 1.35f)
    return CloverProseTypography(
        display = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.2).sp,
            ),
            family,
            scale,
        ),
        heading1 = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 27.sp,
            ),
            family,
            scale,
        ),
        heading2 = scaled(
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = 23.sp,
            ),
            family,
            scale,
        ),
        heading3 = scaled(
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            ),
            family,
            scale,
        ),
        body = scaled(
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 25.sp,
            ),
            family,
            scale,
        ),
        bodyCompact = scaled(
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 21.sp,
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
