package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.ModelRef
import com.luckyagent.android.data.api.modelKindLabel
import com.luckyagent.android.data.api.modelSheetSections
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.util.composerDownloadCaption
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.util.HoldTalkGesture
import com.luckyagent.android.ui.util.HoldTalkPhase
import com.luckyagent.android.ui.util.holdTalkLockProgress
import com.luckyagent.android.ui.util.holdTalkPhase
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add

internal data class FlutterChatChrome(
    val showSessions: Boolean,
    val showNavigation: Boolean,
    val search: Map<String, Any>,
    val onAction: (String, String) -> Unit,
)

private fun ModelRef.flutterKey() = buildJsonArray {
    add(kind)
    add(provider.orEmpty())
    add(id)
}.toString()

internal fun AppUiState.chatChromeSnapshot(chrome: FlutterChatChrome): Map<String, Any> {
    val model = activeModels["chat"] ?: models.firstOrNull { it.kind.equals("chat", true) && it.current }
    return mapOf(
        "sessions" to chrome.showSessions,
        "navigation" to chrome.showNavigation,
        "connect" to (chatTopBarLead(settings.connectionMode, socketState) == ChatTopBarLead.Connect),
        "setup" to settings.apiBase.isBlank(),
        "status" to socketStateLabel(socketState),
        "model" to (model?.displayName?.takeIf(String::isNotBlank) ?: model?.id ?: "模型"),
        "switching" to (modelSwitchingKey != null),
        "opacity" to settings.chromeOpacity,
        "wallpaper" to settings.chatBackgroundFile.isNotBlank(),
        "search" to chrome.search,
    )
}

internal fun AppUiState.flutterModels(): Map<String, Any> = mapOf(
    "loading" to modelsLoading,
    "error" to (modelsError != null),
    "switching" to (modelSwitchingKey != null),
    "sections" to modelSheetSections(models).map { (kind, choices) ->
        val active = activeModels[kind] ?: choices.firstOrNull { it.current }
        mapOf(
            "label" to modelKindLabel(kind),
            "chat" to (kind == "chat"),
            "models" to choices.map { model ->
                mapOf(
                    "key" to model.flutterKey(),
                    "label" to (model.displayName?.takeIf(String::isNotBlank) ?: model.id),
                    "icon" to (model.provider ?: model.id).trim().firstOrNull()?.uppercase().orEmpty(),
                    "vision" to (model.capabilities?.toString()?.let { capabilities ->
                        listOf("vision", "image", "multimodal").any { capabilities.contains(it, true) }
                    } == true),
                    "selected" to (active?.flutterKey() == model.flutterKey()),
                    "switching" to (modelSwitchingKey == "$kind|${model.id}"),
                )
            },
        )
    },
    "effortAvailable" to (modelEffort != null),
    "effort" to modelEffort?.effort.orEmpty(),
    "effortSupported" to (modelEffort?.supported == true),
    "effortOptions" to modelEffort?.options.orEmpty().filter(String::isNotBlank),
    "effortLoading" to modelEffortLoading,
    "effortSaving" to modelEffortSaving,
    "effortError" to (modelEffortError != null),
)

internal fun AppUiState.selectFlutterModel(vm: AppViewModel, token: String): Boolean {
    if (modelSwitchingKey != null) return false
    val model = models.singleOrNull { it.flutterKey() == token } ?: return false
    vm.switchModel(model)
    return true
}

internal fun AppUiState.flutterComposerStatus(): Map<String, Any> {
    val failed = luckyPending.filter { it.error != null }
    val waiting = luckyPending.count { it.error == null }
    val activity = composerActivityLabel(isResponding, commandExecuting, bubbles.any { it.streaming })
    val download = attachmentDownload.takeIf { it.phase == AttachmentDownloadPhase.Running }
    val notice = attachmentNotice?.takeIf { it.isComplete || it.isError }
    return mapOf(
        "failed" to outboundQueue.filter { it.status == OutboundQueueStatus.Failed }.take(80).map {
            mapOf("id" to it.id, "label" to it.preview.take(160))
        },
        "collecting" to luckyActive,
        "collectLabel" to when {
            failed.isNotEmpty() -> "${failed.size} 段没送进"
            waiting > 0 -> "${luckyCollectingLabel(luckySegments)} · $waiting 段发送中"
            luckyActive -> luckyCollectingLabel(luckySegments)
            else -> ""
        },
        "collectFailed" to failed.firstOrNull()?.id.orEmpty(),
        "luckyActions" to if (luckyActive) luckyComposerActions(true).map { (command, label) ->
            mapOf("command" to command, "label" to label)
        } else emptyList(),
        "expand" to composerExpanding,
        "expandError" to composerExpandError.orEmpty().take(280),
        "executing" to commandExecuting,
        "activity" to activity.name,
        "activityFailed" to activityStatusFailed(activityLine),
        "download" to (download?.let {
            mapOf("percent" to (it.percent ?: -1), "label" to composerDownloadCaption(it).orEmpty())
        }.orEmpty()),
        "notice" to notice?.text.orEmpty().take(280),
        "noticeError" to (notice?.isError == true),
    )
}

