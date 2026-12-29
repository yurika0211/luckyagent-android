package com.luckyagent.android.voice

import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.settings.ClientSettings
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

internal interface VoiceAudio {
    fun start(send: (ByteArray) -> Unit, failure: () -> Unit): Boolean
    fun play(generation: Int)
    fun enqueue(generation: Int, pcm: ByteArray)
    fun pause()
    fun resume()
    fun stop(generation: Int)
    fun end(generation: Int, played: () -> Unit)
    fun speaker(enabled: Boolean): Boolean
    fun close()
}

internal data class CallState(
    val status: String = "准备通话",
    val connecting: Boolean = false,
    val active: Boolean = false,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val aec: Boolean = false,
    val transcript: String = "",
    val reply: String = "",
    val error: String? = null,
    val connectedAtNanos: Long? = null,
)

internal fun formatCallDuration(elapsedNanos: Long): String {
    val seconds = TimeUnit.NANOSECONDS.toSeconds(elapsedNanos.coerceAtLeast(0L))
    val hours = seconds / 3600
    val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:$minutes:$remainder" else "$minutes:$remainder"
}

internal fun voiceRequest(settings: ClientSettings): Request {
    val base = settings.apiBase.trim().toHttpUrl()
    require(settings.connectionMode == "runtime" && settings.sessionId.isNotBlank())
    require(base.isHttps || base.host in setOf("localhost", "127.0.0.1", "::1") ||
        (BuildConfig.DEBUG && base.host == "10.0.2.2"))
    require(base.username.isEmpty() && base.password.isEmpty() && base.query == null && base.fragment == null)
    val target = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/api/v1/voice").build()
    return Request.Builder().url(target).apply {
        val key = settings.apiKey.trim()
        if (key.isNotEmpty()) {
            if (settings.useBearer) header("Authorization", "Bearer $key") else header("X-API-Key", key)
        }
    }.build()
}

private val voiceClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).pingInterval(10, TimeUnit.SECONDS)
    .connectTimeout(8, TimeUnit.SECONDS)
    .build()

