package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxHeightGuardTest {

    @Test
    fun freshWidgetAcceptsFirstReportAndImmediateGrowAndShrink() {
        val initial = SandboxHeightState.initial(0)
        assertEquals(0, initial.heightDp)
        assertFalse(initial.lockedFloorUntilSettled)
        assertFalse(initial.pageLoaded)
        assertFalse(initial.settled)
        assertNull(initial.pendingShrinkHeightDp)

        val ignoredZero = initial.onMeasured(0)
        assertEquals(initial, ignoredZero.state)
        assertNull(ignoredZero.persistHeightDp)

        val first = initial.onMeasured(180)
        assertEquals(180, first.state.heightDp)
        assertEquals(180, first.persistHeightDp)
        assertNull(first.state.pendingShrinkHeightDp)

        val grown = first.state.onMeasured(260)
        assertEquals(260, grown.state.heightDp)
        assertEquals(260, grown.persistHeightDp)

        val shrunk = grown.state.onMeasured(140)
        assertEquals(140, shrunk.state.heightDp)
        assertEquals(140, shrunk.persistHeightDp)
    }

    @Test
    fun remountWithCachedHeightIgnoresEarlyShrinkAndRestoresOnFullReport() {
        val initial = SandboxHeightState.initial(320)
        assertEquals(320, initial.heightDp)
        assertTrue(initial.lockedFloorUntilSettled)

        val earlySmall = initial.onMeasured(40)
        assertEquals(320, earlySmall.state.heightDp)
        assertEquals(40, earlySmall.state.pendingShrinkHeightDp)
        assertNull(earlySmall.persistHeightDp)

        val fullReport = earlySmall.state.onMeasured(320)
        assertEquals(320, fullReport.state.heightDp)
        assertNull(fullReport.state.pendingShrinkHeightDp)
        assertEquals(320, fullReport.persistHeightDp)

        val finished = fullReport.state.onPageFinished()
        assertTrue(finished.pageLoaded)

        val settled = finished.onSettled()
        assertEquals(320, settled.state.heightDp)
        assertFalse(settled.state.lockedFloorUntilSettled)
        assertTrue(settled.state.settled)
        assertNull(settled.state.pendingShrinkHeightDp)
        assertNull(settled.persistHeightDp)
    }

    @Test
    fun remountWithCachedHeightGrowsImmediatelyBeforeSettle() {
        val initial = SandboxHeightState.initial(320)

        val grown = initial.onMeasured(420)
        assertEquals(420, grown.state.heightDp)
        assertNull(grown.state.pendingShrinkHeightDp)
        assertEquals(420, grown.persistHeightDp)

        val settled = grown.state.onPageFinished().onSettled()
        assertEquals(420, settled.state.heightDp)
        assertTrue(settled.state.settled)
        assertFalse(settled.state.lockedFloorUntilSettled)
        assertNull(settled.persistHeightDp)
    }

    @Test
    fun remountWithCachedHeightHoldsFloorUntilSettledForGenuineShrink() {
        val initial = SandboxHeightState.initial(320)

        val smaller = initial.onMeasured(180)
        assertEquals(320, smaller.state.heightDp)
        assertEquals(180, smaller.state.pendingShrinkHeightDp)
        assertNull(smaller.persistHeightDp)

        val settled = smaller.state.onPageFinished().onSettled()
        assertEquals(180, settled.state.heightDp)
        assertFalse(settled.state.lockedFloorUntilSettled)
        assertTrue(settled.state.settled)
        assertNull(settled.state.pendingShrinkHeightDp)
        assertEquals(180, settled.persistHeightDp)
    }

    @Test
    fun postSettleShrinkAppliesAndPersistsImmediately() {
        val settled = SandboxHeightState.initial(320)
            .onPageFinished()
            .onSettled()
            .state

        assertTrue(settled.settled)
        assertFalse(settled.lockedFloorUntilSettled)

        val shrunk = settled.onMeasured(150)
        assertEquals(150, shrunk.state.heightDp)
        assertNull(shrunk.state.pendingShrinkHeightDp)
        assertEquals(150, shrunk.persistHeightDp)
    }

    @Test
    fun onDocumentLoadStartRearmsFloorGuardAfterSettled() {
        val settled = SandboxHeightState.initial(320)
            .onPageFinished()
            .onSettled()
            .state
        assertTrue(settled.settled)
        assertTrue(settled.pageLoaded)
        assertFalse(settled.lockedFloorUntilSettled)

        val reloaded = settled.onDocumentLoadStart()
        assertEquals(320, reloaded.heightDp)
        assertTrue(reloaded.lockedFloorUntilSettled)
        assertFalse(reloaded.pageLoaded)
        assertFalse(reloaded.settled)
        assertNull(reloaded.pendingShrinkHeightDp)

        // Next remount cycle is guarded again against early collapse.
        val earlyShrink = reloaded.onMeasured(48)
        assertEquals(320, earlyShrink.state.heightDp)
        assertEquals(48, earlyShrink.state.pendingShrinkHeightDp)
        assertNull(earlyShrink.persistHeightDp)

        val recovered = earlyShrink.state.onMeasured(320)
        assertEquals(320, recovered.state.heightDp)
        assertNull(recovered.state.pendingShrinkHeightDp)
        assertEquals(320, recovered.persistHeightDp)

        val freshReload = SandboxHeightState.initial(0).onDocumentLoadStart()
        assertFalse(freshReload.lockedFloorUntilSettled)
    }

    @Test
    fun resolveHtmlPlaceholderHeightDpHandlesOversizedCachedUncachedAndInvalid() {
        val viewportDp = 800f
        val lightHtml = "<div><p>hello</p></div>"
        val oversizedHtml = "x".repeat(INLINE_HTML_ACTIVE_LIMIT + 1)

        assertEquals(96f, resolveHtmlPlaceholderHeightDp(oversizedHtml, cachedMeasuredDp = null, viewportDp = viewportDp))
        assertEquals(96f, resolveHtmlPlaceholderHeightDp(oversizedHtml, cachedMeasuredDp = 300f, viewportDp = viewportDp))

        assertEquals(
            inlineHtmlCardHeight(280, viewportDp),
            resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = 280.4f, viewportDp = viewportDp),
        )
        assertEquals(
            inlineHtmlCardHeight(1200, viewportDp),
            resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = 1200f, viewportDp = viewportDp),
        )

        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = null, viewportDp = viewportDp))
        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = 0f, viewportDp = viewportDp))
        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = -12f, viewportDp = viewportDp))
        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = Float.NaN, viewportDp = viewportDp))
        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = Float.POSITIVE_INFINITY, viewportDp = viewportDp))
        assertNull(resolveHtmlPlaceholderHeightDp(lightHtml, cachedMeasuredDp = Float.NEGATIVE_INFINITY, viewportDp = viewportDp))
    }
}
