package com.luckyagent.android.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.theme.normalizeThemeMode
import com.luckyagent.android.ui.util.DraftMedia
import com.luckyagent.android.ui.util.ReadCursor
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.SessionDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Base64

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
    /** Opt-in local performance capture and periodic upload. */
    val performanceDiagnosticsEnabled: Boolean = false,
    /** Restrict performance diagnostic uploads to unmetered networks. */
    val performanceDiagnosticsWifiOnly: Boolean = false,
    val chatBackgroundFile: String = "",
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
    /** `serif` uses Noto Serif CJK, `mono` uses Monospace, `sans` uses Noto Sans CJK. */
    val fontFamily: String = "sans",
    /** `system`, `light`, or `dark`. */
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
internal fun sessionDraftStorageKey(settings: ClientSettings, trial: Boolean): String {
    val legacy = "session_drafts"
    if (!trial) return legacy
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
 * Persists connection settings. API key goes through EncryptedSharedPreferences.
 * Mirrors GUI localStorage keys conceptually (api base + session), plus mobile auth.
 */
class SettingsRepository internal constructor(
    private val prefs: SharedPreferences,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    constructor(context: Context) : this(createEncryptedPrefs(context))

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<ClientSettings> = _settings.asStateFlow()

    private fun read(): ClientSettings {
        val apiBase = prefs.getString(KEY_API_BASE, BuildConfig.DEFAULT_API_BASE) ?: BuildConfig.DEFAULT_API_BASE
        val apiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        val wsUrl = prefs.getString(KEY_WS_URL, "") ?: ""
        val useBearer = prefs.getBoolean(KEY_USE_BEARER, true)
        val endpoints = prefs.getString(KEY_ENDPOINTS, null)?.let { raw ->
            runCatching { json.decodeFromString<List<RuntimeEndpoint>>(raw) }.getOrDefault(emptyList())
        }.orEmpty().ifEmpty {
            listOf(RuntimeEndpoint("endpoint-default", "Default", apiBase, apiKey, wsUrl, useBearer))
        }
        val activeId = prefs.getString(KEY_ACTIVE_ENDPOINT, null)
            ?.takeIf { id -> endpoints.any { it.id == id } }
            ?: endpoints.first().id
        val active = endpoints.first { it.id == activeId }
        return ClientSettings(
            apiBase = active.apiBase,
            apiKey = active.apiKey,
            sessionId = prefs.getString(KEY_SESSION, "android-main") ?: "android-main",
            useBearer = active.useBearer,
            wsUrl = active.wsUrl,
            runtimeEndpoints = endpoints,
            activeRuntimeEndpointId = activeId,
            notifyOnChatCompleted = prefs.getBoolean(KEY_NOTIFY_ON_CHAT_COMPLETED, true),
            notifyOnCron = prefs.getBoolean(KEY_NOTIFY_ON_CRON, true),
            notifyOnSubagent = prefs.getBoolean(KEY_NOTIFY_ON_SUBAGENT, true),
            notifyOnBackground = prefs.getBoolean(KEY_NOTIFY_ON_BACKGROUND, true),
            notifyOnProgress = prefs.getBoolean(KEY_NOTIFY_ON_PROGRESS, false),
            performanceDiagnosticsEnabled = prefs.getBoolean(KEY_PERFORMANCE_DIAGNOSTICS_ENABLED, false),
            performanceDiagnosticsWifiOnly = prefs.getBoolean(KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY, false),
            chatBackgroundFile = prefs.getString(KEY_CHAT_BACKGROUND, "") ?: "",
            chatBackgroundDim = prefs.getInt(KEY_CHAT_BACKGROUND_DIM, 12).coerceIn(0, 70),
            chatBackgroundVersion = prefs.getLong(KEY_CHAT_BACKGROUND_VERSION, 0L),
            avatarFile = prefs.getString(KEY_AVATAR, "") ?: "",
            avatarVersion = prefs.getLong(KEY_AVATAR_VERSION, 0L),
            composerOpacity = prefs.getInt(KEY_COMPOSER_OPACITY, 78).coerceIn(0, 100),
            bubbleOpacity = prefs.getInt(KEY_BUBBLE_OPACITY, 92).coerceIn(0, 100),
            chromeOpacity = prefs.getInt(KEY_CHROME_OPACITY, 62).coerceIn(0, 100),
            cardOpacity = prefs.getInt(KEY_CARD_OPACITY, 82).coerceIn(0, 100),
            drawerOpacity = prefs.getInt(KEY_DRAWER_OPACITY, 90).coerceIn(0, 100),
            recapOpacity = prefs.getInt(KEY_RECAP_OPACITY, 100).coerceIn(0, 100),
            fontScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.35f),
            fontFamily = normalizeFontFamily(prefs.getString(KEY_FONT_FAMILY, "sans")),
            themeMode = readThemeModeFromPrefs(prefs),
            connectionMode = prefs.getString(KEY_CONNECTION_MODE, "runtime")
                ?.takeIf { it == "standalone" } ?: "runtime",
            standaloneApiBase = prefs.getString(KEY_STANDALONE_BASE, "") ?: "",
            standaloneApiKey = prefs.getString(KEY_STANDALONE_KEY, "") ?: "",
            standaloneModel = prefs.getString(KEY_STANDALONE_MODEL, "") ?: "",
            standaloneSessionId = prefs.getString(KEY_STANDALONE_SESSION, "standalone-main") ?: "standalone-main",
            showSessionCard = prefs.getBoolean(KEY_SHOW_SESSION_CARD, false),
            voiceLockHintShown = prefs.getInt(KEY_VOICE_LOCK_HINT, 0).coerceIn(0, 3),
            voicePauseHintSeen = prefs.getBoolean(KEY_VOICE_PAUSE_HINT, false),
        )
    }

    fun update(transform: (ClientSettings) -> ClientSettings) {
        val previous = _settings.value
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
        if (next == previous) return
        prefs.edit().apply {
            if (next.apiBase != previous.apiBase) putString(KEY_API_BASE, next.apiBase)
            if (next.apiKey != previous.apiKey) putString(KEY_API_KEY, next.apiKey)
            if (next.sessionId != previous.sessionId) putString(KEY_SESSION, next.sessionId)
            if (next.useBearer != previous.useBearer) putBoolean(KEY_USE_BEARER, next.useBearer)
            if (next.wsUrl != previous.wsUrl) putString(KEY_WS_URL, next.wsUrl)
            if (next.runtimeEndpoints != previous.runtimeEndpoints) putString(KEY_ENDPOINTS, json.encodeToString(next.runtimeEndpoints))
            if (next.activeRuntimeEndpointId != previous.activeRuntimeEndpointId) putString(KEY_ACTIVE_ENDPOINT, next.activeRuntimeEndpointId)
            if (next.notifyOnChatCompleted != previous.notifyOnChatCompleted) putBoolean(KEY_NOTIFY_ON_CHAT_COMPLETED, next.notifyOnChatCompleted)
            if (next.notifyOnCron != previous.notifyOnCron) putBoolean(KEY_NOTIFY_ON_CRON, next.notifyOnCron)
            if (next.notifyOnSubagent != previous.notifyOnSubagent) putBoolean(KEY_NOTIFY_ON_SUBAGENT, next.notifyOnSubagent)
            if (next.notifyOnBackground != previous.notifyOnBackground) putBoolean(KEY_NOTIFY_ON_BACKGROUND, next.notifyOnBackground)
            if (next.notifyOnProgress != previous.notifyOnProgress) putBoolean(KEY_NOTIFY_ON_PROGRESS, next.notifyOnProgress)
            if (next.performanceDiagnosticsEnabled != previous.performanceDiagnosticsEnabled) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_ENABLED, next.performanceDiagnosticsEnabled)
            if (next.performanceDiagnosticsWifiOnly != previous.performanceDiagnosticsWifiOnly) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY, next.performanceDiagnosticsWifiOnly)
            if (next.chatBackgroundFile != previous.chatBackgroundFile) putString(KEY_CHAT_BACKGROUND, next.chatBackgroundFile)
            if (next.chatBackgroundDim != previous.chatBackgroundDim) putInt(KEY_CHAT_BACKGROUND_DIM, next.chatBackgroundDim.coerceIn(0, 70))
            if (next.chatBackgroundVersion != previous.chatBackgroundVersion) putLong(KEY_CHAT_BACKGROUND_VERSION, next.chatBackgroundVersion)
            if (next.avatarFile != previous.avatarFile) putString(KEY_AVATAR, next.avatarFile)
            if (next.avatarVersion != previous.avatarVersion) putLong(KEY_AVATAR_VERSION, next.avatarVersion)
            if (next.composerOpacity != previous.composerOpacity) putInt(KEY_COMPOSER_OPACITY, next.composerOpacity.coerceIn(0, 100))
            if (next.bubbleOpacity != previous.bubbleOpacity) putInt(KEY_BUBBLE_OPACITY, next.bubbleOpacity.coerceIn(0, 100))
            if (next.chromeOpacity != previous.chromeOpacity) putInt(KEY_CHROME_OPACITY, next.chromeOpacity.coerceIn(0, 100))
            if (next.cardOpacity != previous.cardOpacity) putInt(KEY_CARD_OPACITY, next.cardOpacity.coerceIn(0, 100))
            if (next.drawerOpacity != previous.drawerOpacity) putInt(KEY_DRAWER_OPACITY, next.drawerOpacity.coerceIn(0, 100))
            if (next.recapOpacity != previous.recapOpacity) putInt(KEY_RECAP_OPACITY, next.recapOpacity.coerceIn(0, 100))
            if (next.fontScale != previous.fontScale) putFloat(KEY_FONT_SCALE, next.fontScale.coerceIn(0.85f, 1.35f))
            if (next.fontFamily != previous.fontFamily) putString(KEY_FONT_FAMILY, next.fontFamily)
            if (next.themeMode != previous.themeMode) putString(KEY_THEME_MODE, next.themeMode)
            if (next.connectionMode != previous.connectionMode) putString(KEY_CONNECTION_MODE, next.connectionMode)
            if (next.standaloneApiBase != previous.standaloneApiBase) putString(KEY_STANDALONE_BASE, next.standaloneApiBase)
            if (next.standaloneApiKey != previous.standaloneApiKey) putString(KEY_STANDALONE_KEY, next.standaloneApiKey)
            if (next.standaloneModel != previous.standaloneModel) putString(KEY_STANDALONE_MODEL, next.standaloneModel)
            if (next.standaloneSessionId != previous.standaloneSessionId) putString(KEY_STANDALONE_SESSION, next.standaloneSessionId)
            if (next.showSessionCard != previous.showSessionCard) putBoolean(KEY_SHOW_SESSION_CARD, next.showSessionCard)
            if (next.voiceLockHintShown != previous.voiceLockHintShown) putInt(KEY_VOICE_LOCK_HINT, next.voiceLockHintShown.coerceIn(0, 3))
            if (next.voicePauseHintSeen != previous.voicePauseHintSeen) putBoolean(KEY_VOICE_PAUSE_HINT, next.voicePauseHintSeen)
        }.apply()
        _settings.value = next
    }

    fun snapshot(): ClientSettings = _settings.value

    // Persist before sending, so a process restart after an ambiguous POST reuses its key.
    @Synchronized
    internal fun beginShareRequest(endpoint: String, target: String): Pair<String, String> {
        val scope = endpoint.trimEnd('/') + "\u0000" + target
        val slot = "pending_share_" + java.util.UUID.nameUUIDFromBytes(scope.toByteArray())
        val id = prefs.getString(slot, null) ?: java.util.UUID.randomUUID().toString().also {
            check(prefs.edit().putString(slot, it).commit()) { "无法保存分享请求标识" }
        }
        return slot to id
    }

    @Synchronized
    internal fun finishShareRequest(request: Pair<String, String>) {
        val (slot, id) = request
        if (prefs.getString(slot, null) == id) prefs.edit().remove(slot).apply()
    }

    /** Cards the user closed from chat. The task itself stays on the computer. */
    fun dismissedWorkCardIds(): Set<String> = synchronized(prefs) {
        prefs.getStringSet(KEY_DISMISSED_WORK_CARDS, emptySet()).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun dismissWorkCard(id: String) {
        val cardId = id.trim()
        if (cardId.isEmpty()) return
        synchronized(prefs) {
            val next = dismissedWorkCardIds() + cardId
            prefs.edit().putStringSet(KEY_DISMISSED_WORK_CARDS, next).apply()
        }
    }

    /**
     * Cards hidden from the current session only. The computer still has the
     * task, background item, trace, and memory.
     */
    fun hiddenSessionCards(): Set<String> = synchronized(prefs) {
        prefs.getStringSet(KEY_HIDDEN_SESSION_CARDS, emptySet()).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun hideSessionCard(key: String) {
        val cardKey = key.trim()
        if (cardKey.isEmpty()) return
        synchronized(prefs) {
            val next = hiddenSessionCards() + cardKey
            prefs.edit().putStringSet(KEY_HIDDEN_SESSION_CARDS, next).apply()
        }
    }

    fun clearHiddenSessionCards() {
        synchronized(prefs) {
            clearHiddenSessionCardsFromPrefs(prefs)
        }
    }

    /**
     * Messages hidden on this phone. The computer still has the record.
     * Keys are `sessionId\u001f bubbleId` so a refresh of the same chat stays hidden.
     */
    fun hiddenMessageIds(): Set<String> = synchronized(prefs) {
        prefs.getStringSet(KEY_HIDDEN_MESSAGES, emptySet()).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun hideMessage(sessionId: String, bubbleId: String) {
        val key = hiddenMessageKey(sessionId, bubbleId)
        if (key.isEmpty()) return
        synchronized(prefs) {
            val next = hiddenMessageIds() + key
            prefs.edit().putStringSet(KEY_HIDDEN_MESSAGES, next).apply()
        }
    }

    /** Last visible chat position, keyed by session so switching chats keeps context. */
    fun scrollAnchor(sessionId: String): Pair<Int, Int>? = scrollAnchorRecord(sessionId)?.let { it.index to it.offset }

    fun scrollAnchorRecord(sessionId: String): ScrollAnchor? = synchronized(prefs) {
        if (sessionId.isBlank()) return@synchronized null
        val raw = prefs.getString(KEY_SCROLL_ANCHORS, null) ?: return@synchronized null
        decodeScrollMap(raw)[sessionId]
    }

    fun saveScrollAnchor(sessionId: String, index: Int, offset: Int) {
        saveScrollAnchor(sessionId, ScrollAnchor(index = index, offset = offset))
    }

    fun saveScrollAnchor(sessionId: String, anchor: ScrollAnchor) {
        if (sessionId.isBlank()) return
        synchronized(prefs) {
            val current = decodeScrollMap(prefs.getString(KEY_SCROLL_ANCHORS, null)).toMutableMap()
            current[sessionId] = anchor.copy(index = anchor.index.coerceAtLeast(0), offset = anchor.offset.coerceAtLeast(0))
            prefs.edit().putString(KEY_SCROLL_ANCHORS, json.encodeToString(current)).apply()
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

    fun sessionDraft(sessionId: String): SessionDraft? = synchronized(prefs) {
        if (sessionId.isBlank()) return@synchronized null
        val storageKey = sessionDraftStorageKey(snapshot(), BuildConfig.FLUTTER_TASK_DETAIL)
        val raw = prefs.getString(storageKey, null) ?: return@synchronized null
        runCatching { json.decodeFromString<Map<String, SessionDraft>>(raw)[sessionId] }.getOrNull()
    }

    fun saveSessionDraft(draft: SessionDraft, settings: ClientSettings = snapshot()) {
        if (draft.sessionId.isBlank()) return
        synchronized(prefs) {
            val storageKey = sessionDraftStorageKey(settings, BuildConfig.FLUTTER_TASK_DETAIL)
            val current = prefs.getString(storageKey, null)
                ?.let { runCatching { json.decodeFromString<Map<String, SessionDraft>>(it) }.getOrDefault(emptyMap()) }
                .orEmpty().toMutableMap()
            if (draft.isEmpty()) current.remove(draft.sessionId) else current[draft.sessionId] = draft
            prefs.edit().putString(storageKey, json.encodeToString(current)).apply()
        }
    }

    fun readCursor(sessionId: String): ReadCursor? = synchronized(prefs) {
        if (sessionId.isBlank()) return@synchronized null
        val raw = prefs.getString(KEY_READ_CURSORS, null) ?: return@synchronized null
        runCatching { json.decodeFromString<Map<String, String>>(raw)[sessionId] }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { ReadCursor(sessionId, it) }
    }

    fun saveReadCursor(sessionId: String, messageId: String) {
        if (sessionId.isBlank() || messageId.isBlank()) return
        synchronized(prefs) {
            val current = prefs.getString(KEY_READ_CURSORS, null)
                ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrDefault(emptyMap()) }
                .orEmpty().toMutableMap()
            current[sessionId] = messageId
            prefs.edit().putString(KEY_READ_CURSORS, json.encodeToString(current)).apply()
        }
    }

    /** Reads the cursor for one hashed runtime/account/session namespace. */
    fun eventCursor(cursorKey: String): String = synchronized(prefs) {
        if (cursorKey.isBlank()) return@synchronized ""
        prefs.getString(KEY_EVENT_CURSOR_PREFIX + cursorKey, "").orEmpty()
    }

    /**
     * Store one cursor without decoding and rewriting every other session's
     * cursor. [cursorKey] is a SHA-256 digest produced by the WebSocket client.
     */
    fun saveEventCursor(cursorKey: String, cursor: String) {
        if (cursorKey.isBlank() || cursor.isBlank()) return
        synchronized(prefs) {
            prefs.edit().putString(KEY_EVENT_CURSOR_PREFIX + cursorKey, cursor).apply()
        }
    }

    companion object {
        private const val KEY_API_BASE = "api_base"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_SESSION = "session_id"
        private const val KEY_USE_BEARER = "use_bearer"
        private const val KEY_WS_URL = "ws_url"
        private const val KEY_ENDPOINTS = "runtime_endpoints"
        private const val KEY_ACTIVE_ENDPOINT = "active_runtime_endpoint"
        private const val KEY_EVENT_CURSOR_PREFIX = "event_cursor_v2_"
        private const val KEY_SCROLL_ANCHORS = "scroll_anchors"
        private const val KEY_READ_CURSORS = "read_cursors"
        private const val KEY_NOTIFY_ON_CHAT_COMPLETED = "notify_on_chat_completed"
        private const val KEY_NOTIFY_ON_CRON = "notify_on_cron"
        private const val KEY_NOTIFY_ON_SUBAGENT = "notify_on_subagent"
        private const val KEY_NOTIFY_ON_BACKGROUND = "notify_on_background"
        private const val KEY_NOTIFY_ON_PROGRESS = "notify_on_progress"
        private const val KEY_PERFORMANCE_DIAGNOSTICS_ENABLED = "performance_diagnostics_enabled"
        private const val KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY = "performance_diagnostics_wifi_only"
        private const val KEY_CHAT_BACKGROUND = "chat_background_file"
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

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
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
    }
}

internal fun normalizeFontFamily(raw: String?): String =
    raw?.trim()?.lowercase()?.let { if (it in setOf("serif", "mono")) it else "sans" } ?: "sans"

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
