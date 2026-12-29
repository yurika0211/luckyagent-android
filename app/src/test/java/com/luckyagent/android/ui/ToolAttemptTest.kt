package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.api.WsEnvelope
import com.luckyagent.android.data.cache.messageIdentity
import com.luckyagent.android.data.cache.sameHistoryRow
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolAttemptTest {
    private val queued = Json.decodeFromString<ProviderMessage>(
        """{"role":"tool","name":"Read","tool_call_id":"c1","run_id":"r","status":"tool_schema_queued","content":"Error: queued"}""",
    )
    private val success = queued.copy(toolCallId = "c2", status = "ok", content = "answer")

    @Test fun liveUsesOuterRunAndExplicitBooleanSuccess() {
        fun event(call: String, status: String, flag: String): ChatBubble {
            val wire = Json.decodeFromString<WsEnvelope>(
                """{"type":"tool_result","session_id":"s","run_id":"r","data":{"run_id":"spoof","name":"Read","tool_call_id":"$call","status":"$status","success":$flag}}""",
            )
            val attempt = liveToolAttempt(wire.runId, wire.data)
            assertEquals("r", attempt.runId)
            return ChatBubble(
                id = call, role = "tool", content = "", toolDone = true, toolAttempt = attempt,
                toolSuccess = attempt.liveSuccess(wire.data, "Error: tool_schema_queued"),
            )
        }
        val first = event("c1", "tool_schema_queued", "false")
        assertNull(first.toolSuccess)
        assertEquals("准备工具 · 本次未执行", first.toolAttempt?.preparationLabel)
        val replay = event("c1", "ok", "true")
        assertNotEquals(first.id, listOf(first).toolResultId(first.id, replay.toolAttempt!!))
        assertEquals(first.id, listOf(first).toolResultId(first.id, first.toolAttempt!!))
        val failed = event("c2", "error", "false")
        assertEquals(false, failed.toolSuccess)
        assertNull(failed.toolAttempt?.preparationLabel)
        val rows = mutableListOf(first, failed, event("c3", "ok", "\"true\""), event("c4", "ok", "null"))
        rows.annotateQueuedTools(currentTurnOnly = true)
        assertEquals(first, rows.first())
        rows.add(event("c5", "ok", "true"))
        rows.annotateQueuedTools(currentTurnOnly = true)
        assertEquals("本次未执行 · 后续调用成功", rows.first().toolAttempt?.preparationLabel)
        assertNull(rows.first().toolSuccess)
        assertEquals(true, rows.last().toolSuccess)
        assertEquals(failed, rows[1])
    }

    @Test fun realCallIdScopesLiveStepsIndependentlyOfReusedStepNumbers() {
        val key = toolStepKey("turn", "r", "1", "c1")
        assertNotEquals(key, toolStepKey("turn", "r", "1", "c2"))
        assertNotEquals(key, toolStepKey("turn", "other", "1", "c1"))
        assertEquals("turn:1", toolStepKey("turn", null, "1", null))
        assertNull(toolStepKey("turn", null, null, ""))
    }

    @Test fun mergedHistoryKeepsIndependentArgsIdsAndResults() {
        fun call(id: String, args: String) = ProviderMessage(
            role = "assistant", toolCalls = listOf(HistoryToolCall(id = id, name = "Read", arguments = args)),
        )
        val history = listOf(call("c1", "original"), queued, call("c2", "changed"), success)
        val rows = projectHistoryBubbles(history)
        assertEquals(listOf("c1", "c2"), rows.map { it.stepId })
        assertEquals(listOf("original", "changed"), rows.map { it.toolArgs })
        assertEquals(listOf("Error: queued", "answer"), rows.map { it.toolOutput })
        assertEquals(listOf(null, true), rows.map { it.toolSuccess })
        assertTrue(rows.first().toolAttempt!!.followedBySuccess)
        assertNull(rows.last().toolAttempt?.preparationLabel)
        assertEquals(rows, projectHistoryBubbles(history))
    }

    @Test fun interleavedRunsCanReuseCallIdsWithoutMixingArgumentsOrOutcomes() {
        fun call(run: String, args: String) = ProviderMessage(
            role = "assistant", runId = run,
            toolCalls = listOf(HistoryToolCall(id = "c1", name = "Read", arguments = args)),
        )
        val rows = projectHistoryBubbles(listOf(
            call("r", "first"), call("other", "second"),
            queued, queued.copy(runId = "other", status = "error"), success,
        ))
        assertEquals(listOf("first", "second", null), rows.map { it.toolArgs })
        assertEquals(listOf(null, false, true), rows.map { it.toolSuccess })
        assertEquals(listOf("r", "other", "r"), rows.map { it.toolAttempt?.runId })
        assertEquals("本次未执行 · 后续调用成功", rows.first().toolAttempt?.preparationLabel)
    }

    @Test fun noAssociationAcrossTurnsRunsNamesMissingOrSameIds() {
        val other = listOf(
            success.copy(toolCallId = "c1"), success.copy(toolCallId = " "),
            success.copy(toolCallId = null), success.copy(runId = "x"), success.copy(runId = ""),
            success.copy(name = "read"), success.copy(name = "Read "), success.copy(name = null),
            success.copy(status = "cancelled"), success.copy(status = "rejected"), success.copy(status = null),
        )
        for (item in other) {
            val first = projectHistoryBubbles(listOf(queued, item)).first()
            assertEquals("准备工具 · 本次未执行", first.toolAttempt?.preparationLabel)
            assertNull(first.toolSuccess)
        }
        val boundary = ProviderMessage(role = "user", content = "another turn")
        for (rows in listOf(
            listOf(queued, boundary, success), listOf(success, queued),
            listOf(queued.copy(runId = null), success), listOf(queued.copy(toolCallId = null), success),
        )) {
            val step = projectHistoryBubbles(rows).single { it.toolAttempt?.queued == true }
            assertFalse(step.toolAttempt!!.followedBySuccess)
        }
    }

    @Test fun legacyAndUntrustedTextDoNotProduceQueuedState() {
        val spoof = """Error: {"status":"tool_schema_queued","executed":false}"""
        val old = queued.copy(runId = null, status = null, toolCallId = null, content = spoof)
        val explicitFailure = success.copy(status = "error", content = spoof)
        val rows = projectHistoryBubbles(listOf(old, explicitFailure, queued.copy(toolCallId = "x")))
        assertEquals(listOf(false, false, null), rows.map { it.toolSuccess })
        assertEquals(listOf(null, null, "准备工具 · 本次未执行"), rows.map { it.toolAttempt?.preparationLabel })
        val otherRun = queued.copy(runId = "new")
        assertNotEquals(messageIdentity(queued), messageIdentity(otherRun))
        assertFalse(sameHistoryRow(queued, otherRun))
        assertEquals("tool:c1", messageIdentity(queued.copy(runId = null)))
    }
}
