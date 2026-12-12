package com.luckyagent.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunRecoveryTest {
    @Test
    fun knownRequestIdWinsOverFallback() {
        assertEquals(
            "run-2",
            selectTerminalRunId("run-2", listOf("run-1", "run-2"), "run-1"),
        )
    }

    @Test
    fun oneActiveRunCanBeClosedWhenTerminalFrameOmitsRequestId() {
        assertEquals("run-1", selectTerminalRunId(null, listOf("run-1"), null))
    }

    @Test
    fun severalRunsUseTheForegroundRunAsTheSafeFallback() {
        assertEquals(
            "foreground",
            selectTerminalRunId("unknown", listOf("background", "foreground"), "foreground"),
        )
    }

    @Test
    fun ambiguousRunsWithoutForegroundAreLeftUnmatched() {
        assertNull(selectTerminalRunId(null, listOf("run-1", "run-2"), null))
    }

    @Test
    fun visibleUiSettlesEvenAfterTheRunWasReplayedAway() {
        assertTrue(terminalFrameShouldSettle(hasVisibleTurn = true, selectedRunId = null))
    }

    @Test
    fun idleRunsAreSelectedByTimeout() {
        assertEquals(
            setOf("old"),
            staleRunIds(
                lastEventAt = mapOf("old" to 1_000L, "fresh" to 59_500L),
                now = 61_000L,
                timeoutMs = 60_000L,
            ),
        )
    }

    private fun action(idleForMs: Long, connectionAlive: Boolean) = staleRunAction(
        idleForMs = idleForMs,
        connectionAlive = connectionAlive,
        idleTimeoutMs = 60_000L,
        hardLimitMs = 15 * 60_000L,
    )

    @Test
    fun silenceInsideTheWindowReportsNothing() {
        assertEquals(StaleRunAction.None, action(59_999L, connectionAlive = true))
        assertEquals(StaleRunAction.None, action(59_999L, connectionAlive = false))
    }

    /** A 106s tool call on a live socket must not be reported as a lost turn. */
    @Test
    fun longToolCallOnHealthySocketOnlyWaits() {
        assertEquals(StaleRunAction.AwaitingServer, action(106_051L, connectionAlive = true))
        assertEquals(StaleRunAction.AwaitingServer, action(14 * 60_000L, connectionAlive = true))
    }

    @Test
    fun deadTransportSettlesTheRun() {
        assertEquals(StaleRunAction.Failed, action(60_000L, connectionAlive = false))
        assertEquals(StaleRunAction.Failed, action(5 * 60_000L, connectionAlive = false))
    }

    @Test
    fun healthySocketPastTheHardLimitSettlesTheRun() {
        assertEquals(StaleRunAction.Failed, action(15 * 60_000L, connectionAlive = true))
    }
}
