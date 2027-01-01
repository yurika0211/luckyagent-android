package com.luckyagent.android.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionListingTest {
    private fun page(ids: List<String>, total: Int, offset: Int, more: Boolean) = SessionsResponse(
        sessions = ids.map { RuntimeSession(id = it) },
        count = ids.size,
        total = total,
        limit = SessionListPageSize,
        offset = offset,
        hasMore = more,
    )

    @Test fun collectsEveryPageButOnlySinglePageMayPrune() = runBlocking {
        val listing = collectSessionPages(unfiltered = true) { offset ->
            when (offset) {
                0 -> page((0 until 200).map { "session-$it" }, 207, 0, true)
                200 -> page((200 until 207).map { "session-$it" }, 207, 200, false)
                else -> error("unexpected offset")
            }
        }
        assertEquals((0 until 207).map { "session-$it" }, listing.sessions.map { it.id })
        assertFalse(listing.canPruneCache)
        assertTrue(collectSessionPages(true) { page(emptyList(), 0, 0, false) }.canPruneCache)
        assertFalse(collectSessionPages(false) { page(emptyList(), 0, 0, false) }.canPruneCache)
    }

    @Test fun changedTotalsRejectAnOtherwiseValidLastPage() = runBlocking {
        assertTrue(runCatching {
            collectSessionPages(true) { offset ->
                if (offset == 0) page(listOf("first"), 3, 0, true)
                else page(listOf("second"), 2, 1, false)
            }
        }.isFailure)
    }

    @Test fun duplicateIdAcrossPagesCannotAuthorizeCacheCleanup() = runBlocking {
        assertTrue(runCatching {
            collectSessionPages(true) { offset -> page(listOf("same"), 2, offset, offset == 0) }
        }.isFailure)
    }

    @Test fun legacyListingCanDisplayWithoutAuthorizingCleanup() = runBlocking {
        val listing = collectSessionPages(true) {
            SessionsResponse(sessions = listOf(RuntimeSession(id = "legacy")), count = 1)
        }
        assertEquals(listOf("legacy"), listing.sessions.map { it.id })
        assertFalse(listing.canPruneCache)
    }

    @Test fun incompleteOrWrongOffsetPageCannotBeTreatedAsWholeListing() = runBlocking {
        assertTrue(runCatching { collectSessionPages(true) { page(emptyList(), 1, 0, true) } }.isFailure)
        assertTrue(runCatching { collectSessionPages(true) { page(listOf("first"), 1, 1, false) } }.isFailure)
        assertTrue(runCatching { collectSessionPages(true) { page(listOf("x"), 1, 0, false).copy(count = 0) } }.isFailure)
    }

    @Test fun reachingPageCapFailsInsteadOfReturningIncompleteListing() = runBlocking {
        var calls = 0
        val result = runCatching {
            collectSessionPages(true) { offset ->
                calls++
                page(listOf("session-$offset"), SessionListMaxPages + 1, offset, true)
            }
        }
        assertTrue(result.isFailure)
        assertEquals(SessionListMaxPages, calls)
    }

    @Test fun missingSessionsArrayCannotDecodeAsEmpty() {
        val result = runCatching {
            Json.decodeFromString(SessionsResponse.serializer(), """{"count":0,"total":0,"limit":200,"offset":0,"has_more":false}""")
        }
        assertTrue(result.isFailure)
    }

    @Test fun laterPageErrorFailsWholeListing() = runBlocking {
        assertTrue(runCatching {
            collectSessionPages(true) { offset ->
                if (offset == 0) page(listOf("first"), 2, 0, true)
                else error("HTTP 503")
            }
        }.isFailure)
    }
}
