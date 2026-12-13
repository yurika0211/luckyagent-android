package com.luckyagent.android.ui

import com.luckyagent.android.data.api.TokenUsage
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.data.openui.OpenUiDelta

/**
 * Single idempotent admission boundary for all inbound WebSocket events.
 *
 * Scopes event IDs by [WsEvent.cursorKey] (falling back to sessionId) so
 * multi-socket transitions, reconnect replays, and background session streams
 * never duplicate incremental content while still allowing legitimate repeated
 * text across distinct event IDs and keeping background sessions isolated.
 *
 * Only incremental frames (stream, reasoning, tool) are remembered. Terminal
 * and status frames stay admitted, including a blank id.
 */
internal val INCREMENTAL_EVENT_TYPES: Set<String> = setOf(
    "stream_chunk",
    "assistant_delta",
    "delta",
    "chunk",
    "reasoning",
    "tool_call",
    "tool",
    "tool_result",
)

internal fun incrementalEventId(event: WsEvent): String? {
    if (event.envelope.type !in INCREMENTAL_EVENT_TYPES) return null
    return event.envelope.eventId?.takeIf { it.isNotBlank() }
        ?: event.envelope.id?.takeIf { it.isNotBlank() }
}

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
        val eventId = incrementalEventId(event) ?: return true
        val scope = event.cursorKey.ifBlank { event.sessionId.ifBlank { "default" } }
        val key = "$scope\u0000$eventId"
        synchronized(lock) {
            if (seen.containsKey(key)) return false
            seen[key] = Unit
            return true
        }
    }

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
