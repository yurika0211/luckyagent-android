package com.luckyagent.android.ui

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
    /** Still inside the idle window; nothing to report. */
    None,

    /** The runtime is busy without emitting frames (a long tool call). Wait. */
    AwaitingServer,

    /** The transport is gone, or the run stayed silent past the hard limit. */
    Failed,
}

/**
 * A long tool call keeps the runtime working while producing no events at all,
 * so silence alone cannot mean "lost". Silence on a healthy socket is reported
 * as waiting instead of failed; the outbox stays pending and the next turn is
 * not released. A run that exceeds the hard limit still settles, because a
 * turn that never reports anything must not lock the composer forever.
 */
internal fun staleRunAction(
    idleForMs: Long,
    connectionAlive: Boolean,
    idleTimeoutMs: Long,
    hardLimitMs: Long,
): StaleRunAction = when {
    idleForMs < idleTimeoutMs -> StaleRunAction.None
    connectionAlive && idleForMs < hardLimitMs -> StaleRunAction.AwaitingServer
    else -> StaleRunAction.Failed
}
