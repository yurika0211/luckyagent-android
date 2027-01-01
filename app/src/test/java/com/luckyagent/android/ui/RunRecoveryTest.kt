package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.api.ConnectionHealth
import com.luckyagent.android.data.api.ConnectionLiveness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunRecoveryTest {
    @Test
    fun historyRequiresAnIdentifiedFinalAssistantRow() {
        val final = ProviderMessage(role = "assistant", runId = "A", content = "reply")
        val rows = listOf(
            final, final, final.copy(runId = null), final.copy(runId = "B", role = "user"),
            final.copy(runId = "C", status = "cancelled"), final.copy(runId = "D"),
            final.copy(runId = "D", role = "tool"), final.copy(runId = "E", content = ""),
        )
        assertEquals(setOf("A"), storedFinalRunIds(rows))
    }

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

    private val alive = ConnectionLiveness(ConnectionHealth.Alive, openedAtMs = 0L)

    private fun action(
        idleForMs: Long,
        liveness: ConnectionLiveness,
        now: Long = 2_000_000L,
    ) = staleRunAction(
        now = now,
        lastEventAt = now - idleForMs,
        liveness = liveness,
        idleTimeoutMs = 60_000L,
        hardLimitMs = 15 * 60_000L,
        reconnectGraceMs = 30_000L,
        postReconnectQuietMs = 60_000L,
    )

    @Test
    fun silenceInsideTheWindowReportsNothing() {
        assertEquals(StaleRunAction.None, action(59_999L, alive))
        assertEquals(StaleRunAction.None, action(59_999L, ConnectionLiveness(ConnectionHealth.Gone)))
    }

    /** A 106s tool call on a live socket must not be reported as a lost turn. */
    @Test
    fun longToolCallOnHealthySocketOnlyWaits() {
        assertEquals(StaleRunAction.AwaitingServer, action(106_051L, alive))
        assertEquals(StaleRunAction.AwaitingServer, action(14 * 60_000L, alive))
    }

    @Test
    fun goneTransportSettlesTheRun() {
        val gone = ConnectionLiveness(ConnectionHealth.Gone)
        assertEquals(StaleRunAction.Failed, action(60_000L, gone))
        assertEquals(StaleRunAction.Failed, action(5 * 60_000L, gone))
    }

    @Test
    fun healthySocketPastTheHardLimitSettlesTheRun() {
        assertEquals(StaleRunAction.Failed, action(15 * 60_000L, alive))
    }

    @Test
    fun pollInsideTheReconnectWindowGivesTheSocketAGracePeriod() {
        val now = 2_000_000L
        // The run was quiet for 5 minutes, then the socket dropped 5s ago.
        val justDropped = ConnectionLiveness(ConnectionHealth.Recovering, openedAtMs = 1_000_000L, downSinceMs = now - 5_000L)
        assertEquals(StaleRunAction.None, action(5 * 60_000L, justDropped, now))
        // Still down after the grace period.
        val longDown = justDropped.copy(downSinceMs = now - 30_000L)
        assertEquals(StaleRunAction.Failed, action(5 * 60_000L, longDown, now))
    }

    @Test
    fun runWithNoFrameAfterAReconnectFailsOnceTheQuietWindowFromTheReopenPasses() {
        val now = 2_000_000L
        // Last frame 10 minutes ago. The socket reopened afterwards and nothing was replayed.
        fun reopenedAgo(ms: Long) = ConnectionLiveness(ConnectionHealth.Alive, openedAtMs = now - ms)
        assertEquals(StaleRunAction.None, action(10 * 60_000L, reopenedAgo(2_000L), now))
        assertEquals(StaleRunAction.None, action(10 * 60_000L, reopenedAgo(59_999L), now))
        assertEquals(StaleRunAction.Failed, action(10 * 60_000L, reopenedAgo(60_000L), now))
    }

    @Test
    fun aFrameAfterTheReconnectRestoresTheLongWait() {
        val now = 2_000_000L
        // The socket reopened 10 minutes ago, a replayed frame arrived 3 minutes ago.
        val reopened = ConnectionLiveness(ConnectionHealth.Alive, openedAtMs = now - 10 * 60_000L)
        assertEquals(StaleRunAction.AwaitingServer, action(3 * 60_000L, reopened, now))
    }

    @Test
    fun frameJustBeforeTheReopenStillGetsTheQuietWindow() {
        val now = 2_000_000L
        // lastEvent 70s ago, reopened 20s ago: not yet 60s since the reopen.
        val reopened = ConnectionLiveness(ConnectionHealth.Alive, openedAtMs = now - 20_000L)
        assertEquals(StaleRunAction.None, action(70_000L, reopened, now))
    }
}
