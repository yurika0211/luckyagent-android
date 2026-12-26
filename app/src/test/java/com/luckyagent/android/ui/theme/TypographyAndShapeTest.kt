package com.luckyagent.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.luckyagent.android.ui.components.cloverImageOutlineColor
import org.junit.Assert.assertEquals
import org.junit.Test

class TypographyAndShapeTest {

    private fun Typography.allRoles(): List<TextStyle> = listOf(
        displayLarge,
        displayMedium,
        displaySmall,
        headlineLarge,
        headlineMedium,
        headlineSmall,
        titleLarge,
        titleMedium,
        titleSmall,
        bodyLarge,
        bodyMedium,
        bodySmall,
        labelLarge,
        labelMedium,
        labelSmall,
    )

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
    fun normalizeFontFamilyAndLabelsCoverAllFourModesAndFallbackToWenKai() {
        assertEquals(FONT_FAMILY_WENKAI, normalizeFontFamily("wenkai"))
        assertEquals(FONT_FAMILY_WENKAI, normalizeFontFamily(" WENKAI "))
        assertEquals(FONT_FAMILY_SERIF, normalizeFontFamily("serif"))
        assertEquals(FONT_FAMILY_SERIF, normalizeFontFamily("SERIF"))
        assertEquals(FONT_FAMILY_SANS, normalizeFontFamily("sans"))
        assertEquals(FONT_FAMILY_SANS, normalizeFontFamily(" SANS "))
        assertEquals(FONT_FAMILY_MONO, normalizeFontFamily("mono"))
        assertEquals(FONT_FAMILY_MONO, normalizeFontFamily(" Mono "))
        assertEquals(FONT_FAMILY_WENKAI, normalizeFontFamily("unknown"))
        assertEquals(FONT_FAMILY_WENKAI, normalizeFontFamily(""))
        assertEquals(FONT_FAMILY_WENKAI, normalizeFontFamily(null))

        assertEquals("温润文楷", cloverFontFamilyLabel(FONT_FAMILY_WENKAI))
        assertEquals("典雅衬线", cloverFontFamilyLabel(FONT_FAMILY_SERIF))
        assertEquals("现代无衬线", cloverFontFamilyLabel(FONT_FAMILY_SANS))
        assertEquals("等宽字体", cloverFontFamilyLabel(FONT_FAMILY_MONO))
        assertEquals("温润文楷", cloverFontFamilyLabel("unknown"))
    }

    @Test
    fun uiFontFamilyUsesWenKaiOnlyForWenKaiAndSansSerifOtherwise() {
        assertEquals(CloverWenKaiFontFamily, cloverUiFontFamily("wenkai"))
        assertEquals(CloverWenKaiFontFamily, cloverUiFontFamily(" WENKAI "))
        assertEquals(CloverWenKaiFontFamily, cloverUiFontFamily("unknown"))
        assertEquals(FontFamily.SansSerif, cloverUiFontFamily("serif"))
        assertEquals(FontFamily.SansSerif, cloverUiFontFamily("sans"))
        assertEquals(FontFamily.SansSerif, cloverUiFontFamily("mono"))
    }

