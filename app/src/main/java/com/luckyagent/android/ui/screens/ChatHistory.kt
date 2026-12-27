package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.cache.SessionCachePolicy
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.outboundStatusLabel
import com.luckyagent.android.ui.retrySourceForAssistant
import com.luckyagent.android.ui.util.TokenFormat
import com.luckyagent.android.ui.util.dateRows
import com.luckyagent.android.ui.util.messageDay
import com.luckyagent.android.ui.util.floatingDateLabel
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private val markdownPreview = Regex(
    """(?mi)^\s*(?:#{1,6}\s|[-*+]\s|\d+\.\s|>\s|~{3}|\x60{3}|\||\$\$)|!?\[[^\]]+\]\(|\*\*|__|\x60|<(?:div|img|svg|table|p|pre|blockquote|details)\b|\$[^\r\n$]+\$""",
)

private fun AppUiState.activeChatCard() = visibleWorkCard(
    focusedWorkCardId, focusedWorkCardBackground, tasks, backgroundTasks,
    settings.sessionId, dismissedWorkCardIds,
)

private fun AppUiState.showChatPanel() = settings.showSessionCard &&
    !hiddenSessionCard(hiddenSessionCards, settings.sessionId, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)

private fun AppUiState.chatPanelLinks(): Map<SessionCardKind, String> {
    val session = settings.sessionId
    return mapOf(
        SessionCardKind.Task to sessionNavigationTask(tasksForSession(tasks, session))?.id.orEmpty(),
        SessionCardKind.Background to sessionNavigationBackground(backgroundForSession(backgroundTasks, session))?.id.orEmpty(),
        SessionCardKind.Trace to "page",
        SessionCardKind.Memory to "page",
    )
}

