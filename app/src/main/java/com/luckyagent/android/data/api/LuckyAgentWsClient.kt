package com.luckyagent.android.data.api

import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

enum class SocketState {
    Idle, Connecting, Connected, Running, Reconnecting, Error, Closed
}

/**
 * Alive: upgraded. Recovering: the socket is down but still retrying.
 * Gone: closed, evicted, or rejected, so it will not come back by itself.
 */
enum class ConnectionHealth { Alive, Recovering, Gone }

/**
 * Transport state of one connection, for telling a quiet runtime from a lost
 * socket. [openedAtMs] is the last successful upgrade and [downSinceMs] the
 * moment the socket last became unavailable (0 while it is up), both wall clock.
 */
data class ConnectionLiveness(
    val health: ConnectionHealth,
    val openedAtMs: Long = 0L,
    val downSinceMs: Long = 0L,
)

internal interface WsSettings {
    fun snapshot(): ClientSettings
    fun eventCursor(cursorKey: String): String
    fun saveEventCursor(cursorKey: String, cursor: String)
}

class LuckyAgentWsClient internal constructor(
    private val settingsRepository: WsSettings,
    private val client: OkHttpClient = SharedHttpClient.base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build(),
) {
    constructor(repository: SettingsRepository) : this(object : WsSettings {
        override fun snapshot() = repository.snapshot()
        override fun eventCursor(cursorKey: String) = repository.eventCursor(cursorKey)
        override fun saveEventCursor(cursorKey: String, cursor: String) = repository.saveEventCursor(cursorKey, cursor)
    })
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private data class ConnectionConfig(
        val apiBase: String,
        val wsUrl: String,
        val apiKey: String,
        val useBearer: Boolean,
        val sessionId: String,
    )

    private class ManagedConnection(
        val id: String,
        val config: ConnectionConfig,
    ) {
        val cursorKey: String = eventCursorKey(
            apiBase = config.apiBase,
            wsUrl = config.wsUrl,
            apiKey = config.apiKey,
            useBearer = config.useBearer,
            sessionId = config.sessionId,
        )
        val socketRef = AtomicReference<WebSocket?>(null)
        // A non-null OkHttp WebSocket may still be waiting for its HTTP upgrade.
        val readiness = MutableStateFlow(SocketState.Connecting)
        var generation: Long = 0 // Guarded by this connection's monitor.
        val userClosed = AtomicBoolean(false)
        val reconnectAttempt = AtomicInteger(0)
        @Volatile var reconnectJob: Job? = null
        @Volatile var leases: Int = 0
        @Volatile var lastUsedAt: Long = System.nanoTime()
        @Volatile var hasLiveCursor: Boolean = false
        @Volatile var openedAtMs: Long = 0L
        @Volatile var downSinceMs: Long = 0L

        fun markUp() {
            openedAtMs = System.currentTimeMillis()
            downSinceMs = 0L
        }

        fun markDown() {
            if (downSinceMs == 0L) downSinceMs = System.currentTimeMillis()
        }

        fun touch() {
            lastUsedAt = System.nanoTime()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val registryLock = Any()
    private val connections = ConcurrentHashMap<String, ManagedConnection>()
    private val activeByCursorKey = ConcurrentHashMap<String, String>()
    private val currentConnectionId = AtomicReference<String?>(null)
    @Volatile private var deferCursorCommits = false

    private val _state = MutableStateFlow(SocketState.Idle)
    val state: StateFlow<SocketState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<WsEvent>(
        extraBufferCapacity = 4096,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<WsEvent> = _events.asSharedFlow()

    private val _raw = MutableSharedFlow<String>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val raw: SharedFlow<String> = _raw.asSharedFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _reconnectInfo = MutableStateFlow<String?>(null)
    val reconnectInfo: StateFlow<String?> = _reconnectInfo.asStateFlow()

    fun deferCursorCommits(enabled: Boolean) {
        deferCursorCommits = enabled
    }

    fun isSupersededConnection(event: WsEvent): Boolean {
        val key = event.cursorKey.ifBlank { return connections[event.connectionId] == null }
        val activeId = activeByCursorKey[key]
        if (activeId != null) return activeId != event.connectionId
        return connections[event.connectionId] == null
    }

    fun commitEventCursor(event: WsEvent) {
        if (isSupersededConnection(event)) return
        val connection = connections[event.connectionId] ?: return
        commitEventCursorInternal(connection, event.envelope)
    }

    fun connect(
        sessionId: String = settingsRepository.snapshot().sessionId,
        force: Boolean = false,
    ): String {
        val config = snapshotConfig(sessionId)
        val cursorKey = cursorKeyFor(config)
        var reuseConnection: ManagedConnection? = null
        var needOpen = false
        var newConnection: ManagedConnection? = null
        synchronized(registryLock) {
            val matching = connections.values.filter { it.config == config && !it.userClosed.get() }
            if (!force && matching.isNotEmpty()) {
                val primary = activeByCursorKey[cursorKey]?.let(connections::get)
                    ?.takeIf { it.config == config && !it.userClosed.get() }
                    ?: matching.first()
                // Promoting one socket still drops every other socket for this
                // exact (endpoint, session). A leftover would fan the same frames out.
                matching.filter { it !== primary }.forEach { closeConnectionLocked(it) }
                activeByCursorKey[cursorKey] = primary.id
                currentConnectionId.set(primary.id)
                primary.touch()
                needOpen = primary.socketRef.get() == null && primary.reconnectJob == null &&
                    primary.readiness.value != SocketState.Error
                reuseConnection = primary
            } else {
                val created = ManagedConnection(
                    id = UUID.randomUUID().toString(),
                    config = config,
                )
                connections[created.id] = created
                activeByCursorKey[created.cursorKey] = created.id
                currentConnectionId.set(created.id)
                // Any forced connection for (endpoint, auth, session) supersedes all
                // older connections with that same config so the server never fans out
                // duplicate broadcasts to stale sockets.
                matching.forEach { old -> closeConnectionLocked(old) }
                trimIdleConnectionsLocked()
                newConnection = created
                reuseConnection = null
            }
        }
        val reused = reuseConnection
        if (reused != null) {
            if (needOpen) {
                openSocket(reused, isReconnect = false)
            } else {
                markCurrentConnected(reused)
            }
            return reused.id
        }
        val created = requireNotNull(newConnection)
        openSocket(created, isReconnect = false)
        return created.id
    }

    private fun cursorKeyFor(config: ConnectionConfig): String = eventCursorKey(
        apiBase = config.apiBase,
        wsUrl = config.wsUrl,
        apiKey = config.apiKey,
        useBearer = config.useBearer,
        sessionId = config.sessionId,
    )

    /** Wait for the actual upgrade, including transient reconnect attempts, before sending. */
    suspend fun awaitConnected(sessionId: String, timeoutMs: Long = CONNECT_WAIT_MS): Boolean {
        val id = connect(sessionId)
        val connection = connections[id] ?: return false
        val ready = withTimeoutOrNull(timeoutMs) {
            connection.readiness.first {
                it == SocketState.Connected || it == SocketState.Error || it == SocketState.Closed
            }
        }
        return synchronized(connection) {
            ready == SocketState.Connected && connection.readiness.value == SocketState.Connected &&
                connection.config == snapshotConfig(sessionId) && !connection.userClosed.get()
        }
    }

    fun reconnectNow() {
        val target = synchronized(registryLock) {
            val id = currentConnectionId.get() ?: return
            val connection = connections[id]?.takeIf { !it.userClosed.get() } ?: return
            if (connection.config != snapshotConfig(connection.config.sessionId)) {
                null to connection.config.sessionId
            } else {
                connection.reconnectAttempt.set(0)
                connection to connection.config.sessionId
            }
        }
        val (connection, sessionId) = target
        if (connection == null) {
            connect(sessionId)
            return
        }
        openSocket(connection, isReconnect = true)
    }

    fun replaySession(sessionId: String) {
        val id = connect(sessionId)
        val connection = connections[id] ?: return
        synchronized(connection) {
            if (connection.readiness.value == SocketState.Connected) {
                connection.socketRef.get()?.let { sendReconnect(connection, it) }
            }
            // A connecting socket sends the replay request from onOpen.
        }
    }

    private fun sendReconnect(connection: ManagedConnection, webSocket: WebSocket): Boolean {
        val reconnect = json.encodeToString(
            ReconnectOutbound.serializer(),
            ReconnectOutbound(
                data = ReconnectOutboundData(
                    lastMessageId = settingsRepository.eventCursor(connection.cursorKey),
                ),
            ),
        )
        val sent = webSocket.send(reconnect)
        if (sent) connection.touch()
        return sent
    }

    private fun snapshotConfig(sessionId: String, snap: ClientSettings = settingsRepository.snapshot()): ConnectionConfig {
        return ConnectionConfig(
            apiBase = snap.apiBase.trim().trimEnd('/'),
            wsUrl = snap.wsUrl.trim(),
            apiKey = snap.apiKey.trim(),
            useBearer = snap.useBearer,
            sessionId = sessionId.ifBlank { "android-main" },
        )
    }

    private fun isCurrent(connection: ManagedConnection): Boolean =
        currentConnectionId.get() == connection.id

    private fun markCurrentConnected(connection: ManagedConnection) {
        if (!isCurrent(connection)) return
        val readiness = connection.readiness.value
        if (readiness != SocketState.Error) _lastError.value = null
        if (readiness == SocketState.Connected) _reconnectInfo.value = null
        _state.value = readiness
    }

    private fun openSocket(connection: ManagedConnection, isReconnect: Boolean) {
        synchronized(connection) {
            if (connection.userClosed.get() || connections[connection.id] !== connection) return
            connection.generation += 1
            val generation = connection.generation
            connection.hasLiveCursor = false
            connection.reconnectJob?.cancel()
            connection.reconnectJob = null
            connection.readiness.value = SocketState.Connecting
            connection.markDown()
            connection.socketRef.getAndSet(null)?.cancel()

            val sessionQ = java.net.URLEncoder.encode(connection.config.sessionId, Charsets.UTF_8.name())
            val override = connection.config.wsUrl
            val base = connection.config.apiBase
            val url = if (override.isNotEmpty()) {
                if (override.contains("?")) "$override&session=$sessionQ" else "$override?session=$sessionQ"
            } else {
                val wsBase = when {
                    base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
                    base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
                    base.startsWith("wss://") || base.startsWith("ws://") -> base
                    base.isNotEmpty() -> "ws://$base"
                    else -> ""
                }
                if (wsBase.isEmpty()) "" else "$wsBase/api/v1/ws?session=$sessionQ"
            }
            val request = runCatching {
                Request.Builder().url(url).apply {
                    if (connection.config.apiKey.isNotEmpty()) {
                        if (connection.config.useBearer) header("Authorization", "Bearer ${connection.config.apiKey}")
                        else header("X-API-Key", connection.config.apiKey)
                    }
                }.build()
            }.getOrElse {
                connection.readiness.value = SocketState.Error
                if (isCurrent(connection)) {
                    _state.value = SocketState.Error
                    _lastError.value = "WebSocket 地址无效，请检查 API Base / WebSocket URL"
                }
                return
            }
            if (isCurrent(connection)) {
                _state.value = if (isReconnect) SocketState.Reconnecting else SocketState.Connecting
                _lastError.value = null
                _reconnectInfo.value = if (isReconnect) "reconnect ${connection.reconnectAttempt.get()}" else null
            }

            val ws = client.newWebSocket(request, object : WebSocketListener() {
                // Old socket callbacks must not clear or replace a newer connection.
                private fun isActive() =
                    connection.generation == generation &&
                        !connection.userClosed.get() &&
                        connections[connection.id] === connection

                override fun onOpen(webSocket: WebSocket, response: Response) {
                    synchronized(connection) {
                        if (!isActive()) {
                            webSocket.cancel()
                            return
                        }
                        connection.socketRef.set(webSocket)
                        if (!sendReconnect(connection, webSocket)) {
                            // Ignore callbacks from this unusable upgrade once recovery is scheduled.
                            connection.generation += 1
                            connection.socketRef.set(null)
                            connection.readiness.value = SocketState.Reconnecting
                            connection.markDown()
                            webSocket.cancel()
                            scheduleReconnect(connection, "replay not queued")
                            return
                        }
                        connection.reconnectAttempt.set(0)
                        connection.readiness.value = SocketState.Connected
                        connection.markUp()
                        markCurrentConnected(connection)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    synchronized(connection) {
                        if (isActive()) handleInboundFrame(connection, text)
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    onMessage(webSocket, bytes.utf8())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    synchronized(connection) {
                        if (!isActive()) return
                        connection.socketRef.set(null)
                        val unauthorized = response?.code == 401 || response?.code == 403
                        connection.readiness.value = if (unauthorized) SocketState.Error else SocketState.Reconnecting
                        connection.markDown()
                        if (isCurrent(connection)) {
                            _lastError.value = if (unauthorized) "WebSocket 认证失败（${response?.code}），请检查 API Key" else t.message ?: "WebSocket 连接失败"
                            _state.value = SocketState.Error
                        }
                        // A rejected key needs a settings change or an explicit retry.
                        if (!unauthorized) scheduleReconnect(connection, "failure", response)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    synchronized(connection) {
                        if (!isActive()) return
                        connection.readiness.value = SocketState.Reconnecting
                        connection.markDown()
                        webSocket.close(code, reason)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    synchronized(connection) {
                        if (!isActive()) return
                        connection.socketRef.set(null)
                        connection.readiness.value = SocketState.Reconnecting
                        connection.markDown()
                        scheduleReconnect(connection, "closed $code")
                    }
                }
            })
            connection.socketRef.set(ws)
        }
    }

    /**
     * Process one inbound frame.
     *
     * Oversized frames still advance the event cursor, otherwise a reconnect
     * replays the same frame forever and a dropped stream_end leaves the UI
     * stuck in Running. The raw diagnostic channel only receives a complete
     * frame or an already-marked truncation, never a sliced JSON document.
     */
    private fun handleInboundFrame(connection: ManagedConnection, text: String) {
        if (connection.userClosed.get() || connections[connection.id] !== connection) return
        // Receiving a frame is a use of the socket too. Keep the LRU clock
        // current even when the frame is too large to decode or render.
        connection.touch()
        // A reconnect can replay a large or malformed frame. Do not let
        // callback-thread exceptions crash the process.
        if (text.length > MAX_INBOUND_MESSAGE_CHARS) {
            val envelope = oversizedEnvelope(text)
            if (!deferCursorCommits) commitEventCursorInternal(connection, envelope)
            _raw.tryEmit(oversizedFrameNotice(text.length))
            if (isCurrent(connection)) {
                _lastError.value = "WebSocket message too large"
                _state.value = SocketState.Error
            }
            _events.tryEmit(
                WsEvent(
                    connectionId = connection.id,
                    sessionId = connection.config.sessionId,
                    cursorKey = connection.cursorKey,
                    envelope = envelope,
                ),
            )
            return
        }
        _raw.tryEmit(if (text.length > MAX_RAW_MESSAGE_CHARS) oversizedFrameNotice(text.length) else text)
        val parsed = runCatching {
            val env = json.decodeFromString(WsEnvelope.serializer(), text)
            if (!deferCursorCommits) {
                commitEventCursorInternal(connection, env)
            }
            if (isCurrent(connection)) {
                socketStateForInboundFrame(env)?.let { _state.value = it }
            }
            _events.tryEmit(
                WsEvent(
                    connectionId = connection.id,
                    sessionId = connection.config.sessionId,
                    cursorKey = connection.cursorKey,
                    envelope = env,
                ),
            )
        }
        if (parsed.isFailure) {
            _events.tryEmit(
                WsEvent(
                    connectionId = connection.id,
                    sessionId = connection.config.sessionId,
                    cursorKey = connection.cursorKey,
                    envelope = WsEnvelope(type = "raw", data = null, error = text.take(500)),
                ),
            )
        }
    }

    private fun commitEventCursorInternal(connection: ManagedConnection, env: WsEnvelope) {
        synchronized(connection) {
            if (connection.userClosed.get() || connections[connection.id] !== connection) return
            env.commitCursor(connection.hasLiveCursor) { cursor, live ->
                if (live) connection.hasLiveCursor = true
                settingsRepository.saveEventCursor(connection.cursorKey, cursor)
            }
        }
    }

    private fun retryAfterMillis(response: Response?): Long {
        if (response == null || (response.code != 429 && response.code !in 500..599)) return 0L
        val value = response.header("Retry-After")?.trim() ?: return 0L
        if (value.isNotEmpty() && value.all { it in '0'..'9' }) {
            return TimeUnit.SECONDS.toMillis(value.toLongOrNull() ?: Long.MAX_VALUE)
        }
        val until = response.headers.getDate("Retry-After") ?: return 0L
        return (until.time - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    private fun scheduleReconnect(connection: ManagedConnection, reason: String, response: Response? = null) {
        if (connection.userClosed.get() || connections[connection.id] !== connection) return
        val attempt = connection.reconnectAttempt.incrementAndGet()
        val localDelay = (RECONNECT_BASE_MS * attempt).coerceAtMost(RECONNECT_MAX_MS)
        val delayMs = maxOf(localDelay, retryAfterMillis(response))
        if (isCurrent(connection)) {
            _state.value = SocketState.Reconnecting
            _reconnectInfo.value = "reconnect $attempt in ${delayMs}ms ($reason)"
        }
        connection.reconnectJob?.cancel()
        connection.reconnectJob = scope.launch {
            delay(delayMs)
            if (!connection.userClosed.get() && connections[connection.id] === connection) {
                openSocket(connection, isReconnect = true)
            }
        }
    }

    fun sendChat(
        message: String,
        maxIterations: Int = 0,
        attachments: List<MediaAttachment> = emptyList(),
        sessionId: String? = null,
        trackLease: Boolean = true,
        requestId: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): WsChatHandle? {
        val connection = connectionFor(sessionId, origin) ?: return null
        val outboundId = requestId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val payload = json.encodeToString(
            ChatOutbound.serializer(),
            ChatOutbound(
                id = outboundId,
                sessionId = connection.config.sessionId,
                data = ChatOutboundData(
                    message = message,
                    stream = true,
                    maxIterations = maxIterations,
                    attachments = attachments,
                ),
            ),
        )
        synchronized(connection) {
            if (connection.readiness.value != SocketState.Connected) return null
            val ws = connection.socketRef.get() ?: return null
            if (!ws.send(payload)) return null
            connection.touch()
            if (trackLease) connection.leases += 1
        }
        if (trackLease && isCurrent(connection)) _state.value = SocketState.Running
        return WsChatHandle(
            connection.id, connection.config.sessionId, outboundId, ownsLease = trackLease,
            runId = outboundId, cursorKey = connection.cursorKey,
        )
    }

    fun sendApprovalResponse(
        sessionId: String,
        requestId: String,
        provider: String,
        decision: String,
        input: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Boolean {
        val connection = connectionFor(sessionId, origin) ?: return false
        val payload = json.encodeToString(
            ApprovalResponseOutbound.serializer(),
            ApprovalResponseOutbound(
                id = UUID.randomUUID().toString(),
                sessionId = connection.config.sessionId,
                data = ApprovalResponseOutboundData(
                    requestId = requestId,
                    provider = provider.ifBlank { "runtime" },
                    decision = decision,
                    input = input,
                ),
            ),
        )
        synchronized(connection) {
            if (connection.readiness.value != SocketState.Connected) return false
            val ws = connection.socketRef.get() ?: return false
            val sent = ws.send(payload)
            if (sent) connection.touch()
            return sent
        }
    }

    fun sendUiAction(sessionId: String?, treeId: String, widgetId: String, values: Map<String, String> = emptyMap()): Boolean =
        sendUiAction(sessionId, treeId, widgetId, values, chart = null)

    fun sendUiAction(
        sessionId: String?,
        treeId: String,
        widgetId: String,
        values: Map<String, String> = emptyMap(),
        chart: com.luckyagent.android.data.openui.OpenUiAction? = null,
    ): Boolean = sendUiActionHandle(sessionId, treeId, widgetId, values, chart, trackLease = false) != null

    fun sendUiActionHandle(
        sessionId: String?,
        treeId: String,
        widgetId: String,
        values: Map<String, String> = emptyMap(),
        chart: com.luckyagent.android.data.openui.OpenUiAction? = null,
        trackLease: Boolean = true,
    ): WsChatHandle? {
        val connection = connectionFor(sessionId) ?: return null
        val outboundId = chart?.actionId?.trim()?.takeIf { it.isNotEmpty() } ?: UUID.randomUUID().toString()
        val payload = json.encodeToString(
            UIActionOutbound.serializer(),
            UIActionOutbound(
                id = outboundId,
                sessionId = connection.config.sessionId,
                data = UIActionOutboundData(
                    treeId = treeId,
                    widgetId = widgetId,
                    values = chart?.values ?: values,
                    actionId = chart?.actionId.orEmpty(),
                    chartId = chart?.chartId.orEmpty(),
                    schemaVersion = chart?.schemaVersion ?: 0,
                    dataVersion = chart?.dataVersion ?: 0,
                    operation = chart?.operation.orEmpty(),
                    payload = chart?.payload,
                ),
            ),
        )
        synchronized(connection) {
            if (connection.readiness.value != SocketState.Connected) return null
            val ws = connection.socketRef.get() ?: return null
            if (!ws.send(payload)) return null
            connection.touch()
            if (trackLease) connection.leases += 1
        }
        if (trackLease && isCurrent(connection)) _state.value = SocketState.Running
        return WsChatHandle(
            connection.id, connection.config.sessionId, outboundId, ownsLease = trackLease,
            runId = outboundId, cursorKey = connection.cursorKey,
        )
    }

    fun sendLucky(sessionId: String, action: String): Boolean {
        val connection = connectionFor(sessionId) ?: return false
        val payload = json.encodeToString(
            LuckyOutbound.serializer(),
            LuckyOutbound(
                id = UUID.randomUUID().toString(),
                sessionId = connection.config.sessionId,
                data = LuckyOutboundData(action = action),
            ),
        )
        synchronized(connection) {
            if (connection.readiness.value != SocketState.Connected) return false
            val ws = connection.socketRef.get() ?: return false
            val sent = ws.send(payload)
            if (sent) connection.touch()
            return sent
        }
    }

    internal fun matchesApprovalSource(event: WsEvent, origin: ClientSettings): Boolean {
        val connection = connections[event.connectionId] ?: return false
        return !isSupersededConnection(event) && connection.config == snapshotConfig(event.sessionId, origin)
    }

    private fun connectionFor(sessionId: String?, origin: ClientSettings = settingsRepository.snapshot()): ManagedConnection? {
        val current = currentConnectionId.get()?.let { connections[it] }
        val wanted = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: current?.config?.sessionId ?: return null
        val config = snapshotConfig(wanted, origin)
        fun usable(connection: ManagedConnection) = connection.config == config &&
            !connection.userClosed.get() && connection.readiness.value == SocketState.Connected
        if (current != null && usable(current)) return current
        return connections.values.firstOrNull(::usable)
    }

    fun cancel(handle: WsChatHandle): Boolean {
        // With no top-level run_id the server cancels the entire session.
        val runId = handle.runId?.trim()?.takeIf(String::isNotEmpty) ?: return false
        val connection = connectionFor(handle.sessionId) ?: return false
        // A replacement socket is valid only for the same endpoint, credentials and session.
        if (connection.config.sessionId != handle.sessionId || connection.cursorKey != handle.cursorKey) return false
        val session = json.encodeToString(handle.sessionId)
        val payload =
            """{"type":"cancel","session_id":$session,"run_id":${json.encodeToString(runId)},"data":{"session_id":$session}}"""
        synchronized(connection) {
            if (connection.userClosed.get() || activeByCursorKey[handle.cursorKey] != connection.id ||
                connection.readiness.value != SocketState.Connected
            ) return false
            val ws = connection.socketRef.get() ?: return false
            val sent = ws.send(payload)
            if (sent) connection.touch()
            return sent
        }
    }

    /**
     * Transport state of the socket that owns [connectionId]. Callers use this
     * to tell "the runtime is quiet" apart from "the transport is gone": a ping
     * keeps the socket healthy while a long tool call emits no business events,
     * and a reconnect in progress is not yet a lost turn.
     */
    fun connectionLiveness(connectionId: String): ConnectionLiveness {
        val connection = connections[connectionId] ?: return ConnectionLiveness(ConnectionHealth.Gone)
        if (connection.userClosed.get()) return ConnectionLiveness(ConnectionHealth.Gone)
        val health = when (connection.readiness.value) {
            SocketState.Connected, SocketState.Running -> ConnectionHealth.Alive
            SocketState.Connecting, SocketState.Reconnecting -> ConnectionHealth.Recovering
            SocketState.Idle, SocketState.Error, SocketState.Closed -> ConnectionHealth.Gone
        }
        return ConnectionLiveness(health, connection.openedAtMs, connection.downSinceMs)
    }

    fun release(connectionId: String) {
        val connection = connections[connectionId] ?: return
        val idle = synchronized(connection) {
            connection.leases = (connection.leases - 1).coerceAtLeast(0)
            if (connection.leases == 0) connection.touch()
            connection.leases == 0
        }
        if (idle) {
            synchronized(registryLock) {
                trimIdleConnectionsLocked()
            }
        }
    }

    fun replayHandle(event: WsEvent, requestId: String): WsChatHandle =
        WsChatHandle(
            event.connectionId, event.sessionId, requestId, ownsLease = false,
            runId = event.envelope.runId, cursorKey = event.cursorKey,
        )

    /**
     * Keep a few idle sockets warm so switching back to a recent session does
     * not pay for a new handshake. A second socket for the current session is
     * always closed. Sockets for an old endpoint or key are closed once idle.
     */
    private fun trimIdleConnectionsLocked() {
        val currentId = currentConnectionId.get()
        val current = currentId?.let(connections::get)
        val candidates = connections.values.filter { it.id != currentId }
        // A second socket for the session now on screen keeps receiving the
        // same broadcast even while a turn still holds its lease.
        val (sameSession, rest) = candidates.partition { connection ->
            current != null && sameEndpoint(connection.config, current.config) &&
                connection.config.sessionId == current.config.sessionId
        }
        sameSession.forEach(::closeConnectionLocked)
        val idle = rest.mapNotNull { connection ->
            synchronized(connection) {
                if (connection.leases == 0) connection to connection.lastUsedAt else null
            }
        }
        val (sameEndpoint, staleEndpoint) = idle.partition { (connection, _) ->
            current == null || sameEndpoint(connection.config, current.config)
        }
        staleEndpoint.forEach { (connection, _) -> closeConnectionLocked(connection) }
        val otherSessions = sameEndpoint
        val evict = idleConnectionsToEvict(
            otherSessions.map { (connection, lastUsedAt) -> connection.id to lastUsedAt },
            MAX_IDLE_CONNECTIONS,
        ).toSet()
        otherSessions.filter { (connection, _) -> connection.id in evict }
            .forEach { (connection, _) -> closeConnectionLocked(connection) }
    }

    private fun sameEndpoint(a: ConnectionConfig, b: ConnectionConfig): Boolean =
        a.apiBase == b.apiBase && a.wsUrl == b.wsUrl && a.apiKey == b.apiKey && a.useBearer == b.useBearer

    private fun closeConnectionLocked(connection: ManagedConnection) {
        if (!connections.remove(connection.id, connection)) return
        activeByCursorKey.remove(connection.cursorKey, connection.id)
        synchronized(connection) {
            connection.userClosed.set(true)
            connection.generation += 1
            connection.readiness.value = SocketState.Closed
            connection.reconnectJob?.cancel()
            connection.reconnectJob = null
            connection.socketRef.getAndSet(null)?.cancel()
        }
    }

    fun disconnect() {
        synchronized(registryLock) {
            currentConnectionId.set(null)
            activeByCursorKey.clear()
            connections.values.toList().forEach(::closeConnectionLocked)
        }
        _reconnectInfo.value = null
        _state.value = SocketState.Closed
    }

    companion object {
        /** Idle sockets kept open besides the current one and leased ones. */
        internal const val MAX_IDLE_CONNECTIONS = 4

        /** Ids to close: everything past the [keep] most recently used. */
        internal fun idleConnectionsToEvict(idle: List<Pair<String, Long>>, keep: Int): List<String> =
            idle.sortedByDescending { it.second }.drop(keep.coerceAtLeast(0)).map { it.first }

        const val RECONNECT_BASE_MS = 500L
        const val RECONNECT_MAX_MS = 10_000L
        const val CONNECT_WAIT_MS = 20_000L
        /** Reject frames above this size instead of decoding them. */
        internal const val MAX_INBOUND_MESSAGE_CHARS = 8_000_000

        /** Diagnostic raw channel cap. Full frames at or under this size pass through. */
        internal const val MAX_RAW_MESSAGE_CHARS = 64_000

        /**
         * A session id is only unique inside one runtime/account. Hash the full
         * connection identity before using it as a preference key so a runtime
         * switch cannot resume from another runtime's event stream.
         */
        internal fun eventCursorKey(
            apiBase: String,
            wsUrl: String,
            apiKey: String,
            useBearer: Boolean,
            sessionId: String,
        ): String {
            val identity = listOf(
                apiBase.trim().trimEnd('/'),
                wsUrl.trim(),
                apiKey.trim(),
                useBearer.toString(),
                sessionId.ifBlank { "android-main" },
            ).joinToString("\u0000")
            return MessageDigest.getInstance("SHA-256")
                .digest(identity.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        }

        internal fun oversizedFrameNotice(length: Int): String =
            "{\"type\":\"error\",\"error\":\"frame truncated for display\",\"chars\":$length}"

        internal fun inboundEventCursor(text: String): String = oversizedEnvelope(text).eventId.orEmpty()

        internal fun oversizedEnvelope(text: String): WsEnvelope {
            val header = FrameHeader(text).read()
            return WsEnvelope(
                type = "error",
                eventId = header?.first,
                data = if (header?.second == true) JsonObject(mapOf("replay" to JsonPrimitive(true))) else null,
                error = "WebSocket message too large (${text.length} chars)",
            )
        }
    }
}

/**
 * Walk just the envelope and direct data members. Skip containers iteratively
 * and never materialize a skipped payload or an unbounded string.
 */
private class FrameHeader(private val text: String) {
    private var i = 0
    private var event: String? = null
    private var fallback: String? = null
    private var replay = false
    private val stack = CharArray(128)

    fun read(): Pair<String, Boolean>? {
        if (!members(root = true) || next() != null) return null
        return (event ?: fallback)?.let { it to replay }
    }

    private fun next(): Char? {
        while (i < text.length && text[i].isWhitespace()) i++
        return text.getOrNull(i)
    }

    private fun members(root: Boolean): Boolean {
        if (next() != '{') return false
        i++
        if (next() != '}') while (true) {
            if (next() != '"') return false
            val key = token(16)
            if (next() != ':') return false
            i++
            val value = next() ?: return false
            when {
                root && key == "data" && value == '{' -> if (!members(root = false)) return false
                root && key == "event_id" && value == '"' -> event = token(512)
                root && key == "id" && value == '"' -> fallback = token(512)
                !root && key == "replay" -> {
                    replay = text.startsWith("true", i) || text.startsWith("\"true\"", i)
                    if (!skipValue()) return false
                }
                !skipValue() -> return false
            }
            if (next() != ',') break
            i++
        }
        if (next() != '}') return false
        i++
        return true
    }

    // Escaped identifiers are not safe verbatim reconnect tokens.
    private fun token(limit: Int): String? {
        val start = ++i
        var valid = true
        while (i < text.length) {
            when (text[i++]) {
                '\\' -> { valid = false; i++ }
                '"' -> return if (valid && i - start - 1 in 1..limit) {
                    text.substring(start, i - 1).takeIf { it.isNotBlank() }
                } else null
                in '\u0000'..'\u001f' -> valid = false
            }
        }
        return null
    }

    private fun skipValue(): Boolean {
        val start = i
        var depth = 0
        while (i < text.length) {
            when (val c = text[i]) {
                '"' -> token(0)
                '{', '[' -> {
                    if (depth == stack.size) return false
                    stack[depth++] = if (c == '{') '}' else ']'
                    i++
                }
                '}', ']' -> {
                    if (depth == 0) return i > start
                    if (stack[--depth] != c) return false
                    i++
                }
                ',' -> if (depth == 0) return i > start else i++
                else -> i++
            }
        }
        return false
    }
}

internal inline fun WsEnvelope.commitCursor(hasLiveCursor: Boolean, save: (String, Boolean) -> Unit) {
    val cursor = eventId?.takeIf { it.isNotBlank() } ?: id?.takeIf { it.isNotBlank() } ?: return
    val replay = ((data as? JsonObject)?.get("replay") as? JsonPrimitive)?.booleanOrNull == true
    if (!hasLiveCursor || !replay) save(cursor, !replay)
}

internal fun socketStateForInboundFrame(env: WsEnvelope): SocketState? = when (env.type) {
    "ui_delta" -> {
        val stateHint = (env.data as? JsonObject)
            ?.get("state")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }
            ?.trim()
            ?.lowercase()
        when (stateHint) {
            "complete", "completed", "waiting_input", "connected", "idle", "cancelled" -> SocketState.Connected
            "error" -> SocketState.Error
            else -> SocketState.Running
        }
    }
    "stream_chunk", "assistant_delta", "delta", "chunk",
    "tool_call", "tool", "running", "status", "reasoning", "approval",
    -> {
        val stateHint = (env.data as? JsonObject)
            ?.get("state")
            ?.let { (it as? JsonPrimitive)?.contentOrNull }
            ?.trim()
            ?.lowercase()
        when (stateHint) {
            "connected", "idle", "completed", "cancelled" -> SocketState.Connected
            "error" -> SocketState.Error
            else -> SocketState.Running
        }
    }
    "stream_end", "final", "done", "chat_done", "assistant_message" -> SocketState.Connected
    "error" -> SocketState.Error
    "cancel", "cancelled" -> SocketState.Connected
    else -> null
}
