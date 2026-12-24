package com.luckyagent.android.ui

import org.junit.Assert.*
import org.junit.Test

class ApprovalSettlementsTest {
    @Test fun suppressesQueuedDecisionUntilConfirmationWindowExpires() {
        var time = 0L
        val settlements = ApprovalSettlements { time }
        assertTrue(settlements.begin("req"))
        assertFalse(settlements.begin("req"))
        settlements.awaitConfirmation("req")
        time += 14_999
        assertTrue(settlements.isPending("req"))
        time++
        assertFalse(settlements.isPending("req"))
        assertTrue(settlements.begin("req"))
        settlements.complete("req")
        assertFalse(settlements.isPending("req"))
    }

    @Test fun switchingBackToAnEarlierConnectionHasANewGeneration() {
        val settlements = ApprovalSettlements { 0 }
        val origin = settlements.generation
        assertTrue(settlements.begin("shared-id"))
        settlements.reset()
        settlements.reset()
        assertNotEquals(origin, settlements.generation)
        assertTrue(settlements.begin("shared-id"))
    }
}
