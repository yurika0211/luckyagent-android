package com.luckyagent.android.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class CloverColorContrastTest {

    private fun srgbToLinear(component: Float): Double {
        val c = component.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun compositeOver(fg: Color, bg: Color): Color {
        val a = fg.alpha
        val inv = 1f - a
        return Color(
            red = fg.red * a + bg.red * inv,
            green = fg.green * a + bg.green * inv,
            blue = fg.blue * a + bg.blue * inv,
            alpha = 1f,
        )
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * srgbToLinear(color.red) +
            0.7152 * srgbToLinear(color.green) +
            0.0722 * srgbToLinear(color.blue)

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val opaqueFg = if (foreground.alpha < 1f) compositeOver(foreground, background) else foreground
        val l1 = relativeLuminance(opaqueFg)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertContrast(name: String, fg: Color, bg: Color, minimum: Double) {
        val actual = contrastRatio(fg, bg)
        assertTrue("$name contrast %.2f < %.2f".format(actual, minimum), actual >= minimum)
    }

    private fun verifyCloverPalette(label: String, p: CloverColors) {
        listOf(
            "bg" to p.bg,
            "surface" to p.surface,
            "surfaceAlt" to p.surfaceAlt,
            "surfaceElevated" to p.surfaceElevated,
            "surfaceMuted" to p.surfaceMuted,
        ).forEach { (bgName, bg) ->
            assertContrast("$label text on $bgName", p.text, bg, 4.5)
            assertContrast("$label textSecondary on $bgName", p.textSecondary, bg, 4.5)
            assertContrast("$label textTertiary on $bgName", p.textTertiary, bg, 4.5)
            assertContrast("$label accent on $bgName", p.accent, bg, 4.5)
            assertContrast("$label accentHover on $bgName", p.accentHover, bg, 4.5)
            assertContrast("$label success on $bgName", p.success, bg, 4.5)
            assertContrast("$label warning on $bgName", p.warning, bg, 4.5)
            assertContrast("$label danger on $bgName", p.danger, bg, 4.5)
            assertContrast("$label info on $bgName", p.info, bg, 4.5)
        }
        assertContrast("$label onAccent on accent", p.onAccent, p.accent, 4.5)
        assertContrast("$label leafInk on leaf", p.leafInk, p.leaf, 4.5)
        assertContrast("$label onDanger on danger", p.onDanger, p.danger, 4.5)
        assertContrast("$label success on successSoft", p.success, p.successSoft, 4.5)
        assertContrast("$label warning on warningSoft", p.warning, p.warningSoft, 4.5)
        assertContrast("$label danger on dangerSoft", p.danger, p.dangerSoft, 4.5)
        assertContrast("$label info on infoSoft", p.info, p.infoSoft, 4.5)
        assertContrast("$label onUserBubble on userBubble", p.onUserBubble, p.userBubble, 4.5)
        assertContrast("$label text on assistantBubble", p.text, p.assistantBubble, 4.5)
        assertContrast("$label codeFg on codeBg", p.codeFg, p.codeBg, 4.5)
        assertContrast("$label muted codeFg on codeBg", p.codeFg.copy(alpha = 0.72f), p.codeBg, 4.5)
        assertContrast("$label leaf on codeBg", p.leaf, p.codeBg, 4.5)
        assertContrast("$label borderStrong on bg", p.borderStrong, p.bg, 3.0)
        assertContrast("$label borderStrong on surface", p.borderStrong, p.surface, 3.0)
    }

    private fun verifyMaterialScheme(label: String, dark: Boolean) {
        val scheme = cloverColorScheme(dark)
        assertContrast("$label onPrimary on primary", scheme.onPrimary, scheme.primary, 4.5)
        assertContrast("$label onPrimaryContainer on primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5)
        assertContrast("$label onSecondary on secondary", scheme.onSecondary, scheme.secondary, 4.5)
        assertContrast("$label onSecondaryContainer on secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer, 4.5)
        assertContrast("$label onTertiary on tertiary", scheme.onTertiary, scheme.tertiary, 4.5)
        assertContrast("$label onTertiaryContainer on tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer, 4.5)
        assertContrast("$label onBackground on background", scheme.onBackground, scheme.background, 4.5)
        assertContrast("$label onSurface on surface", scheme.onSurface, scheme.surface, 4.5)
        assertContrast("$label onSurfaceVariant on surfaceVariant", scheme.onSurfaceVariant, scheme.surfaceVariant, 4.5)
        assertContrast("$label onError on error", scheme.onError, scheme.error, 4.5)
        assertContrast("$label onErrorContainer on errorContainer", scheme.onErrorContainer, scheme.errorContainer, 4.5)
        assertContrast("$label outline on surface", scheme.outline, scheme.surface, 3.0)
    }

    private fun verifyIonPalette(label: String, ion: IonPalette) {
        listOf("surface" to ion.surface, "raised" to ion.raised, "header" to ion.header).forEach { (bgName, bg) ->
            assertContrast("$label text on $bgName", ion.text, bg, 4.5)
            assertContrast("$label text2 on $bgName", ion.text2, bg, 4.5)
            assertContrast("$label text3 on $bgName", ion.text3, bg, 4.5)
            assertContrast("$label clay on $bgName", ion.clay, bg, 4.5)
            assertContrast("$label clayEmphasis on $bgName", ion.clayEmphasis, bg, 4.5)
        }
        assertContrast("$label onClay on clay", ion.onClay, ion.clay, 4.5)
        assertContrast("$label onClay on clayEmphasis", ion.onClay, ion.clayEmphasis, 4.5)
        assertContrast("$label lineStrong on surface", ion.lineStrong, ion.surface, 3.0)
        assertEquals(6, ion.series.size)
        ion.series.forEachIndexed { i, color ->
            assertContrast("$label series[$i] on surface", color, ion.surface, 3.0)
            assertContrast("$label series[$i] on raised", color, ion.raised, 3.0)
            assertContrast("$label series[$i] on header", color, ion.header, 3.0)
        }
    }

    @Test
    fun graphBucketsStayDistinctAndReadableOnBothSurfaces() {
        for (palette in listOf(CloverLightColors, CloverDarkColors)) {
            val degrees = listOf(0..2, 3..5, 6..11, 12..13).map { range ->
                val colors = range.map { palette.memoryNodeColor(it) }.distinct()
                assertEquals("degree range $range", 1, colors.size)
                colors.single()
            }
            val hops = (0..3).map { palette.memoryTraceColor(it) }
            assertEquals(4, degrees.distinct().size)
            assertEquals(4, hops.distinct().size)
            assertEquals(hops.last(), palette.memoryTraceColor(4))
            (degrees + hops).forEach { assertContrast("graph mark", it, palette.surface, 3.0) }
        }
    }

    @Test
    fun lightPaletteMeetsWcagContrast() {
        verifyCloverPalette("Light", CloverLightColors)
        verifyMaterialScheme("Light M3", dark = false)
        verifyIonPalette("Ion Light", ionPalette(darkTheme = false))
    }

    @Test
    fun darkPaletteMeetsWcagContrast() {
        verifyCloverPalette("Dark", CloverDarkColors)
        verifyMaterialScheme("Dark M3", dark = true)
        verifyIonPalette("Ion Dark", ionPalette(darkTheme = true))
    }
}
