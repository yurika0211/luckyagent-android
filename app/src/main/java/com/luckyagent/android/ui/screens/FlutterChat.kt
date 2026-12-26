package com.luckyagent.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.recapLabel
import com.luckyagent.android.ui.retrySourceForAssistant
import com.luckyagent.android.ui.sameTaskConnection
import com.luckyagent.android.ui.util.TokenFormat
import kotlinx.coroutines.delay

internal class ChatTrial(private val context: Context) {
    private val prefs = context.getSharedPreferences("m1_flutter", Context.MODE_PRIVATE)
    var enabled by mutableStateOf(BuildConfig.FLUTTER_TASK_DETAIL && prefs.getBoolean("chat", false))
        private set

    fun switch(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("chat", value).apply()
    }

    fun fallback() {
        switch(false)
        Toast.makeText(context, "聊天已切回原版", Toast.LENGTH_SHORT).show()
    }
}

internal fun AppUiState.matchesChat(start: AppUiState) =
    destination == AppDestination.Chat && taskConnection == start.taskConnection &&
        settings.sessionId == start.settings.sessionId && settings.sameTaskConnection(start.settings) &&
        settings.wsUrl == start.settings.wsUrl &&
        settings.standaloneApiBase == start.settings.standaloneApiBase &&
        settings.standaloneApiKey == start.settings.standaloneApiKey

/** One sequence per engine, shared by edits and sends. Equal text is never a deduplication key. */
internal class ChatInput {
    var accepted by mutableIntStateOf(0)
        private set

    fun accept(payload: String): String? {
        val separator = payload.indexOf('\n')
        if (separator < 1) return null
        val sequence = payload.substring(0, separator).toIntOrNull() ?: return null
        if (sequence <= accepted) return null
        accepted = sequence
        return payload.substring(separator + 1)
    }
}

internal fun AppUiState.currentChatRecap(): String? =
    sessionRecap?.takeIf { it.sessionId == settings.sessionId && it.endpoint == settings.apiBase }
        ?.text?.takeIf { it.isNotBlank() && !isResponding }

internal fun AppUiState.flutterRecap(collapsed: Boolean, page: Int): Map<String, Any> {
    val text = currentChatRecap() ?: return emptyMap()
    // Keep long recaps readable without growing the method channel payload.
    val content = if (collapsed) emptyMap() else chatDetailText(text, page)
    return content + mapOf(
        "label" to recapLabel(text),
        "collapsed" to collapsed,
        "opacity" to settings.recapOpacity.coerceIn(0, 100),
    )
}

