package com.luckyagent.android.ui

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.api.ProviderMessage
import java.time.Instant

/**
 * The runtime serializes turns per session. This class keeps the client-side
 * FIFO state while the ViewModel dispatcher hands one item to the runtime at a
 * time.
 */
enum class OutboundQueueStatus {
    Persisting,
    Queued,
    Sending,
    Accepted,
    ServerQueued,
    Running,
    Failed,
}

/**
 * Spoken copy for an outbound item.
 *
 * Failure stays visible only while the frame never left the phone. A row the
 * socket already accepted is the server's turn, not an undelivered send.
 */
fun outboundStatusLabel(status: OutboundQueueStatus): String = when (status) {
    OutboundQueueStatus.Failed -> "未送达"
    OutboundQueueStatus.Persisting,
    OutboundQueueStatus.Queued,
    OutboundQueueStatus.Sending,
    OutboundQueueStatus.Accepted,
    OutboundQueueStatus.ServerQueued,
    OutboundQueueStatus.Running,
    -> ""
}

/** Status-line copy while the socket is not upgraded. Not a Failed outbox row. */
internal const val SOCKET_NOT_READY_ACTIVITY = "正在连接，连上后自动发出"

/**
 * The socket is not upgraded yet.
 *
 * Leave the row queued. This function has no Failed writer and no draft
 * restore: both would survive a restart and block the next send. It does not
 * wait on the handshake, and it never passes force=true — that would tear
 * down a connection already delivering frames. The socket-state collector
 * sends the row once the socket is up.
 *
 * Returns the status-line copy. [connect] is invoked with force=false.
 */
internal fun holdOutboundUntilSocketReady(
    connect: (force: Boolean) -> Unit,
): String {
    connect(false)
    return SOCKET_NOT_READY_ACTIVITY
}

/** True when this row never reached the socket, so a retry is still a first send. */
internal fun OutboundQueueStatus.neverLeftDevice(): Boolean = when (this) {
    OutboundQueueStatus.Persisting,
    OutboundQueueStatus.Queued,
    OutboundQueueStatus.Failed,
    -> true
    OutboundQueueStatus.Sending,
    OutboundQueueStatus.Accepted,
    OutboundQueueStatus.ServerQueued,
    OutboundQueueStatus.Running,
    -> false
}

internal fun OutboundQueueStatus.isInFlight(): Boolean = when (this) {
    OutboundQueueStatus.Sending,
    OutboundQueueStatus.Accepted,
    OutboundQueueStatus.ServerQueued,
    OutboundQueueStatus.Running,
    -> true
    OutboundQueueStatus.Persisting,
    OutboundQueueStatus.Queued,
    OutboundQueueStatus.Failed,
    -> false
}

