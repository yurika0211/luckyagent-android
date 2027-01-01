package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.api.ConnectionHealth
import com.luckyagent.android.data.api.ConnectionLiveness

/**
 * Select the run a terminal frame should close when the runtime omitted its
 * request id. An explicit id wins only when it still belongs to this session;
 * otherwise a single active run is unambiguous, and a foreground run is the
 * safe fallback when several requests share the session queue.
 */
internal fun selectTerminalRunId(
    explicitId: String?,
    activeRunIds: Collection<String>,
    foregroundRunId: String?,
): String? {
    val ids = activeRunIds.toList()
    if (explicitId != null && explicitId in ids) return explicitId
    if (ids.size == 1) return ids.single()
    return foregroundRunId?.takeIf { it in ids }
}

/** A terminal frame may still settle visible UI after its run was replayed away. */
internal fun terminalFrameShouldSettle(
    hasVisibleTurn: Boolean,
    selectedRunId: String?,
): Boolean = hasVisibleTurn || selectedRunId != null

/** Return runs that have not produced an event within the recovery window. */
internal fun staleRunIds(
    lastEventAt: Map<String, Long>,
    now: Long,
    timeoutMs: Long,
): Set<String> = lastEventAt.filterValues { now - it >= timeoutMs }.keys

/** What a silent run means, given its idle time and the health of its socket. */
internal enum class StaleRunAction {
    /** Nothing to report yet: inside the idle window, or the socket is still recovering. */
    None,

    /** The runtime is busy without emitting frames (a long tool call). Wait. */
    AwaitingServer,

    /** The transport is gone, or the run stayed silent past its limit. */
    Failed,
}

/**
 * A long tool call keeps the runtime working while producing no events at all,
 * so silence alone cannot mean "lost". Silence on a socket that has stayed up is
 * reported as waiting instead of failed; the outbox stays pending and the next
 * turn is not released. A run that exceeds the hard limit still settles, because
 * a turn that never reports anything must not lock the composer forever.
 *
 * A socket that dropped is different. The final frame may have been lost with
 * it, and a replay after the reconnect only returns frames the server still
 * has. So:
 * - a socket that is still reconnecting gets [reconnectGraceMs] before the run
 *   is failed, counted from when it went down, not from the last event;
 * - once it is back, the run has [postReconnectQuietMs] from the reopen to
 *   produce any frame (the replay counts). A frame resets the run to the
 *   normal waiting rule above.
 */
internal fun staleRunAction(
    now: Long,
    lastEventAt: Long,
    liveness: ConnectionLiveness,
    idleTimeoutMs: Long,
    hardLimitMs: Long,
    reconnectGraceMs: Long,
    postReconnectQuietMs: Long,
): StaleRunAction {
    val idleFor = now - lastEventAt
    if (idleFor < idleTimeoutMs) return StaleRunAction.None
    return when (liveness.health) {
        ConnectionHealth.Gone -> StaleRunAction.Failed
        ConnectionHealth.Recovering -> {
            val downSince = liveness.downSinceMs.takeIf { it > 0L } ?: now
            if (now - downSince < reconnectGraceMs) StaleRunAction.None else StaleRunAction.Failed
        }
        ConnectionHealth.Alive -> when {
            liveness.openedAtMs > lastEventAt ->
                if (now - liveness.openedAtMs < postReconnectQuietMs) StaleRunAction.None else StaleRunAction.Failed
            idleFor < hardLimitMs -> StaleRunAction.AwaitingServer
            else -> StaleRunAction.Failed
        }
    }
}

/** An echoed user message proves acceptance, not completion. Never match by text or row position. */
internal fun storedFinalRunIds(messages: List<ProviderMessage>): Set<String> {
    val latest = mutableMapOf<String, ProviderMessage>()
    for (message in messages) {
        val id = message.runId?.takeIf(String::isNotBlank) ?: continue
        latest[id] = message
    }
    return latest.filterValues { row ->
        row.role == "assistant" && row.toolCalls.isEmpty() &&
            (row.status.isNullOrBlank() || row.status == "completed") &&
            (!row.content.isNullOrBlank() || row.attachments.isNotEmpty())
    }.keys
}

internal fun reopenedSinceHistoryCheck(link: ConnectionLiveness, checkedOpen: Long): Boolean =
    link.health == ConnectionHealth.Alive && link.openedAtMs > checkedOpen
