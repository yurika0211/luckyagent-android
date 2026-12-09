package com.luckyagent.android.ui

import com.luckyagent.android.data.api.WsEnvelope
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.ui.screens.ChatTimelineItem
import com.luckyagent.android.ui.screens.buildTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboundEventCoordinatorTest {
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
}
