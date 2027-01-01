package com.luckyagent.android.ui

import com.luckyagent.android.data.api.TokenUsage
import com.luckyagent.android.data.api.WsChatHandle
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.data.openui.OpenUiDelta
import kotlinx.serialization.json.JsonObject

internal val TERMINAL_EVENT_TYPES: Set<String> = setOf(
    "stream_end",
    "assistant_message",
    "final",
    "done",
    "chat_done",
    "message",
    "cancel",
    "cancelled",
    "error",
)

internal fun isRunCancellation(event: WsEvent): Boolean = when (event.envelope.type) {
    "cancel", "cancelled" -> true
    "status", "info" -> (event.envelope.data as? JsonObject)?.get("state").textOrNull()
        ?.equals("cancelled", ignoreCase = true) == true
    else -> false
}

/** A cancellation acknowledgement may name the cancel frame as its parent. */
internal fun WsChatHandle.matchesCancellation(event: WsEvent): Boolean {
    if (event.sessionId != sessionId || event.cursorKey != cursorKey) return false
    val target = event.envelope.runId?.takeIf(String::isNotBlank)
    return if (target != null) target == runId
    else event.envelope.parentId?.takeIf(String::isNotBlank) == requestId
}

/** Mirrors the ViewModel's notion of a frame that ends a run. */
internal fun isTerminalFrame(event: WsEvent): Boolean {
    val type = event.envelope.type
    if (type in TERMINAL_EVENT_TYPES) return true
    if (type != "status" && type != "info") return false
    val state = (event.envelope.data as? JsonObject)?.get("state").textOrNull()
    return state?.equals("idle", ignoreCase = true) == true || isRunCancellation(event)
}

private fun terminalRunId(event: WsEvent): String? {
    val parent = event.envelope.parentId?.takeIf(String::isNotBlank)
    val run = event.envelope.runId?.takeIf(String::isNotBlank)
    return if (isRunCancellation(event)) run ?: parent else parent ?: run
}

/**
 * Single idempotent admission boundary for all inbound WebSocket events.
 *
 * Scopes event IDs by [WsEvent.cursorKey] (falling back to sessionId) so
 * multi-socket transitions, reconnect replays, and background session streams
 * never duplicate incremental content while still allowing legitimate repeated
 * text across distinct event IDs and keeping background sessions isolated.
 *
 * Every frame with an id is remembered once, terminal frames included. A
 * terminal frame is also admitted at most once per run: the server can journal
 * a second stream_end for the same run under a new event id, and the run is
 * already settled by the first one.
 */
internal class InboundEventGate(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private val lock = Any()
    private val seen = object : LinkedHashMap<String, Unit>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?): Boolean =
            size > maxEntries
    }

    fun admit(event: WsEvent, isSuperseded: (WsEvent) -> Boolean): Boolean {
        if (isSuperseded(event)) return false
        val frameSession = event.envelope.sessionId
        if (isRunCancellation(event) && !frameSession.isNullOrBlank() && frameSession != event.sessionId) return false
        val eventId = event.envelope.eventId?.takeIf { it.isNotBlank() }
            ?: event.envelope.id?.takeIf { it.isNotBlank() }
        val runKey = if (isTerminalFrame(event)) terminalRunId(event)?.let { runTerminalKey(event.sessionId, it) } else null

        val scope = event.cursorKey.ifBlank { event.sessionId.ifBlank { "default" } }
        synchronized(lock) {
            val parent = event.envelope.parentId
            val run = event.envelope.runId
            if (parent != null && seen.containsKey(historyKey(scope, parent))) return false
            if (run != null && run != parent && seen.containsKey(historyKey(scope, run))) return false
            val key = eventId?.let { "$scope\u0000$it" }
            if (key != null && seen.containsKey(key)) return false
            if (runKey != null && seen.containsKey(runKey)) return false
            if (key != null) seen[key] = Unit
            if (runKey != null) seen[runKey] = Unit
            return true
        }
    }

    /**
     * A request id can be sent again after a failed attempt, so its next
     * terminal frame is a new one. Call this when the request goes out.
     */
    fun reopenRun(sessionId: String, requestId: String, cursorKey: String = sessionId) {
        synchronized(lock) {
            seen.remove(runTerminalKey(sessionId, requestId))
            seen.remove(historyKey(cursorKey.ifBlank { sessionId }, requestId))
        }
    }

    fun markHistoryCompleted(handle: WsChatHandle) {
        val scope = handle.cursorKey.ifBlank { handle.sessionId }
        synchronized(lock) {
            seen[historyKey(scope, handle.requestId)] = Unit
            handle.runId?.let { seen[historyKey(scope, it)] = Unit }
        }
    }

    private fun historyKey(scope: String, id: String) = "history\u0000$scope\u0000$id"

    /** Also remember the request ID when a cancelled run has a distinct wire ID. */
    fun markCancelled(sessionId: String, requestId: String) {
        synchronized(lock) { seen[runTerminalKey(sessionId, requestId)] = Unit }
    }

    private fun runTerminalKey(sessionId: String, runId: String): String =
        "run\u0000$sessionId\u0000$runId"

    fun clear() {
        synchronized(lock) { seen.clear() }
    }

    internal fun seenCount(): Int = synchronized(lock) { seen.size }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 4096
    }
}

