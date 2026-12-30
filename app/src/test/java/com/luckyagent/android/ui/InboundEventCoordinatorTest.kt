package com.luckyagent.android.ui

import com.luckyagent.android.data.api.WsChatHandle
import com.luckyagent.android.data.api.WsEnvelope
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.ui.screens.ChatTimelineItem
import com.luckyagent.android.ui.screens.buildTimeline
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboundEventCoordinatorTest {
    @Test
    fun cancelledStatusSettlesOnlyTheNamedRunEvenIfTheParentIsAnotherRequest() {
        val gate = InboundEventGate()
        val a = WsChatHandle("old", "s", "task-a", runId = "handoff-a", cursorKey = "backend")
        val b = WsChatHandle("old", "s", "b", runId = "b", cursorKey = "backend")
        val status = WsEnvelope(
            type = "status", sessionId = "s", eventId = "e1", parentId = "b", runId = "handoff-a",
            data = Json.parseToJsonElement("""{"state":"cancelled"}"""),
        )
        val ack = WsEvent("replacement", "s", status, "backend")
        assertTrue(isRunCancellation(ack))
        assertTrue(a.matchesCancellation(ack))
        assertFalse(b.matchesCancellation(ack))
        assertFalse(a.matchesCancellation(ack.copy(cursorKey = "different")))
        assertFalse(a.matchesCancellation(ack.copy(sessionId = "different")))
        assertFalse(gate.admit(ack.copy(envelope = status.copy(sessionId = "different"))) { false })
        assertTrue(gate.admit(ack) { false })
        gate.markCancelled("s", a.requestId)
        assertFalse(gate.admit(ack.copy(envelope = status.copy(eventId = "e2"))) { false })
        val end = WsEnvelope(type = "stream_end", parentId = "task-a", runId = "handoff-a")
        assertFalse(gate.admit(ack.copy(envelope = end)) { false })
        assertTrue(gate.admit(ack.copy(envelope = end.copy(parentId = "b", runId = "b"))) { false })
    }

    @Test
    fun legacyCancelNeedsAnExactParentWhenRunIdIsAbsent() {
        val handle = WsChatHandle("socket", "s", "req", runId = "server", cursorKey = "backend")
        val env = WsEnvelope(type = "cancelled", parentId = "req")
        val ack = WsEvent("socket", "s", env, "backend")
        assertTrue(handle.matchesCancellation(ack))
        assertFalse(handle.matchesCancellation(ack.copy(envelope = env.copy(parentId = null))))
        assertFalse(handle.matchesCancellation(ack.copy(envelope = env.copy(runId = "other"))))
    }

    @Test
    fun lateCancellationOfStoppedRunCannotSettleTheNextRun() {
        val gate = InboundEventGate()
        fun terminal(session: String, run: String, type: String) = WsEvent(
            connectionId = "conn",
            sessionId = session,
            cursorKey = session,
            envelope = WsEnvelope(type = type, sessionId = session, parentId = run),
        )
        gate.markCancelled("s1", "A")
        gate.reopenRun("s1", "B")
        assertFalse(gate.admit(terminal("s1", "A", "cancelled")) { false })
        assertTrue(gate.admit(terminal("s1", "B", "stream_end")) { false })
        assertTrue(gate.admit(terminal("s2", "A", "cancelled")) { false })
        gate.reopenRun("s1", "A")
        assertTrue(gate.admit(terminal("s1", "A", "done")) { false })
    }

    private fun chunkEvent(
        connId: String,
        sessionId: String,
        cursorKey: String,
        eventId: String,
        content: String,
        replay: Boolean = false,
    ): WsEvent {
        val data = kotlinx.serialization.json.buildJsonObject {
            put("content", kotlinx.serialization.json.JsonPrimitive(content))
            if (replay) put("replay", kotlinx.serialization.json.JsonPrimitive(true))
        }
        return WsEvent(
            connectionId = connId,
            sessionId = sessionId,
            cursorKey = cursorKey,
            envelope = WsEnvelope(
                type = "stream_chunk",
                sessionId = sessionId,
                id = eventId,
                eventId = eventId,
                parentId = "run-1",
                runId = "run-1",
                data = data,
            ),
        )
    }

    @Test
    fun chunkDeliveredThreeTimesAcrossDuplicateAndReplayPathsProducesSingleIntermediateCopy() {
        val gate = InboundEventGate()
        val pieces = listOf("我", "先", "查", "本", "机", "连通", "、", "DNS", " ", "和", "路由", "。")
        var bubbles = listOf(ChatBubble(id = "u-1", role = "user", content = "排查网络"))
        var bufIdx: Int? = null
        val bufId = "a-round-1"

        // Simulate 3 deliveries per chunk: active conn live, late replay frame, and duplicate retry.
        pieces.forEachIndexed { idx, piece ->
            val eid = "ws-${idx + 1}"
            val deliveries = listOf(
                chunkEvent("conn-1", "s1", "ck-s1", eid, piece, replay = false),
                chunkEvent("conn-1", "s1", "ck-s1", eid, piece, replay = true),
                chunkEvent("conn-2", "s1", "ck-s1", eid, piece, replay = false),
            )
            deliveries.forEach { ev ->
                if (gate.admit(ev) { false }) {
                    val text = (ev.envelope.data as kotlinx.serialization.json.JsonObject)["content"]!!
                        .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                    val (next, nextIdx) = appendAssistantChunkToBubbles(
                        bubbles = bubbles,
                        bufferId = bufId,
                        cachedIndex = bufIdx,
                        piece = text,
                        waitingTree = null,
                        maxChars = 20_000,
                    )
                    bubbles = next
                    bufIdx = nextIdx
                }
            }
        }

        // Pre-tool fold turns assistant buffer into isIntermediate -> rendered via ReasoningPart.
        bubbles = foldIntermediateAssistantBubble(bubbles, bufId)
        bubbles = bubbles + ChatBubble(id = "tool-1", role = "tool", toolName = "terminal", toolDone = true, toolSuccess = true, content = "ok")

        // Round 2 final answer + stream_end.
        val finalBuf = "a-final"
        val (withFinal, _) = appendAssistantChunkToBubbles(bubbles, finalBuf, null, "代理可用。", null, 20_000)
        bubbles = finalizeAssistantBubbles(
            bubbles = withFinal,
            bufferId = finalBuf,
            pending = "",
            full = "代理可用。",
            createdAt = null,
            usage = null,
            attachments = emptyList(),
            waitingTree = null,
            maxChars = 20_000,
            maxAttachments = 8,
            fallbackBubbleId = "a-fallback",
            isPlaceholder = { false },
        )

        val timeline = buildTimeline(bubbles)
        val process = timeline.filterIsInstance<ChatTimelineItem.Process>().single()
        val intermediate = process.steps.filter { it.isIntermediate }
        assertEquals(1, intermediate.size)
        assertEquals("我先查本机连通、DNS 和路由。", intermediate.single().content)

        val finalAnswer = timeline.filterIsInstance<ChatTimelineItem.Message>()
            .last { it.bubble.role == "assistant" }
            .bubble
        assertFalse(finalAnswer.isIntermediate)
        assertEquals("代理可用。", finalAnswer.content)
    }

    @Test
    fun replayOverlappingALiveFrameIsConsumedOnce() {
        val gate = InboundEventGate()
        var bubbles = emptyList<ChatBubble>()
        var bufIdx: Int? = null
        val live = chunkEvent("conn-live", "s1", "ck-s1", "ws-7", "DNS", replay = false)
        val replay = chunkEvent("conn-live", "s1", "ck-s1", "ws-7", "DNS", replay = true)
        val lateSocket = chunkEvent("conn-old", "s1", "ck-s1", "ws-7", "DNS", replay = true)
        listOf(live, replay, lateSocket).forEach { ev ->
            if (gate.admit(ev) { it.connectionId == "conn-old" }) {
                val text = (ev.envelope.data as kotlinx.serialization.json.JsonObject)["content"]!!
                    .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                val (next, nextIdx) = appendAssistantChunkToBubbles(bubbles, "a-1", bufIdx, text, null, 20_000)
                bubbles = next
                bufIdx = nextIdx
            }
        }
        assertEquals("DNS", bubbles.single().content)
        assertFalse(bubbles.single().isIntermediate)
    }

    @Test
    fun toolCallAndToolResultWithTheSameEventIdAreConsumedOnce() {
        val gate = InboundEventGate()
        var calls = 0
        var results = 0
        val call = WsEvent(
            connectionId = "c1",
            sessionId = "s1",
            cursorKey = "ck-1",
            envelope = WsEnvelope(type = "tool_call", id = "tool-1", eventId = "tool-1"),
        )
        val result = WsEvent(
            connectionId = "c1",
            sessionId = "s1",
            cursorKey = "ck-1",
            envelope = WsEnvelope(type = "tool_result", id = "tool-1-result", eventId = "tool-1-result"),
        )
        repeat(3) {
            if (gate.admit(call) { false }) calls += 1
            if (gate.admit(result.copy(connectionId = "c-${it + 1}")) { false }) results += 1
        }
        assertEquals(1, calls)
        assertEquals(1, results)
    }

    @Test
    fun legitimateRepeatedTextAcrossDistinctEventIdsIsPreservedEvenUnderTripleDelivery() {
        val gate = InboundEventGate()
        var bubbles = emptyList<ChatBubble>()
        var bufIdx: Int? = null
        val events = listOf(
            chunkEvent("c1", "s1", "ck-1", "eid-ha-1", "哈哈"),
            chunkEvent("c1", "s1", "ck-1", "eid-ha-2", "哈哈"),
        )
        repeat(3) {
            events.forEach { ev ->
                if (gate.admit(ev) { false }) {
                    val text = (ev.envelope.data as kotlinx.serialization.json.JsonObject)["content"]!!
                        .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                    val (next, nextIdx) = appendAssistantChunkToBubbles(bubbles, "a-1", bufIdx, text, null, 20_000)
                    bubbles = next
                    bufIdx = nextIdx
                }
            }
        }
        assertEquals("哈哈哈哈", bubbles.single().content)
    }

    @Test
    fun supersededConnectionRejectedWithoutBlockingBackgroundSessionsOrLruEviction() {
        val gate = InboundEventGate(maxEntries = 3)
        val superseded = setOf("conn-old")

        val stale = chunkEvent("conn-old", "s-fg", "ck-fg", "e-stale", "stale")
        assertFalse(gate.admit(stale) { it.connectionId in superseded })

        // Background session uses a different cursorKey and even same event_id must pass independently.
        val fgEvent = chunkEvent("conn-fg", "s-fg", "ck-fg", "shared-id", "fg")
        val bgEvent = chunkEvent("conn-bg", "s-bg", "ck-bg", "shared-id", "bg")
        assertTrue(gate.admit(fgEvent) { it.connectionId in superseded })
        assertTrue(gate.admit(bgEvent) { it.connectionId in superseded })

        // Fill past LRU capacity (3): e-3 and e-4 push out oldest keys cleanly.
        assertTrue(gate.admit(chunkEvent("conn-fg", "s-fg", "ck-fg", "e-3", "3")) { false })
        assertTrue(gate.admit(chunkEvent("conn-fg", "s-fg", "ck-fg", "e-4", "4")) { false })
        assertEquals(3, gate.seenCount())
        // Re-admitting evicted key works once evicted; most-recent e-4 remains deduplicated.
        assertFalse(gate.admit(chunkEvent("conn-fg", "s-fg", "ck-fg", "e-4", "4")) { false })
    }

    @Test
    fun blankEventIdStatusFramesAreAdmittedWithoutBlockingReconnectSignals() {
        val gate = InboundEventGate()
        val status1 = WsEvent(
            connectionId = "c1",
            sessionId = "s1",
            cursorKey = "ck-1",
            envelope = WsEnvelope(type = "status", id = "", eventId = ""),
        )
        assertTrue(gate.admit(status1) { false })
        assertTrue(gate.admit(status1) { false })
    }

    private fun reasoningEvent(
        connId: String,
        sessionId: String,
        cursorKey: String,
        eventId: String,
        stage: String,
        round: Int,
        content: String = "",
        summary: String = "",
    ): WsEvent {
        val data = kotlinx.serialization.json.buildJsonObject {
            put("stage", kotlinx.serialization.json.JsonPrimitive(stage))
            put("round", kotlinx.serialization.json.JsonPrimitive(round))
            if (content.isNotEmpty()) put("content", kotlinx.serialization.json.JsonPrimitive(content))
            if (summary.isNotEmpty()) put("summary", kotlinx.serialization.json.JsonPrimitive(summary))
        }
        return WsEvent(
            connectionId = connId,
            sessionId = sessionId,
            cursorKey = cursorKey,
            envelope = WsEnvelope(
                type = "reasoning",
                sessionId = sessionId,
                id = eventId,
                eventId = eventId,
                parentId = "run-1",
                runId = "run-1",
                data = data,
            ),
        )
    }

    @Test
    fun reasoningDeltasAppendWithoutPrefixLossAndPreserveWhitespaceAndRepeats() {
        val gate = InboundEventGate()
        var bubbles = emptyList<ChatBubble>()
        val events = listOf(
            reasoningEvent("c1", "s1", "ck-1", "r-start", stage = "start", round = 1, summary = "Analyzing the request"),
            reasoningEvent("c1", "s1", "ck-1", "r-1", stage = "content", round = 1, content = "正在"),
            reasoningEvent("c1", "s1", "ck-1", "r-2", stage = "content", round = 1, content = " 分析"),
            reasoningEvent("c1", "s1", "ck-1", "r-3", stage = "content", round = 1, content = "\n\n  - item 1"),
            reasoningEvent("c1", "s1", "ck-1", "r-4", stage = "content", round = 1, content = "哈哈"),
            reasoningEvent("c1", "s1", "ck-1", "r-5", stage = "content", round = 1, content = "哈哈"),
            // Late status update after real content must not overwrite reasoning text.
            reasoningEvent("c1", "s1", "ck-1", "r-update", stage = "update", round = 1, summary = "Still thinking"),
        )

        // Triple delivery + replay across connections must be idempotent per event_id.
        repeat(3) { attempt ->
            events.forEach { ev ->
                val delivered = ev.copy(connectionId = "c-${attempt + 1}")
                if (gate.admit(delivered) { false }) {
                    val obj = delivered.envelope.data as kotlinx.serialization.json.JsonObject
                    val stage = (obj["stage"] as kotlinx.serialization.json.JsonPrimitive).content
                    val round = (obj["round"] as kotlinx.serialization.json.JsonPrimitive).content.toInt()
                    val text = if (stage == "content") {
                        (obj["content"] as kotlinx.serialization.json.JsonPrimitive).content
                    } else {
                        (obj["summary"] as kotlinx.serialization.json.JsonPrimitive).content
                    }
                    bubbles = upsertReasoningStepBubble(
                        bubbles = bubbles,
                        bubbleId = "reasoning-turn-1-$round",
                        round = round,
                        text = text,
                        hasContent = stage == "content",
                        assistantBufferId = null,
                        maxChars = 20_000,
                    )
                }
            }
        }

        val reasoning = bubbles.single()
        assertTrue(reasoning.reasoningHasContent)
        assertEquals(1, reasoning.reasoningRound)
        assertEquals("正在 分析\n\n  - item 1哈哈哈哈", reasoning.content)
    }

    @Test
    fun reasoningRoundsStayIsolatedFromIntermediateAssistantAndInsertedBeforeAnswer() {
        var bubbles = listOf(
            ChatBubble(id = "u-1", role = "user", content = "排查"),
            ChatBubble(id = "a-round-1", role = "assistant", content = "我先看一下。", isIntermediate = true),
            ChatBubble(id = "a-final", role = "assistant", content = "准备回答", streaming = true),
        )

        bubbles = upsertReasoningStepBubble(bubbles, "reasoning-t1-1", 1, "Round1 ", true, "a-final", 20_000)
        bubbles = upsertReasoningStepBubble(bubbles, "reasoning-t1-1", 1, "done", true, "a-final", 20_000)
        bubbles = upsertReasoningStepBubble(bubbles, "reasoning-t1-2", 2, "Reviewing", false, "a-final", 20_000)
        bubbles = upsertReasoningStepBubble(bubbles, "reasoning-t1-2", 2, "\n\n- step 2", true, "a-final", 20_000)

        assertEquals(listOf("u-1", "a-round-1", "reasoning-t1-1", "reasoning-t1-2", "a-final"), bubbles.map { it.id })
        assertEquals("Round1 done", bubbles.first { it.id == "reasoning-t1-1" }.content)
        assertEquals("\n\n- step 2", bubbles.first { it.id == "reasoning-t1-2" }.content)
        assertEquals("我先看一下。", bubbles.first { it.id == "a-round-1" }.content)
    }

    private fun terminalEvent(
        type: String,
        eventId: String?,
        runId: String? = "run-1",
        state: String? = null,
        connId: String = "c1",
    ): WsEvent = WsEvent(
        connectionId = connId,
        sessionId = "s1",
        cursorKey = "ck-1",
        envelope = WsEnvelope(
            type = type,
            sessionId = "s1",
            id = eventId,
            eventId = eventId,
            parentId = runId,
            runId = runId,
            data = state?.let {
                kotlinx.serialization.json.buildJsonObject {
                    put("state", kotlinx.serialization.json.JsonPrimitive(it))
                }
            },
        ),
    )

    @Test
    fun terminalFrameWithTheSameEventIdIsAdmittedOnce() {
        val gate = InboundEventGate()
        val ends = (1..3).count { gate.admit(terminalEvent("stream_end", "ws-end", connId = "c-$it")) { false } }
        assertEquals(1, ends)
    }

    @Test
    fun secondStreamEndForTheSameRunUnderANewEventIdIsDropped() {
        val gate = InboundEventGate()
        assertTrue(gate.admit(terminalEvent("stream_end", "ws-end-1")) { false })
        assertFalse(gate.admit(terminalEvent("stream_end", "ws-end-2")) { false })
        // The idle status the server sends after the answer, and a late error, are the same run.
        assertFalse(gate.admit(terminalEvent("status", "ws-idle", state = "idle")) { false })
        assertFalse(gate.admit(terminalEvent("error", "ws-err")) { false })
    }

    @Test
    fun terminalFramesOfDifferentRunsAreEachAdmitted() {
        val gate = InboundEventGate()
        assertTrue(gate.admit(terminalEvent("stream_end", "ws-end-a", runId = "run-a")) { false })
        assertTrue(gate.admit(terminalEvent("stream_end", "ws-end-b", runId = "run-b")) { false })
    }

    @Test
    fun nonTerminalStatusFramesAreNotCappedPerRun() {
        val gate = InboundEventGate()
        assertTrue(gate.admit(terminalEvent("status", "ws-s1", state = "thinking")) { false })
        assertTrue(gate.admit(terminalEvent("status", "ws-s2", state = "executing")) { false })
        assertTrue(gate.admit(terminalEvent("stream_end", "ws-end")) { false })
    }

    @Test
    fun terminalFrameWithoutARunIdFallsBackToEventIdOnly() {
        val gate = InboundEventGate()
        assertTrue(gate.admit(terminalEvent("stream_end", "cron-1", runId = null)) { false })
        assertFalse(gate.admit(terminalEvent("stream_end", "cron-1", runId = null)) { false })
        assertTrue(gate.admit(terminalEvent("stream_end", "cron-2", runId = null)) { false })
    }

    @Test
    fun reopenedRunAdmitsTheTerminalFrameOfASecondAttempt() {
        val gate = InboundEventGate()
        assertTrue(gate.admit(terminalEvent("error", "ws-err")) { false })
        // Retrying a failed message re-sends the same request id.
        gate.reopenRun("s1", "run-1")
        assertTrue(gate.admit(terminalEvent("stream_end", "ws-end")) { false })
        assertFalse(gate.admit(terminalEvent("stream_end", "ws-end-dup")) { false })
    }
}
