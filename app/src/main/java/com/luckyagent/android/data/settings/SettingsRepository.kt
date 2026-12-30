package com.luckyagent.android.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.theme.DEFAULT_FONT_FAMILY
import com.luckyagent.android.ui.theme.normalizeThemeMode
import com.luckyagent.android.ui.util.ReadCursor
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.SessionDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Base64
import java.util.logging.Logger

@Serializable
data class RuntimeEndpoint(
    val id: String,
    val name: String,
    val apiBase: String,
    val apiKey: String = "",
    val wsUrl: String = "",
    val useBearer: Boolean = true,
)

data class ClientSettings(
    val apiBase: String = BuildConfig.DEFAULT_API_BASE,
    val apiKey: String = "",
    val sessionId: String = "android-main",
    val useBearer: Boolean = true,
    /** Optional absolute ws/wss URL. Empty → derive from apiBase + /api/v1/ws */
    val wsUrl: String = "",
    val runtimeEndpoints: List<RuntimeEndpoint> = emptyList(),
    val activeRuntimeEndpointId: String = "",
    val notifyOnChatCompleted: Boolean = true,
    val notifyOnCron: Boolean = true,
    val notifyOnSubagent: Boolean = true,
    val notifyOnBackground: Boolean = true,
    /** Off: only finished, failed, or blocked work alerts. On: progress updates a quiet notice. */
    val notifyOnProgress: Boolean = false,
    val mainReturnMode: String = "quiet",
    val mainReturnLowFrequency: Boolean = false,
    /** Opt-in local performance capture and periodic upload. */
    val performanceDiagnosticsEnabled: Boolean = false,
    /** Restrict performance diagnostic uploads to unmetered networks. */
    val performanceDiagnosticsWifiOnly: Boolean = false,
    val chatBackgroundFile: String = "",
    val chatBackgroundPreset: String = "",
    val chatBackgroundDim: Int = 12,
    val chatBackgroundVersion: Long = 0L,
    val avatarFile: String = "",
    val avatarVersion: Long = 0L,
    /** 0 全透明，100 不透明。 */
    val composerOpacity: Int = 78,
    val bubbleOpacity: Int = 92,
    val chromeOpacity: Int = 62,
    val cardOpacity: Int = 82,
    val drawerOpacity: Int = 90,
    /** Opacity of the session recap card; defaults to the current opaque look. */
    val recapOpacity: Int = 100,
    /** App text scale, persisted locally and applied to the Material typography. */
    val fontScale: Float = 1.0f,
    /** `wenkai` uses bundled WenKai, `serif` uses Noto Serif CJK, `sans` uses Noto Sans CJK, `mono` uses Monospace. */
    val fontFamily: String = DEFAULT_FONT_FAMILY,
    /** "system", "light", or "dark". */
    val themeMode: String = "system",
    /** `runtime` keeps the computer connection. `standalone` talks to a model URL on the phone. */
    val connectionMode: String = "runtime",
    val standaloneApiBase: String = "",
    val standaloneApiKey: String = "",
    val standaloneModel: String = "",
    val standaloneSessionId: String = "standalone-main",
    /** Chat-top session card. Hidden until the composer plus menu turns it on. */
    val showSessionCard: Boolean = false,
    /** Times the hold-to-talk lock hint has been shown. Stops after 3. */
    val voiceLockHintShown: Int = 0,
    /** Pause hint is shown once, then stored. */
    val voicePauseHintSeen: Boolean = false,
)

/** Session IDs only identify a draft within one connection. Never adopt unowned legacy drafts. */
internal fun sessionDraftStorageKey(settings: ClientSettings): String {
    val legacy = "session_drafts"
    val fields = if (settings.connectionMode == "standalone") {
        listOf(settings.connectionMode, settings.standaloneApiBase, settings.standaloneApiKey)
    } else {
        listOf(
            settings.connectionMode, settings.activeRuntimeEndpointId, settings.apiBase,
            settings.wsUrl, settings.useBearer.toString(), settings.apiKey,
        )
    }
    val encoded = Json.encodeToString(fields).toByteArray(Charsets.UTF_8)
    val digest = MessageDigest.getInstance("SHA-256").digest(encoded)
    return "${legacy}_v2_" + Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
}

/**
 * Keeps the current settings and session state in memory. One IO coroutine opens
 * and updates the existing encrypted preferences in order.
 */