@Composable
internal fun FlutterChat(
    state: AppUiState,
    vm: AppViewModel,
    trial: ChatTrial,
    visible: Boolean,
    recording: FlutterChatRecording?,
    captureHint: String?,
    voiceLocked: Boolean,
    voicePhase: String,
    voiceLockProgress: Float,
    recapCollapsed: Boolean,
    onToggleRecap: () -> Unit,
    chrome: FlutterChatChrome,
    timeline: List<ChatTimelineItem>,
    onCapture: (String) -> Unit,
    onGesture: (String, String) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    key(state.taskConnection, state.settings.sessionId, state.settings.wsUrl,
        state.settings.standaloneApiBase, state.settings.standaloneApiKey) {
        val input = remember { ChatInput() }
        val approvals = rememberFlutterApprovalActions(state, vm, trial)
        var dialog by remember { mutableStateOf<Pair<String, String>?>(null) }
        var showContext by remember { mutableStateOf(false) }
        var showModels by remember { mutableStateOf(false) }
        var historyPages by remember { mutableStateOf<List<String>>(emptyList()) }
        var fullMessage by remember { mutableStateOf<String?>(null) }
        var processKey by remember { mutableStateOf<String?>(null) }
        var stepId by remember { mutableStateOf<String?>(null) }
        var stepField by remember { mutableStateOf("body") }
        var detailPage by remember { mutableIntStateOf(0) }
        var processListPage by remember { mutableIntStateOf(0) }
        val richMedia = rememberFlutterRichMessage(state, vm, trial.enabled && visible)
        dialog?.let { (name, id) ->
            val bubble = state.bubbles.singleOrNull { it.id == id }
            if (bubble == null) {
                LaunchedEffect(id) { dialog = null }
            } else {
                MessageDialogs(bubble, name == "historyInfo", name == "historyDelete", { target ->
                    if (trial.enabled && vm.chatCurrent(state)) vm.deleteBubble(target)
                }) { dialog = null }
            }
        }
        if (showContext) {
            ContextInspectSheet(state, onDismiss = { showContext = false }, onRetry = vm::refreshContextInspect)
        }
        val usage = state.contextInspect?.usage
        val searching = chrome.search.isNotEmpty()
        val history = remember(
            state.bubbles, state.tasks, state.backgroundTasks, state.focusedWorkCardId, state.focusedWorkCardBackground,
            state.dismissedWorkCardIds, state.settings.showSessionCard, state.hiddenSessionCards,
            state.historyHasMore, state.historyLoading, state.historyRefreshing, state.historyLoadingMore,
            state.isResponding, state.readCursorMessageId, state.showingOfflineCache, state.activityLine,
            state.liveSummary, state.processNotice, state.settings.bubbleOpacity,
            state.openUiSelection, state.openUiInFlightTreeIds, state.socketState,
            timeline, historyPages, chrome.search["key"], searching,
        ) {
            chatHistorySnapshot(state, timeline, historyPages.lastOrNull(), chrome.search["key"] as? String) +
                ("searching" to searching)
        }
        val flow = remember(timeline, processKey) {
            timeline.filterIsInstance<ChatTimelineItem.Process>().singleOrNull { it.key == processKey }
        }
        val banner = state.proactiveBanners.firstOrNull()
        var recapPage by remember(state.sessionRecap, recapCollapsed) { mutableIntStateOf(0) }
        val recap = remember(state.sessionRecap, state.isResponding, state.settings.recapOpacity, recapCollapsed, recapPage) {
            state.flutterRecap(recapCollapsed, recapPage)
        }
        val thumbnails = flutterChatThumbnails(state, state.flutterMediaHeaders())
        val snapshot = mapOf(
            "page" to "chat",
            "chrome" to state.chatChromeSnapshot(chrome),
            "banner" to banner?.let { mapOf(
                "id" to it.recommendationId, "title" to it.safeTitle.take(200), "summary" to it.safeSummary.take(1200),
            ) }.orEmpty(),
            "recap" to recap,
            "models" to if (showModels) state.flutterModels() else emptyMap(),
            "composerStatus" to state.flutterComposerStatus(),
            "process" to (flow?.let { flutterProcessDetail(state, it, stepId, stepField, detailPage, processListPage) }.orEmpty()),
            "fullMessage" to (fullMessage?.let { chatMessageDetail(state, it, detailPage) }.orEmpty()),
            "composerOpacity" to state.settings.composerOpacity,
            "contextVisible" to showsContextRing(state.settings.connectionMode, state.socketState),
            "contextLabel" to (usage?.let { TokenFormat.compact(it.totalTokens) } ?: "—"),
            "contextRatio" to (usage?.ratio ?: 0.0),
            "contextError" to (state.contextInspectError != null),
            "contextLoading" to (state.contextInspectLoading && usage == null),
            "history" to history,
            "richPreview" to richMedia.snapshot,
            "approvals" to approvals.rows,
            "approvalsError" to (state.approvalsError != null),
            "text" to state.composer,
            "ack" to input.accepted,
            "run" to vm.chatRunToken(),
            "standalone" to (state.settings.connectionMode == "standalone"),
            "tokens" to state.standaloneTokens,
            "notice" to state.standaloneNotice.orEmpty(),
            "quoteId" to state.pendingQuote?.messageId.orEmpty(),
            "quote" to state.pendingQuote?.content.orEmpty().take(300),
            "media" to state.pendingMedia.map { it.flutterSnapshot() },
            "thumbnails" to thumbnails,
            "mediaBatch" to state.pendingMedia.flutterBatchId(),
            "recording" to recording?.snapshot().orEmpty(),
            "voiceLocked" to voiceLocked,
            "lockHint" to (state.settings.voiceLockHintShown < 3),
            "pauseHint" to !state.settings.voicePauseHintSeen,
            "voicePhase" to voicePhase,
            "voiceLockProgress" to voiceLockProgress,
            "captureHint" to captureHint.orEmpty(),
            "sessionCard" to state.settings.showSessionCard,
            "luckyAvailable" to showsLuckyComposer(state.settings.connectionMode, state.socketState),
            "busy" to (state.isResponding || state.bubbles.any { it.streaming }),
            "queued" to state.outboundQueue.count { it.status == OutboundQueueStatus.Queued },
            "activity" to activityStatusLine(state.activityLine).orEmpty(),
        )
        LaunchedEffect(state.composer, state.pendingQuote, state.pendingMedia) {
            delay(400)
            if (vm.chatCurrent(state)) vm.persistComposerDraft()
        }
        FlutterTaskHost(
            snapshot = snapshot,
            modifier = modifier,
            onFallback = trial::fallback,
            onOpenResult = {},
            onAction = action@{ name, value ->
                val current = vm.ui.value
                if (!trial.enabled || !vm.chatCurrent(state)) return@action
                when (name.substringBefore(':')) {
                    "topSessions", "topNavigation", "topNew", "topSettings", "topCanvas", "topConnect", "topBrowser",
                    "searchOpen", "searchClose", "searchQuery", "searchTab", "searchStep", "searchRetry" ->
                        if (visible) chrome.onAction(name, value)
                    "bannerOpen", "bannerDismiss" -> if (visible && banner != null &&
                        banner.recommendationId == value && current.proactiveBanners.firstOrNull() == banner
                    ) {
                        if (name == "bannerOpen") vm.openProactiveBanner(banner)
                        else vm.dismissProactiveBanner(banner)
                    }
                    "modelOpen" -> if (visible) {
                        showModels = true
                        vm.loadModels()
                        vm.loadModelEffort()
                    }
                    "modelDismiss" -> showModels = false
                    "modelRetry" -> if (visible && showModels) vm.loadModels(force = true)
                    "effortRetry" -> if (visible && showModels) vm.loadModelEffort(force = true)
                    "modelSelect" -> if (visible && showModels) current.selectFlutterModel(vm, value)
                    "effortSelect" -> if (visible && showModels && !current.modelEffortSaving &&
                        current.modelEffort?.supported == true && value in current.modelEffort.options
                    ) vm.setModelEffort(value)
                    "queueRetry", "queueRestore", "queueRemove", "luckyCommand", "luckyRetry" ->
                        if (visible) current.handleFlutterComposerAction(vm, name, value)
                    "recapToggle", "recapPage" -> if (visible && recap.isNotEmpty() &&
                        current.currentChatRecap() == state.currentChatRecap()
                    ) {
                        if (name == "recapToggle") onToggleRecap()
                        else value.toIntOrNull()?.takeIf { it in 0 until (recap["pages"] as? Int ?: 0) }
                            ?.let { recapPage = it }
                    }
                    "historyRetryLoad" -> if (visible && !searching && current.historyLoading && current.bubbles.isEmpty()) {
                        vm.loadHistory(forceSync = true)
                    }
                    "historyOlder" -> if (visible && !searching &&
                        history["clipped"] == true && value.isNotBlank() && value == history["olderKey"]
                    ) historyPages = historyPages + value
                    "historyNewer" -> if (visible && !searching) historyPages = historyPages.dropLast(1)
                    "historyMore" -> if (visible && !searching) handleHistoryAction(current, vm, name, value)
                    "historyTail", "historyRefresh" -> if (visible && !searching) {
                        historyPages = emptyList()
                        if (name == "historyRefresh") handleHistoryAction(current, vm, name, value)
                    }
                    "historyFull" -> if (visible && current.bubbles.any { it.id == value }) {
                        processKey = null
                        fullMessage = value
                        detailPage = 0
                    }
                    "historyProcess" -> if (visible && timeline.any { it is ChatTimelineItem.Process && it.key == value }) {
                        fullMessage = null
                        processKey = value
                        stepId = null
                        stepField = "body"
                        detailPage = 0
                        processListPage = 0
                    }
                    "processStep" -> if (visible && flow?.steps?.any { it.id == value } == true) {
                        stepId = value
                        stepField = "body"
                        detailPage = 0
                    }
                    "processList" -> if (visible) stepId = null
                    "processListPage" -> if (visible && processKey != null && stepId == null) {
                        value.toIntOrNull()?.takeIf { it >= 0 }?.let { processListPage = it }
                    }
                    "processField" -> if (visible && stepId != null && value in listOf("body", "args", "result")) {
                        stepField = value
                        detailPage = 0
                    }
                    "processTask" -> if (visible && flow != null &&
                        collabTasksForTurn(flow.steps, current.tasks, current.settings.sessionId).any { it.id == value }
                    ) {
                        vm.focusWorkCard(value, background = false)
                        vm.selectTask(value)
                        vm.navigate(AppDestination.Tasks)
                    }
                    "detailPage" -> if (visible && (fullMessage != null || stepId != null)) {
                        value.toIntOrNull()?.takeIf { it >= 0 }?.let { detailPage = it }
                    }
                    "detailLoad" -> if (visible && value == (fullMessage ?: stepId)) {
                        current.bubbles.singleOrNull { it.id == value }?.let(vm::expandTruncatedMessage)
                    }
                    "detailDismiss" -> {
                        processKey = null
                        fullMessage = null
                        stepId = null
                        detailPage = 0
                    }
                    "approval", "approvalDetails", "approvalSecure", "approvalRetry" ->
                        if (visible && current.settings.connectionMode != "standalone") approvals.handle(name, value)
                    "edit", "send", "sendMedia" -> {
                        val text = input.accept(value) ?: return@action
                        vm.updateComposer(text)
                        if (visible && recording == null && !current.commandExecuting &&
                            !current.composerExpanding && current.acceptsFlutterSend(name)
                        ) {
                            vm.sendComposer()
                            vm.persistComposerDraft()
                        }
                    }
                    "stop" -> if (value == vm.chatRunToken() &&
                        (current.isResponding || current.bubbles.any { it.streaming })
                    ) {
                        if (current.settings.connectionMode == "standalone") vm.stopStandaloneChat()
                        else vm.cancelRun()
                    }
                    "compact" -> if (current.settings.connectionMode == "standalone" && !current.isResponding) {
                        vm.compactStandalone()
                    }
                    "clearQuote" -> if (value == current.pendingQuote?.messageId) vm.clearQuote()
                    "camera", "photos", "files", "voice" -> if (visible && recording == null &&
                        current.settings.connectionMode != "standalone") onCapture(name)
                    "voicePause", "voiceSend", "voiceCancel" -> if (visible && value == recording?.id?.toString()) {
                        onCapture(name)
                    }
                    "voiceHold", "voiceRelease", "voiceHoldCancel" -> if (visible &&
                        current.settings.connectionMode != "standalone"
                    ) onGesture(name, value)
                    "mediaRemove", "mediaRetry" -> {
                        val item = current.pendingMedia.singleOrNull { it.id == value } ?: return@action
                        when (name) {
                            "mediaRemove" -> vm.removePendingMedia(item.id)
                            "mediaRetry" -> if (item.error != null) vm.retryPendingMedia(context.contentResolver, item.id)
                        }
                    }
                    "mediaOriginal" -> if (value.isNotEmpty() && value == current.pendingMedia.flutterBatchId()) {
                        vm.setSendOriginalImage(context.contentResolver, current.pendingMedia.none { it.sendOriginal })
                    }
                    "inlineChoice", "inlineNode", "inlineCitation" -> if (visible) {
                        val parts = name.split(':')
                        val index = parts.getOrNull(2)?.toIntOrNull() ?: return@action
                        val node = current.validInlineNode(history, state, value, parts[1], index, parts.first()) ?: return@action
                        when (parts.first()) {
                            "inlineNode" -> richMedia.handle("inlineNode:$index", value)
                            "inlineCitation" -> node.chatCitationUrl()?.let { runCatching { uriHandler.openUri(it) } }
                            "inlineChoice" -> {
                                val choiceIndex = parts.getOrNull(3)?.toIntOrNull() ?: return@action
                                val choice = node.richChoices().getOrNull(choiceIndex) ?: return@action
                                val tree = current.bubbles.single { it.id == value }.openUi ?: return@action
                                vm.sendOpenUiAction(tree.treeId, node.id, choice.id, choice.label)
                            }
                        }
                    }
                    "historyMedia", "mediaPreview", "richClose", "richOriginal", "richBlock",
                    "richNode", "richCitation", "richLink", "richLoadFull", "richChoice", "richAttachment", "richDownload",
                    "richCancelDownload", "richOpenFile", "richBundleZip" -> richMedia.handle(name, value)
                    "sessionCard" -> if (value == current.settings.showSessionCard.toString()) {
                        vm.updateSettings { it.copy(showSessionCard = !it.showSessionCard) }
                    }
                    "expandDraft" -> if (current.composer.isNotBlank()) vm.expandComposer()
                    "startLucky" -> if (showsLuckyComposer(current.settings.connectionMode, current.socketState) &&
                        !current.luckyActive) vm.runLuckyCommand("/lucky on")
                    "context" -> {
                        vm.refreshContextInspect()
                        showContext = true
                    }
                    "historyInfo", "historyDelete", "historySpeak", "historyRetry", "historyContinue" -> {
                        if (!visible) return@action
                        val bubble = current.bubbles.singleOrNull { it.id == value && !it.streaming } ?: return@action
                        when (name) {
                            "historySpeak" -> onSpeak(bubble.content)
                            "historyRetry", "historyContinue" -> if (bubble.role.equals("assistant", true) &&
                                (name != "historyContinue" || bubble.interrupted && bubble.content.isNotBlank()) &&
                                retrySourceForAssistant(current.bubbles, value) != null
                            ) {
                                if (current.composer.isNotEmpty() || current.pendingQuote != null ||
                                    current.pendingMedia.isNotEmpty() || current.isResponding || recording != null ||
                                    current.commandExecuting || current.composerExpanding ||
                                    current.bubbles.any { it.streaming }
                                ) {
                                    Toast.makeText(context, "请先处理草稿或等待回复结束", Toast.LENGTH_SHORT).show()
                                } else {
                                    if (name == "historyContinue") vm.retryAssistantResponseFromPartial(value)
                                    else vm.retryAssistantResponse(value)
                                }
                            }
                            else -> dialog = name to value
                        }
                    }
                    "native" -> trial.switch(false)
                    "historyCopy" -> current.bubbles.singleOrNull { it.id == value }?.let {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("消息", vm.copyBubbleText(it)))
                        vm.notifyCopied()
                    }
                    else -> if (name != "historyRead" || visible) handleHistoryAction(current, vm, name, value)
                }
            },
        )
    }
}