internal fun appendAssistantChunkToBubbles(
    bubbles: List<ChatBubble>,
    bufferId: String,
    cachedIndex: Int?,
    piece: String,
    waitingTree: OpenUiDelta?,
    maxChars: Int,
): Pair<List<ChatBubble>, Int> {
    if (piece.isEmpty()) return bubbles to (cachedIndex ?: -1)
    val resolvedCache = cachedIndex?.takeIf { it in bubbles.indices && bubbles[it].id == bufferId }
    val idx = resolvedCache ?: bubbles.indexOfLast { it.id == bufferId }
    val next = if (idx >= 0) {
        val bubble = bubbles[idx]
        bubbles.replaceBubbleAt(
            idx,
            bubble.copy(
                content = appendUiText(bubble.content, piece, maxChars),
                searchText = null,
                streaming = true,
                openUi = bubble.openUi ?: waitingTree,
            ),
        )
    } else {
        bubbles + ChatBubble(
            id = bufferId,
            role = "assistant",
            content = capUiText(piece, maxChars),
            streaming = true,
            openUi = waitingTree,
        )
    }
    val nextIndex = if (idx >= 0) idx else next.lastIndex
    return next to nextIndex
}

internal fun foldIntermediateAssistantBubble(
    bubbles: List<ChatBubble>,
    bufferId: String,
): List<ChatBubble> = bubbles.map { bubble ->
    if (bubble.id == bufferId) bubble.copy(streaming = false, isIntermediate = true) else bubble
}

private fun mediaAttachmentKey(media: ChatMedia): String {
    val descriptor = media.descriptor
    return listOf(descriptor.fileUrl, descriptor.filePath, descriptor.fileId, descriptor.fileName)
        .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
        .map(::canonicalMediaKey)
        .firstOrNull()
        .orEmpty()
}

