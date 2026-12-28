package com.luckyagent.luckyagent_standalone

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import android.util.JsonWriter
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.io.StringWriter
import java.security.KeyStore
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads stores owned by this Android application after an in-place upgrade.
 * The standalone trial application ID cannot see another package's files.
 */
@Suppress("DEPRECATION")
internal class LegacyAndroidData(private val context: Context) {
    private val preferencesFile = File(context.applicationInfo.dataDir, "shared_prefs/$PREFS.xml")
    private val databaseFile = context.getDatabasePath("luckyagent_session_cache.db")
    private val localDirectory = File(context.filesDir, "standalone")
    private var remaining = MAX_SNAPSHOT

    fun available(): Boolean =
        preferencesFile.isFile || databaseFile.isFile || localDirectory.isDirectory

    fun snapshot(): String? {
        if (!available()) return null
        remaining = MAX_SNAPSHOT
        val prefs = protectedPreferences()
        val endpoints = readEndpoints(prefs)
        val active = prefs?.getString("active_runtime_endpoint", null)
        val scopes = JSONArray()
        if (databaseFile.isFile) {
            SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
                for (endpoint in endpoints) {
                    scopes.put(readScope(database, endpoint, prefs))
                }
            }
        } else {
            for (endpoint in endpoints) scopes.put(readScope(null, endpoint, prefs))
        }
        val state = JSONObject()
            .put("version", 1)
            .put("active", active ?: JSONObject.NULL)
            .put("theme", prefs?.getString("theme_mode", "system") ?: "system")
            .put("scopes", scopes)
            .put("unassigned", legacyDrafts(prefs?.getString("session_drafts", null)))
            .put("localDrafts", readLocalDrafts(prefs))
            .put("local", readLocalSessions())
        return state.toString().also { require(it.length <= MAX_SNAPSHOT) }
    }

    private fun protectedPreferences(): SharedPreferences? {
        if (!preferencesFile.isFile) return null
        // AndroidX can create missing keysets. Only open a fully initialized store.
        require(!File(preferencesFile.path + ".bak").exists())
        require(preferencesFile.length() in 1..MAX_SNAPSHOT.toLong())
        val existing = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        require(existing.contains(KEY_KEYSET) && existing.contains(VALUE_KEYSET))
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        require(keystore.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS))
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val readOnly = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                require(name == PREFS)
                return object : SharedPreferences by existing {
                    override fun edit(): SharedPreferences.Editor = ReadOnlyPreferencesEditor
                }
            }
        }
        return EncryptedSharedPreferences.create(
            readOnly, PREFS, key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    // Tink acquires an editor when opening its existing keysets.
    private object ReadOnlyPreferencesEditor : SharedPreferences.Editor {
        override fun putString(key: String?, value: String?): SharedPreferences.Editor = reject()
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = reject()
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = reject()
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = reject()
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = reject()
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = reject()
        override fun remove(key: String?): SharedPreferences.Editor = reject()
        override fun clear(): SharedPreferences.Editor = reject()
        override fun commit(): Boolean = reject()
        override fun apply(): Unit = reject()

        private fun reject(): Nothing = throw IllegalStateException("Legacy preferences are read-only")
    }

    private data class Endpoint(
        val id: String,
        val name: String,
        val base: String,
        val secret: String,
        val bearer: Boolean,
        val socket: String,
    )

    private fun readEndpoints(prefs: SharedPreferences?): List<Endpoint> {
        if (prefs == null) return emptyList()
        val text = prefs.getString("runtime_endpoints", null).orEmpty()
        charge(text.length)
        val rows = if (text.isBlank()) JSONArray() else JSONArray(text)
        require(rows.length() <= 50)
        if (rows.length() == 0) {
            val base = prefs.getString("api_base", null).orEmpty()
            val secret = prefs.getString("api_key", null).orEmpty()
            if (base.isBlank() || secret.isBlank()) return emptyList()
            return listOf(Endpoint(
                // SettingsRepository.read creates this exact owner even with a stale active ID.
                "endpoint-default", "Default", base, secret, prefs.getBoolean("use_bearer", true),
                prefs.getString("ws_url", null).orEmpty(),
            ))
        }
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            Endpoint(
                row.getString("id"), row.optString("name"),
                row.getString("apiBase"), row.optString("apiKey"),
                row.optBoolean("useBearer", true), row.optString("wsUrl"),
            )
        }.filter { it.secret.isNotBlank() && it.base.isNotBlank() }
    }

    // Independent model drafts are local-only, even when their session IDs match
    // a computer. Never enumerate unknown namespaces or export model credentials.
    private fun readLocalDrafts(prefs: SharedPreferences?): JSONArray {
        if (prefs == null) return JSONArray()
        val base = prefs.getString("standalone_api_base", null).orEmpty()
        val secret = prefs.getString("standalone_api_key", null).orEmpty()
        if (base.isBlank() || secret.isBlank()) return JSONArray()
        val key = draftKey(listOf("standalone", base, secret))
        return legacyDrafts(prefs.getString(key, null))
    }

    private fun draftKey(owner: List<String>): String {
        val fields = StringWriter().apply {
            JsonWriter(this).use {
                it.beginArray()
                owner.forEach { value -> it.value(value) }
                it.endArray()
            }
        }.toString()
        return "session_drafts_v2_" + Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(fields.toByteArray(Charsets.UTF_8)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
    }

    private fun readScope(database: SQLiteDatabase?, endpoint: Endpoint, prefs: SharedPreferences?): JSONObject {
        val digest = MessageDigest.getInstance("SHA-256")
        val keyHex = digest.digest(endpoint.secret.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val cache = endpoint.base.trim().trimEnd('/').lowercase() + "#key:" + keyHex
        val draftKey = draftKey(listOf(
            "runtime", endpoint.id, endpoint.base, endpoint.socket, endpoint.bearer.toString(), endpoint.secret,
        ))
        val sessions = JSONArray()
        val outbox = JSONArray()
        if (database != null) {
            database.rawQuery(
                """SELECT s.sessionId, s.title, m.ordinal, m.role, substr(m.content, 1, 131072),
                       length(m.content), instr(m.rawJson, '"blob_hash"'), m.rawJson = ''
                   FROM cached_sessions s LEFT JOIN cached_messages m
                     ON m.endpoint = s.endpoint AND m.sessionId = s.sessionId
                   WHERE s.endpoint = ? ORDER BY s.sessionId, m.ordinal LIMIT 12001""",
                arrayOf(cache),
            ).use { cursor ->
                var previous: String? = null
                var messages = JSONArray()
                require(cursor.count <= 12000)
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    if (id != previous) {
                        messages = JSONArray()
                        val title = cursor.getString(1).orEmpty()
                        charge(id.length + title.length + 40)
                        sessions.put(JSONObject().put("id", id).put("title", title).put("messages", messages))
                        previous = id
                    }
                    if (!cursor.isNull(2)) {
                        val body = cursor.getString(4).orEmpty()
                        charge(body.length + 75)
                        messages.put(JSONObject()
                            .put("ordinal", cursor.getInt(2))
                            .put("role", cursor.getString(3).orEmpty())
                            .put("content", body)
                            .put("preview", cursor.getLong(5) > 131072 ||
                                cursor.getInt(6) > 0 || cursor.getInt(7) != 0 ||
                                body.contains("[truncated ")))
                    }
                }
            }
            if (hasTable(database, "cached_outbox")) {
                database.rawQuery(
                    """SELECT sessionId, clientMessageId, message, status, requestId, attachmentsJson, createdAt
                       FROM cached_outbox WHERE endpoint = ? AND status <> 'Removed'
                       ORDER BY createdAt, clientMessageId LIMIT 1001""",
                    arrayOf(cache),
                ).use { cursor ->
                    require(cursor.count <= 1000)
                    while (cursor.moveToNext()) {
                        val message = cursor.getString(2)
                        val attachments = cursor.getString(5)
                        charge(message.length + attachments.length + 140)
                        outbox.put(JSONObject()
                            .put("session", cursor.getString(0))
                            .put("id", cursor.getString(1))
                            .put("message", message)
                            .put("status", cursor.getString(3))
                            .put("request", cursor.getString(4) ?: JSONObject.NULL)
                            .put("attachments", JSONArray(attachments))
                            .put("created", cursor.getLong(6)))
                    }
                }
            }
        }
        return JSONObject()
            .put("id", endpoint.id)
            .put("name", endpoint.name)
            .put("address", endpoint.base)
            .put("key", endpoint.secret)
            .put("bearer", endpoint.bearer)
            .put("socket", endpoint.socket)
            .put("drafts", legacyDrafts(prefs?.getString(draftKey, null)))
            .put("sessions", sessions)
            .put("outbox", outbox)
    }

    private fun hasTable(database: SQLiteDatabase, table: String): Boolean =
        database.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table))
            .use { it.moveToFirst() }

    private fun legacyDrafts(encoded: String?): JSONArray {
        val list = JSONArray()
        if (encoded.isNullOrBlank()) return list
        charge(encoded.length)
        val drafts = JSONObject(encoded)
        require(drafts.length() <= 1500)
        for (id in drafts.keys()) {
            val draft = drafts.getJSONObject(id)
            list.put(JSONObject()
                .put("session", id)
                .put("text", draft.optString("text"))
                .put("quote", draft.optString("quoteContent"))
                .put("media", draft.optJSONArray("media") ?: JSONArray()))
        }
        return list
    }

    private fun readLocalSessions(): JSONArray {
        val source = localDirectory.canonicalFile
        val files = source.listFiles()?.filter {
            it.isFile && it.extension == "json" && it.canonicalFile.parentFile == source
        }.orEmpty()
        require(files.size <= 150)
        val sessions = JSONArray()
        for (file in files.sortedBy { it.name }) {
            require(file.length() in 1..MAX_SNAPSHOT.toLong())
            val json = file.readText()
            charge(json.length)
            sessions.put(JSONObject(json))
        }
        return sessions
    }

    private fun charge(size: Int) {
        remaining -= size
        require(remaining >= 0)
    }

    private companion object {
        const val PREFS = "luckyagent_secure_settings"
        const val KEY_KEYSET = "__androidx_security_crypto_encrypted_prefs_key_keyset__"
        const val VALUE_KEYSET = "__androidx_security_crypto_encrypted_prefs_value_keyset__"
        const val MAX_SNAPSHOT = 4 * 1024 * 1024
    }
}