internal fun AppUiState.handleFlutterComposerAction(vm: AppViewModel, name: String, value: String) {
    when (name) {
        "queueRetry", "queueRestore", "queueRemove" -> {
            val item = outboundQueue.singleOrNull { it.id == value && it.status == OutboundQueueStatus.Failed } ?: return
            when (name) {
                "queueRetry" -> vm.retryOutboundMessage(item.id)
                "queueRestore" -> vm.restoreQueuedOutboundMessage(item.id)
                "queueRemove" -> vm.removeQueuedOutboundMessage(item.id)
            }
        }
        "luckyCommand" -> if (showsLuckyComposer(settings.connectionMode, socketState) && luckyActive &&
            luckyComposerActions(true).any { it.first == value }
        ) vm.runLuckyCommand(value)
        "luckyRetry" -> luckyPending.singleOrNull { it.id == value && it.error != null }?.let {
            vm.retryLuckySegment(it.id)
        }
    }
}

internal data class FlutterVoiceGesture(val phase: HoldTalkPhase, val progress: Float) {
    companion object {
        fun from(value: String): FlutterVoiceGesture? {
            val (dx, dy) = value.split(',', limit = 2).map { it.toFloatOrNull()?.takeIf(Float::isFinite) }
                .takeIf { it.size == 2 } ?: return null
            if (dx == null || dy == null) return null
            val phase = holdTalkPhase(HoldTalkGesture(dx, dy, 18f, 72f, 96f), locked = false)
            return FlutterVoiceGesture(if (phase == HoldTalkPhase.Idle) HoldTalkPhase.Holding else phase,
                holdTalkLockProgress(dy, 96f))
        }
    }
}

private const val DetailPageSize = 12 * 1024

/** Text is sliced on the host to keep a single channel update bounded. */
internal fun chatDetailText(body: String, requested: Int): Map<String, Any> {
    val ranges = mutableListOf<IntRange>()
    var offset = 0
    while (offset < body.length) {
        var end = (offset + DetailPageSize).coerceAtMost(body.length)
        if (end < body.length && body[end - 1].isHighSurrogate() && body[end].isLowSurrogate()) end--
        ranges += offset until end
        offset = end
    }
    val page = requested.coerceIn(0, ranges.lastIndex.coerceAtLeast(0))
    return mapOf("body" to (ranges.getOrNull(page)?.let(body::substring) ?: ""), "page" to page, "pages" to ranges.size)
}

private fun ChatBubble.detailBody(): String =
    searchText?.takeIf { outboundId == null && it.length > content.length && it.startsWith(content.substringBefore("\n...[truncated]")) }
        ?: content

internal fun chatMessageDetail(state: AppUiState, id: String, page: Int): Map<String, Any> {
    val row = state.bubbles.singleOrNull { it.id == id } ?: return emptyMap()
    val body = row.detailBody()
    return chatDetailText(body, page) + mapOf(
        "id" to id,
        "truncated" to (row.contentTruncated && body == row.content),
        "loading" to (row.historyIndex >= 0 && row.historyIndex == state.expandingHistoryIndex),
        "status" to state.activityLine.orEmpty().take(280),
    )
}

internal fun flutterProcessDetail(
    state: AppUiState,
    flow: ChatTimelineItem.Process,
    selectedStep: String?,
    field: String,
    page: Int,
    requestedListPage: Int,
): Map<String, Any> {
    val tasks = collabTasksForTurn(flow.steps, state.tasks, state.settings.sessionId)
    val pageSize = 24
    val listPages = (tasks.size + flow.steps.size + pageSize - 1) / pageSize
    val listPage = requestedListPage.coerceIn(0, (listPages - 1).coerceAtLeast(0))
    val first = listPage * pageSize
    val last = first + pageSize
    val visibleTasks = tasks.subList(first.coerceAtMost(tasks.size), last.coerceAtMost(tasks.size))
    val visibleSteps = flow.steps.subList(
        (first - tasks.size).coerceIn(0, flow.steps.size),
        (last - tasks.size).coerceIn(0, flow.steps.size),
    )
    val row = selectedStep?.let { id -> flow.steps.singleOrNull { it.id == id } }
    val detail = row?.let {
        val body = when (field) {
            "args" -> it.toolArgs.orEmpty()
            "result" -> it.toolOutput ?: it.detailBody()
            else -> it.detailBody()
        }
        chatDetailText(body, page) + mapOf(
            "id" to it.id, "field" to field,
            "truncated" to it.contentTruncated,
            "loading" to (it.historyIndex >= 0 && it.historyIndex == state.expandingHistoryIndex),
            "media" to (it.attachments.isNotEmpty() || it.openUi != null),
            "args" to !it.toolArgs.isNullOrBlank(),
            "result" to (it.role == "tool"),
        )
    }.orEmpty()
    return mapOf(
        "key" to flow.key,
        "title" to (collabFoldLabel(tasks, state.isResponding) ?: "处理过程 · ${flow.steps.size} 步"),
        "listPage" to listPage,
        "listPages" to listPages,
        "tasks" to visibleTasks.map {
            mapOf("id" to it.id, "title" to it.description.ifBlank { it.id }.take(200),
                "status" to it.status, "tree" to "${it.mode} · ${it.completedChildren}/${it.childCount}")
        },
        "steps" to visibleSteps.map {
            mapOf(
                "id" to it.id,
                "title" to (it.toolName ?: when (it.role) {
                    "compact" -> "压缩进度"
                    "reasoning" -> if ((it.reasoningRound ?: 0) > 1) "第 ${it.reasoningRound} 轮思考" else "思考"
                    "tool" -> "工具调用"
                    else -> "处理信息"
                }).take(200),
                "state" to when {
                    it.role != "tool" -> ""
                    it.toolSuccess == false -> "失败"
                    it.toolDone -> "完成"
                    else -> "运行中"
                },
            )
        },
        "detail" to detail,
    )
}
