package com.luckyagent.android.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.util.DraftMedia
import com.luckyagent.android.ui.util.ReadCursor
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.SessionDraft
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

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
    val avatarFile: String = "",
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
    /** `serif` uses the Android Noto Serif CJK fallback; `sans` uses Noto Sans CJK. */
    val fontFamily: String = "sans",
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

/**
 * Persists connection settings. API key goes through EncryptedSharedPreferences.
 * Mirrors GUI localStorage keys conceptually (api base + session), plus mobile auth.
 */
class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val statePrefs: SharedPreferences =
        appContext.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE)
    private val securePrefsDeferred = CompletableDeferred<SharedPreferences>()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _settings = MutableStateFlow(ClientSettings())
    val settings: StateFlow<ClientSettings> = _settings.asStateFlow()

    private val settingsLock = Any()
    @Volatile
    private var updatedBeforeReady = false
    private val secureWriteTrigger = Channel<Unit>(Channel.CONFLATED)
    private var lastPersistedSettings: ClientSettings? = null

    private val cacheLock = Any()
    private val scrollAnchors = LinkedHashMap<String, ScrollAnchor>()
    private val sessionDrafts = LinkedHashMap<String, SessionDraft>()
    private val readCursors = LinkedHashMap<String, String>()
    private val dismissedWorkCards = LinkedHashSet<String>()
    private val hiddenSessionCards = LinkedHashSet<String>()
    private val hiddenMessages = LinkedHashSet<String>()
    private val eventCursors = ConcurrentHashMap<String, String>()
    private val dirtyEventCursors = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var dirtyScrollAnchors = false
    @Volatile private var dirtySessionDrafts = false
    @Volatile private var dirtyReadCursors = false
    @Volatile private var dirtyDismissedWorkCards = false
    @Volatile private var dirtyHiddenSessionCards = false
    @Volatile private var dirtyHiddenMessages = false
    private val stateWriteTrigger = Channel<Unit>(Channel.CONFLATED)

    init {
        loadPlainStateCaches()
        ioScope.launch {
            val securePrefs = openEncryptedPrefs()
            securePrefsDeferred.complete(securePrefs)
            val loaded = read(securePrefs)
            synchronized(settingsLock) {
                if (!updatedBeforeReady) {
                    _settings.value = loaded
                    lastPersistedSettings = loaded
                } else {
                    secureWriteTrigger.trySend(Unit)
                }
            }
            migrateLegacyStateFromSecure(securePrefs)
            _ready.value = true
        }
        ioScope.launch {
            val securePrefs = securePrefsDeferred.await()
            for (ignored in secureWriteTrigger) {
                val target = _settings.value
                val prev = lastPersistedSettings
                if (prev != target) {
                    writeSettings(securePrefs, prev, target)
                    lastPersistedSettings = target
                }
            }
        }
        ioScope.launch {
            for (ignored in stateWriteTrigger) {
                flushPlainStateWrites()
            }
        }
    }

    suspend fun awaitReady() {
        securePrefsDeferred.await()
        while (!_ready.value) {
            kotlinx.coroutines.yield()
        }
    }

    private fun openEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            "luckyagent_secure_settings",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun loadPlainStateCaches() {
        synchronized(cacheLock) {
            decodeScrollMap(statePrefs.getString(KEY_SCROLL_ANCHORS, null)).forEach { (k, v) ->
                scrollAnchors[k] = v
            }
            trimLinkedMap(scrollAnchors, MAX_SESSION_STATE_ENTRIES)
            statePrefs.getString(KEY_SESSION_DRAFTS, null)
                ?.let { runCatching { json.decodeFromString<Map<String, SessionDraft>>(it) }.getOrNull() }
                ?.forEach { (k, v) -> sessionDrafts[k] = v }
            trimLinkedMap(sessionDrafts, MAX_SESSION_STATE_ENTRIES)
            statePrefs.getString(KEY_READ_CURSORS, null)
                ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                ?.forEach { (k, v) -> readCursors[k] = v }
            trimLinkedMap(readCursors, MAX_SESSION_STATE_ENTRIES)
            statePrefs.getStringSet(KEY_DISMISSED_WORK_CARDS, emptySet()).orEmpty()
                .mapTo(dismissedWorkCards) { it.trim() }
            dismissedWorkCards.remove("")
            statePrefs.getStringSet(KEY_HIDDEN_SESSION_CARDS, emptySet()).orEmpty()
                .mapTo(hiddenSessionCards) { it.trim() }
            hiddenSessionCards.remove("")
            statePrefs.getStringSet(KEY_HIDDEN_MESSAGES, emptySet()).orEmpty()
                .mapTo(hiddenMessages) { it.trim() }
            hiddenMessages.remove("")
            statePrefs.all.forEach { (key, value) ->
                if (key.startsWith(KEY_EVENT_CURSOR_PREFIX) && value is String && value.isNotEmpty()) {
                    eventCursors[key.removePrefix(KEY_EVENT_CURSOR_PREFIX)] = value
                }
            }
        }
    }

    private fun migrateLegacyStateFromSecure(securePrefs: SharedPreferences) {
        if (statePrefs.getBoolean(KEY_MIGRATED_FROM_SECURE, false)) return
        val secureAll = runCatching { securePrefs.all }.getOrDefault(emptyMap())
        var migrated = false
        synchronized(cacheLock) {
            if (scrollAnchors.isEmpty()) {
                val raw = secureAll[KEY_SCROLL_ANCHORS] as? String
                val decoded = decodeScrollMap(raw)
                if (decoded.isNotEmpty()) {
                    scrollAnchors.putAll(decoded)
                    trimLinkedMap(scrollAnchors, MAX_SESSION_STATE_ENTRIES)
                    dirtyScrollAnchors = true
                    migrated = true
                }
            }
            if (sessionDrafts.isEmpty()) {
                val raw = secureAll[KEY_SESSION_DRAFTS] as? String
                val decoded = raw?.let { runCatching { json.decodeFromString<Map<String, SessionDraft>>(it) }.getOrNull() }
                if (!decoded.isNullOrEmpty()) {
                    sessionDrafts.putAll(decoded)
                    trimLinkedMap(sessionDrafts, MAX_SESSION_STATE_ENTRIES)
                    dirtySessionDrafts = true
                    migrated = true
                }
            }
            if (readCursors.isEmpty()) {
                val raw = secureAll[KEY_READ_CURSORS] as? String
                val decoded = raw?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                if (!decoded.isNullOrEmpty()) {
                    readCursors.putAll(decoded)
                    trimLinkedMap(readCursors, MAX_SESSION_STATE_ENTRIES)
                    dirtyReadCursors = true
                    migrated = true
                }
            }
            if (dismissedWorkCards.isEmpty()) {
                @Suppress("UNCHECKED_CAST")
                val items = (secureAll[KEY_DISMISSED_WORK_CARDS] as? Set<String>).orEmpty()
                if (items.isNotEmpty()) {
                    items.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.forEach(dismissedWorkCards::add)
                    dirtyDismissedWorkCards = true
                    migrated = true
                }
            }
            if (hiddenSessionCards.isEmpty()) {
                @Suppress("UNCHECKED_CAST")
                val items = (secureAll[KEY_HIDDEN_SESSION_CARDS] as? Set<String>).orEmpty()
                if (items.isNotEmpty()) {
                    items.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.forEach(hiddenSessionCards::add)
                    dirtyHiddenSessionCards = true
                    migrated = true
                }
            }
            if (hiddenMessages.isEmpty()) {
                @Suppress("UNCHECKED_CAST")
                val items = (secureAll[KEY_HIDDEN_MESSAGES] as? Set<String>).orEmpty()
                if (items.isNotEmpty()) {
                    items.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.forEach(hiddenMessages::add)
                    dirtyHiddenMessages = true
                    migrated = true
                }
            }
            secureAll.forEach { (key, value) ->
                if (key.startsWith(KEY_EVENT_CURSOR_PREFIX) && value is String && value.isNotEmpty()) {
                    val cursorKey = key.removePrefix(KEY_EVENT_CURSOR_PREFIX)
                    if (!eventCursors.containsKey(cursorKey)) {
                        eventCursors[cursorKey] = value
                        dirtyEventCursors.add(cursorKey)
                        migrated = true
                    }
                }
            }
        }
        if (migrated) flushPlainStateWrites()
        statePrefs.edit().putBoolean(KEY_MIGRATED_FROM_SECURE, true).apply()
        val legacyKeys = secureAll.keys.filter {
            it == KEY_SCROLL_ANCHORS ||
                it == KEY_SESSION_DRAFTS ||
                it == KEY_READ_CURSORS ||
                it == KEY_DISMISSED_WORK_CARDS ||
                it == KEY_HIDDEN_SESSION_CARDS ||
                it == KEY_HIDDEN_MESSAGES ||
                it.startsWith(KEY_EVENT_CURSOR_PREFIX)
        }
        if (legacyKeys.isNotEmpty()) {
            securePrefs.edit().apply { legacyKeys.forEach(::remove) }.apply()
        }
    }

    private fun flushPlainStateWrites() {
        val editor = statePrefs.edit()
        var hasChanges = false
        var anchorsSnapshot: Map<String, ScrollAnchor>? = null
        var draftsSnapshot: Map<String, SessionDraft>? = null
        var cursorsSnapshot: Map<String, String>? = null
        var dismissedSnapshot: Set<String>? = null
        var hiddenCardsSnapshot: Set<String>? = null
        var hiddenMsgsSnapshot: Set<String>? = null

        synchronized(cacheLock) {
            if (dirtyScrollAnchors) {
                dirtyScrollAnchors = false
                anchorsSnapshot = LinkedHashMap(scrollAnchors)
            }
            if (dirtySessionDrafts) {
                dirtySessionDrafts = false
                draftsSnapshot = LinkedHashMap(sessionDrafts)
            }
            if (dirtyReadCursors) {
                dirtyReadCursors = false
                cursorsSnapshot = LinkedHashMap(readCursors)
            }
            if (dirtyDismissedWorkCards) {
                dirtyDismissedWorkCards = false
                dismissedSnapshot = LinkedHashSet(dismissedWorkCards)
            }
            if (dirtyHiddenSessionCards) {
                dirtyHiddenSessionCards = false
                hiddenCardsSnapshot = LinkedHashSet(hiddenSessionCards)
            }
            if (dirtyHiddenMessages) {
                dirtyHiddenMessages = false
                hiddenMsgsSnapshot = LinkedHashSet(hiddenMessages)
            }
        }
        anchorsSnapshot?.let {
            editor.putString(KEY_SCROLL_ANCHORS, json.encodeToString(it))
            hasChanges = true
        }
        draftsSnapshot?.let {
            editor.putString(KEY_SESSION_DRAFTS, json.encodeToString(it))
            hasChanges = true
        }
        cursorsSnapshot?.let {
            editor.putString(KEY_READ_CURSORS, json.encodeToString(it))
            hasChanges = true
        }
        dismissedSnapshot?.let {
            editor.putStringSet(KEY_DISMISSED_WORK_CARDS, it)
            hasChanges = true
        }
        hiddenCardsSnapshot?.let {
            editor.putStringSet(KEY_HIDDEN_SESSION_CARDS, it)
            hasChanges = true
        }
        hiddenMsgsSnapshot?.let {
            editor.putStringSet(KEY_HIDDEN_MESSAGES, it)
            hasChanges = true
        }
        if (dirtyEventCursors.isNotEmpty()) {
            val keys = dirtyEventCursors.toList()
            keys.forEach { cursorKey ->
                dirtyEventCursors.remove(cursorKey)
                eventCursors[cursorKey]?.let { value ->
                    editor.putString(KEY_EVENT_CURSOR_PREFIX + cursorKey, value)
                    hasChanges = true
                }
            }
        }
        if (hasChanges) editor.apply()
    }

    private fun read(prefs: SharedPreferences): ClientSettings {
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
            avatarFile = prefs.getString(KEY_AVATAR, "") ?: "",
            composerOpacity = prefs.getInt(KEY_COMPOSER_OPACITY, 78).coerceIn(0, 100),
            bubbleOpacity = prefs.getInt(KEY_BUBBLE_OPACITY, 92).coerceIn(0, 100),
            chromeOpacity = prefs.getInt(KEY_CHROME_OPACITY, 62).coerceIn(0, 100),
            cardOpacity = prefs.getInt(KEY_CARD_OPACITY, 82).coerceIn(0, 100),
            drawerOpacity = prefs.getInt(KEY_DRAWER_OPACITY, 90).coerceIn(0, 100),
            recapOpacity = prefs.getInt(KEY_RECAP_OPACITY, 100).coerceIn(0, 100),
            fontScale = prefs.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.35f),
            fontFamily = prefs.getString(KEY_FONT_FAMILY, "sans")
                ?.lowercase()
                ?.takeIf { it == "serif" || it == "sans" }
                ?: "sans",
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
        synchronized(settingsLock) {
            val previous = _settings.value
            val transformed = transform(previous)
            var next = transformed.let {
                it.copy(
                    apiBase = it.apiBase.trim().trimEnd('/'),
                    apiKey = it.apiKey.trim(),
                    sessionId = it.sessionId.trim().ifEmpty { "android-main" },
                    wsUrl = it.wsUrl.trim(),
                    fontScale = it.fontScale.coerceIn(0.85f, 1.35f),
                    fontFamily = it.fontFamily.lowercase().let { family ->
                        if (family == "sans") "sans" else "serif"
                    },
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
            updatedBeforeReady = true
            _settings.value = next
        }
        secureWriteTrigger.trySend(Unit)
    }

    private fun writeSettings(prefs: SharedPreferences, previous: ClientSettings?, next: ClientSettings) {
        prefs.edit().apply {
            if (previous == null || next.apiBase != previous.apiBase) putString(KEY_API_BASE, next.apiBase)
            if (previous == null || next.apiKey != previous.apiKey) putString(KEY_API_KEY, next.apiKey)
            if (previous == null || next.sessionId != previous.sessionId) putString(KEY_SESSION, next.sessionId)
            if (previous == null || next.useBearer != previous.useBearer) putBoolean(KEY_USE_BEARER, next.useBearer)
            if (previous == null || next.wsUrl != previous.wsUrl) putString(KEY_WS_URL, next.wsUrl)
            if (previous == null || next.runtimeEndpoints != previous.runtimeEndpoints) putString(KEY_ENDPOINTS, json.encodeToString(next.runtimeEndpoints))
            if (previous == null || next.activeRuntimeEndpointId != previous.activeRuntimeEndpointId) putString(KEY_ACTIVE_ENDPOINT, next.activeRuntimeEndpointId)
            if (previous == null || next.notifyOnChatCompleted != previous.notifyOnChatCompleted) putBoolean(KEY_NOTIFY_ON_CHAT_COMPLETED, next.notifyOnChatCompleted)
            if (previous == null || next.notifyOnCron != previous.notifyOnCron) putBoolean(KEY_NOTIFY_ON_CRON, next.notifyOnCron)
            if (previous == null || next.notifyOnSubagent != previous.notifyOnSubagent) putBoolean(KEY_NOTIFY_ON_SUBAGENT, next.notifyOnSubagent)
            if (previous == null || next.notifyOnBackground != previous.notifyOnBackground) putBoolean(KEY_NOTIFY_ON_BACKGROUND, next.notifyOnBackground)
            if (previous == null || next.notifyOnProgress != previous.notifyOnProgress) putBoolean(KEY_NOTIFY_ON_PROGRESS, next.notifyOnProgress)
            if (previous == null || next.performanceDiagnosticsEnabled != previous.performanceDiagnosticsEnabled) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_ENABLED, next.performanceDiagnosticsEnabled)
            if (previous == null || next.performanceDiagnosticsWifiOnly != previous.performanceDiagnosticsWifiOnly) putBoolean(KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY, next.performanceDiagnosticsWifiOnly)
            if (previous == null || next.chatBackgroundFile != previous.chatBackgroundFile) putString(KEY_CHAT_BACKGROUND, next.chatBackgroundFile)
            if (previous == null || next.chatBackgroundDim != previous.chatBackgroundDim) putInt(KEY_CHAT_BACKGROUND_DIM, next.chatBackgroundDim.coerceIn(0, 70))
            if (previous == null || next.avatarFile != previous.avatarFile) putString(KEY_AVATAR, next.avatarFile)
            if (previous == null || next.composerOpacity != previous.composerOpacity) putInt(KEY_COMPOSER_OPACITY, next.composerOpacity.coerceIn(0, 100))
            if (previous == null || next.bubbleOpacity != previous.bubbleOpacity) putInt(KEY_BUBBLE_OPACITY, next.bubbleOpacity.coerceIn(0, 100))
            if (previous == null || next.chromeOpacity != previous.chromeOpacity) putInt(KEY_CHROME_OPACITY, next.chromeOpacity.coerceIn(0, 100))
            if (previous == null || next.cardOpacity != previous.cardOpacity) putInt(KEY_CARD_OPACITY, next.cardOpacity.coerceIn(0, 100))
            if (previous == null || next.drawerOpacity != previous.drawerOpacity) putInt(KEY_DRAWER_OPACITY, next.drawerOpacity.coerceIn(0, 100))
            if (previous == null || next.recapOpacity != previous.recapOpacity) putInt(KEY_RECAP_OPACITY, next.recapOpacity.coerceIn(0, 100))
            if (previous == null || next.fontScale != previous.fontScale) putFloat(KEY_FONT_SCALE, next.fontScale.coerceIn(0.85f, 1.35f))
            if (previous == null || next.fontFamily != previous.fontFamily) putString(KEY_FONT_FAMILY, next.fontFamily)
            if (previous == null || next.connectionMode != previous.connectionMode) putString(KEY_CONNECTION_MODE, next.connectionMode)
            if (previous == null || next.standaloneApiBase != previous.standaloneApiBase) putString(KEY_STANDALONE_BASE, next.standaloneApiBase)
            if (previous == null || next.standaloneApiKey != previous.standaloneApiKey) putString(KEY_STANDALONE_KEY, next.standaloneApiKey)
            if (previous == null || next.standaloneModel != previous.standaloneModel) putString(KEY_STANDALONE_MODEL, next.standaloneModel)
            if (previous == null || next.standaloneSessionId != previous.standaloneSessionId) putString(KEY_STANDALONE_SESSION, next.standaloneSessionId)
            if (previous == null || next.showSessionCard != previous.showSessionCard) putBoolean(KEY_SHOW_SESSION_CARD, next.showSessionCard)
            if (previous == null || next.voiceLockHintShown != previous.voiceLockHintShown) putInt(KEY_VOICE_LOCK_HINT, next.voiceLockHintShown.coerceIn(0, 3))
            if (previous == null || next.voicePauseHintSeen != previous.voicePauseHintSeen) putBoolean(KEY_VOICE_PAUSE_HINT, next.voicePauseHintSeen)
        }.apply()
    }

    fun snapshot(): ClientSettings = _settings.value

    /** Cards the user closed from chat. The task itself stays on the computer. */
    fun dismissedWorkCardIds(): Set<String> = synchronized(cacheLock) {
        dismissedWorkCards.toSet()
    }

    fun dismissWorkCard(id: String) {
        val cardId = id.trim()
        if (cardId.isEmpty()) return
        synchronized(cacheLock) {
            if (dismissedWorkCards.add(cardId)) {
                trimLinkedSet(dismissedWorkCards, MAX_HIDDEN_ITEMS)
                dirtyDismissedWorkCards = true
                stateWriteTrigger.trySend(Unit)
            }
        }
    }

    /**
     * Cards hidden from the current session only. The computer still has the
     * task, background item, trace, and memory.
     */
    fun hiddenSessionCards(): Set<String> = synchronized(cacheLock) {
        hiddenSessionCards.toSet()
    }

    fun hideSessionCard(key: String) {
        val cardKey = key.trim()
        if (cardKey.isEmpty()) return
        synchronized(cacheLock) {
            if (hiddenSessionCards.add(cardKey)) {
                trimLinkedSet(hiddenSessionCards, MAX_HIDDEN_ITEMS)
                dirtyHiddenSessionCards = true
                stateWriteTrigger.trySend(Unit)
            }
        }
    }

    /**
     * Messages hidden on this phone. The computer still has the record.
     * Keys are `sessionId\u001f bubbleId` so a refresh of the same chat stays hidden.
     */
    fun hiddenMessageIds(): Set<String> = synchronized(cacheLock) {
        hiddenMessages.toSet()
    }

    fun hideMessage(sessionId: String, bubbleId: String) {
        val key = hiddenMessageKey(sessionId, bubbleId)
        if (key.isEmpty()) return
        synchronized(cacheLock) {
            if (hiddenMessages.add(key)) {
                trimLinkedSet(hiddenMessages, MAX_HIDDEN_ITEMS)
                dirtyHiddenMessages = true
                stateWriteTrigger.trySend(Unit)
            }
        }
    }

    /** Last visible chat position, keyed by session so switching chats keeps context. */
    fun scrollAnchor(sessionId: String): Pair<Int, Int>? = scrollAnchorRecord(sessionId)?.let { it.index to it.offset }

    fun scrollAnchorRecord(sessionId: String): ScrollAnchor? = synchronized(cacheLock) {
        if (sessionId.isBlank()) null else scrollAnchors[sessionId]
    }

    fun saveScrollAnchor(sessionId: String, index: Int, offset: Int) {
        saveScrollAnchor(sessionId, ScrollAnchor(index = index, offset = offset))
    }

    fun saveScrollAnchor(sessionId: String, anchor: ScrollAnchor) {
        if (sessionId.isBlank()) return
        val normalized = anchor.copy(index = anchor.index.coerceAtLeast(0), offset = anchor.offset.coerceAtLeast(0))
        synchronized(cacheLock) {
            if (scrollAnchors[sessionId] == normalized) return
            scrollAnchors.remove(sessionId)
            scrollAnchors[sessionId] = normalized
            trimLinkedMap(scrollAnchors, MAX_SESSION_STATE_ENTRIES)
            dirtyScrollAnchors = true
        }
        stateWriteTrigger.trySend(Unit)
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

    fun sessionDraft(sessionId: String): SessionDraft? = synchronized(cacheLock) {
        if (sessionId.isBlank()) null else sessionDrafts[sessionId]
    }

    fun saveSessionDraft(draft: SessionDraft) {
        if (draft.sessionId.isBlank()) return
        synchronized(cacheLock) {
            val existing = sessionDrafts[draft.sessionId]
            if (draft.isEmpty()) {
                if (existing == null) return
                sessionDrafts.remove(draft.sessionId)
            } else {
                if (existing == draft) return
                sessionDrafts.remove(draft.sessionId)
                sessionDrafts[draft.sessionId] = draft
                trimLinkedMap(sessionDrafts, MAX_SESSION_STATE_ENTRIES)
            }
            dirtySessionDrafts = true
        }
        stateWriteTrigger.trySend(Unit)
    }

    fun readCursor(sessionId: String): ReadCursor? = synchronized(cacheLock) {
        if (sessionId.isBlank()) null
        else readCursors[sessionId]?.takeIf { it.isNotBlank() }?.let { ReadCursor(sessionId, it) }
    }

    fun saveReadCursor(sessionId: String, messageId: String) {
        if (sessionId.isBlank() || messageId.isBlank()) return
        synchronized(cacheLock) {
            if (readCursors[sessionId] == messageId) return
            readCursors.remove(sessionId)
            readCursors[sessionId] = messageId
            trimLinkedMap(readCursors, MAX_SESSION_STATE_ENTRIES)
            dirtyReadCursors = true
        }
        stateWriteTrigger.trySend(Unit)
    }

    /** Reads the cursor for one hashed runtime/account/session namespace. */
    fun eventCursor(cursorKey: String): String {
        if (cursorKey.isBlank()) return ""
        return eventCursors[cursorKey].orEmpty()
    }

    /**
     * Store one cursor without decoding and rewriting every other session's
     * cursor. [cursorKey] is a SHA-256 digest produced by the WebSocket client.
     */
    fun saveEventCursor(cursorKey: String, cursor: String) {
        if (cursorKey.isBlank() || cursor.isBlank()) return
        val previous = eventCursors.put(cursorKey, cursor)
        if (previous == cursor) return
        dirtyEventCursors.add(cursorKey)
        stateWriteTrigger.trySend(Unit)
    }

    private fun <V> trimLinkedMap(map: LinkedHashMap<String, V>, maxEntries: Int) {
        while (map.size > maxEntries) {
            val eldest = map.entries.iterator().next().key
            map.remove(eldest)
        }
    }

    private fun trimLinkedSet(set: LinkedHashSet<String>, maxEntries: Int) {
        while (set.size > maxEntries) {
            val eldest = set.iterator().next()
            set.remove(eldest)
        }
    }

    companion object {
        private const val STATE_PREFS_NAME = "luckyagent_client_state"
        private const val KEY_MIGRATED_FROM_SECURE = "migrated_from_secure_v1"
        private const val MAX_SESSION_STATE_ENTRIES = 120
        private const val MAX_HIDDEN_ITEMS = 1000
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
        private const val KEY_PERFORMANCE_DIAGNOSTICS_ENABLED = "performance_diagnostics_enabled"
        private const val KEY_PERFORMANCE_DIAGNOSTICS_WIFI_ONLY = "performance_diagnostics_wifi_only"
        private const val KEY_CHAT_BACKGROUND = "chat_background_file"
        private const val KEY_CHAT_BACKGROUND_DIM = "chat_background_dim"
        private const val KEY_AVATAR = "avatar_file"
        private const val KEY_COMPOSER_OPACITY = "composer_opacity"
        private const val KEY_BUBBLE_OPACITY = "bubble_opacity"
        private const val KEY_CHROME_OPACITY = "chrome_opacity"
        private const val KEY_CARD_OPACITY = "card_opacity"
        private const val KEY_DRAWER_OPACITY = "drawer_opacity"
        private const val KEY_RECAP_OPACITY = "recap_opacity"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_FONT_FAMILY = "font_family"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_STANDALONE_BASE = "standalone_api_base"
        private const val KEY_STANDALONE_KEY = "standalone_api_key"
        private const val KEY_STANDALONE_MODEL = "standalone_model"
        private const val KEY_STANDALONE_SESSION = "standalone_session_id"
        private const val KEY_DISMISSED_WORK_CARDS = "dismissed_work_cards"
        private const val KEY_HIDDEN_SESSION_CARDS = "hidden_session_cards"
        private const val KEY_HIDDEN_MESSAGES = "hidden_messages"
        private const val KEY_SHOW_SESSION_CARD = "show_session_card"
        private const val KEY_VOICE_LOCK_HINT = "voice_lock_hint_shown"
        private const val KEY_VOICE_PAUSE_HINT = "voice_pause_hint_seen"
    }
}

internal fun hiddenMessageKey(sessionId: String, bubbleId: String): String {
    val session = sessionId.trim()
    val bubble = bubbleId.trim()
    if (session.isEmpty() || bubble.isEmpty()) return ""
    return "$session\u001f$bubble"
}

fun Int.opacityFraction(): Float = coerceIn(0, 100) / 100f