data class OutboundQueueItem(
    val id: String,
    val sessionId: String,
    val preview: String,
    val message: String,
    val attachments: List<MediaAttachment> = emptyList(),
    val requestId: String? = null,
    val status: OutboundQueueStatus = OutboundQueueStatus.Queued,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A completed coroutine alone says nothing about whether Room committed. */
internal suspend fun writeOutboxRow(write: suspend () -> Unit): Boolean = try {
    write()
    true
} catch (cancel: kotlinx.coroutines.CancellationException) {
    throw cancel
} catch (_: Exception) {
    false
}

/** Small synchronized store so ViewModel event callbacks can update queue state safely. */
class OutboundChatQueue {
    private val items = LinkedHashMap<String, OutboundQueueItem>()

    private val draining = mutableSetOf<String>()

    /** A socket callback can synchronously re-enter before send updates the row. */
    fun drain(sessionId: String, send: (OutboundQueueItem) -> Boolean) {
        synchronized(this) {
            if (!draining.add(sessionId)) return
        }
        try {
            while (true) {
                val next = firstQueued(sessionId) ?: return
                if (!send(next)) return
                // A successful sender marks the row Sending before returning.
                if (firstQueued(sessionId)?.id == next.id) return
            }
        } finally {
            synchronized(this) { draining.remove(sessionId) }
        }
    }

    /** Only the original write may release this slot. Stop, removal or a new
     * attempt supersedes its completion, even if the client id is reused. */
    @Synchronized
    internal fun finishPersistence(attempt: OutboundQueueItem, saved: Boolean): OutboundQueueItem? {
        if (attempt.status != OutboundQueueStatus.Persisting || items[attempt.id] !== attempt) return null
        return if (saved) update(attempt.id, OutboundQueueStatus.Queued, clearError = true)
        else update(attempt.id, OutboundQueueStatus.Failed, error = "本地保存失败，未发送，请重试")
    }

    @Synchronized
    fun add(item: OutboundQueueItem) {
        items[item.id] = item
    }

    @Synchronized
    fun replace(nextItems: List<OutboundQueueItem>) {
        items.clear()
        nextItems.forEach { items[it.id] = it }
    }

    @Synchronized
    fun clear() {
        items.clear()
    }

    @Synchronized
    fun update(
        id: String,
        status: OutboundQueueStatus? = null,
        requestId: String? = null,
        error: String? = null,
        clearError: Boolean = false,
    ): OutboundQueueItem? {
        val current = items[id] ?: return null
        val next = current.copy(
            status = status ?: current.status,
            requestId = requestId ?: current.requestId,
            error = if (clearError) null else error ?: current.error,
        )
        items[id] = next
        return next
    }

    @Synchronized
    fun findByRequest(sessionId: String, requestId: String): OutboundQueueItem? =
        items.values.firstOrNull { it.sessionId == sessionId && it.requestId == requestId }

    @Synchronized
    fun findByRequestOrId(sessionId: String, requestIdOrId: String): OutboundQueueItem? =
        items.values.firstOrNull {
            it.sessionId == sessionId && (it.requestId == requestIdOrId || it.id == requestIdOrId)
        }

    /** Oldest request that reached the socket and can be closed by a frame without an id. */
    @Synchronized
    fun firstInFlight(sessionId: String): OutboundQueueItem? =
        items.values.firstOrNull { it.sessionId == sessionId && it.status.isInFlight() }

    /**
     * Next frame that has not reached the WebSocket yet. Multiple frames may be
     * in flight: the runtime owns the server-side turn queue and reports whether
     * each request is accepted or waiting behind another run.
     */
    @Synchronized
    fun firstQueued(sessionId: String): OutboundQueueItem? {
        // An older pending disk write is a FIFO barrier, including on reconnect.
        val head = items.values.firstOrNull {
            it.sessionId == sessionId && (it.status == OutboundQueueStatus.Persisting ||
                it.status == OutboundQueueStatus.Queued)
        }
        return head?.takeIf { it.status == OutboundQueueStatus.Queued }
    }

    @Synchronized
    fun sessionIds(): Set<String> = items.values.map { it.sessionId }.toSet()

    @Synchronized
    fun remove(id: String): OutboundQueueItem? = items.remove(id)

    @Synchronized
    fun removeSession(sessionId: String): List<OutboundQueueItem> {
        val removed = items(sessionId)
        removed.forEach { items.remove(it.id) }
        return removed
    }

    @Synchronized
    fun items(sessionId: String): List<OutboundQueueItem> =
        items.values.filter { it.sessionId == sessionId }
}

/**
 * Outbox rows the server already stored.
 *
 * A request id is authoritative when the server echoes it back as
 * `client_message_id`. Until then, identical user text can confirm one row,
 * but only a stored line that is not already claimed by its own id and is not
 * older than the outbox row. An earlier "好" must not retire a later unsent "好".
 *
 * A row the socket already accepted is different: history already holding that
 * text retires it even when the phone clock leads the server. Leaving it would
 * paint 「未送达」 on a message the history request can already read.
 *
 * A Failed row never reached the socket, so text alone is weaker evidence. It
 * needs a stored line that is not older than the send and that carries a
 * timestamp. One stored line retires at most one row. A server that echoes
 * `client_message_id` is the clock-skew-proof path.
 */
internal fun confirmedOutboundIds(
    items: List<OutboundQueueItem>,
    messages: List<ProviderMessage>,
    requireIdentity: Set<String> = emptySet(),
): Set<String> {
    if (items.isEmpty()) return emptySet()
    val storedIds = messages.mapNotNull { it.clientMessageId?.trim()?.takeIf(String::isNotBlank) }.toSet()
    val textCandidates = messages.mapIndexedNotNull { index, message ->
        if (!message.role.equals("user", ignoreCase = true)) return@mapIndexedNotNull null
        val id = message.clientMessageId?.trim()?.takeIf(String::isNotBlank)
        if (id != null) return@mapIndexedNotNull null
        val text = message.content?.trim().orEmpty()
        if (text.isEmpty()) return@mapIndexedNotNull null
        TextCandidate(index, text, message.createdAt.toEpochMilliOrNull())
    }.toMutableList()
    val confirmed = mutableSetOf<String>()
    items.sortedBy(OutboundQueueItem::createdAt).forEach { item ->
        if (item.status == OutboundQueueStatus.Persisting) return@forEach
        if (item.id in storedIds) {
            confirmed += item.id
            return@forEach
        }
        // After a disconnect an untagged echo may belong to a finished sibling with identical text.
        if (item.id in requireIdentity) return@forEach
        val text = item.message.trim()
        // The frame already left the phone. History holding the same user text
        // is the receipt; a clock skew must not keep the chip.
        if (!item.status.neverLeftDevice()) {
            val match = textCandidates.indexOfFirst { it.text == text }
            if (match >= 0) {
                textCandidates.removeAt(match)
                confirmed += item.id
            }
            return@forEach
        }
        val minCreatedAt = item.createdAt
        // An unsent "好" must not be retired by an older "好". A Failed chip is
        // the only evidence the user has, so a line with no timestamp cannot
        // prove it is newer either.
        val stampRequired = item.status == OutboundQueueStatus.Failed
        val match = textCandidates.indexOfFirst { candidate ->
            candidate.text == text &&
                (candidate.createdAtMillis?.let { it >= minCreatedAt } ?: !stampRequired)
        }
        if (match >= 0) {
            textCandidates.removeAt(match)
            confirmed += item.id
        }
    }
    return confirmed
}

/**
 * Put local outbox rows back where they belong in the stored conversation.
 *
 * They used to be appended after every stored row. When the runtime had already
 * written the message but its outbox row was still alive (a slow acknowledgement,
 * a reconnect that painted history first), the local copy appeared *under its own
 * answer*. A row is placed in front of the first stored row that is newer than
 * it; rows newer than everything stay at the end.
 *
 * A row without a comparable timestamp is left at the end rather than guessed
 * into the middle of the history.
 */
internal fun interleavePendingOutbound(
    stored: List<ChatBubble>,
    pending: List<ChatBubble>,
): List<ChatBubble> {
    if (pending.isEmpty()) return stored
    if (stored.isEmpty()) return pending
    val merged = stored.toMutableList()
    pending.forEach { bubble ->
        val at = bubble.createdAt.toEpochMilliOrNull()?.let { sentAt ->
            merged.indexOfFirst { existing ->
                val existingAt = existing.createdAt.toEpochMilliOrNull() ?: return@indexOfFirst false
                existingAt > sentAt
            }
        } ?: -1
        if (at < 0) merged += bubble else merged.add(at, bubble)
    }
    return merged
}

private data class TextCandidate(
    val index: Int,
    val text: String,
    val createdAtMillis: Long?,
)

private fun String?.toEpochMilliOrNull(): Long? {
    val raw = this?.trim().orEmpty()
    if (raw.isEmpty()) return null
    return runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
}
