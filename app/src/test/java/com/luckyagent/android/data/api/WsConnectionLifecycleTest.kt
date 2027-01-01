package com.luckyagent.android.data.api

import com.luckyagent.android.data.settings.ClientSettings
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class WsConnectionLifecycleTest {
    private lateinit var server: MockWebServer
    private lateinit var settings: RecordingWsSettings
    private lateinit var transport: OkHttpClient
    private lateinit var client: LuckyAgentWsClient

    private class RecordingWsSettings(@Volatile var current: ClientSettings) : WsSettings {
        val savedCursors = LinkedBlockingQueue<Pair<String, String>>()
        private val cursors = mutableMapOf<String, String>()

        override fun snapshot() = current
        override fun eventCursor(cursorKey: String): String = synchronized(cursors) {
            cursors[cursorKey].orEmpty()
        }

        override fun saveEventCursor(cursorKey: String, cursor: String) {
            if (cursorKey.isBlank() || cursor.isBlank()) return
            synchronized(cursors) { cursors[cursorKey] = cursor }
            savedCursors.offer(cursorKey to cursor)
        }
    }

    private class TestPeer : WebSocketListener() {
        val sockets = LinkedBlockingQueue<WebSocket>()
        val frames = LinkedBlockingQueue<String>()
        val closedCount = AtomicInteger(0)

        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
            sockets.offer(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            frames.offer(text)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            closedCount.incrementAndGet()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
            closedCount.incrementAndGet()
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        settings = RecordingWsSettings(
            ClientSettings(apiBase = server.url("/").toString(), apiKey = "k-1", sessionId = "s-main"),
        )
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

    private suspend fun connectedPeer(): TestPeer {
        val peer = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer))
        assertTrue(client.awaitConnected("s-main", 5_000))
        assertNotNull(peer.frames.poll(5, TimeUnit.SECONDS)) // reconnect
        return peer
    }

    private fun TestPeer.nextFrame() = Json.parseToJsonElement(
        frames.poll(5, TimeUnit.SECONDS) ?: error("missing frame"),
    ).jsonObject

    @Test
    fun closingDuringUpgradeCannotPublishReadyWithoutAReplay() = runBlocking {
        val examined = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val attempts = AtomicInteger()
        val network = transport
        val closingTransport = object : OkHttpClient() {
            override fun newWebSocket(request: okhttp3.Request, listener: WebSocketListener): WebSocket {
                if (attempts.incrementAndGet() != 1) return network.newWebSocket(request, listener)
                return network.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                        // Use a real upgraded socket. OkHttp refuses sends after close is queued.
                        webSocket.close(1000, "closing before replay")
                        listener.onOpen(webSocket, response)
                        examined.countDown()
                        release.await(5, TimeUnit.SECONDS)
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) =
                        listener.onClosing(webSocket, code, reason)

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
                        listener.onClosed(webSocket, code, reason)

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) =
                        listener.onFailure(webSocket, t, response)
                })
            }
        }
        client.disconnect()
        client = LuckyAgentWsClient(settings, closingTransport)
        val firstFrames = LinkedBlockingQueue<String>()
        val first = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { firstFrames.offer(text) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }
        server.enqueue(MockResponse().withWebSocketUpgrade(first))
        val connection = client.connect("s-main")
        try {
            assertTrue(examined.await(5, TimeUnit.SECONDS))
            assertEquals(ConnectionHealth.Recovering, client.connectionLiveness(connection).health)
            assertFalse(client.awaitConnected("s-main", 50))
            assertEquals(null, firstFrames.poll())
        } finally {
            release.countDown()
        }
        val second = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(second))
        assertTrue(client.awaitConnected("s-main", 5_000))
        assertEquals("reconnect", second.nextFrame()["type"]?.jsonPrimitive?.content)
    }

    @Test
    fun gatewayRetryAfterDelaysUpgradeAndRestoresReplayOnly() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(530).setHeader("Retry-After", "2"))
        val peer = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer))
        val ready = async(start = CoroutineStart.UNDISPATCHED) { client.awaitConnected("s-main", 8_000) }
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        assertEquals(null, server.takeRequest(1400, TimeUnit.MILLISECONDS))
        assertTrue(ready.await())
        assertEquals("reconnect", peer.nextFrame()["type"]?.jsonPrimitive?.content)
        assertEquals(null, peer.frames.poll(100, TimeUnit.MILLISECONDS))
    }

    @Test
    fun malformedGatewayHintUsesLocalBackoffAndRejectedKeyStopsRetries() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(502).setHeader("Retry-After", "invalid"))
        server.enqueue(MockResponse().setResponseCode(401).setHeader("Retry-After", "1"))
        assertFalse(client.awaitConnected("s-main", 4_000))
        assertEquals(SocketState.Error, client.state.value)
        assertEquals(2, server.requestCount)
        assertNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals(null, server.takeRequest(1400, TimeUnit.MILLISECONDS))
    }

    @Test
    fun cancelOnlyTargetsTheChosenChatInASharedSession() = runBlocking {
        val peer = connectedPeer()
        val first = client.sendChat("one", requestId = "run-a")!!
        val second = client.sendChat("two", requestId = "run-b")!!
        assertEquals(first.requestId, peer.nextFrame()["id"]?.jsonPrimitive?.content)
        assertEquals(second.requestId, peer.nextFrame()["id"]?.jsonPrimitive?.content)
        assertTrue(client.cancel(second))
        val cancel = peer.nextFrame()
        assertEquals("cancel", cancel["type"]?.jsonPrimitive?.content)
        assertEquals("s-main", cancel["session_id"]?.jsonPrimitive?.content)
        assertEquals("s-main", cancel["data"]?.jsonObject?.get("session_id")?.jsonPrimitive?.content)
        assertEquals(second.requestId, cancel["run_id"]?.jsonPrimitive?.content)
        assertTrue(peer.frames.isEmpty())
    }

    @Test
    fun replayUsesWireRunNotParentAndFailsClosedIfItIsMissing() = runBlocking {
        val peer = connectedPeer()
        val handle = client.sendChat("from this connection")!!
        peer.nextFrame()
        val env = WsEnvelope(type = "status", parentId = "task-1", runId = "handoff-task-1")
        val event = WsEvent(handle.connectionId, handle.sessionId, env, handle.cursorKey)
        assertTrue(client.cancel(client.replayHandle(event, "task-1")))
        assertEquals("handoff-task-1", peer.nextFrame()["run_id"]?.jsonPrimitive?.content)
        listOf(null, "  ").forEach { missing ->
            val replay = client.replayHandle(event.copy(envelope = env.copy(runId = missing)), "task-1")
            assertFalse(client.cancel(replay))
        }
        assertTrue(peer.frames.isEmpty())
    }

    @Test
    fun missingTargetOrWrongSessionCannotSendASessionCancel() = runBlocking {
        val peer = connectedPeer()
        val sent = client.sendChat("one")!!
        peer.nextFrame()
        assertFalse(client.cancel(WsChatHandle(sent.connectionId, sent.sessionId, "  ")))
        assertFalse(client.cancel(sent.copy(sessionId = "elsewhere")))
        assertTrue(peer.frames.isEmpty())
    }

    @Test
    fun staleHandleCannotCancelOnAnotherCredentialWithTheSameSession() = runBlocking {
        val peer = connectedPeer()
        val sent = client.sendChat("one")!!
        peer.nextFrame()
        settings.current = settings.current.copy(apiKey = "different")
        val other = connectedPeer()
        assertFalse(client.cancel(sent))
        assertTrue(peer.frames.isEmpty())
        assertTrue(other.frames.isEmpty())
    }

    @Test
    fun forcedConnectReplacesSameSessionConnectionAndRejectsSupersededEvents() = runBlocking {
        val peer1 = TestPeer()
        val peer2 = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer1))
        assertTrue(client.awaitConnected("s-main", 5_000))
        val conn1 = client.connect("s-main")
        val sock1 = peer1.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sock1")
        assertNotNull(peer1.frames.poll(5, TimeUnit.SECONDS)) // reconnect

        val handle1 = client.sendChat("first turn", sessionId = "s-main")!!
        assertNotNull(peer1.frames.poll(5, TimeUnit.SECONDS)) // chat

        // Force replacement for same endpoint/key/session.
        server.enqueue(MockResponse().withWebSocketUpgrade(peer2))
        val conn2 = client.connect("s-main", force = true)
        assertNotEquals(conn1, conn2)
        val sock2 = peer2.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sock2")
        assertNotNull(peer2.frames.poll(5, TimeUnit.SECONDS)) // reconnect
        assertTrue(client.awaitConnected("s-main", 5_000))

        // Superseded connection's stale handle still cancels over the live replacement socket.
        assertTrue(client.cancel(handle1))
        val cancelFrame = peer2.frames.poll(5, TimeUnit.SECONDS) ?: error("expected cancel on live socket")
        assertEquals(handle1.requestId, Json.parseToJsonElement(cancelFrame).jsonObject["run_id"]?.jsonPrimitive?.content)

        // If a frame races from old socket, it is blocked / marked superseded, and live socket emits once.
        val collected = CopyOnWriteArrayList<WsEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { client.events.take(1).toList(collected) }
        sock1.send("""{"type":"stream_chunk","event_id":"evt-stale","data":{"content":"BAD"}}""")
        sock2.send("""{"type":"stream_chunk","event_id":"evt-live","data":{"content":"OK"}}""")
        withTimeoutOrNull(3_000) { job.join() }

        assertEquals(1, collected.size)
        assertEquals("evt-live", collected.single().envelope.eventId)
        assertEquals(conn2, collected.single().connectionId)
        assertTrue(
            client.isSupersededConnection(
                WsEvent(conn1, "s-main", WsEnvelope(type = "stream_chunk", eventId = "evt-x"), collected.single().cursorKey),
            ),
        )
        assertFalse(client.isSupersededConnection(collected.single()))
    }

    private suspend fun awaitLiveness(id: String, matches: (ConnectionLiveness) -> Boolean): ConnectionLiveness {
        val deadline = System.currentTimeMillis() + 5_000
        var latest = client.connectionLiveness(id)
        while (!matches(latest) && System.currentTimeMillis() < deadline) {
            delay(20)
            latest = client.connectionLiveness(id)
        }
        return latest
    }

    @Test
    fun livenessSeparatesARecoveringSocketFromAGoneOneAndRestampsTheReopen() = runBlocking {
        val peer1 = TestPeer()
        val peer2 = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer1))
        val id = client.connect("s-main")
        assertTrue(client.awaitConnected("s-main", 5_000))
        val first = client.connectionLiveness(id)
        assertEquals(ConnectionHealth.Alive, first.health)
        assertTrue(first.openedAtMs > 0L)
        assertEquals(0L, first.downSinceMs)

        // No second upgrade is queued, so the client stays down until one is.
        val sock1 = peer1.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sock1")
        sock1.close(1001, "restart")
        val down = awaitLiveness(id) { it.health == ConnectionHealth.Recovering }
        assertEquals(ConnectionHealth.Recovering, down.health)
        assertTrue(down.downSinceMs > 0L)

        server.enqueue(MockResponse().withWebSocketUpgrade(peer2))
        val up = awaitLiveness(id) { it.health == ConnectionHealth.Alive }
        assertEquals(ConnectionHealth.Alive, up.health)
        assertTrue("reopen must be stamped after the first open", up.openedAtMs > first.openedAtMs)
        assertEquals(0L, up.downSinceMs)

        client.disconnect()
        assertEquals(ConnectionHealth.Gone, client.connectionLiveness(id).health)
    }

    @Test
    fun concurrentForcedConnectsNeverLeaveDuplicateActiveSocketsForSameSession() = runBlocking {
        val peers = (0 until 6).map { TestPeer() }
        peers.forEach { server.enqueue(MockResponse().withWebSocketUpgrade(it)) }

        val ids = (0 until 4).map { idx ->
            async { client.connect("s-race", force = idx % 2 == 0) }
        }.awaitAll()

        val activeId = client.connect("s-race")
        assertTrue(ids.contains(activeId) || activeId.isNotEmpty())
        assertTrue(client.awaitConnected("s-race", 5_000))

        // Find the surviving peer socket that receives an outbound chat.
        val handle = client.sendChat("ping", sessionId = "s-race")
        assertNotNull(handle)
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline && peers.none { it.frames.any { f -> f.contains("\"chat\"") } }) {
            delay(20)
        }
        delay(100)
        val winningCount = peers.count { it.frames.any { frame -> frame.contains("\"chat\"") } }
        assertEquals("exactly one connection should own traffic for s-race", 1, winningCount)
    }

    @Test
    fun backgroundSessionConnectionRemainsAliveWhileForegroundForceReconnects() = runBlocking {
        val bgPeer = TestPeer()
        val fgPeer1 = TestPeer()
        val fgPeer2 = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(bgPeer))
        assertTrue(client.awaitConnected("s-bg", 5_000))
        val bgSock = bgPeer.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing bgSock")
        assertNotNull(bgPeer.frames.poll(5, TimeUnit.SECONDS))

        server.enqueue(MockResponse().withWebSocketUpgrade(fgPeer1))
        assertTrue(client.awaitConnected("s-fg", 5_000))
        assertNotNull(fgPeer1.frames.poll(5, TimeUnit.SECONDS))

        server.enqueue(MockResponse().withWebSocketUpgrade(fgPeer2))
        client.connect("s-fg", force = true)
        val fgSock2 = fgPeer2.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing fgSock2")
        assertNotNull(fgPeer2.frames.poll(5, TimeUnit.SECONDS))
        assertTrue(client.awaitConnected("s-fg", 5_000))

        // Background connection must still be active and NOT marked superseded.
        val collected = CopyOnWriteArrayList<WsEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { client.events.take(2).toList(collected) }
        bgSock.send("""{"type":"stream_chunk","event_id":"bg-1","data":{"content":"bg"}}""")
        fgSock2.send("""{"type":"stream_chunk","event_id":"fg-1","data":{"content":"fg"}}""")
        withTimeoutOrNull(3_000) { job.join() }

        assertEquals(2, collected.size)
        collected.forEach { ev ->
            assertFalse("background or active foreground must not be marked superseded", client.isSupersededConnection(ev))
        }
        assertNotNull("background socket can still send", client.sendChat("still alive", sessionId = "s-bg"))
    }

    @Test
    fun switchingBackClosesTheIdleSocketForTheSameSession() = runBlocking {
        val peerA = TestPeer()
        val peerB = TestPeer()
        val peerA2 = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peerA))
        assertTrue(client.awaitConnected("s-a", 5_000))
        val sockA = peerA.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sockA")
        assertNotNull(peerA.frames.poll(5, TimeUnit.SECONDS))

        server.enqueue(MockResponse().withWebSocketUpgrade(peerB))
        assertTrue(client.awaitConnected("s-b", 5_000))
        assertNotNull(peerB.frames.poll(5, TimeUnit.SECONDS))

        // s-a is now an idle warm socket. Coming back must replace it, not add a twin.
        server.enqueue(MockResponse().withWebSocketUpgrade(peerA2))
        val returned = client.connect("s-a", force = true)
        val sockA2 = peerA2.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sockA2")
        assertNotNull(peerA2.frames.poll(5, TimeUnit.SECONDS))
        assertTrue(client.awaitConnected("s-a", 5_000))

        val firstId = client.connect("s-a")
        assertEquals("coming back reuses the socket just opened", returned, firstId)

        val collected = CopyOnWriteArrayList<WsEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { client.events.take(1).toList(collected) }
        sockA.send("""{"type":"stream_chunk","event_id":"from-old","data":{"content":"OLD"}}""")
        sockA2.send("""{"type":"stream_chunk","event_id":"from-new","data":{"content":"NEW"}}""")
        withTimeoutOrNull(3_000) { job.join() }

        assertEquals(1, collected.size)
        assertEquals("from-new", collected.single().envelope.eventId)
        assertEquals(returned, collected.single().connectionId)
        assertFalse(client.isSupersededConnection(collected.single()))
    }

    @Test
    fun deferredCursorCommitAdvancesOnAdmissionAndNeverRegressesOnReplayOrBlankStatus() = runBlocking {
        client.deferCursorCommits(true)
        val peer = TestPeer()
        server.enqueue(MockResponse().withWebSocketUpgrade(peer))
        assertTrue(client.awaitConnected("s-cur", 5_000))
        val sock = peer.sockets.poll(5, TimeUnit.SECONDS) ?: error("missing sock")

        val collected = CopyOnWriteArrayList<WsEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { client.events.take(4).toList(collected) }
        sock.send("""{"type":"stream_chunk","event_id":"evt-10","data":{"content":"live"}}""")
        sock.send("""{"type":"status","id":"","event_id":"","data":{"state":"connected","message":"reconnected"}}""")
        sock.send("""{"type":"stream_chunk","event_id":"evt-09","data":{"content":"old","replay":true}}""")
        sock.send("""{"type":"stream_chunk","event_id":"evt-11","data":{"content":"tail","replay":false}}""")
        withTimeoutOrNull(3_000) { job.join() }

        assertEquals(4, collected.size)
        // Before explicit commit, cursor was not prematurely persisted.
        assertEquals("", settings.eventCursor(collected[0].cursorKey))

        // Commit live evt-10 -> persisted.
        client.commitEventCursor(collected[0])
        assertEquals("evt-10", settings.eventCursor(collected[0].cursorKey))

        // Blank id/event_id status frame must not wipe cursor.
        client.commitEventCursor(collected[1])
        assertEquals("evt-10", settings.eventCursor(collected[0].cursorKey))

        // Replay frame evt-9 arriving after live cursor evt-10 must not regress cursor backwards.
        client.commitEventCursor(collected[2])
        assertEquals("evt-10", settings.eventCursor(collected[0].cursorKey))

        // Subsequent live frame evt-11 advances cursor normally.
        client.commitEventCursor(collected[3])
        assertEquals("evt-11", settings.eventCursor(collected[0].cursorKey))
    }
}
