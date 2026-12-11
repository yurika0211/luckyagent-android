package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InAppBrowserTest {
    @Test
    fun onlyHttpAndHttpsOpenInTheApp() {
        assertEquals("https://example.com/a", inAppBrowserUrl("https://example.com/a"))
        assertEquals("http://example.com", inAppBrowserUrl(" http://example.com "))
        assertNull(inAppBrowserUrl("geo:1,2"))
        assertNull(inAppBrowserUrl("mailto:a@b.c"))
        assertNull(inAppBrowserUrl("javascript:alert(1)"))
        assertNull(inAppBrowserUrl("https://"))
        assertNull(inAppBrowserUrl(""))
    }

    @Test
    fun typedAddressGetsHttpsAndRejectsAnythingElse() {
        assertEquals("https://example.com", typedBrowserUrl("example.com"))
        assertEquals("https://example.com/a", typedBrowserUrl("https://example.com/a"))
        assertEquals("https://example.com/x", typedBrowserUrl("  example.com/x "))
        assertEquals("http://example.com", typedBrowserUrl("http://example.com"))
        assertNull(typedBrowserUrl("javascript:alert(1)"))
        assertNull(typedBrowserUrl("mailto:a@b.c"))
        assertNull(typedBrowserUrl(""))
        assertNull(typedBrowserUrl("not a url"))
    }
}
