package com.luckyagent.android.data.api

internal const val SessionListPageSize = 200
internal const val SessionListMaxPages = 500

internal data class SessionListing(
    val sessions: List<RuntimeSession>,
    val canPruneCache: Boolean,
)

internal suspend fun collectSessionPages(
    unfiltered: Boolean,
    fetchPage: suspend (offset: Int) -> SessionsResponse,
): SessionListing {
    val sessions = mutableListOf<RuntimeSession>()
    val ids = HashSet<String>()
    var expectedTotal: Int? = null
    repeat(SessionListMaxPages) {
        val offset = sessions.size
        val page = fetchPage(offset)
        val total = page.total
        val more = page.hasMore
        val limit = page.limit
        val count = page.sessions.size

        if (offset == 0 && total == null && more == null && limit == null && page.offset == null) {
            check(page.count == null || page.count == count) { "会话列表数据不完整，请重试。" }
            check(page.sessions.all { it.id.isNotBlank() && ids.add(it.id.trim()) }) { "Invalid session identities; retry." }
            return SessionListing(page.sessions, canPruneCache = false)
        }

        // Check the page boundaries before displaying the combined listing.
        val end = offset.toLong() + count
        check(
            total != null && (expectedTotal == null || total == expectedTotal) &&
                page.offset == offset && page.count == count &&
                limit != null && limit in 1..SessionListPageSize && count <= limit &&
                end <= total && more == (end < total) && (more == false || count > 0),
        ) { "会话列表分页数据不一致，请重试。" }
        check(page.sessions.all { it.id.isNotBlank() && ids.add(it.id.trim()) }) {
            "会话列表在读取期间发生变化，请重试。"
        }

        sessions += page.sessions
        if (more == false) {
            // Only a single response reflects the server's list at one time.
            return SessionListing(sessions, canPruneCache = unfiltered && offset == 0)
        }
        expectedTotal = total
    }
    error("Session pagination exceeded its safety limit; retry.")
}
