package com.luckyagent.android.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {

    @Test
    fun normalizeThemeModeDefaultsToSystemForUnknownOrBlankValues() {
        assertEquals("system", normalizeThemeMode(null))
        assertEquals("system", normalizeThemeMode(""))
        assertEquals("system", normalizeThemeMode("   "))
        assertEquals("system", normalizeThemeMode("auto"))
        assertEquals("system", normalizeThemeMode("SYSTEM"))
        assertEquals("light", normalizeThemeMode(" Light "))
        assertEquals("dark", normalizeThemeMode("DARK"))
    }

    @Test
    fun resolveDarkThemeHonorsOverrideAndSystemMode() {
        assertTrue(resolveDarkTheme("dark", systemDark = false))
        assertTrue(resolveDarkTheme("dark", systemDark = true))
        assertFalse(resolveDarkTheme("light", systemDark = true))
        assertFalse(resolveDarkTheme("light", systemDark = false))
        assertTrue(resolveDarkTheme("system", systemDark = true))
        assertFalse(resolveDarkTheme("system", systemDark = false))
        assertTrue(resolveDarkTheme("unexpected", systemDark = true))
        assertFalse(resolveDarkTheme("unexpected", systemDark = false))
    }
}
