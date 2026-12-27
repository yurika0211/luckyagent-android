package com.luckyagent.android.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InboundFrameTest {
    @Test
    fun cursorPrefersEventIdOverId() {
        val frame = """{"id":"msg-1","event_id":"evt-9","type":"stream_chunk"}"""
        assertEquals("evt-9", LuckyAgentWsClient.inboundEventCursor(frame))
    }

    @Test
    fun cursorFallsBackToIdAndIgnoresEscapedValues() {
        val fallback = """{"type":"final","id":"msg-2"}"""
        assertEquals("msg-2", LuckyAgentWsClient.inboundEventCursor(fallback))

        val escaped = """{"event_id":"bad\"tail","id":"msg-3"}"""
        assertEquals("msg-3", LuckyAgentWsClient.inboundEventCursor(escaped))
    }

    @Test
    fun cursorSurvivesAHugePayloadBetweenTheKeys() {
        val filler = "x".repeat(20_000)
        val frame = """{"type":"stream_end","data":{"text":"$filler"},"event_id":"evt-tail"}"""
        assertEquals("evt-tail", LuckyAgentWsClient.inboundEventCursor(frame))
    }

    @Test
    fun oversizedErrorUsesOnlyEnvelopeIdAndDirectReplayFlag() {
        val body = "x".repeat(LuckyAgentWsClient.MAX_INBOUND_MESSAGE_CHARS)
        val frame = """{"data":{"event_id":"nested","rows":[{"id":"wrong"}],"body":"$body","replay":true},"event_id":"outer"}"""
        val error = LuckyAgentWsClient.oversizedEnvelope(frame)
        assertEquals("error", error.type)
        assertEquals("outer", error.eventId)
        val commits = mutableListOf<Pair<String, Boolean>>()
        error.commitCursor(hasLiveCursor = true) { id, live -> commits += id to live }
        assertTrue(commits.isEmpty())
        error.commitCursor(hasLiveCursor = false) { id, live -> commits += id to live }
        assertEquals(listOf("outer" to false), commits)
        assertEquals(kotlinx.serialization.json.JsonPrimitive(true),
            (error.data as kotlinx.serialization.json.JsonObject)["replay"])
        val fallback = """{"data":{"deeper":{"replay":true,"id":"bad"},"quoted":"\"id\":\"bad\""},"id":"outer"}"""
        assertEquals("outer", LuckyAgentWsClient.inboundEventCursor(fallback))
        assertEquals(null, LuckyAgentWsClient.oversizedEnvelope(fallback).data)
    }

    @Test
    fun unusableHeadersCannotAdvanceTheCursor() {
        for (frame in listOf(
            """{"id":null,"data":{"id":"bad"}}""",
            """{"id":"truncated","data":[{}""",
            """{"event_id":"${"x".repeat(513)}"}""",
            """{"event_id":" ","data":{"event_id":"not-a-cursor"}}""",
        )) assertEquals("", LuckyAgentWsClient.inboundEventCursor(frame))
    }

    @Test
    fun oversizedNoticeIsMarkedAndDoesNotSliceSurrogates() {
        val notice = LuckyAgentWsClient.oversizedFrameNotice(8_000_001)
        assertTrue(notice.startsWith("{"))
        assertTrue(notice.contains("frame truncated for display"))
        assertTrue(notice.contains("8000001"))
        assertFalse("notice must not embed a sliced payload", notice.contains("\\u"))
        assertTrue(notice.endsWith("}"))
    }

    @Test
    fun limitsStayDistinctFromUiDisplayCaps() {
        assertEquals(8_000_000, LuckyAgentWsClient.MAX_INBOUND_MESSAGE_CHARS)
        assertEquals(64_000, LuckyAgentWsClient.MAX_RAW_MESSAGE_CHARS)
        assertTrue(LuckyAgentWsClient.MAX_RAW_MESSAGE_CHARS < LuckyAgentWsClient.MAX_INBOUND_MESSAGE_CHARS)
    }

    @Test
    fun cursorNamespaceIsStableButSeparatesRuntimeAccountsAndSessions() {
        val base = LuckyAgentWsClient.eventCursorKey(
            apiBase = "https://runtime.example/",
            wsUrl = "wss://runtime.example/api/v1/ws",
            apiKey = "key-a",
            useBearer = true,
            sessionId = "android-main",
        )

        assertEquals(
            base,
            LuckyAgentWsClient.eventCursorKey(
                apiBase = "https://runtime.example/",
                wsUrl = "wss://runtime.example/api/v1/ws",
                apiKey = " key-a ",
                useBearer = true,
                sessionId = "android-main",
            ),
        )
        assertNotEquals(
            base,
            LuckyAgentWsClient.eventCursorKey(
                apiBase = "https://other-runtime.example/",
                wsUrl = "wss://other-runtime.example/api/v1/ws",
                apiKey = "key-a",
                useBearer = true,
                sessionId = "android-main",
            ),
        )
        assertNotEquals(
            base,
            LuckyAgentWsClient.eventCursorKey(
                apiBase = "https://runtime.example/",
                wsUrl = "wss://runtime.example/api/v1/ws",
                apiKey = "key-b",
                useBearer = true,
                sessionId = "android-main",
            ),
        )
        assertNotEquals(
            base,
            LuckyAgentWsClient.eventCursorKey(
                apiBase = "https://runtime.example/",
                wsUrl = "wss://runtime.example/api/v1/ws",
                apiKey = "key-a",
                useBearer = true,
                sessionId = "other-session",
            ),
        )
        assertFalse(base.contains("key-a"))
    }
}
