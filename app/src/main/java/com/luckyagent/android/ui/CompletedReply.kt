package com.luckyagent.android.ui

/**
 * A terminal WebSocket frame can arrive before the history endpoint has stored it.
 * Keep references to the visible turn only. Never copy text across sessions, infer
 * ownership from similar wording, or restore rows that the user has since removed.
 */
internal data class CompletedReply(
    val sessionId: String,
    val requestId: String,
    val answerId: String,
    val userOrdinal: Int?,
) {
    fun missingRows(session: String, visible: List<ChatBubble>, history: List<ChatBubble>): List<ChatBubble> {
        if (sessionId != session) return emptyList()
        val answer = visible.lastOrNull { it.id == answerId && it.role == "assistant" } ?: return emptyList()
        val user = visible.firstOrNull { it.role == "user" && it.outboundId == requestId }
        val exact = history.indexOfFirst { it.role == "user" && it.outboundId == requestId }
        // Legacy pages use an ordinal instead of a client id. An older answer
        // at or before the start of this turn cannot acknowledge this reply.
        val storedUser = if (exact >= 0) exact else history.indexOfFirst {
            it.role == "user" && userOrdinal != null && it.serverOrdinal == userOrdinal && it.outboundId.isNullOrBlank()
        }
        val unanchoredLegacy = userOrdinal == null && history.none { it.role == "user" && !it.outboundId.isNullOrBlank() }
        for (i in (storedUser + 1) until history.size) {
            val row = history[i]
            if (storedUser >= 0 && row.role == "user") break
            if (row.role != "assistant" || row.streaming || row.isIntermediate || row.interrupted) continue
            if (storedUser >= 0) return emptyList()
            if (user == null && (userOrdinal == null || (row.serverOrdinal ?: -1) > userOrdinal)) return emptyList()
            if (unanchoredLegacy) return emptyList()
        }
        return if (user != null && storedUser < 0) listOf(user, answer) else listOf(answer)
    }
}
