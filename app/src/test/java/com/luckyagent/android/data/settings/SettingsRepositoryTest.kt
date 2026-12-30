package com.luckyagent.android.data.settings

import android.content.SharedPreferences
import com.luckyagent.android.ui.util.DraftMedia
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.SessionDraft
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }

    @After
    fun stopWriter() {
        scope.cancel()
    }

    @Test
    fun returningToConnectionRestoresOnlyItsOwnDraftAndMedia() = runBlocking {
        val prefs = RecordingPreferences()
        val repo = SettingsRepository({ prefs }, scope, writeDelayMs = 0)
        withTimeout(5_000) { repo.awaitReady() }
        repo.update { it.copy(apiBase = "https://a.test", apiKey = "a") }
        val a = repo.snapshot()
        val draft = SessionDraft(a.sessionId, "A", quoteMessageId = "q",
            media = listOf(DraftMedia("content://a", "a.png", "image/png", fileUrl = "/a", type = "image")))
        repo.saveSessionDraft(draft)
        repo.update { it.copy(apiBase = "https://b.test", apiKey = "b") }
        assertNull(repo.sessionDraft(a.sessionId))
        repo.saveSessionDraft(SessionDraft(a.sessionId, "B"))
        repo.update { a }
        assertEquals(draft, repo.sessionDraft(a.sessionId))
    }

    @Test
    fun mergesEarlyEditsWithEncryptedLegacyRecords() = runBlocking {
        val opened = CountDownLatch(1)
        val releaseOpen = CountDownLatch(1)
        val kept = SessionDraft(sessionId = "kept", text = "existing draft", media = listOf(DraftMedia("content://draft", "draft.txt", "text/plain")))
        val removed = SessionDraft(sessionId = "removed", text = "clear me")
        val prefs = RecordingPreferences(
            mapOf(
                "api_base" to "http://runtime.test",
                "api_key" to "fixture-key",
                "scroll_anchors" to """{"kept":[4,18]}""",
                "session_drafts" to json.encodeToString(mapOf("kept" to kept, "removed" to removed)),
                "read_cursors" to """{"kept":"old-message"}""",
                "event_cursor_v2_kept" to "old-event",
                "hidden_messages" to setOf("kept\u001fold-bubble"),
            ),
        )
        try {
            val repository = SettingsRepository({
                opened.countDown()
                check(releaseOpen.await(5, TimeUnit.SECONDS))
                prefs
            }, scope, writeDelayMs = 0)
            assertTrue(opened.await(5, TimeUnit.SECONDS))
            assertFalse(repository.ready.value)
            repository.update { it.copy(sessionId = "new") }
            val earlyKey = sessionDraftStorageKey(repository.snapshot())
            repository.saveSessionDraft(SessionDraft("removed"))
            repository.saveSessionDraft(SessionDraft("new", "new draft"))
            repository.saveScrollAnchor("new", ScrollAnchor(index = 6, offset = -4, followLatest = false))
            repository.saveReadCursor("new", "new-message")
            repository.saveEventCursor("new", "new-event")
            repository.hideMessage("new", "new-bubble")
            assertEquals("new draft", repository.sessionDraft("new")?.text)
            releaseOpen.countDown()
            withTimeout(5_000) { repository.awaitReady() }
            assertTrue(repository.ready.value)
            assertEquals("http://runtime.test", repository.snapshot().apiBase)
            assertEquals("fixture-key", repository.snapshot().apiKey)
            assertEquals("new", repository.snapshot().sessionId)
            assertEquals(4 to 18, repository.scrollAnchor("kept"))
            assertEquals(6 to 0, repository.scrollAnchor("new"))
            assertFalse(repository.scrollAnchorRecord("new")!!.followLatest)
            assertNull(repository.sessionDraft("kept"))
            assertNull(repository.sessionDraft("new"))
            assertNull(repository.sessionDraft("removed"))
            assertEquals("old-message", repository.readCursor("kept")?.messageId)
            assertEquals("new-message", repository.readCursor("new")?.messageId)
            assertEquals("old-event", repository.eventCursor("kept"))
            assertEquals(setOf("kept\u001fold-bubble", "new\u001fnew-bubble"), repository.hiddenMessageIds())

            val saved = prefs.nextCommit()
            assertEquals(mapOf("new" to SessionDraft("new", "new draft")),
                json.decodeFromString<Map<String, SessionDraft>>(saved.getValue(earlyKey) as String))
            assertEquals(mapOf("kept" to kept, "removed" to removed),
                json.decodeFromString<Map<String, SessionDraft>>(saved.getValue("session_drafts") as String))
            assertEquals(4, json.decodeFromString<Map<String, ScrollAnchor>>(saved.getValue("scroll_anchors") as String).getValue("kept").index)
            assertEquals("old-event", saved["event_cursor_v2_kept"])
            assertEquals("new-event", saved["event_cursor_v2_new"])
            assertEquals("fixture-key", saved["api_key"])
        } finally {
            releaseOpen.countDown()
        }
    }

    @Test
    fun updatesRemainResponsiveDuringCommitAndPersistInOrder() = runBlocking {
        val firstCommit = CountDownLatch(1)
        val releaseCommit = CountDownLatch(1)
        val editsVisible = CountDownLatch(1)
        val prefs = RecordingPreferences(beforeCommit = { attempt ->
            if (attempt == 1) {
                firstCommit.countDown()
                check(releaseCommit.await(5, TimeUnit.SECONDS))
            }
            true
        })
        val repository = SettingsRepository({ prefs }, scope, writeDelayMs = 0)
        withTimeout(5_000) { repository.awaitReady() }
        repository.saveEventCursor("one", "older")
        assertTrue(firstCommit.await(5, TimeUnit.SECONDS))
        val producer = Thread {
            repository.saveEventCursor("one", "newer")
            repository.saveEventCursor("two", "other session")
            repository.saveSessionDraft(SessionDraft("two", "while disk waits"))
            editsVisible.countDown()
        }
        try {
            producer.start()
            assertTrue(editsVisible.await(3, TimeUnit.SECONDS))
            assertEquals("newer", repository.eventCursor("one"))
            assertEquals("while disk waits", repository.sessionDraft("two")?.text)
        } finally {
            releaseCommit.countDown()
            producer.join(5_000)
        }
        val first = prefs.nextCommit()
        assertEquals("older", first["event_cursor_v2_one"])
        val second = prefs.nextCommit()
        assertEquals("newer", second["event_cursor_v2_one"])
        assertEquals("other session", second["event_cursor_v2_two"])
    }

    @Test
    fun retriesUncommittedEntriesAlongsideAnotherSession() = runBlocking {
        val firstAttempt = CountDownLatch(1)
        val prefs = RecordingPreferences(beforeCommit = { attempt ->
            if (attempt == 1) {
                firstAttempt.countDown()
                false
            } else true
        })
        val repository = SettingsRepository({ prefs }, scope, writeDelayMs = 0)
        withTimeout(5_000) { repository.awaitReady() }
        repository.saveEventCursor("one", "retry me")
        assertTrue(firstAttempt.await(5, TimeUnit.SECONDS))
        repository.saveEventCursor("two", "next session")
        val saved = prefs.nextCommit()
        assertEquals("retry me", saved["event_cursor_v2_one"])
        assertEquals("next session", saved["event_cursor_v2_two"])
    }

    @Test
    fun retryRevertsAChangeThatReachedPreferencesMemoryButNotDisk() = runBlocking {
        val failed = CountDownLatch(1)
        val prefs = RecordingPreferences(values = mapOf("session_id" to "saved"), beforeCommit = { attempt ->
            if (attempt == 1) failed.countDown()
            attempt > 1
        })
        val repository = SettingsRepository({ prefs }, scope, writeDelayMs = 0)
        withTimeout(5_000) { repository.awaitReady() }
        repository.update { it.copy(sessionId = "changed") }
        assertTrue(failed.await(5, TimeUnit.SECONDS))
        repository.update { it.copy(sessionId = "saved") }

        assertEquals("saved", prefs.nextCommit()["session_id"])
    }

    @Test
    fun failedSecureOpenCompletesReadinessWithError() = runBlocking {
        val repository = SettingsRepository({ error("Encrypted store unavailable") }, scope)
        val error = runCatching { withTimeout(5_000) { repository.awaitReady() } }.exceptionOrNull()
        assertEquals("Encrypted store unavailable", error?.message)
        assertFalse(repository.ready.value)
    }

    internal class RecordingPreferences(
        private var values: Map<String, Any> = emptyMap(),
        private val beforeCommit: (Int) -> Boolean = { true },
    ) : SharedPreferences {
        private val lock = Any()
        private val attempts = AtomicInteger()
        private val commits = LinkedBlockingQueue<Map<String, Any>>()

        fun nextCommit(): Map<String, Any> {
            val committed = commits.poll(5, TimeUnit.SECONDS)
            assertNotNull("Expected a committed write", committed)
            return checkNotNull(committed)
        }

        override fun getAll(): MutableMap<String, *> = synchronized(lock) { values.toMutableMap() }
        override fun getString(key: String?, defValue: String?) = error("Expected a single load through all")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = error("Expected a single load through all")
        override fun getInt(key: String?, defValue: Int) = error("Expected a single load through all")
        override fun getLong(key: String?, defValue: Long) = error("Expected a single load through all")
        override fun getFloat(key: String?, defValue: Float) = error("Expected a single load through all")
        override fun getBoolean(key: String?, defValue: Boolean) = error("Expected a single load through all")
        override fun contains(key: String?) = synchronized(lock) { key in values }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val changes = mutableMapOf<String, Any?>()

            private fun put(key: String?, value: Any?): SharedPreferences.Editor = apply { changes[checkNotNull(key)] = value }

            override fun putString(key: String?, value: String?) = put(key, value)
            override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
            override fun putInt(key: String?, value: Int) = put(key, value)
            override fun putLong(key: String?, value: Long) = put(key, value)
            override fun putFloat(key: String?, value: Float) = put(key, value)
            override fun putBoolean(key: String?, value: Boolean) = put(key, value)
            override fun remove(key: String?) = error("Existing keys should be kept")
            override fun clear() = error("Existing keys should be kept")
            override fun apply() = error("The test waits for a durable commit")

            override fun commit(): Boolean {
                val saved = synchronized(lock) {
                    values = values.toMutableMap().apply {
                        for ((key, value) in changes) {
                            if (value == null) remove(key) else put(key, value)
                        }
                    }
                    values
                }
                if (!beforeCommit(attempts.incrementAndGet())) return false
                commits.put(saved)
                return true
            }
        }
    }
}
