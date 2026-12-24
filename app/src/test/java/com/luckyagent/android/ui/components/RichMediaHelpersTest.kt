package com.luckyagent.android.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMediaHelpersTest {

    @Test
    fun displayColumnWidthsKeepBoundedRangeWhilePreservingRawCalculator() {
        val rows = listOf(
            listOf("短", "这是一个非常非常长的表格单元格描述文本，需要自动换行而不是横向撑爆手机屏幕宽度"),
        )
        // Raw calculator contract stays untouched for existing MarkdownParserTest.
        assertTrue(markdownTableColumnWidthDp(rows, 1) > 200)

        val widths = markdownTableDisplayColumnWidths(rows, 2)
        assertEquals(2, widths.size)
        assertEquals(72.dp, widths[0])
        assertEquals(200.dp, widths[1])
    }

    @Test
    fun codeBlockScrollDetectsLinesWiderThanPhoneThreshold() {
        assertFalse(codeBlockNeedsHorizontalScroll("val x = 1\nprintln(x)", 36))
        assertFalse(codeBlockNeedsHorizontalScroll("a".repeat(36), 36))
        assertTrue(codeBlockNeedsHorizontalScroll("a".repeat(37), 36))
    }

    @Test
    fun pieChartsSuppressCartesianAxesWhileBarOrLineChartsRenderThem() {
        assertFalse(shouldRenderCartesianAxes(listOf("pie")))
        assertTrue(shouldRenderCartesianAxes(listOf("bar")))
        assertTrue(shouldRenderCartesianAxes(listOf("line", "bar")))
        assertTrue(shouldRenderCartesianAxes(emptyList()))
    }

    @Test
    fun pieSliceReadoutFormatsLabelValueUnitAndShare() {
        assertEquals("研究 · 次数 30 次 (25%)", formatPieSliceReadout("研究", "次数", 30f, 120f, "次"))
        assertEquals("工具 · 15 (33.3%)", formatPieSliceReadout("工具", "工具", 15f, 45f, ""))
    }

    @Test
    fun tableTotalWidthMatchesWidthsPlusDividers() {
        val widths = listOf(72.dp, 200.dp, 96.dp)
        assertEquals(370.dp, tableTotalWidthDp(widths))
        assertEquals(370.dp, markdownTableTotalWidthDp(widths))
        assertEquals(0.dp, tableTotalWidthDp(emptyList()))
    }

    @Test
    fun latexMultipliersScaleDisplayBlockAboveInline() {
        val block = latexDisplaySizeMultiplier(display = true, inline = false)
        val inlineDisplay = latexDisplaySizeMultiplier(display = true, inline = true)
        val inline = latexDisplaySizeMultiplier(display = false, inline = true)
        assertTrue(block > inlineDisplay)
        assertTrue(inlineDisplay > inline)
    }

    @Test
    fun htmlInlineColorAdaptsUnstyledDarkAndWhiteForSurfaceContrast() {
        val darkText = Color(0xFF000000)
        val whiteText = Color(0xFFFFFFFF)
        val brandRed = Color(0xFFFF0000)
        val lightInk = Color(0xFFECEFDF)
        val darkInk = Color(0xFF161811)

        assertEquals(lightInk, adaptHtmlInlineColor(darkText, hasExplicitBackground = false, isDark = true, fallbackLightText = lightInk, fallbackDarkText = darkInk))
        assertEquals(darkText, adaptHtmlInlineColor(darkText, hasExplicitBackground = true, isDark = true, fallbackLightText = lightInk, fallbackDarkText = darkInk))
        assertEquals(darkInk, adaptHtmlInlineColor(whiteText, hasExplicitBackground = false, isDark = false, fallbackLightText = lightInk, fallbackDarkText = darkInk))
        assertEquals(brandRed, adaptHtmlInlineColor(brandRed, hasExplicitBackground = false, isDark = true, fallbackLightText = lightInk, fallbackDarkText = darkInk))
        assertEquals(Color.Transparent, adaptHtmlInlineColor(Color.Transparent, hasExplicitBackground = false, isDark = true, fallbackLightText = lightInk, fallbackDarkText = darkInk))
    }
}
