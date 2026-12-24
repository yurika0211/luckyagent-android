package com.luckyagent.android.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterVisitsTest {
    private val visits = FlutterVisits()

    @Test fun singleVisitClearsMarkerOnRelease() {
        val lease = visits.acquire()
        assertTrue(visits.release(lease))
    }

    @Test fun releasingOldPageProtectsNewPage() {
        val old = visits.acquire()
        val current = visits.acquire()
        assertFalse(visits.release(old))
        assertTrue(visits.release(current))
    }

    @Test fun releasingNewPageFirstProtectsOldPage() {
        val old = visits.acquire()
        val current = visits.acquire()
        assertFalse(visits.release(current))
        assertTrue(visits.release(old))
    }

    @Test fun failedStartAndDuplicateReleaseCannotClearMarker() {
        assertFalse(visits.release(null))
        val old = visits.acquire()
        assertTrue(visits.release(old))
        assertFalse(visits.release(old))
        val current = visits.acquire()
        assertFalse(visits.release(old))
        assertFalse(visits.release(null))
        assertTrue(visits.release(current))
    }
}
