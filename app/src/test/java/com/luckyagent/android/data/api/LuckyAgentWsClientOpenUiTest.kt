package com.luckyagent.android.data.api

import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.asOpenUiDelta
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.InboundEventGate
import com.luckyagent.android.ui.attachOpenUiDeltaToBubbles
import com.luckyagent.android.ui.finalizeAssistantBubbles
import com.luckyagent.android.ui.shouldAcceptOpenUiDelta
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LuckyAgentWsClientOpenUiTest {
    private lateinit var server: MockWebServer
    private lateinit var settings: FakeSettings
    private lateinit var transport: OkHttpClient
    private lateinit var client: LuckyAgentWsClient

    private class FakeSettings(@Volatile var current: ClientSettings) : WsSettings {
        private val cursors = mutableMapOf<String, String>()
        override fun snapshot() = current
        override fun eventCursor(cursorKey: String): String = synchronized(cursors) { cursors[cursorKey].orEmpty() }
        override fun saveEventCursor(cursorKey: String, cursor: String) {
            synchronized(cursors) { cursors[cursorKey] = cursor }
        }
    }

    private class Peer : WebSocketListener() {
        val frames = LinkedBlockingQueue<String>()
        val sockets = LinkedBlockingQueue<WebSocket>()

        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
            sockets.offer(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            frames.offer(text)
        }

        fun nextFrame(): String = frames.poll(5, TimeUnit.SECONDS) ?: error("Missing WebSocket frame")
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        settings = FakeSettings(ClientSettings(apiBase = server.url("/").toString(), apiKey = "k", sessionId = "s1"))
        transport = OkHttpClient.Builder().build()
        client = LuckyAgentWsClient(settings, transport)
    }

    @After
    fun tearDown() {
        client.disconnect()
        transport.dispatcher.executorService.shutdownNow()
        transport.connectionPool.evictAll()
        server.shutdown()
    }

    @Test
    fun canonicalPresentationSurvivesTerminalFrameAndReplay() = runBlocking {
        val peer = Peer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer))
        assertTrue(client.awaitConnected("s1", 5_000))
        peer.nextFrame()
        val socket = peer.sockets.poll(5, TimeUnit.SECONDS)!!
        val frames = listOf(
            "tool_call" to """{"name":"present_ui","tool_call_id":"c"}""",
            "ui_delta" to """{"tree_id":"chart","state":"complete","nodes":[{"id":"w","type":"WebWidget","props":{"html":"<div>synthetic</div>"}}]}""",
            "tool_result" to """{"name":"present_ui","tool_call_id":"c","success":true}""",
            "stream_end" to """{"response":"done"}""",
        )
        val receive = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(8_000) { client.events.filter { it.envelope.runId == "r" }.take(4).toList() }
        }
        frames.forEachIndexed { i, (type, data) ->
            assertTrue(socket.send("""{"type":"$type","event_id":"e$i","parent_id":"req","session_id":"s1","run_id":"r","data":$data}"""))
        }
        val events = receive.await()
        val gate = InboundEventGate()
        assertEquals(frames.map { it.first }, events.map { it.envelope.type })
        assertTrue(events.all { it.envelope.parentId == "req" && gate.admit(it, client::isSupersededConnection) })
        assertTrue(events.none { gate.admit(it, client::isSupersededConnection) })
        val delta = events[1]
        val tree = requireNotNull(delta.envelope.data.asOpenUiDelta())
        assertTrue(shouldAcceptOpenUiDelta(delta.sessionId, "s1", true, "req", tree, emptyMap()))
        assertFalse(shouldAcceptOpenUiDelta(delta.sessionId, "s1", false, "wrong", tree, emptyMap()))
        val user = ChatBubble("req", "user", "demo")
        val end = events.last().envelope.data!!.jsonObject["response"]!!.jsonPrimitive.content
        // A delta before any text waits for the final answer. A streamed answer already owns it.
        for (streaming in listOf(false, true)) {
            val id = if (streaming) "answer" else null
            val rows = if (id == null) listOf(user) else listOf(user, ChatBubble(id, "assistant", "d", streaming = true))
            val attached = attachOpenUiDeltaToBubbles(rows, tree)
            val final = finalizeAssistantBubbles(
                attached ?: rows, id, "", end, null, null, emptyList(),
                tree.takeIf { attached == null }, 2048, 4, "answer",
            ) { false }
            assertEquals(listOf("demo", "done"), final.map { it.content })
            assertEquals("<div>synthetic</div>", final.mapNotNull { it.openUi }.single().nodes.single().htmlSource())
        }
    }

    @Test
    fun uiDeltaStatesMapSafelyIncludingNullAndNonPrimitives() {
        val connectedStates = listOf("complete", "completed", "waiting_input", "connected", "idle", "cancelled")
        connectedStates.forEach { state ->
            val env = WsEnvelope(type = "ui_delta", data = buildJsonObject { put("state", state) })
            assertEquals("Expected Connected for $state", SocketState.Connected, socketStateForInboundFrame(env))
        }
        assertEquals(
            SocketState.Error,
            socketStateForInboundFrame(WsEnvelope(type = "ui_delta", data = buildJsonObject { put("state", "error") })),
        )
        assertEquals(
            SocketState.Running,
            socketStateForInboundFrame(WsEnvelope(type = "ui_delta", data = buildJsonObject { put("state", "streaming") })),
        )
        assertEquals(
            SocketState.Running,
            socketStateForInboundFrame(WsEnvelope(type = "ui_delta", data = buildJsonObject { put("state", JsonNull) })),
        )
        assertEquals(
            SocketState.Running,
            socketStateForInboundFrame(WsEnvelope(type = "ui_delta", data = buildJsonObject { put("state", buildJsonObject { put("nested", 1) }) })),
        )
        assertEquals(
            SocketState.Running,
            socketStateForInboundFrame(WsEnvelope(type = "status", data = buildJsonObject { put("state", JsonNull) })),
        )
    }

    @Test
    fun sendUiActionHandleMatchesOutboundIdAndInboundUiDeltaSettlesSocketState() = runBlocking {
        val peer = Peer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer))
        assertTrue(client.awaitConnected("s1", 5_000))
        val reconnect = Json.parseToJsonElement(peer.nextFrame()).jsonObject
        assertEquals("reconnect", reconnect["type"]?.jsonPrimitive?.content)

        val handle = client.sendUiActionHandle(
            sessionId = "s1",
            treeId = "t1",
            widgetId = "w1",
            values = mapOf("label" to "继续"),
        )
        assertNotNull(handle)
        assertEquals(SocketState.Running, client.state.value)

        val outbound = Json.parseToJsonElement(peer.nextFrame()).jsonObject
        assertEquals("ui_action", outbound["type"]?.jsonPrimitive?.content)
        assertEquals(handle!!.requestId, outbound["id"]?.jsonPrimitive?.content)

        val serverSocket = peer.sockets.poll(5, TimeUnit.SECONDS)!!
        serverSocket.send("""{"type":"ui_delta","session_id":"s1","data":{"tree_id":"t1","state":"waiting_input","nodes":[]}}""")
        val deadline = System.currentTimeMillis() + 5_000
        while (client.state.value != SocketState.Connected && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertEquals(SocketState.Connected, client.state.value)

        val chartAction = OpenUiAction(
            treeId = "t1",
            widgetId = "chart1",
            actionId = "act-42",
            chartId = "chart1",
            schemaVersion = 1,
            dataVersion = 1,
            operation = "apply",
        )
        val chartHandle = client.sendUiActionHandle("s1", "t1", "chart1", emptyMap(), chartAction)
        assertNotNull(chartHandle)
        assertEquals("act-42", chartHandle!!.requestId)
        val chartFrame = Json.parseToJsonElement(peer.nextFrame()).jsonObject
        assertEquals("act-42", chartFrame["id"]?.jsonPrimitive?.content)

        assertTrue(client.sendUiAction("s1", "t1", "w2", mapOf("label" to "ok")))
        val delegatedFrame = Json.parseToJsonElement(peer.nextFrame()).jsonObject
        assertEquals("ui_action", delegatedFrame["type"]?.jsonPrimitive?.content)

        assertFalse(client.sendUiAction("other-session", "t1", "w1"))
    }
}