    @Test
    fun chromeTypographyDefaultsAll15RolesToWenKaiAndSupportsExplicitSansSerif() {
        val scale = 1.1f
        val defaultTypography = cloverTypography()
        val defaultRoles = defaultTypography.allRoles()
        assertEquals(15, defaultRoles.size)
        defaultRoles.forEach { style ->
            assertEquals(CloverWenKaiFontFamily, style.fontFamily)
        }
        assertEquals(36f, defaultTypography.headlineSmall.lineHeight.value, 0.01f)
        assertEquals(0.sp, defaultTypography.headlineSmall.letterSpacing)
        assertEquals(25f, defaultTypography.titleLarge.lineHeight.value, 0.01f)
        assertEquals(0.1.sp, defaultTypography.titleLarge.letterSpacing)
        assertEquals(23f, defaultTypography.titleMedium.lineHeight.value, 0.01f)
        assertEquals(0.1.sp, defaultTypography.titleMedium.letterSpacing)
        assertEquals(25f, defaultTypography.bodyLarge.lineHeight.value, 0.01f)
        assertEquals(0.15.sp, defaultTypography.bodyLarge.letterSpacing)
        assertEquals(21f, defaultTypography.bodyMedium.lineHeight.value, 0.01f)
        assertEquals(0.15.sp, defaultTypography.bodyMedium.letterSpacing)
        assertEquals(14f, defaultTypography.labelSmall.lineHeight.value, 0.01f)

        val scaledWenKai = cloverTypography(fontScale = scale)
        assertEquals(25f * scale, scaledWenKai.bodyLarge.lineHeight.value, 0.01f)
        assertEquals(21f * scale, scaledWenKai.bodyMedium.lineHeight.value, 0.01f)
        assertEquals(14f * scale, scaledWenKai.labelSmall.lineHeight.value, 0.01f)

        val sansTypography = cloverTypography(fontScale = scale, fontFamily = FontFamily.SansSerif)
        val sansRoles = sansTypography.allRoles()
        assertEquals(15, sansRoles.size)
        sansRoles.forEach { style ->
            assertEquals(FontFamily.SansSerif, style.fontFamily)
        }
        assertEquals(24f * scale, sansTypography.bodyLarge.lineHeight.value, 0.01f)
        assertEquals(20f * scale, sansTypography.bodyMedium.lineHeight.value, 0.01f)
        assertEquals(14f * scale, sansTypography.labelSmall.lineHeight.value, 0.01f)
    }

    @Test
    fun proseTypographySupportsWenKaiSansSerifMonoAndKeepsCodeMonospace() {
        assertEquals(CloverWenKaiFontFamily, cloverProseFontFamily("wenkai"))
        assertEquals(FontFamily.SansSerif, cloverProseFontFamily("sans"))
        assertEquals(FontFamily.Serif, cloverProseFontFamily("SERIF"))
        assertEquals(FontFamily.Monospace, cloverProseFontFamily("mono"))
        assertEquals(CloverWenKaiFontFamily, cloverProseFontFamily("unknown"))

        val scale = 1.1f
        val wenKaiProse = cloverProseTypography(fontScale = scale, family = cloverProseFontFamily("wenkai"))
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.display.fontFamily)
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.heading1.fontFamily)
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.heading2.fontFamily)
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.heading3.fontFamily)
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.body.fontFamily)
        assertEquals(CloverWenKaiFontFamily, wenKaiProse.bodyCompact.fontFamily)
        assertEquals(FontFamily.Monospace, wenKaiProse.code.fontFamily)
        assertEquals(16f * scale, wenKaiProse.body.fontSize.value, 0.01f)
        assertEquals(26.5f * scale, wenKaiProse.body.lineHeight.value, 0.01f)
        assertEquals(0.2.sp, wenKaiProse.body.letterSpacing)
        assertEquals(34f * scale, wenKaiProse.display.lineHeight.value, 0.01f)
        assertEquals(0.sp, wenKaiProse.display.letterSpacing)
        assertEquals(22f * scale, wenKaiProse.bodyCompact.lineHeight.value, 0.01f)
        assertEquals(0.15.sp, wenKaiProse.bodyCompact.letterSpacing)

        val serifProse = cloverProseTypography(fontScale = scale, family = cloverProseFontFamily("serif"))
        assertEquals(FontFamily.Serif, serifProse.display.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading1.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading2.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.heading3.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.body.fontFamily)
        assertEquals(FontFamily.Serif, serifProse.bodyCompact.fontFamily)
        assertEquals(FontFamily.Monospace, serifProse.code.fontFamily)
        assertEquals(16f * scale, serifProse.body.fontSize.value, 0.01f)
        assertEquals(25f * scale, serifProse.body.lineHeight.value, 0.01f)
        assertEquals(TextUnit.Unspecified, serifProse.body.letterSpacing)

        val sansProse = cloverProseTypography(fontScale = scale, family = cloverProseFontFamily("sans"))
        assertEquals(FontFamily.SansSerif, sansProse.display.fontFamily)
        assertEquals(FontFamily.SansSerif, sansProse.body.fontFamily)
        assertEquals(FontFamily.Monospace, sansProse.code.fontFamily)
        assertEquals(25f * scale, sansProse.body.lineHeight.value, 0.01f)
        assertEquals(TextUnit.Unspecified, sansProse.body.letterSpacing)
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
