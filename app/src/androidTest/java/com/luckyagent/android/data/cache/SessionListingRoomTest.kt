package com.luckyagent.android.data.cache

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luckyagent.android.data.api.LuckyAgentApi
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.SettingsRepository
import com.luckyagent.android.ui.dedupeSessions
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionListingRoomTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "listing-test-" + UUID.randomUUID()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private lateinit var db: SessionCacheDatabase
    private lateinit var cache: SessionCacheRepository
    private lateinit var api: LuckyAgentApi
    private lateinit var origin: ClientSettings
    private val kept = "cached"

    private fun open() {
        db = Room.databaseBuilder(context, SessionCacheDatabase::class.java, name).build()
        cache = SessionCacheRepository(context, db)
    }

    @Before fun seed() = runBlocking {
        open()
        server.start()
        origin = ClientSettings(apiBase = server.url("/").toString(), sessionId = kept)
        val settings = SettingsRepository({ context.getSharedPreferences(name, Context.MODE_PRIVATE) }, scope)
        settings.awaitReady()
        api = LuckyAgentApi(settings)
        cache.savePage(origin.apiBase, kept, "older", null, null,
            MessagePage(listOf(ProviderMessage(role = "user", content = "offline")), 0, 1, true), opened = true)
        cache.saveOutbound(origin.apiBase, CachedOutboundMessage(kept, "queued", "draft", "draft",
            emptyList(), "Queued", null, null, 1L, 1L))
    }

    @After fun cleanUp() {
        scope.cancel()
        db.close()
        server.shutdown()
        context.deleteDatabase(name)
        context.deleteSharedPreferences(name)
    }

    private fun page(ids: List<String>, offset: Int, total: Int, more: Boolean) {
        val rows = ids.joinToString(",") { """{"id":"$it"}""" }
        server.enqueue(MockResponse().setBody(
            """{"sessions":[$rows],"offset":$offset,"limit":200,"count":${ids.size},"total":$total,"has_more":$more}"""
        ))
    }

    private suspend fun refresh(): Result<Int> = api.listSessionListing("", origin).map { listing ->
        val sessions = dedupeSessions(listing.sessions)
        cache.saveSessionList(origin.apiBase, sessions, pruneMissing = listing.canPruneCache)
        sessions.size
    }

    private suspend fun checkDisk(retained: Boolean) {
        db.close()
        open()
        assertEquals(retained, cache.sessionMeta(origin.apiBase, kept) != null)
        assertEquals(if (retained) listOf("offline") else emptyList(),
            cache.loadPage(origin.apiBase, kept)?.messages.orEmpty().map { it.content })
        assertEquals(if (retained) listOf("queued") else emptyList(),
            cache.listOutbound(origin.apiBase).map { it.clientMessageId })
    }

    private fun firstPage() = page((1..200).map { "row-$it" }, 0, 201, true)

    @Test fun duplicateAfterReorderKeepsHistoryAndOutbox() = runBlocking {
        firstPage()
        page(listOf("row-200"), 200, 201, false)
        val result = refresh()
        checkDisk(true)
        assertTrue(result.isFailure)
        assertEquals(2, server.requestCount)
    }

    @Test fun emptyContinuationKeepsHistoryAndOutbox() = runBlocking {
        firstPage()
        page(emptyList(), 200, 201, true)
        val result = refresh()
        checkDisk(true)
        assertTrue(result.isFailure)
        assertEquals(2, server.requestCount)
    }

    @Test fun completeListingIncludesLastPageAndPreservesHistory() = runBlocking {
        firstPage()
        page(listOf(kept), 200, 201, false)
        assertEquals(201, refresh().getOrThrow())
        checkDisk(true)
        assertEquals(201, cache.listSessions(origin.apiBase).size)
    }

    @Test fun multiPageListingCannotPruneAndExplicitDeleteStillWorks() = runBlocking {
        firstPage()
        page(listOf("row-201"), 200, 201, false)
        assertEquals(201, refresh().getOrThrow())
        checkDisk(true)
        cache.removeSession(origin.apiBase, kept)
        checkDisk(false)
        assertEquals(201, cache.listSessions(origin.apiBase).size)
    }

    @Test fun authoritativeSinglePageRemovesAbsentSession() = runBlocking {
        page(listOf("still-present"), 0, 1, false)
        assertEquals(1, refresh().getOrThrow())
        checkDisk(false)
        assertEquals(listOf("still-present"), cache.listSessions(origin.apiBase).map { it.id })
    }
}
