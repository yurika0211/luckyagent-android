package com.luckyagent.android.ui.theme

import com.luckyagent.android.ui.components.cloverImageOutlineColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Test

class TypographyAndShapeTest {

    @Test
    fun concentricRadiiMathAlignsCardAndSegmentedTokens() {
        assertEquals(
            CloverRadii.Nested.value,
            concentricInnerRadiusDp(CloverRadii.Card.value, CloverRadii.CardInnerPadding.value),
            0.001f,
        )
        assertEquals(
            CloverRadii.SegmentedInner.value,
            concentricInnerRadiusDp(CloverRadii.SegmentedOuter.value, CloverRadii.SegmentedPadding.value),
            0.001f,
        )
        assertEquals(
            CloverRadii.Card.value,
            concentricOuterRadiusDp(CloverRadii.Nested.value, CloverRadii.CardInnerPadding.value),
            0.001f,
        )
        assertEquals(0f, concentricInnerRadiusDp(4f, 12f), 0.001f)
    }

    @Test
    fun chromeTypographyPinsAll15RolesToSansSerif() {
        val typography = cloverTypography(fontScale = 1.1f)
        val allRoles = listOf(
            typography.displayLarge,
            typography.displayMedium,
            typography.displaySmall,
            typography.headlineLarge,
            typography.headlineMedium,
            typography.headlineSmall,
            typography.titleLarge,
            typography.titleMedium,
            typography.titleSmall,
            typography.bodyLarge,
            typography.bodyMedium,
            typography.bodySmall,
            typography.labelLarge,
            typography.labelMedium,
            typography.labelSmall,
        )
        assertEquals(15, allRoles.size)
        allRoles.forEach { style ->
            assertEquals(FontFamily.SansSerif, style.fontFamily)
        }
    }

    @Test
    fun proseTypographySupportsSansSerifMonoAndKeepsCodeMonospace() {
        assertEquals(FontFamily.SansSerif, cloverProseFontFamily("sans"))
        assertEquals(FontFamily.Serif, cloverProseFontFamily("SERIF"))
        assertEquals(FontFamily.Monospace, cloverProseFontFamily("mono"))
        assertEquals(FontFamily.SansSerif, cloverProseFontFamily("unknown"))

        val serifProse = cloverProseTypography(fontScale = 1.1f, family = cloverProseFontFamily("serif"))
        assertEquals(FontFamily.Serif, serifProse.display.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading1.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading2.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading3.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.body.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.bodyCompact.fontFamily)
        assertEquals(FontFamily.Monospace, serifProse.code.fontFamily)
        assertEquals(16f * 1.1f, serifProse.body.fontSize.value, 0.01f)
    }

    @Test
    fun tabularDigitsSetsTnumFeature() {
        val styled = TextStyle().tabularDigits()
        assertEquals("tnum", styled.fontFeatureSettings)
    }

    @Test
    fun imageOutlineColorAdaptsToThemePolarity() {
        assertEquals(Color.Black.copy(alpha = 0.10f), cloverImageOutlineColor(isDark = false))
        assertEquals(Color.White.copy(alpha = 0.10f), cloverImageOutlineColor(isDark = true))
    }
}
