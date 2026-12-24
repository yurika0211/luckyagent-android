package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.MemoryTraceNode
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.TrajectoryFilter

internal fun insightSnapshot(state: AppUiState): Map<String, Any> = when (state.destination) {
    AppDestination.Memory -> state.memoryPage()
    AppDestination.Trajectory -> state.trajectoryPage()
    else -> error("Unsupported insight page")
}

private fun AppUiState.trajectoryPage(): Map<String, Any> = buildMap {
    put("page", "trajectory")
    put("session", settings.sessionId)
    if (settings.sessionId.isBlank()) return@buildMap
    put("loading", trajectoryLoading)
    put("error", trajectoryError.orEmpty())
    put("filter", trajectoryFilter.name)
    put("query", trajectoryQuery)
    val trace = trajectory ?: return@buildMap
    if (!trace.sessionId.isNullOrBlank() && trace.sessionId != settings.sessionId) return@buildMap
    put("total", trace.totalCalls ?: trace.tools.size)
    put("success", trace.successes ?: trace.tools.count { it.success })
    put("failure", trace.failures ?: trace.tools.count { !it.success })
    trace.successRate?.let { put("rate", (it * 100).toInt()) }
    put("records", trace.tools.mapIndexedNotNull { index, item ->
        val key = traceRecordKey(item, index, trace.offset ?: 0)
        if (hiddenSessionCard(hiddenSessionCards, settings.sessionId, SessionCardKind.Trace, key)) null
        else mapOf(
            "key" to key, "name" to item.name, "ok" to item.success, "ms" to item.durationMs,
            "note" to item.annotation, "args" to item.arguments, "result" to item.result, "error" to item.error,
        )
    })
}

private fun MemoryTraceNode.snapshotNode() = mapOf(
    "id" to id, "ref" to ref, "category" to category, "tier" to tier, "score" to score,
    "direct" to directScore, "graph" to graphScore, "content" to contentPreview, "rank" to rank,
)

private fun AppUiState.memoryPage(): Map<String, Any> = buildMap {
    put("page", "memory")
    put("session", settings.sessionId)
    put("loading", memoryLoading)
    put("error", memoryError.orEmpty())
    put("query", memoryQuery)
    put("summary", memoryGraphSummary.orEmpty())
    put("total", memoryStats?.total?.toString() ?: "—")
    put("isolated", memoryGraphIsolated)
    put("nodes", memoryGraphNodes.map {
        mapOf(
            "id" to it.id, "title" to it.title, "category" to it.category, "tier" to it.tier,
            "tags" to it.tags, "degree" to it.degree, "importance" to it.importance,
            "path" to it.path, "resolved" to it.resolved,
        )
    })
    put("edges", memoryGraphEdges.map { listOf(it.source, it.target) })
    put("entries", memoryEntries.mapIndexedNotNull { index, item ->
        val key = memoryCardKey(item, index)
        if (hiddenSessionCard(hiddenSessionCards, settings.sessionId, SessionCardKind.Memory, key)) null
        else mapOf(
            "key" to key, "id" to item.id, "category" to item.category, "tier" to item.tier,
            "importance" to item.importance, "content" to item.content, "tags" to item.tags,
            "state" to item.stateKey?.let { "$it=${item.stateValue ?: "?"}" },
        )
    })
    put("traceQuery", memoryTraceQuery)
    put("traceDepth", memoryTraceDepth)
    put("tracing", memoryTraceLoading)
    put("traceError", memoryTraceError.orEmpty())
    put("live", memoryLiveTraces.map {
        mapOf("time" to it.receivedAt, "query" to it.trace.query, "count" to it.trace.results.size)
    })
    memoryTrace?.let { trace ->
        put("trace", mapOf(
            "query" to trace.query, "depth" to trace.graphDepth, "ms" to trace.durationMs,
            "seeds" to trace.seeds.map { it.snapshotNode() },
            "results" to trace.results.map { it.snapshotNode() },
            "hops" to trace.hops.map {
                mapOf("depth" to it.depth, "from" to it.fromId, "to" to it.toId,
                    "fromRef" to it.fromRef, "toRef" to it.toRef)
            },
        ))
    }
}

internal fun handleInsightAction(state: AppUiState, vm: AppViewModel, name: String, value: String) {
    val session = state.settings.sessionId
    when (state.destination) {
        AppDestination.Trajectory -> when (name) {
            "filter" -> TrajectoryFilter.entries.firstOrNull { it.name == value }?.let(vm::setTrajectoryFilter)
            "query" -> vm.updateTrajectoryQuery(value)
            "hide" -> state.trajectory?.let { trace ->
                if (session.isNotBlank() && trace.tools.indices.any {
                    traceRecordKey(trace.tools[it], it, trace.offset ?: 0) == value
                }) vm.hideSessionCard(session, SessionCardKind.Trace, value)
            }
            "chat" -> vm.navigate(AppDestination.Chat)
        }
        AppDestination.Memory -> when (name) {
            "recall" -> {
                vm.updateMemoryQuery(value)
                vm.refreshMemory()
            }
            "trace" -> if (!state.memoryTraceLoading) vm.runMemoryTrace(value)
            "depth" -> value.toIntOrNull()?.takeIf { it in 1..3 }?.let(vm::setMemoryTraceDepth)
            "isolated" -> value.toBooleanStrictOrNull()?.let(vm::setMemoryGraphIsolated)
            "clear" -> vm.selectMemoryTrace(null)
            "live" -> state.memoryLiveTraces.firstOrNull { it.receivedAt.toString() == value }
                ?.let { vm.selectMemoryTrace(it.trace) }
            "hide" -> if (session.isNotBlank() && state.memoryEntries.indices.any {
                memoryCardKey(state.memoryEntries[it], it) == value
            }) vm.hideSessionCard(session, SessionCardKind.Memory, value)
            "chat" -> vm.navigate(AppDestination.Chat)
        }
        else -> Unit
    }
}