// Start at the live tail, an older page boundary, or a selected search result.
// The full timeline remains in Kotlin while each snapshot stays bounded.
internal fun chatHistorySnapshot(
    state: AppUiState,
    timeline: List<ChatTimelineItem> = buildTimeline(state.bubbles),
    before: String? = null,
    anchor: String? = null,
): Map<String, Any> = buildMap {
    val position = anchor?.let { key -> timeline.indexOfFirst { it.key == key } } ?: -1
    val boundary = before?.let { key -> timeline.indexOfFirst { it.key == key } } ?: -1
    val end = when {
        position >= 0 -> position + 1
        boundary >= 0 -> boundary
        else -> timeline.size
    }
    val days = timeline.map { messageDay((it as? ChatTimelineItem.Message)?.bubble?.createdAt) }
    val dates = dateRows(timeline.map { it.key }, days).associate { it.beforeMessageId to it.label }
    val latest = state.bubbles.lastOrNull {
        it.role.equals("assistant", true) && !it.isIntermediate && it.content.isNotBlank()
    }
    val lastProcess = timeline.lastOrNull { it is ChatTimelineItem.Process } as? ChatTimelineItem.Process
    val owner = lastProcess?.takeIf { processOwnsTurn(it.steps, timeline) }
    val historical by lazy(LazyThreadSafetyMode.NONE) { historicalOpenUiBubbleIds(state.bubbles) }
    val rows = mutableListOf<Map<String, Any>>()
    var remaining = 96 * 1024
    for (index in end - 1 downTo 0) {
        if (rows.size >= 160 || remaining <= 0) break
        val item = timeline[index]
        val row = buildMap<String, Any> {
            put("key", item.key)
            days[index]?.let { put("day", floatingDateLabel(it)) }
            when (item) {
                is ChatTimelineItem.Process -> {
                    put("role", "process")
                    val ownsTurn = item === owner
                    val live = ownsTurn && state.isResponding
                    val summary = outerProcessLabel(
                        state.liveSummary, state.processNotice, state.isResponding, item === lastProcess, ownsTurn,
                    )
                    val tasks = collabTasksForTurn(item.steps, state.tasks, state.settings.sessionId)
                    put("body", processTimelineLabel(item.steps, live, summary, collabFoldLabel(tasks, state.isResponding)))
                    put("working", live)
                    currentRoundReasoning(item.steps, live)?.let {
                        // Only send the growing tail. The complete round is available in process detail.
                        val tail = it.content.takeLast(8192)
                        put("round", if (tail.first().isLowSurrogate()) tail.drop(1) else tail)
                    }
                }
                is ChatTimelineItem.Message -> {
                    val bubble = item.bubble
                    val content = bubble.content.take(24 * 1024)
                    val clipped = bubble.contentTruncated || content.length < bubble.content.length
                    dates[item.key]?.let { put("date", it) }
                    put("summary", messageRunSummary(bubble))
                    bubble.usage?.let { usage ->
                        put("usage", buildString {
                            appendLine("输入 ${TokenFormat.full(usage.inputTokens)}")
                            if (usage.cachedInputTokens > 0) appendLine("缓存 ${TokenFormat.full(usage.cachedInputTokens)}")
                            appendLine("输出 ${TokenFormat.full(usage.outputTokens)}")
                            append("总计 ${TokenFormat.full(usage.totalTokens)}")
                            usage.model?.takeIf(String::isNotBlank)?.let { append("\n${it.take(160)}") }
                        })
                    }
                    put("actions", bubble === latest && !bubble.streaming)
                    if ((bubble === latest || bubble.interrupted) && !bubble.streaming) {
                        put("retry", retrySourceForAssistant(state.bubbles, bubble.id) != null)
                    }
                    put("role", bubble.role)
                    put("id", bubble.id)
                    put("body", content)
                    put("full", clipped)
                    put("native", clipped)
                    put("markdown", content.contains(markdownPreview))
                    bubble.openUi?.takeIf { it.nodes.isNotEmpty() }?.let { tree ->
                        val title = tree.nodes.firstNotNullOfOrNull {
                            (it.props["title"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
                        }
                        put("openUi", title?.take(120) ?: "互动卡片")
                        // The full reader keeps the rest. Do not let a large tree displace the row.
                        var budget = 8 * 1024
                        val cards = tree.nodes.take(6).mapIndexedNotNull { i, node ->
                            if (budget <= 0) return@mapIndexedNotNull null
                            val card = state.chatRichNode(bubble, i, node, bubble.id in historical)
                            val cost = richDisplayUnits(card)
                            if (cost > budget) return@mapIndexedNotNull null
                            budget -= cost
                            card
                        }
                        if (cards.isNotEmpty()) {
                            put("cards", cards)
                            put("guard", java.util.UUID.randomUUID().toString())
                        }
                    }
                    if (bubble.attachments.isNotEmpty()) {
                        put("mediaCount", bubble.attachments.size)
                        put("media", bubble.attachments.take(8).mapIndexed { index, media ->
                            mapOf(
                                "kind" to attachmentKind(media.descriptor),
                                "name" to media.descriptor.fileName.orEmpty().take(120),
                                "thumbnail" to chatHistoryThumbnailId(bubble.id, index),
                            )
                        })
                    }
                    put("live", bubble.streaming)
                    put("interrupted", bubble.interrupted)
                    bubble.quote?.let { put("quote", it.content.take(300)) }
                    bubble.outboundStatus?.let { status ->
                        val label = outboundStatusLabel(status)
                        if (label.isNotBlank()) {
                            put("delivery", bubble.outboundError?.let { "$label · ${it.take(240)}" } ?: label)
                            if (status == com.luckyagent.android.ui.OutboundQueueStatus.Failed) {
                                bubble.outboundId?.let { put("failedId", it) }
                            }
                        }
                    }
                }
            }
        }
        val mediaCost = (row["media"] as? List<*>)?.size?.times(160) ?: 0
        val cost = row.values.sumOf { (it as? String)?.length ?: 0 } + mediaCost + richDisplayUnits(row["cards"])
        if (cost > remaining) break
        remaining -= cost
        rows.add(row)
    }
    put("rows", rows.asReversed())
    put("bubbleOpacity", state.settings.bubbleOpacity.coerceIn(0, 100))
    put("clipped", rows.size < end)
    put("olderKey", rows.lastOrNull()?.get("key") ?: "")
    put("newer", end < timeline.size)
    put("window", before.orEmpty())
    put("searchHit", anchor.orEmpty())
    put("more", state.historyHasMore)
    put("loading", state.historyLoading || state.historyRefreshing || state.historyLoadingMore)
    put("initial", state.historyLoading && timeline.isEmpty())
    put("refreshing", state.historyRefreshing)
    put("loadingMore", state.historyLoadingMore)
    put("responding", state.isResponding)
    put("cursor", state.readCursorMessageId.orEmpty())
    if (state.showingOfflineCache || state.activityLine == SessionCachePolicy.REFRESH_FAILED_LABEL) {
        put("notice", state.activityLine ?: SessionCachePolicy.OFFLINE_LABEL)
    }
    state.activeChatCard()?.let { card ->
        put("work", buildMap<String, Any> {
            put("id", card.id)
            put("kind", card.kind.name)
            put("title", card.title.take(200))
            put("status", if (card.loading) "读取中" else workCardStatusLabel(card.status))
            put("cancel", !card.loading && workCardCanCancel(card))
            put("result", !card.loading && card.terminal && !card.sessionId.isNullOrBlank())
            if (!card.loading && card.kind == WorkCardKind.Task) {
                state.tasks.firstOrNull { it.id == card.id }?.let { put("progress", it.progress.coerceIn(0.0, 1.0)) }
            }
        })
    }
    if (state.showChatPanel()) {
        put("panel", state.chatPanelLinks().map { (kind, id) ->
            mapOf(
                "kind" to kind.name, "id" to id,
                "hidden" to hiddenSessionCard(state.hiddenSessionCards, state.settings.sessionId, kind, id),
            )
        })
        if (state.tasksError != null || state.backgroundError != null) put("panelError", "部分任务状态读取失败")
    }
}

internal fun handleHistoryAction(state: AppUiState, vm: AppViewModel, name: String, value: String) {
    if (state.destination != AppDestination.Chat) return
    val session = state.settings.sessionId
    when (name) {
        "historyRefresh" -> if (!state.historyRefreshing) vm.loadHistory(reset = true)
        "historyMore" -> if (state.historyHasMore && !state.historyLoadingMore) vm.loadMoreHistory()
        "historyRead" -> if (session.isNotBlank() && value.isNotBlank() &&
            state.readCursorMessageId != value && buildTimeline(state.bubbles).lastOrNull()?.key == value
        ) vm.saveReadCursor(session, value)
        "historyQuote" -> state.bubbles.singleOrNull { it.id == value && !it.streaming }?.let(vm::quoteMessage)
        "historyHidePanel" -> if (state.showChatPanel()) {
            vm.hideSessionCard(session, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)
        }
        else -> when {
            name.startsWith("historyWork") -> {
                val card = state.activeChatCard() ?: return
                if (card.id != value || !name.endsWith(":${card.kind.name}")) return
                when (name.substringBefore(':')) {
                    "historyWorkClose" -> vm.dismissWorkCard(card.id)
                    "historyWorkCancel" -> if (!card.loading && workCardCanCancel(card)) vm.cancelWorkCard(card.id)
                    "historyWorkResult" -> if (!card.loading && card.terminal && !card.sessionId.isNullOrBlank()) {
                        vm.openSession(card.sessionId)
                        vm.dismissWorkCard(card.id)
                    }
                    "historyWorkDetail" -> if (card.kind == WorkCardKind.Background) {
                        vm.selectBackgroundTask(card.id)
                        vm.navigate(AppDestination.Background)
                    } else {
                        vm.selectTask(card.id)
                        vm.navigate(AppDestination.Tasks)
                    }
                }
            }
            name.startsWith("historyLink") && state.showChatPanel() -> {
                val kind = state.chatPanelLinks().entries.singleOrNull {
                    it.key.name == name.substringAfter(':') && it.value == value
                }?.key ?: return
                when (name.substringBefore(':')) {
                    "historyLinkHide" -> if (value.isNotBlank()) vm.hideSessionCard(session, kind, value)
                    "historyLinkOpen" -> when (kind) {
                        SessionCardKind.Task -> {
                            if (value.isNotBlank()) vm.selectTask(value)
                            vm.navigate(AppDestination.Tasks)
                        }
                        SessionCardKind.Background -> {
                            if (value.isNotBlank()) vm.selectBackgroundTask(value)
                            vm.navigate(AppDestination.Background)
                        }
                        SessionCardKind.Trace -> vm.navigate(AppDestination.Trajectory)
                        SessionCardKind.Memory -> vm.navigate(AppDestination.Memory)
                        SessionCardKind.Panel -> Unit
                    }
                }
            }
        }
    }
}
