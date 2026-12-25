package com.luckyagent.android.ui

import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.openUiNodeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppViewModelOpenUiActionFlowTest {
    @Test
    fun settleOpenUiActionsClearsOriginalAndExtraTreeIdAndPreservesSelectionOnSuccess() {
        val keyA = openUiNodeKey("t1", "actA")
        val keyB = openUiNodeKey("t1", "actB")
        val requests = mutableMapOf(
            "req-1" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t1",
                selectionKey = keyA,
                previousSelection = null,
                isChartApply = false,
            ),
        )
        val state = AppUiState(
            openUiSelection = mapOf(keyA to "opt1", keyB to "opt9"),
            openUiInFlightTreeIds = setOf("t1", "t2"),
        )

        val (settled, matched) = settleOpenUiActionsInState(
            state = state,
            requests = requests,
            sessionId = "s1",
            requestId = "req-1",
            extraTreeId = "t2",
            failed = false,
        )

        assertEquals("t1", matched?.treeId)
        assertTrue(requests.isEmpty())
        assertTrue(settled.openUiInFlightTreeIds.isEmpty())
        assertEquals("opt1", settled.openUiSelection[keyA])
        assertEquals("opt9", settled.openUiSelection[keyB])
    }

    @Test
    fun settleOpenUiActionsRollsBackSelectionOnFailureAndScopesChartErrorsPerNode() {
        val keyAct1 = openUiNodeKey("t1", "act1")
        val keyAct2 = openUiNodeKey("t1", "act2")
        val keyChart1 = openUiNodeKey("t1", "chart1")
        val keyChart2 = openUiNodeKey("t1", "chart2")

        val requests = mutableMapOf(
            "req-act1" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t1",
                selectionKey = keyAct1,
                previousSelection = "old-opt",
                isChartApply = false,
            ),
            "req-act2" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t2",
                selectionKey = keyAct2,
                previousSelection = null,
                isChartApply = false,
            ),
            "req-chart1" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t3",
                selectionKey = keyChart1,
                isChartApply = true,
            ),
        )
        val state = AppUiState(
            openUiSelection = mapOf(keyAct1 to "new-opt", keyAct2 to "picked"),
            openUiInFlightTreeIds = setOf("t1", "t2", "t3"),
            openUiChartErrors = mapOf(keyChart1 to "old err", keyChart2 to "other err"),
        )

        // Fail req-act1 -> rolls back keyAct1 to "old-opt", leaves req-act2 untouched
        val (afterErr1, _) = settleOpenUiActionsInState(
            state = state,
            requests = requests,
            sessionId = "s1",
            requestId = "req-act1",
            failed = true,
        )
        assertEquals("old-opt", afterErr1.openUiSelection[keyAct1])
        assertEquals("picked", afterErr1.openUiSelection[keyAct2])
        assertEquals(setOf("t2", "t3"), afterErr1.openUiInFlightTreeIds)

        // Succeed req-chart1 -> clears only keyChart1 error, leaves keyChart2 intact
        val (afterChartOk, chartMatched) = settleOpenUiActionsInState(
            state = afterErr1,
            requests = requests,
            sessionId = "s1",
            requestId = "req-chart1",
            failed = false,
        )
        assertTrue(chartMatched?.isChartApply == true)
        assertNull(afterChartOk.openUiChartErrors[keyChart1])
        assertEquals("other err", afterChartOk.openUiChartErrors[keyChart2])
        assertEquals(setOf("t2"), afterChartOk.openUiInFlightTreeIds)

        // Whole-session cancel/stale failure (requestId = null) settles remaining s1 requests and removes keyAct2
        val (afterCancelAll, _) = settleOpenUiActionsInState(
            state = afterChartOk,
            requests = requests,
            sessionId = "s1",
            requestId = null,
            failed = true,
        )
        assertFalse(afterCancelAll.openUiSelection.containsKey(keyAct2))
        assertTrue(afterCancelAll.openUiInFlightTreeIds.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun chartErrorOnChartADoesNotLeakOntoChartBAndNormalChatErrorDoesNotSetChartError() {
        val keyA = openUiNodeKey("t1", "chartA")
        val keyB = openUiNodeKey("t1", "chartB")
        val requests = mutableMapOf(
            "req-chartA" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t1",
                selectionKey = keyA,
                isChartApply = true,
            ),
        )
        val initial = AppUiState(openUiInFlightTreeIds = setOf("t1"))

        // Chart A apply fails -> sets ONLY keyA in openUiChartErrors, leaves global openUiChartError null
        val (afterSettle, settledChart) = settleOpenUiActionsInState(
            state = initial,
            requests = requests,
            sessionId = "s1",
            requestId = "req-chartA",
            failed = true,
        )
        assertTrue(settledChart?.isChartApply == true)
        val afterChartFail = failOpenUiChartInState(afterSettle, "参数错误", settledChart?.selectionKey)
        assertNull(afterChartFail.openUiChartError)
        assertEquals("参数错误", afterChartFail.openUiChartErrors[keyA])
        assertNull(afterChartFail.openUiChartErrors[keyB])

        // Normal sendChat foreground error (settled == null) must NOT trigger openUiChartError or openUiChartErrors
        val (afterNormalChatError, settledNormal) = settleOpenUiActionsInState(
            state = AppUiState(),
            requests = requests,
            sessionId = "s1",
            requestId = "chat-req-99",
            failed = true,
        )
        assertNull(settledNormal)
        assertNull(afterNormalChatError.openUiChartError)
        assertTrue(afterNormalChatError.openUiChartErrors.isEmpty())

        // Subsequent successful chart settle clears openUiChartError as well as openUiChartErrors[keyA]
        requests["req-chartA-2"] = OpenUiActionRequest("s1", "t1", selectionKey = keyA, isChartApply = true)
        val (afterSuccess, _) = settleOpenUiActionsInState(
            state = afterChartFail.copy(openUiChartError = "stale"),
            requests = requests,
            sessionId = "s1",
            requestId = "req-chartA-2",
            failed = false,
        )
        assertNull(afterSuccess.openUiChartError)
        assertNull(afterSuccess.openUiChartErrors[keyA])
    }

    @Test
    fun emptyNodesUiDeltaSettlesInFlightAndConcurrentActionDoesNotFinishForegroundRun() {
        val requests = mutableMapOf(
            "action-req-2" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t_widget",
                isChartApply = false,
            ),
        )
        val existingTree = OpenUiDelta(
            treeId = "t_widget",
            state = "waiting_input",
            nodes = listOf(OpenUiNode(id = "w1", type = "WebWidget")),
        )
        val bubbles = listOf(
            ChatBubble(id = "u1", role = "user", content = "q"),
            ChatBubble(id = "a1", role = "assistant", content = "", openUi = existingTree),
        )

        // Concurrent ui_delta reply with empty nodes and state=complete must be accepted even if foreground=false
        val emptyCompleteDelta = OpenUiDelta(treeId = "t_widget", state = "complete", nodes = emptyList())
        assertTrue(
            shouldAcceptOpenUiDelta(
                eventSessionId = "s1",
                currentSessionId = "s1",
                foreground = false,
                requestId = "action-req-2",
                tree = emptyCompleteDelta,
                requests = requests,
            ),
        )
        // Updating bubbles with empty-nodes state-only delta preserves existing nodes
        val updatedBubbles = attachOpenUiDeltaToBubbles(bubbles, emptyCompleteDelta)
        assertEquals("complete", updatedBubbles!![1].openUi?.state)
        assertEquals(1, updatedBubbles[1].openUi?.nodes?.size)

        // Settle clears openUiInFlightTreeIds for t_widget
        val (settledState, _) = settleOpenUiActionsInState(
            state = AppUiState(openUiInFlightTreeIds = setOf("t_widget")),
            requests = requests,
            sessionId = "s1",
            requestId = "action-req-2",
            extraTreeId = emptyCompleteDelta.treeId,
            failed = false,
        )
        assertTrue(settledState.openUiInFlightTreeIds.isEmpty())

        // Concurrent terminal frame for action-req-2 when req-1 is foreground must be treated as concurrent-only
        requests["action-req-2"] = OpenUiActionRequest("s1", "t_widget", isChartApply = false)
        assertTrue(isConcurrentOpenUiTerminal("action-req-2", "s1", terminalForeground = false, requests = requests))
        assertFalse(isConcurrentOpenUiTerminal("req-1", "s1", terminalForeground = true, requests = requests))
    }

    @Test
    fun subsequentUiDeltaWithNullRequestIdClearsStaleChartErrorForThatTreeOnly() {
        val keyT1 = openUiNodeKey("t1", "chartA")
        val keyT10 = openUiNodeKey("t10", "chartA")
        val keyT2 = openUiNodeKey("t2", "chartB")
        val requests = mutableMapOf(
            "req-chart-1" to OpenUiActionRequest(
                sessionId = "s1",
                treeId = "t1",
                selectionKey = keyT1,
                isChartApply = true,
            ),
        )

        // 1) Chart Apply fails -> request is removed from requests and openUiChartErrors[keyT1] is recorded
        val (afterSettle, failedReq) = settleOpenUiActionsInState(
            state = AppUiState(openUiInFlightTreeIds = setOf("t1")),
            requests = requests,
            sessionId = "s1",
            requestId = "req-chart-1",
            failed = true,
        )
        val withChartError = failOpenUiChartInState(afterSettle, "参数无效", failedReq?.selectionKey)
            .copy(
                openUiChartErrors = mapOf(
                    keyT1 to "参数无效",
                    keyT10 to "其他树错误",
                    keyT2 to "另一棵树错误",
                ),
            )
        assertTrue(requests.isEmpty())

        // 2) Subsequent ui_delta updating t1 arrives with requestId = null (extraTreeId = "t1")
        val (afterDelta, _) = settleOpenUiActionsInState(
            state = withChartError,
            requests = requests,
            sessionId = "s1",
            requestId = null,
            extraTreeId = "t1",
            failed = false,
        )
        assertNull(afterDelta.openUiChartErrors[keyT1])
        // Prefix boundary: t10 and t2 errors must remain untouched
        assertEquals("其他树错误", afterDelta.openUiChartErrors[keyT10])
        assertEquals("另一棵树错误", afterDelta.openUiChartErrors[keyT2])
    }
}
