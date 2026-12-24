package com.luckyagent.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutBreakpointsTest {
    @Test
    fun resolvesContinuousBreakpointsAcrossPhoneFoldableAndTabletWidths() {
        val phone360 = resolveLayoutBreakpoints(360f)
        assertFalse(phone360.useRail)
        assertEquals(SessionPaneMode.CompactPager, phone360.sessionPaneMode)

        val phone699 = resolveLayoutBreakpoints(699f)
        assertFalse(phone699.useRail)
        assertEquals(SessionPaneMode.CompactPager, phone699.sessionPaneMode)

        val mid700 = resolveLayoutBreakpoints(700f)
        assertTrue(mid700.useRail)
        assertEquals(SessionPaneMode.OverlayDrawer, mid700.sessionPaneMode)

        val mid780 = resolveLayoutBreakpoints(780f)
        assertTrue(mid780.useRail)
        assertEquals(SessionPaneMode.OverlayDrawer, mid780.sessionPaneMode)

        val mid899 = resolveLayoutBreakpoints(899f)
        assertTrue(mid899.useRail)
        assertEquals(SessionPaneMode.OverlayDrawer, mid899.sessionPaneMode)

        // 900 - 88 (rail) - 304 (session) = 508 >= 420 -> Permanent without double-subtracting rail!
        val tablet900 = resolveLayoutBreakpoints(900f)
        assertTrue(tablet900.useRail)
        assertEquals(SessionPaneMode.Permanent, tablet900.sessionPaneMode)
        assertEquals(508f, tablet900.remainingMainWidthDp, 0.01f)

        val tablet1200 = resolveLayoutBreakpoints(1200f)
        assertTrue(tablet1200.useRail)
        assertEquals(SessionPaneMode.Permanent, tablet1200.sessionPaneMode)
        assertEquals(808f, tablet1200.remainingMainWidthDp, 0.01f)
    }
}
