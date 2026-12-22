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
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.OutboundQueueStatus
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

internal fun AppUiState.supportsFlutterChat() =
    !luckyActive && luckyPending.isEmpty() && !composerExpanding && composerExpandError == null &&
        !commandExecuting && outboundQueue.none { it.status == OutboundQueueStatus.Failed }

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

@Composable
internal fun FlutterChat(
    state: AppUiState,
    vm: AppViewModel,
    trial: ChatTrial,
    visible: Boolean,
    recording: FlutterChatRecording?,
    captureHint: String?,
    onCapture: (String) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    key(state.taskConnection, state.settings.sessionId, state.settings.wsUrl,
        state.settings.standaloneApiBase, state.settings.standaloneApiKey) {
        val input = remember { ChatInput() }
        val approvals = rememberFlutterApprovalActions(state, vm, trial)
        var dialog by remember { mutableStateOf<Pair<String, String>?>(null) }
        var showContext by remember { mutableStateOf(false) }
        var mediaPreview by remember { mutableStateOf<Pair<String, String>?>(null) }
        mediaPreview?.let { (kind, id) ->
            FlutterChatMediaViewer(state, vm, kind, id) { mediaPreview = null }
        }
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
        val history = remember(
            state.bubbles, state.tasks, state.backgroundTasks, state.focusedWorkCardId, state.focusedWorkCardBackground,
            state.dismissedWorkCardIds, state.settings.showSessionCard, state.hiddenSessionCards,
            state.historyHasMore, state.historyLoading, state.historyRefreshing, state.historyLoadingMore,
            state.isResponding, state.readCursorMessageId, state.showingOfflineCache, state.activityLine,
        ) { chatHistorySnapshot(state) }
        val thumbnails = flutterChatThumbnails(state, state.flutterMediaHeaders())
        val snapshot = mapOf(
            "page" to "chat",
            "composerOpacity" to state.settings.composerOpacity,
            "contextVisible" to showsContextRing(state.settings.connectionMode, state.socketState),
            "contextLabel" to (usage?.let { TokenFormat.compact(it.totalTokens) } ?: "—"),
            "contextRatio" to (usage?.ratio ?: 0.0),
            "contextError" to (state.contextInspectError != null),
            "contextLoading" to (state.contextInspectLoading && usage == null),
            "history" to history,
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
                    "approval", "approvalDetails", "approvalSecure", "approvalRetry" ->
                        if (visible && current.settings.connectionMode != "standalone") approvals.handle(name, value)
                    "edit", "send", "sendMedia" -> {
                        val text = input.accept(value) ?: return@action
                        vm.updateComposer(text)
                        if (recording == null && current.supportsFlutterChat() && current.acceptsFlutterSend(name)) {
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
                    "mediaRemove", "mediaRetry", "mediaPreview" -> {
                        val item = current.pendingMedia.singleOrNull { it.id == value } ?: return@action
                        when (name) {
                            "mediaRemove" -> vm.removePendingMedia(item.id)
                            "mediaRetry" -> if (item.error != null) vm.retryPendingMedia(context.contentResolver, item.id)
                            else -> if (item.mimeType.startsWith("image/")) mediaPreview = name to item.id
                        }
                    }
                    "mediaOriginal" -> if (value.isNotEmpty() && value == current.pendingMedia.flutterBatchId()) {
                        vm.setSendOriginalImage(context.contentResolver, current.pendingMedia.none { it.sendOriginal })
                    }
                    "historyMedia" -> if (current.bubbles.any { it.id == value }) mediaPreview = name to value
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
                    "historyInfo", "historyDelete", "historySpeak", "historyRetry" -> {
                        val bubble = current.bubbles.singleOrNull { it.id == value && !it.streaming } ?: return@action
                        when (name) {
                            "historySpeak" -> onSpeak(bubble.content)
                            "historyRetry" -> if (bubble.role.equals("assistant", true)) {
                                if (current.composer.isNotEmpty() || current.pendingQuote != null ||
                                    current.pendingMedia.isNotEmpty() || current.isResponding ||
                                    current.bubbles.any { it.streaming }
                                ) {
                                    Toast.makeText(context, "请先处理草稿或等待回复结束", Toast.LENGTH_SHORT).show()
                                } else {
                                    vm.retryAssistantResponse(value)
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
