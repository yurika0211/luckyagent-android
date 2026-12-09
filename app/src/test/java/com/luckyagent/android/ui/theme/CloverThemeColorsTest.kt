package com.luckyagent.android.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloverThemeColorsTest {
    @Test
    fun lightAndDarkPalettesExposeDistinctSurfacesAndText() {
        assertFalse(LightCloverColors.isDark)
        assertTrue(DarkCloverColors.isDark)
        assertNotEquals(LightCloverColors.bg, DarkCloverColors.bg)
        assertNotEquals(LightCloverColors.surface, DarkCloverColors.surface)
        assertNotEquals(LightCloverColors.userBubble, DarkCloverColors.userBubble)
        assertNotEquals(LightCloverColors.text, DarkCloverColors.text)
        assertNotEquals(LightCloverColors.text2, DarkCloverColors.text2)
        assertNotEquals(LightCloverColors.text3, DarkCloverColors.text3)
        assertNotEquals(LightCloverColors.graphLow, DarkCloverColors.graphLow)
    }

    @Test
    fun graphTraceColorClampsNegativeAndHighDepths() {
        assertEquals(LightCloverColors.graphTraceColors.first(), LightCloverColors.graphTraceColor(-1))
        assertEquals(LightCloverColors.graphTraceColors.last(), LightCloverColors.graphTraceColor(99))
        assertEquals(DarkCloverColors.graphTraceColors[1], DarkCloverColors.graphTraceColor(1))
    }
}
