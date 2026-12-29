package com.luckyagent.android.voice

import com.luckyagent.android.data.settings.ClientSettings
import java.io.File
import java.nio.ByteBuffer
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class VoiceCallTest {
    private class Device : VoiceAudio {
        lateinit var capture: (ByteArray) -> Unit
        lateinit var lost: () -> Unit
        var drained: (() -> Unit)? = null
        val events = CopyOnWriteArrayList<String>()
        override fun start(send: (ByteArray) -> Unit, failure: () -> Unit): Boolean {
            capture = send
            lost = failure
            events += "start"
            return true
        }
        override fun play(generation: Int) { events += "play$generation" }
        override fun enqueue(generation: Int, pcm: ByteArray) { events += "pcm$generation" }
        override fun pause() { events += "pause" }
        override fun resume() { events += "resume" }
        override fun stop(generation: Int) { events += "stop$generation" }
        override fun end(generation: Int, played: () -> Unit) { drained = played; events += "end$generation" }
        override fun speaker(enabled: Boolean) = true
        override fun close() { events += "close" }
    }

    private fun until(condition: () -> Boolean) {
        val timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            check(System.nanoTime() < timeout) { "Timed out waiting for voice state" }
            Thread.sleep(3)
        }
    }

    @Test fun elapsedClockRollsOverMinutesAndHoursWithoutRoundingUp() {
        assertEquals("00:00", formatCallDuration(0))
        assertEquals("00:59", formatCallDuration(TimeUnit.SECONDS.toNanos(60) - 1))
        assertEquals("01:00", formatCallDuration(TimeUnit.MINUTES.toNanos(1)))
        assertEquals("1:01:07", formatCallDuration(TimeUnit.SECONDS.toNanos(3667)))
    }

    @Test fun credentialsStayOnSecureApiOrigin() {
        val settings = ClientSettings(apiBase = "https://example.org/base/", apiKey = "test", wsUrl = "wss://elsewhere.invalid/ws")
        val request = voiceRequest(settings)
        assertEquals("https://example.org/base/api/v1/voice", request.url.toString())
        assertEquals("Bearer test", request.header("Authorization"))
        assertEquals("test", voiceRequest(settings.copy(useBearer = false)).header("X-API-Key"))
        for (base in listOf("http://example.org", "https://user@example.org", "https://example.org/?key=bad")) {
            assertTrue(runCatching { voiceRequest(settings.copy(apiBase = base)) }.isFailure)
        }
    }

    @Test fun failedHandshakeNeverOpensMic() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            val audio = Device()
            val call = VoiceCall(audio, ClientSettings(apiBase = server.url("/").toString())) {}
            call.connect()
            until { call.state.value.error != null }
            call.close()
            assertEquals(listOf("close"), audio.events)
        }
    }

    @Test fun duplexMuteLateFramesApprovalDisconnectAndCallbackRace() {
        MockWebServer().use { server ->
            val peer = LinkedBlockingQueue<WebSocket>()
            val frames = LinkedBlockingQueue<ByteString>()
            val controls = LinkedBlockingQueue<String>()
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { peer.add(webSocket) }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) { frames.add(bytes) }
                override fun onMessage(webSocket: WebSocket, text: String) { controls.add(text) }
            }))
            val device = Device()
            val approvals = LinkedBlockingQueue<Boolean>()
            val call = VoiceCall(device, ClientSettings(apiBase = server.url("/").toString())) { approvals.add(true) }
            try {
                call.connect()
                val ws = checkNotNull(peer.poll(5, TimeUnit.SECONDS))
                fun event(type: String, id: Int) = ws.send("""{"type":"$type","generation":$id}""")
                fun pcm(id: Int, seq: Int) = ws.send(ByteBuffer.allocate(968).putInt(id).putInt(seq).array().toByteString())
                assertTrue(controls.poll(5, TimeUnit.SECONDS)!!.contains("session_id"))
                assertTrue(device.events.isEmpty())
                assertNull(call.state.value.connectedAtNanos)
                event("ready", 0)
                until { call.state.value.active }
                val connectedAt = checkNotNull(call.state.value.connectedAtNanos)
                event("ready", 0) // duplicate ready must not reset elapsed time or reopen capture
                event("speech", 1)
                event("play", 1)
                pcm(1, 0)
                pcm(1, 0)
                until { "pcm1" in device.events }
                device.capture(ByteArray(640) { 3 })
                assertEquals(3, frames.poll(3, TimeUnit.SECONDS)!![4].toInt())
                call.mute(true)
                device.capture(ByteArray(640) { 7 })
                val muted = frames.poll(3, TimeUnit.SECONDS)!!.asByteBuffer()
                assertEquals(1, muted.int)
                while (muted.hasRemaining()) assertEquals(0, muted.get().toInt())
                call.mute(false)
                event("pause", 1)
                event("resume", 1)
                event("end", 1)
                event("stop", 1)
                event("speech", 2)
                event("approval_required", 2)
                assertTrue(approvals.poll(3, TimeUnit.SECONDS) == true)
                device.drained!!.invoke()
                event("play", 1)
                pcm(1, 1)
                event("play", 2)
                pcm(2, 0)
                until { "pcm2" in device.events }
                assertEquals(1, device.events.count { it == "pcm1" })
                assertTrue(device.events.indexOf("stop1") in 1 until device.events.indexOf("play2"))
                call.interrupt()
                assertEquals(connectedAt, call.state.value.connectedAtNanos)
                assertEquals(1, device.events.count { it == "start" })
                pcm(2, 1)
                ws.close(1001, "gone")
                until { !call.state.value.active }
                assertNull(call.state.value.connectedAtNanos)
                call.close()
                device.capture(ByteArray(640))
                device.lost()
                assertEquals(1, device.events.count { it == "close" })
                assertEquals(1, device.events.count { it == "pcm2" })
                assertFalse(controls.any { it.contains("played") })
            } finally { call.close() }
        }
    }

    // Start luckyagent-app TestVoiceFixture, then pass its file via the same env
    // var. Only the sound device is replaced here. No prerecorded microphone data.
    @Test fun pairedGoLoopback() {
        val path = System.getenv("VOICE_FIXTURE_FILE")
        assumeTrue(!path.isNullOrBlank())
        val cfg = Json.parseToJsonElement(File(path!!).readText()).jsonObject
        fun field(name: String) = cfg.getValue(name).jsonPrimitive.content
        require(field("url").startsWith("http://127.0.0.1:"))
        val settings = ClientSettings(apiBase = field("url"), apiKey = field("key"), sessionId = field("session"))
        val device = Device()
        val call = VoiceCall(device, settings) { error("Unexpected approval") }
        val random = Random(364)
        fun feed(n: Int, voiced: Boolean) {
            repeat(n) {
                val frame = ByteArray(640)
                if (voiced) random.nextBytes(frame)
                device.capture(frame)
                Thread.sleep(20)
            }
        }
        fun waitFor(event: String) = until {
            check(call.state.value.error == null) { call.state.value.status + " " + call.state.value.error }
            event in device.events
        }
        try {
            call.connect()
            until { call.state.value.active || call.state.value.error != null }
            assertTrue(call.state.value.active)
            feed(15, true)
            feed(23, false)
            waitFor("pcm1")
            assertEquals("first", call.state.value.transcript)
            // Continue capture during actual paced playback, including a short click.
            feed(3, true)
            feed(6, false)
            waitFor("resume")
            assertFalse("stop1" in device.events)
            feed(14, true)
            waitFor("stop1")
            feed(23, false)
            waitFor("pcm2")
            assertEquals("second", call.state.value.transcript)
            assertTrue(call.state.value.reply.isNotBlank())
            assertFalse(device.events.dropWhile { it != "stop1" }.contains("pcm1"))
            waitFor("end2")
            device.drained!!.invoke()
            assertEquals("正在聆听", call.state.value.status)
        } finally {
            call.close()
            assertEquals(1, device.events.count { it == "close" })
        }
    }
}