class SettingsRepository internal constructor(
    openPreferences: () -> SharedPreferences,
    scope: CoroutineScope,
    private val writeDelayMs: Long = 150L,
) {
    constructor(context: Context) : this(
        openPreferences = { openProtectedPreferences(context.applicationContext) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val stateLock = Any()
    private val loaded = CompletableDeferred<Unit>()
    private lateinit var sharePreferences: SharedPreferences
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val pendingWrites = Channel<Unit>(Channel.CONFLATED)
    private val earlySettingsUpdates = mutableListOf<(ClientSettings) -> ClientSettings>()
    private var initialized = false
    private var initializationFailed = false
    private var localState = LocalState()
    private var unsavedState = LocalState()
    private val _settings = MutableStateFlow(ClientSettings())
    val settings: StateFlow<ClientSettings> = _settings.asStateFlow()

    init {
        scope.launch {
            try {
                val prefs = openPreferences()
                val values = prefs.all
                val savedSettings = read(values)
                val savedState = readLocalState(values)
                val visibleState = LocalState().apply { merge(savedState) }
                synchronized(stateLock) {
                    visibleState.applyChanges(unsavedState)
                    localState = visibleState
                    _settings.value = earlySettingsUpdates.fold(savedSettings, ::updatedSettings)
                    earlySettingsUpdates.clear()
                    initialized = true
                }
                _ready.value = true
                sharePreferences = prefs
                loaded.complete(Unit)
                writeChanges(prefs, savedSettings, savedState)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failInitialization(error)
            }
        }.invokeOnCompletion { failure ->
            failInitialization(failure ?: IllegalStateException("Settings initialization stopped"))
        }
    }

    /** Wait before starting work that needs the stored connection or session. */
    suspend fun awaitReady() = loaded.await()

    internal suspend fun awaitSettingsOrNull(): ClientSettings? = try {
        awaitReady()
        snapshot()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun failInitialization(error: Throwable) {
        if (loaded.isCompleted) return
        synchronized(stateLock) {
            initializationFailed = true
            earlySettingsUpdates.clear()
        }
        loaded.completeExceptionally(error)
    }

    private fun read(values: Map<String, *>): ClientSettings {
        val apiBase = values.string(KEY_API_BASE) ?: BuildConfig.DEFAULT_API_BASE
        val apiKey = values.string(KEY_API_KEY).orEmpty()
        val wsUrl = values.string(KEY_WS_URL).orEmpty()
        val useBearer = values.boolean(KEY_USE_BEARER, true)
        val endpoints = values.string(KEY_ENDPOINTS)?.let { raw ->
            runCatching { json.decodeFromString<List<RuntimeEndpoint>>(raw) }.getOrDefault(emptyList())
        }.orEmpty().ifEmpty {
            listOf(RuntimeEndpoint("endpoint-default", "Default", apiBase, apiKey, wsUrl, useBearer))
        }
        val activeId = values.string(KEY_ACTIVE_ENDPOINT)
            ?.takeIf { id -> endpoints.any { it.id == id } }
            ?: endpoints.first().id
        val active = endpoints.first { it.id == activeId }
        return ClientSettings(
            apiBase = active.apiBase,
            apiKey = active.apiKey,
            sessionId = values.string(KEY_SESSION) ?: "android-main",
            useBearer = active.useBearer,
            wsUrl = active.wsUrl,
            runtimeEndpoints = endpoints,
            activeRuntimeEndpointId = activeId,
            notifyOnChatCompleted = values.boolean(KEY_NOTIFY_ON_CHAT_COMPLETED, true),
            notifyOnCron = values.boolean(KEY_NOTIFY_ON_CRON, true),
            notifyOnSubagent = values.boolean(KEY_NOTIFY_ON_SUBAGENT, true),
            notifyOnBackground = values.boolean(KEY_NOTIFY_ON_BACKGROUND, true),
            notifyOnProgress = values.boolean(KEY_NOTIFY_ON_PROGRESS, false),
            mainReturnMode = values.string(KEY_MAIN_RETURN_MODE)?.takeIf {
                it == "quiet" || it == "brief" || it == "off"
            } ?: "quiet",
            mainReturnLowFrequency = values.boolean(KEY_MAIN_RETURN_LOW_FREQUENCY, false),
            performanceDiagnosticsEnabled = values.boolean(KEY_PERFORMANCE_DIAGNOSTICS_ENABLED, false),
            performanceDiagnosticsWifiOnly = values.boolean(KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY, false),
            chatBackgroundFile = values.string(KEY_CHAT_BACKGROUND).orEmpty(),
            chatBackgroundPreset = values.string(KEY_CHAT_BACKGROUND_PRESET).orEmpty(),
            chatBackgroundDim = values.int(KEY_CHAT_BACKGROUND_DIM, 12).coerceIn(0, 70),
            chatBackgroundVersion = values[KEY_CHAT_BACKGROUND_VERSION] as? Long ?: 0L,
            avatarFile = values.string(KEY_AVATAR).orEmpty(),
            avatarVersion = values[KEY_AVATAR_VERSION] as? Long ?: 0L,
            composerOpacity = values.int(KEY_COMPOSER_OPACITY, 78).coerceIn(0, 100),
            bubbleOpacity = values.int(KEY_BUBBLE_OPACITY, 92).coerceIn(0, 100),
            chromeOpacity = values.int(KEY_CHROME_OPACITY, 62).coerceIn(0, 100),
            cardOpacity = values.int(KEY_CARD_OPACITY, 82).coerceIn(0, 100),
            drawerOpacity = values.int(KEY_DRAWER_OPACITY, 90).coerceIn(0, 100),
            recapOpacity = values.int(KEY_RECAP_OPACITY, 100).coerceIn(0, 100),
            fontScale = ((values[KEY_FONT_SCALE] as? Float) ?: 1.0f).coerceIn(0.85f, 1.35f),
            fontFamily = normalizeFontFamily(values.string(KEY_FONT_FAMILY)),
            themeMode = normalizeThemeMode(values.string(KEY_THEME_MODE) ?: "system"),
            connectionMode = values.string(KEY_CONNECTION_MODE)
                ?.takeIf { it == "standalone" } ?: "runtime",
            standaloneApiBase = values.string(KEY_STANDALONE_BASE).orEmpty(),
            standaloneApiKey = values.string(KEY_STANDALONE_KEY).orEmpty(),
            standaloneModel = values.string(KEY_STANDALONE_MODEL).orEmpty(),
            standaloneSessionId = values.string(KEY_STANDALONE_SESSION) ?: "standalone-main",
            showSessionCard = values.boolean(KEY_SHOW_SESSION_CARD, false),
            voiceLockHintShown = values.int(KEY_VOICE_LOCK_HINT, 0).coerceIn(0, 3),
            voicePauseHintSeen = values.boolean(KEY_VOICE_PAUSE_HINT, false),
        )
    }

    fun update(transform: (ClientSettings) -> ClientSettings) {
        synchronized(stateLock) {
            if (initializationFailed) return
            if (!initialized) {
                earlySettingsUpdates += transform
            } else {
                val previous = _settings.value
                val next = updatedSettings(previous, transform)
                if (next == previous) return
                _settings.value = next
            }
        }
        pendingWrites.trySend(Unit)
    }

    private fun updatedSettings(previous: ClientSettings, transform: (ClientSettings) -> ClientSettings): ClientSettings {
        val transformed = transform(previous)
        var next = transformed.let {
            it.copy(
                apiBase = it.apiBase.trim().trimEnd('/'),
                apiKey = it.apiKey.trim(),
                sessionId = it.sessionId.trim().ifEmpty { "android-main" },
                wsUrl = it.wsUrl.trim(),
                fontScale = it.fontScale.coerceIn(0.85f, 1.35f),
                fontFamily = normalizeFontFamily(it.fontFamily),
                themeMode = normalizeThemeMode(it.themeMode),
                connectionMode = if (it.connectionMode == "standalone") "standalone" else "runtime",
                standaloneApiBase = it.standaloneApiBase.trim().trimEnd('/'),
                standaloneApiKey = it.standaloneApiKey.trim(),
                standaloneModel = it.standaloneModel.trim(),
                standaloneSessionId = it.standaloneSessionId.trim().ifEmpty { "standalone-main" },
            )
        }
        val legacyConnectionChanged = next.apiBase != previous.apiBase ||
            next.apiKey != previous.apiKey || next.wsUrl != previous.wsUrl || next.useBearer != previous.useBearer
        if (legacyConnectionChanged) {
            next = next.copy(
                runtimeEndpoints = next.runtimeEndpoints.map { endpoint ->
                    if (endpoint.id == next.activeRuntimeEndpointId) {
                        endpoint.copy(apiBase = next.apiBase, apiKey = next.apiKey, wsUrl = next.wsUrl, useBearer = next.useBearer)
                    } else endpoint
                },
            )
        } else if (next.runtimeEndpoints != previous.runtimeEndpoints || next.activeRuntimeEndpointId != previous.activeRuntimeEndpointId) {
            val active = next.runtimeEndpoints.firstOrNull { it.id == next.activeRuntimeEndpointId }
                ?: next.runtimeEndpoints.firstOrNull()
            if (active != null) {
                next = next.copy(
                    activeRuntimeEndpointId = active.id,
                    apiBase = active.apiBase.trim().trimEnd('/'),
                    apiKey = active.apiKey.trim(),
                    wsUrl = active.wsUrl.trim(),
                    useBearer = active.useBearer,
                )
            }
        }
        return next
    }

    private fun SharedPreferences.Editor.writeSettings(previous: ClientSettings, next: ClientSettings, force: Boolean) {
        if (force || next.apiBase != previous.apiBase) putString(KEY_API_BASE, next.apiBase)
        if (force || next.apiKey != previous.apiKey) putString(KEY_API_KEY, next.apiKey)
        if (force || next.sessionId != previous.sessionId) putString(KEY_SESSION, next.sessionId)
        if (force || next.useBearer != previous.useBearer) putBoolean(KEY_USE_BEARER, next.useBearer)
        if (force || next.wsUrl != previous.wsUrl) putString(KEY_WS_URL, next.wsUrl)
        if (force || next.runtimeEndpoints != previous.runtimeEndpoints) putString(KEY_ENDPOINTS, json.encodeToString(next.runtimeEndpoints))
        if (force || next.activeRuntimeEndpointId != previous.activeRuntimeEndpointId) putString(KEY_ACTIVE_ENDPOINT, next.activeRuntimeEndpointId)
        if (force || next.notifyOnChatCompleted != previous.notifyOnChatCompleted) putBoolean(KEY_NOTIFY_ON_CHAT_COMPLETED, next.notifyOnChatCompleted)
        if (force || next.notifyOnCron != previous.notifyOnCron) putBoolean(KEY_NOTIFY_ON_CRON, next.notifyOnCron)
        if (force || next.notifyOnSubagent != previous.notifyOnSubagent) putBoolean(KEY_NOTIFY_ON_SUBAGENT, next.notifyOnSubagent)
        if (force || next.notifyOnBackground != previous.notifyOnBackground) putBoolean(KEY_NOTIFY_ON_BACKGROUND, next.notifyOnBackground)
        if (force || next.notifyOnProgress != previous.notifyOnProgress) putBoolean(KEY_NOTIFY_ON_PROGRESS, next.notifyOnProgress)
        if (force || next.mainReturnMode != previous.mainReturnMode) putString(KEY_MAIN_RETURN_MODE, next.mainReturnMode)
        if (force || next.mainReturnLowFrequency != previous.mainReturnLowFrequency) putBoolean(KEY_MAIN_RETURN_LOW_FREQUENCY, next.mainReturnLowFrequency)
        if (force || next.performanceDiagnosticsEnabled != previous.performanceDiagnosticsEnabled) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_ENABLED, next.performanceDiagnosticsEnabled)
        if (force || next.performanceDiagnosticsWifiOnly != previous.performanceDiagnosticsWifiOnly) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY, next.performanceDiagnosticsWifiOnly)
        if (force || next.chatBackgroundFile != previous.chatBackgroundFile) putString(KEY_CHAT_BACKGROUND, next.chatBackgroundFile)
        if (force || next.chatBackgroundPreset != previous.chatBackgroundPreset) putString(KEY_CHAT_BACKGROUND_PRESET, next.chatBackgroundPreset)
        if (force || next.chatBackgroundDim != previous.chatBackgroundDim) putInt(KEY_CHAT_BACKGROUND_DIM, next.chatBackgroundDim.coerceIn(0, 70))
        if (force || next.chatBackgroundVersion != previous.chatBackgroundVersion) putLong(KEY_CHAT_BACKGROUND_VERSION, next.chatBackgroundVersion)
        if (force || next.avatarFile != previous.avatarFile) putString(KEY_AVATAR, next.avatarFile)
        if (force || next.avatarVersion != previous.avatarVersion) putLong(KEY_AVATAR_VERSION, next.avatarVersion)
        if (force || next.composerOpacity != previous.composerOpacity) putInt(KEY_COMPOSER_OPACITY, next.composerOpacity.coerceIn(0, 100))
        if (force || next.bubbleOpacity != previous.bubbleOpacity) putInt(KEY_BUBBLE_OPACITY, next.bubbleOpacity.coerceIn(0, 100))
        if (force || next.chromeOpacity != previous.chromeOpacity) putInt(KEY_CHROME_OPACITY, next.chromeOpacity.coerceIn(0, 100))
        if (force || next.cardOpacity != previous.cardOpacity) putInt(KEY_CARD_OPACITY, next.cardOpacity.coerceIn(0, 100))
        if (force || next.drawerOpacity != previous.drawerOpacity) putInt(KEY_DRAWER_OPACITY, next.drawerOpacity.coerceIn(0, 100))
        if (force || next.recapOpacity != previous.recapOpacity) putInt(KEY_RECAP_OPACITY, next.recapOpacity.coerceIn(0, 100))
        if (force || next.fontScale != previous.fontScale) putFloat(KEY_FONT_SCALE, next.fontScale.coerceIn(0.85f, 1.35f))
        if (force || next.fontFamily != previous.fontFamily) putString(KEY_FONT_FAMILY, next.fontFamily)
        if (force || next.themeMode != previous.themeMode) putString(KEY_THEME_MODE, next.themeMode)
        if (force || next.connectionMode != previous.connectionMode) putString(KEY_CONNECTION_MODE, next.connectionMode)
        if (force || next.standaloneApiBase != previous.standaloneApiBase) putString(KEY_STANDALONE_BASE, next.standaloneApiBase)
        if (force || next.standaloneApiKey != previous.standaloneApiKey) putString(KEY_STANDALONE_KEY, next.standaloneApiKey)
        if (force || next.standaloneModel != previous.standaloneModel) putString(KEY_STANDALONE_MODEL, next.standaloneModel)
        if (force || next.standaloneSessionId != previous.standaloneSessionId) putString(KEY_STANDALONE_SESSION, next.standaloneSessionId)
        if (force || next.showSessionCard != previous.showSessionCard) putBoolean(KEY_SHOW_SESSION_CARD, next.showSessionCard)
        if (force || next.voiceLockHintShown != previous.voiceLockHintShown) putInt(KEY_VOICE_LOCK_HINT, next.voiceLockHintShown.coerceIn(0, 3))
        if (force || next.voicePauseHintSeen != previous.voicePauseHintSeen) putBoolean(KEY_VOICE_PAUSE_HINT, next.voicePauseHintSeen)
    }

    fun snapshot(): ClientSettings = _settings.value

    // Persist before sending, so a process restart after an ambiguous POST reuses its key.
    @Synchronized
    internal fun beginShareRequest(endpoint: String, target: String): Pair<String, String> {
        val scope = endpoint.trimEnd('/') + "\u0000" + target
        val slot = "pending_share_" + java.util.UUID.nameUUIDFromBytes(scope.toByteArray())
        val prefs = sharePreferences
        val id = prefs.getString(slot, null) ?: java.util.UUID.randomUUID().toString().also {
            check(prefs.edit().putString(slot, it).commit()) { "无法保存分享请求标识" }
        }
        return slot to id
    }

    @Synchronized
    internal fun finishShareRequest(request: Pair<String, String>) {
        val prefs = sharePreferences
        val (slot, id) = request
        if (prefs.getString(slot, null) == id) prefs.edit().remove(slot).apply()
    }

    /** Cards the user closed from chat. The task itself stays on the computer. */
    fun dismissedWorkCardIds(): Set<String> = synchronized(stateLock) { localState.dismissedCards.toSet() }

    fun dismissWorkCard(id: String) {
        val cardId = id.trim()
        if (cardId.isEmpty()) return
        editLocalState { state, changes ->
            state.dismissedCards.add(cardId) && changes.dismissedCards.add(cardId)
        }
    }

    /**
     * Cards hidden from the current session only. The computer still has the
     * task, background item, trace, and memory.
     */
    fun hiddenSessionCards(): Set<String> = synchronized(stateLock) { localState.hiddenCards.toSet() }

    fun hideSessionCard(key: String) {
        val cardKey = key.trim()
        if (cardKey.isEmpty()) return
        editLocalState { state, changes ->
            state.hiddenCards.add(cardKey) && changes.hiddenCards.add(cardKey)
        }
    }

    fun clearHiddenSessionCards() {
        editLocalState { state, changes ->
            if (state.hiddenCards.isEmpty() && initialized) return@editLocalState false
            state.hiddenCards.clear()
            changes.hiddenCards.clear()
            changes.hiddenCardsCleared = true
            true
        }
    }

    /**
     * Messages hidden on this phone. The computer still has the record.
     * Keys are `sessionId\u001f bubbleId` so a refresh of the same chat stays hidden.
     */
    fun hiddenMessageIds(): Set<String> = synchronized(stateLock) { localState.hiddenMessages.toSet() }

    fun hideMessage(sessionId: String, bubbleId: String) {
        val key = hiddenMessageKey(sessionId, bubbleId)
        if (key.isEmpty()) return
        editLocalState { state, changes ->
            state.hiddenMessages.add(key) && changes.hiddenMessages.add(key)
        }
    }

    /** Last visible chat position, keyed by session so switching chats keeps context. */
    fun scrollAnchor(sessionId: String): Pair<Int, Int>? = scrollAnchorRecord(sessionId)?.let { it.index to it.offset }

    fun scrollAnchorRecord(sessionId: String): ScrollAnchor? = synchronized(stateLock) {
        if (sessionId.isBlank()) null else localState.scrollAnchors[sessionId]
    }

    fun saveScrollAnchor(sessionId: String, index: Int, offset: Int) {
        saveScrollAnchor(sessionId, ScrollAnchor(index = index, offset = offset))
    }

    fun saveScrollAnchor(sessionId: String, anchor: ScrollAnchor) {
        if (sessionId.isBlank()) return
        val saved = anchor.copy(index = anchor.index.coerceAtLeast(0), offset = anchor.offset.coerceAtLeast(0))
        editLocalState { state, changes ->
            if (state.scrollAnchors.put(sessionId, saved) == saved) return@editLocalState false
            changes.scrollAnchors[sessionId] = saved
            true
        }
    }

    private fun decodeScrollMap(raw: String?): Map<String, ScrollAnchor> {
        if (raw.isNullOrBlank()) return emptyMap()
        runCatching { json.decodeFromString<Map<String, ScrollAnchor>>(raw) }.getOrNull()?.let { typed ->
            if (typed.isNotEmpty()) return typed
        }
        val legacy = runCatching { json.decodeFromString<Map<String, List<Int>>>(raw) }.getOrNull() ?: return emptyMap()
        return legacy.mapValues { (_, value) ->
            ScrollAnchor(index = value.getOrElse(0) { 0 }, offset = value.getOrElse(1) { 0 })
        }
    }

    fun sessionDraft(sessionId: String, settings: ClientSettings = snapshot()): SessionDraft? = synchronized(stateLock) {
        if (sessionId.isBlank()) return@synchronized null
        val storageKey = sessionDraftStorageKey(settings)
        localState.drafts[storageKey]?.get(sessionId)
    }

    fun saveSessionDraft(draft: SessionDraft, settings: ClientSettings = snapshot()) {
        if (draft.sessionId.isBlank()) return
        val storageKey = sessionDraftStorageKey(settings)
        editLocalState { state, changes ->
            val drafts = state.drafts.getOrPut(storageKey) { mutableMapOf() }
            val changed = if (draft.isEmpty()) {
                // Keep a removal made before the namespace has been read.
                drafts.remove(draft.sessionId) != null || !initialized
            } else {
                drafts.put(draft.sessionId, draft) != draft
            }
            if (!changed) return@editLocalState false
            changes.drafts.getOrPut(storageKey) { mutableMapOf() }[draft.sessionId] = draft
            true
        }
    }

    fun readCursor(sessionId: String): ReadCursor? = synchronized(stateLock) {
        if (sessionId.isBlank()) return@synchronized null
        localState.readCursors[sessionId]
            ?.takeIf { it.isNotBlank() }
            ?.let { ReadCursor(sessionId, it) }
    }

    fun saveReadCursor(sessionId: String, messageId: String) {
        if (sessionId.isBlank() || messageId.isBlank()) return
        editLocalState { state, changes ->
            if (state.readCursors.put(sessionId, messageId) == messageId) return@editLocalState false
            changes.readCursors[sessionId] = messageId
            true
        }
    }

    /** Reads the cursor for one hashed runtime/account/session namespace. */
    fun eventCursor(cursorKey: String): String = synchronized(stateLock) {
        if (cursorKey.isBlank()) "" else localState.eventCursors[cursorKey].orEmpty()
    }

    /**
     * Store one cursor without decoding and rewriting every other session's
     * cursor. [cursorKey] is a SHA-256 digest produced by the WebSocket client.
     */
    fun saveEventCursor(cursorKey: String, cursor: String) {
        if (cursorKey.isBlank() || cursor.isBlank()) return
        editLocalState { state, changes ->
            if (state.eventCursors.put(cursorKey, cursor) == cursor) return@editLocalState false
            changes.eventCursors[cursorKey] = cursor
            true
        }
    }

    private inline fun editLocalState(edit: (LocalState, LocalState) -> Boolean) {
        val changed = synchronized(stateLock) {
            !initializationFailed && edit(localState, unsavedState)
        }
        if (changed) pendingWrites.trySend(Unit)
    }

    private fun readLocalState(values: Map<String, *>): LocalState = LocalState().apply {
        scrollAnchors.putAll(decodeScrollMap(values.string(KEY_SCROLL_ANCHORS)))
        values.forEach { (key, value) ->
            val ownsNamespace = key.startsWith(KEY_SESSION_DRAFTS + "_v2_")
            if (ownsNamespace && value is String) {
                val decoded = runCatching { json.decodeFromString<Map<String, SessionDraft>>(value) }
                    .getOrDefault(emptyMap())
                drafts[key] = decoded.toMutableMap()
            }
        }
        values.string(KEY_READ_CURSORS)?.let { raw ->
            readCursors.putAll(runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap()))
        }
        values.forEach { (key, value) ->
            if (key.startsWith(KEY_EVENT_CURSOR_PREFIX) && value is String) {
                eventCursors[key.removePrefix(KEY_EVENT_CURSOR_PREFIX)] = value
            }
        }
        dismissedCards.addAll(readSet(values[KEY_DISMISSED_WORK_CARDS]))
        hiddenCards.addAll(readSet(values[KEY_HIDDEN_SESSION_CARDS]))
        hiddenMessages.addAll(readSet(values[KEY_HIDDEN_MESSAGES]))
    }

    private suspend fun writeChanges(prefs: SharedPreferences, savedSettings: ClientSettings, savedState: LocalState) {
        var lastSavedSettings = savedSettings
        var dirtyState = LocalState()
        var retrySettings = false
        for (signal in pendingWrites) {
            delay(writeDelayMs)
            val (snapshot, edits) = synchronized(stateLock) {
                val changes = unsavedState
                unsavedState = LocalState()
                _settings.value to changes
            }
            // The IO coroutine owns these maps. Only the changed entries were
            // moved across the lock, and encryption/JSON happen after releasing it.
            savedState.applyChanges(edits)
            dirtyState.merge(edits)
            if (!retrySettings && snapshot == lastSavedSettings && dirtyState.isEmpty()) continue
            val committed = try {
                prefs.edit().apply {
                    writeSettings(lastSavedSettings, snapshot, force = retrySettings)
                    writeLocalState(savedState, dirtyState)
                }.commit()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            // A failed commit can already have changed the preferences' in-memory values.
            retrySettings = !committed
            if (committed) {
                lastSavedSettings = snapshot
                dirtyState = LocalState()
            } else {
                // Keep the uncommitted entries for the next write. A failed commit
                // cannot roll back newer edits that are already visible to callers.
                logger.warning("Could not persist protected settings")
                delay(2_000L)
                pendingWrites.trySend(Unit)
            }
        }
    }

    private fun SharedPreferences.Editor.writeLocalState(state: LocalState, dirty: LocalState) {
        if (dirty.scrollAnchors.isNotEmpty()) putString(KEY_SCROLL_ANCHORS, json.encodeToString(state.scrollAnchors))
        dirty.drafts.keys.forEach { key -> putString(key, json.encodeToString(state.drafts[key].orEmpty())) }
        if (dirty.readCursors.isNotEmpty()) putString(KEY_READ_CURSORS, json.encodeToString(state.readCursors))
        dirty.eventCursors.keys.forEach { key -> putString(KEY_EVENT_CURSOR_PREFIX + key, state.eventCursors.getValue(key)) }
        if (dirty.dismissedCards.isNotEmpty()) putStringSet(KEY_DISMISSED_WORK_CARDS, state.dismissedCards)
        if (dirty.hiddenCards.isNotEmpty() || dirty.hiddenCardsCleared) {
            if (state.hiddenCards.isEmpty()) remove(KEY_HIDDEN_SESSION_CARDS)
            else putStringSet(KEY_HIDDEN_SESSION_CARDS, state.hiddenCards)
        }
        if (dirty.hiddenMessages.isNotEmpty()) putStringSet(KEY_HIDDEN_MESSAGES, state.hiddenMessages)
    }

    private class LocalState {
        val scrollAnchors = mutableMapOf<String, ScrollAnchor>()
        val drafts = mutableMapOf<String, MutableMap<String, SessionDraft>>()
        val readCursors = mutableMapOf<String, String>()
        val eventCursors = mutableMapOf<String, String>()
        val dismissedCards = mutableSetOf<String>()
        val hiddenCards = mutableSetOf<String>()
        var hiddenCardsCleared = false
        val hiddenMessages = mutableSetOf<String>()

        fun merge(other: LocalState) {
            scrollAnchors.putAll(other.scrollAnchors)
            other.drafts.forEach { (key, values) -> drafts.getOrPut(key) { mutableMapOf() }.putAll(values) }
            readCursors.putAll(other.readCursors)
            eventCursors.putAll(other.eventCursors)
            dismissedCards.addAll(other.dismissedCards)
            if (other.hiddenCardsCleared) {
                hiddenCards.clear()
                hiddenCardsCleared = true
            }
            hiddenCards.addAll(other.hiddenCards)
            hiddenMessages.addAll(other.hiddenMessages)
        }

        fun applyChanges(changes: LocalState) {
            merge(changes)
            changes.drafts.forEach { (key, edits) ->
                val persisted = drafts[key] ?: return@forEach
                edits.forEach { (id, draft) -> if (draft.isEmpty()) persisted.remove(id) }
            }
        }

        fun isEmpty() = scrollAnchors.isEmpty() && drafts.isEmpty() && readCursors.isEmpty() &&
            eventCursors.isEmpty() && dismissedCards.isEmpty() && hiddenCards.isEmpty() &&
            !hiddenCardsCleared && hiddenMessages.isEmpty()
    }

    companion object {
        private val logger = Logger.getLogger(SettingsRepository::class.java.name)

        private fun openProtectedPreferences(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                "luckyagent_secure_settings",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        private fun Map<String, *>.string(key: String): String? = this[key] as? String
        private fun Map<String, *>.boolean(key: String, default: Boolean): Boolean = this[key] as? Boolean ?: default
        private fun Map<String, *>.int(key: String, default: Int): Int = this[key] as? Int ?: default

        private fun readSet(value: Any?): List<String> = (value as? Set<*>)
            .orEmpty().filterIsInstance<String>().map(String::trim).filter(String::isNotEmpty)

        private const val KEY_API_BASE = "api_base"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_SESSION = "session_id"
        private const val KEY_USE_BEARER = "use_bearer"
        private const val KEY_WS_URL = "ws_url"
        private const val KEY_ENDPOINTS = "runtime_endpoints"
        private const val KEY_ACTIVE_ENDPOINT = "active_runtime_endpoint"
        private const val KEY_EVENT_CURSOR_PREFIX = "event_cursor_v2_"
        private const val KEY_SCROLL_ANCHORS = "scroll_anchors"
        private const val KEY_SESSION_DRAFTS = "session_drafts"
        private const val KEY_READ_CURSORS = "read_cursors"
        private const val KEY_NOTIFY_ON_CHAT_COMPLETED = "notify_on_chat_completed"
        private const val KEY_NOTIFY_ON_CRON = "notify_on_cron"
        private const val KEY_NOTIFY_ON_SUBAGENT = "notify_on_subagent"
        private const val KEY_NOTIFY_ON_BACKGROUND = "notify_on_background"
        private const val KEY_NOTIFY_ON_PROGRESS = "notify_on_progress"
        private const val KEY_MAIN_RETURN_MODE = "main_return_mode"
        private const val KEY_MAIN_RETURN_LOW_FREQUENCY = "main_return_low_frequency"
        private const val KEY_PERFORMANCE_DIAGNOSTICS_ENABLED = "performance_diagnostics_enabled"
        private const val KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY = "performance_diagnostics_wifi_only"
        private const val KEY_CHAT_BACKGROUND = "chat_background_file"
        private const val KEY_CHAT_BACKGROUND_PRESET = "chat_background_preset"
        private const val KEY_CHAT_BACKGROUND_DIM = "chat_background_dim"
        private const val KEY_CHAT_BACKGROUND_VERSION = "chat_background_version"
        private const val KEY_AVATAR = "avatar_file"
        private const val KEY_AVATAR_VERSION = "avatar_version"
        private const val KEY_COMPOSER_OPACITY = "composer_opacity"
        private const val KEY_BUBBLE_OPACITY = "bubble_opacity"
        private const val KEY_CHROME_OPACITY = "chrome_opacity"
        private const val KEY_CARD_OPACITY = "card_opacity"
        private const val KEY_DRAWER_OPACITY = "drawer_opacity"
        private const val KEY_RECAP_OPACITY = "recap_opacity"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_FONT_FAMILY = "font_family"
        internal const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_STANDALONE_BASE = "standalone_api_base"
        private const val KEY_STANDALONE_KEY = "standalone_api_key"
        private const val KEY_STANDALONE_MODEL = "standalone_model"
        private const val KEY_STANDALONE_SESSION = "standalone_session_id"
        private const val KEY_DISMISSED_WORK_CARDS = "dismissed_work_cards"
        internal const val KEY_HIDDEN_SESSION_CARDS = "hidden_session_cards"
        private const val KEY_HIDDEN_MESSAGES = "hidden_messages"
        private const val KEY_SHOW_SESSION_CARD = "show_session_card"
        private const val KEY_VOICE_LOCK_HINT = "voice_lock_hint_shown"
        private const val KEY_VOICE_PAUSE_HINT = "voice_pause_hint_seen"
    }
}

internal fun normalizeFontFamily(raw: String?): String =
    com.luckyagent.android.ui.theme.normalizeFontFamily(raw)

internal fun readThemeModeFromPrefs(prefs: SharedPreferences): String =
    normalizeThemeMode(prefs.getString(SettingsRepository.KEY_THEME_MODE, "system"))

internal fun writeThemeModeToPrefs(prefs: SharedPreferences, mode: String): String {
    val normalized = normalizeThemeMode(mode)
    prefs.edit().putString(SettingsRepository.KEY_THEME_MODE, normalized).apply()
    return normalized
}

internal fun clearHiddenSessionCardsFromPrefs(prefs: SharedPreferences) {
    prefs.edit().remove(SettingsRepository.KEY_HIDDEN_SESSION_CARDS).apply()
}

internal fun hiddenMessageKey(sessionId: String, bubbleId: String): String {
    val session = sessionId.trim()
    val bubble = bubbleId.trim()
    if (session.isEmpty() || bubble.isEmpty()) return ""
    return "$session\u001f$bubble"
}

fun Int.opacityFraction(): Float = coerceIn(0, 100) / 100f