// One socket, one explicitly authorized capture lifetime. Reconnecting requires a
// fresh instance and user action. Never retain audio, replay a turn or retry POSTs.
internal class VoiceCall(
    private val audio: VoiceAudio,
    private val settings: ClientSettings,
    private val onApproval: () -> Unit,
) : WebSocketListener() {
    private val current = MutableStateFlow(CallState())
    val state = current.asStateFlow()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var socket: WebSocket? = null
    private var closed = false
    private var micSeq = 0
    private var generation = 0
    private var stopped = 0
    private var playing = 0
    private var expected = 0
    private var beforePause: String? = null

    @Synchronized
    fun connect() {
        if (closed || socket != null) return
        current.value = CallState(status = "正在连接", connecting = true)
        try {
            socket = voiceClient.newWebSocket(voiceRequest(settings), this)
            scope.launch {
                delay(12_000)
                synchronized(this@VoiceCall) {
                    if (current.value.connecting) finish("连接超时，请重试")
                }
            }
        } catch (_: Exception) {
            finish("请使用 HTTPS 连接电脑，并选择已有会话")
        }
    }

    @Synchronized
    override fun onOpen(webSocket: WebSocket, response: Response) {
        if (closed || webSocket !== socket) return webSocket.cancel()
        if (!webSocket.send(buildJsonObject {
                put("type", "start")
                put("version", 1)
                put("session_id", settings.sessionId)
            }.toString())
        ) finish("无法开始通话")
    }

    @Synchronized
    private fun sendMic(pcm: ByteArray) {
        val ws = socket ?: return
        if (closed || !current.value.active) return
        if (pcm.size != 640 || ws.queueSize() > 644 * 20) return finish("上行音频拥堵，请重新连接")
        val frame = ByteBuffer.allocate(644).putInt(micSeq++)
        if (!current.value.muted) frame.put(pcm)
        if (!ws.send(frame.array().toByteString())) finish("通话连接中断")
    }

    @Synchronized
    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (closed || webSocket !== socket) return
        if (bytes.size !in 10..968 || bytes.size % 2 != 0) return finish("音频格式异常")
        val buf = bytes.asByteBuffer()
        val id = buf.int
        val seq = buf.int
        if (id != playing || id <= stopped || seq < expected) return
        if (seq != expected) return finish("语音数据不连续，请重新连接")
        expected++
        try {
            audio.enqueue(id, ByteArray(buf.remaining()).also { buf.get(it) })
        } catch (_: Exception) {
            finish("播放失败，请检查音频设备")
        }
    }

    @Synchronized
    override fun onMessage(webSocket: WebSocket, text: String) {
        if (closed || webSocket !== socket) return
        try {
            handle(Json.parseToJsonElement(text).jsonObject)
        } catch (_: Exception) {
            finish("语音服务或设备异常，请重试")
        }
    }

    private fun handle(event: JsonObject) {
        val type = event["type"]?.jsonPrimitive?.content
        val id = event["generation"]?.jsonPrimitive?.intOrNull ?: 0
        val content = event["text"]?.jsonPrimitive?.content.orEmpty()
        val code = event["code"]?.jsonPrimitive?.content
        val old = current.value
        if (type == "fatal") return finish(errorText(code))
        if (type == "ready" && old.connecting) {
            val aec = audio.start(::sendMic) { finish("音频设备不可用或通话焦点丢失") }
            if (!closed) current.value = CallState(
                active = true, status = "正在聆听", aec = aec, connectedAtNanos = System.nanoTime(),
            )
            return
        }
        if (!old.active) return
        if (type == "speech" && id > generation) {
            stopPlayback()
            generation = id
            beforePause = null
            current.value = old.copy(status = "正在听你说", transcript = "", reply = "", error = null)
            return
        }
        if (id != 0 && (id != generation || id <= stopped)) return
        current.value = when (type) {
            "pause" -> {
                beforePause = old.status
                audio.pause()
                old.copy(status = "正在听你说")
            }
            "resume" -> {
                audio.resume()
                old.copy(status = (beforePause ?: "正在聆听").also { beforePause = null })
            }
            "stop" -> {
                stopPlayback()
                stopped = generation
                old.copy(status = "正在聆听")
            }
            "partial" -> old.copy(transcript = content)
            "recognizing" -> old.copy(status = "正在识别")
            "final" -> old.copy(transcript = content, status = "已识别")
            "thinking" -> old.copy(status = "正在思考")
            "progress" -> old.copy(status = if (code == "compact") "整理上下文" else "正在处理任务")
            "approval_required" -> {
                onApproval()
                old.copy(status = "等待你的审批")
            }
            "delta" -> old.copy(reply = (old.reply + content).takeLast(8192), status = "正在回复")
            "reply" -> old.copy(reply = content, status = "准备播报")
            "play" -> {
                if (id <= 0 || playing != 0) return
                expected = 0
                playing = id
                audio.play(id)
                old.copy(status = "正在播放 · 可以插话")
            }
            "end" -> {
                if (id == playing) audio.end(id) { played(id) }
                return
            }
            "error" -> {
                stopPlayback()
                old.copy(status = "正在聆听", error = errorText(code))
            }
            "listening" -> old.copy(status = "正在聆听")
            else -> return
        }
    }

    @Synchronized
    private fun played(id: Int) {
        if (closed || id != playing || id <= stopped) return
        playing = 0
        current.value = current.value.copy(status = "正在聆听")
        control("played", id)
    }

    private fun control(type: String, id: Int) {
        if (socket?.send(buildJsonObject { put("type", type); put("generation", id) }.toString()) != true) {
            finish("通话连接中断")
        }
    }

    private fun stopPlayback() {
        val id = playing
        playing = 0
        if (id != 0) audio.stop(id)
    }

    @Synchronized
    fun interrupt() {
        if (!current.value.active || generation <= stopped) return
        stopPlayback()
        stopped = generation
        current.value = current.value.copy(status = "正在聆听")
        control("interrupt", generation)
    }

    @Synchronized
    fun mute(enabled: Boolean) {
        if (!current.value.active) return
        current.value = current.value.copy(muted = enabled)
        if (enabled) control("mute", generation)
    }

    @Synchronized
    fun speaker(enabled: Boolean) {
        if (!current.value.active) return
        val ok = runCatching { audio.speaker(enabled) }.getOrDefault(false)
        current.value = if (ok) current.value.copy(speaker = enabled, error = null)
        else current.value.copy(error = "切换音频设备失败")
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        finish(when (response?.code) {
            401, 403 -> "请检查电脑连接凭据"
            404, 503 -> "电脑尚未启用语音通话"
            else -> "通话连接中断，请重新连接"
        })
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = finish("对方已结束通话")
    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish("通话已结束")
    fun close() = finish(null)

    @Synchronized
    private fun finish(message: String?) {
        if (closed) return
        closed = true
        scope.cancel()
        socket?.cancel()
        socket = null
        runCatching { audio.close() }
        current.value = current.value.copy(
            active = false, connecting = false, status = "通话已结束", error = message, connectedAtNanos = null,
        )
    }
}

private fun errorText(code: String?) = when (code) {
    "asr_failed" -> "没有识别到内容，请再说一次"
    "too_long" -> "这句话超过 30 秒，请分段重说"
    "tts_failed" -> "无法播报，请阅读文字回复"
    "session_busy" -> "当前会话仍在处理其他请求"
    "session_missing" -> "请在电脑上建立会话后再拨打"
    "cancel_timeout" -> "上一轮尚未结束，请核对会话后再拨打"
    "cancelled" -> "本轮已取消"
    else -> "本轮处理失败，请查看会话记录"
}