internal fun finalizeAssistantBubbles(
    bubbles: List<ChatBubble>,
    bufferId: String?,
    pending: String,
    full: String?,
    createdAt: String?,
    usage: TokenUsage?,
    attachments: List<ChatMedia>,
    waitingTree: OpenUiDelta?,
    maxChars: Int,
    maxAttachments: Int,
    fallbackBubbleId: String,
    isPlaceholder: (ChatBubble) -> Boolean,
): List<ChatBubble> {
    val safeFull = full?.let { capUiText(it, maxChars) }
    val safeAttachments = attachments.take(maxAttachments)
    val list = bubbles.toMutableList()
    val lastAssistantIndex = list.indexOfLast { bubble ->
        bubble.role == "assistant" && !bubble.streaming && !bubble.isIntermediate
    }
    val hasUserAfterLastAssistant = lastAssistantIndex >= 0 &&
        list.subList(lastAssistantIndex + 1, list.size).any { bubble -> bubble.role == "user" }
    val duplicateHistoryAnswer = bufferId == null &&
        !hasUserAfterLastAssistant &&
        lastAssistantIndex >= 0 &&
        (safeFull.isNullOrBlank() || list[lastAssistantIndex].content == safeFull) &&
        (safeAttachments.isEmpty() || list[lastAssistantIndex].attachments.map(::mediaAttachmentKey) == safeAttachments.map(::mediaAttachmentKey))
    if (duplicateHistoryAnswer) {
        if (!full.isNullOrBlank()) {
            list[lastAssistantIndex] = list[lastAssistantIndex].copy(
                searchText = full.takeIf { it != list[lastAssistantIndex].content },
            )
        }
        return list
    }
    if (bufferId != null) {
        val idx = list.indexOfLast { it.id == bufferId }
        if (idx >= 0) {
            val content = safeFull?.takeIf { it.isNotBlank() }
                ?: appendUiText(list[idx].content, pending, maxChars)
            val answer = list.removeAt(idx)
            list += answer.copy(
                content = content,
                searchText = full?.takeIf { it.isNotBlank() && it != content },
                streaming = false,
                createdAt = createdAt ?: answer.createdAt,
                usage = usage ?: answer.usage,
                attachments = if (safeAttachments.isNotEmpty()) safeAttachments else answer.attachments,
                openUi = answer.openUi ?: waitingTree,
            )
        } else if (!full.isNullOrBlank() || pending.isNotEmpty() ||
            attachments.isNotEmpty() || waitingTree != null
        ) {
            list += ChatBubble(
                id = bufferId,
                role = "assistant",
                content = safeFull?.takeIf { it.isNotBlank() } ?: capUiText(pending, maxChars),
                searchText = full?.takeIf { it.isNotBlank() && it != safeFull },
                streaming = false,
                createdAt = createdAt,
                usage = usage,
                attachments = safeAttachments,
                openUi = waitingTree,
            )
        }
    } else if (!full.isNullOrBlank() || attachments.isNotEmpty() || waitingTree != null) {
        list += ChatBubble(
            id = fallbackBubbleId,
            role = "assistant",
            content = safeFull.orEmpty(),
            searchText = full?.takeIf { it != safeFull },
            createdAt = createdAt,
            usage = usage,
            attachments = safeAttachments,
            openUi = waitingTree,
        )
    }
    return list.filterNot(isPlaceholder)
}

internal fun upsertReasoningStepBubble(
    bubbles: List<ChatBubble>,
    bubbleId: String,
    round: Int?,
    text: String,
    hasContent: Boolean,
    assistantBufferId: String?,
    maxChars: Int,
): List<ChatBubble> {
    val list = bubbles.toMutableList()
    val index = list.indexOfLast { it.id == bubbleId }
    if (index >= 0) {
        val old = list[index]
        if (hasContent) {
            val nextContent = if (old.reasoningHasContent) {
                appendUiText(old.content, text, maxChars)
            } else {
                capUiText(text, maxChars)
            }
            list[index] = old.copy(
                content = nextContent,
                searchText = null,
                reasoningHasContent = true,
            )
        } else if (!old.reasoningHasContent) {
            list[index] = old.copy(
                content = capUiText(text, maxChars),
                searchText = null,
                reasoningHasContent = false,
            )
        }
    } else {
        val bubble = ChatBubble(
            id = bubbleId,
            role = "reasoning",
            content = capUiText(text, maxChars),
            reasoningRound = round,
            reasoningHasContent = hasContent,
        )
        val answerIndex = assistantBufferId?.let { id -> list.indexOfLast { it.id == id } } ?: -1
        if (answerIndex >= 0) list.add(answerIndex, bubble) else list.add(bubble)
    }
    return list
}
