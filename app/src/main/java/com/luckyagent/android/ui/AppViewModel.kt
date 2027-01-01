package com.luckyagent.android.ui

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.luckyagent.android.data.AppContainer
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiHostBackend
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcher
import com.luckyagent.android.data.openui.asOpenUiDelta
import com.luckyagent.android.data.openui.chartApplyErrorFor
import com.luckyagent.android.data.openui.mergePatch
import com.luckyagent.android.data.openui.openUiNodeKey
import com.luckyagent.android.data.openui.openUiNodeKeyMatchesTree
import com.luckyagent.android.data.notification.CronPopup
import com.luckyagent.android.data.notification.RuntimeNoticeKind
import com.luckyagent.android.data.notification.RuntimeNoticePolicy
import com.luckyagent.android.data.notification.cronPopupSuppressed
import com.luckyagent.android.data.notification.cronUsesDurableDelivery
import com.luckyagent.android.data.api.MemoryEntry
import com.luckyagent.android.data.cache.CachedOutboundMessage
import com.luckyagent.android.data.cache.HistorySync
import com.luckyagent.android.data.cache.CachedSessionMeta
import com.luckyagent.android.data.cache.LatestMerge
import com.luckyagent.android.data.cache.MessagePage
import com.luckyagent.android.data.cache.SessionCachePolicy
import com.luckyagent.android.data.cache.latestPageAlreadyStored
import com.luckyagent.android.data.cache.historySyncAction
import com.luckyagent.android.data.cache.mergeLatestPage
import com.luckyagent.android.data.cache.olderHistoryOffset
import com.luckyagent.android.data.cache.olderPageEnd
import com.luckyagent.android.data.cache.prependOlderPage
import com.luckyagent.android.data.cache.withContentTruncation
import com.luckyagent.android.data.api.AttachmentDownload
import com.luckyagent.android.data.api.CompactSessionResult
import com.luckyagent.android.data.api.DeliverableEntry
import com.luckyagent.android.data.api.DeliverableLinkResponse
import com.luckyagent.android.data.api.DeliverableLinkSummary
import com.luckyagent.android.data.api.LuckyAgentApi
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.media.ChatImageUpload
import com.luckyagent.android.data.api.ModelRef
import com.luckyagent.android.data.api.ModelEffortResponse
import com.luckyagent.android.data.api.RuntimeConfigSchema
import com.luckyagent.android.data.api.RuntimeConfigSnapshot
import com.luckyagent.android.data.api.RuntimeConfigPatchResponse
import com.luckyagent.android.data.api.modelKindLabel
import com.luckyagent.android.data.api.MemoryGraphEdge
import com.luckyagent.android.data.api.MemoryGraphNode
import com.luckyagent.android.data.api.MemoryStats
import com.luckyagent.android.data.api.MemorySearchTrace
import com.luckyagent.android.data.api.ReceivedMemoryTrace
import com.luckyagent.android.data.api.CommandExecution
import com.luckyagent.android.data.api.CronJob
import com.luckyagent.android.data.api.CronCreateRequest
import com.luckyagent.android.data.api.CronExecution
import com.luckyagent.android.data.api.CronExecutionsResponse
import com.luckyagent.android.data.api.AutonomyDashboardResponse
import com.luckyagent.android.data.api.AutonomyTaskDetailResponse
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.executionSession as autonomyExecutionSession
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.api.CompactTraceRecord
import com.luckyagent.android.data.api.ContextInspectResponse
import com.luckyagent.android.data.api.TokenUsage
import com.luckyagent.android.data.api.ApprovalOption
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.LuckyAction
import com.luckyagent.android.data.api.LuckyCommand
import com.luckyagent.android.data.api.parseLuckyCommand
import com.luckyagent.android.ui.screens.composerAfterLuckyCommand
import com.luckyagent.android.data.api.RuntimeCommand
import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.data.api.SessionPatchRequest
import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.api.GatewayStatus
import com.luckyagent.android.data.api.SkillSummary
import com.luckyagent.android.data.api.SkillsResponse
import com.luckyagent.android.data.api.PluginChangeResponse
import com.luckyagent.android.data.api.PluginInstallRequest
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.data.api.isTerminalTaskStatus
import com.luckyagent.android.ui.components.deliverableStoredName
import com.luckyagent.android.ui.components.resolveDeliverableShareLink
import com.luckyagent.android.ui.screens.matchesChat
import com.luckyagent.android.ui.screens.SessionCardKind
import com.luckyagent.android.ui.screens.dismissedWorkCardIds
import com.luckyagent.android.ui.screens.sessionCardKey
import com.luckyagent.android.ui.screens.keepFocusedWorkCard
import com.luckyagent.android.ui.screens.visibleWorkCard
import com.luckyagent.android.data.api.toTaskNode
import com.luckyagent.android.data.api.toTaskSummary
import com.luckyagent.android.data.api.WsChatHandle
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.data.api.ConversationInbox
import com.luckyagent.android.data.api.ConversationReturnOffer
import com.luckyagent.android.data.api.ConversationTask
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.sessionDraftStorageKey
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.screens.ComputerLink
import com.luckyagent.android.ui.screens.connectionFailureMessage
import com.luckyagent.android.ui.screens.connectionHostLabel
import com.luckyagent.android.ui.screens.manualConnection
import com.luckyagent.android.data.standalone.StandaloneSession
import com.luckyagent.android.data.standalone.StandaloneSettings
import com.luckyagent.android.data.standalone.buildStandaloneMessages
import com.luckyagent.android.data.standalone.compactStandaloneSession
import com.luckyagent.android.data.standalone.standaloneContextTokens
import com.luckyagent.android.data.update.AvailableUpdate
import com.luckyagent.android.data.work.AgentTaskWork
import com.luckyagent.android.data.work.CronWatchWork
import com.luckyagent.android.data.work.newestPending
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.screens.findDetailNode
import com.luckyagent.android.ui.util.MessageQuote
import com.luckyagent.android.ui.util.TokenFormat
import com.luckyagent.android.ui.util.bubbleCopyText
import com.luckyagent.android.ui.util.buildOutboundMessage
import com.luckyagent.android.ui.screens.connectionStatusLightsTurn
import com.luckyagent.android.ui.screens.historyPageEndsWithFinalAssistant
import com.luckyagent.android.ui.screens.historySettlesUnownedTurn
import com.luckyagent.android.ui.screens.replayRegistersLiveRun
import com.luckyagent.android.ui.util.quoteFromBubble
import kotlinx.coroutines.Job
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import com.luckyagent.android.ui.util.artifactDownloadUrl
import com.luckyagent.android.ui.util.attachmentRunningUpdate
import com.luckyagent.android.ui.util.attachmentTerminalNotice
import com.luckyagent.android.ui.util.chatMediaFromAttachmentElement
import com.luckyagent.android.ui.util.downloadPercent
import com.luckyagent.android.ui.util.downloadProgressLabel
import com.luckyagent.android.ui.util.downloadSpeedBytesPerSecond
import com.luckyagent.android.ui.util.sanitizeFileName
import java.io.File
import java.util.UUID

enum class AppDestination {
    Chat, Tasks, Background, Cron, Trajectory, Gateways, Skills, Plugins, Settings, Memory, RuntimeConfig
}

/**
 * A decoded poll that matches the last list must not write [AppUiState].
 * Loading flags and errors still count as a change.
 */
internal fun <T> samePolledList(
    previous: List<T>,
    next: List<T>,
    previousLoading: Boolean,
    nextLoading: Boolean,
    previousError: String?,
    nextError: String?,
): Boolean =
    !previousLoading &&
        !nextLoading &&
        previousError == nextError &&
        (previous === next || previous == next)

/**
 * Applies one execution-history response to the visible task, newest first.
 *
 * Two rules live here so they can be tested without a network call:
 * a late response for a task the person already left must not win, and a failed
 * refresh keeps the rows already on screen instead of blanking the list.
 */
internal fun applyCronHistory(
    state: AppUiState,
    taskId: String,
    result: Result<CronExecutionsResponse>,
): AppUiState {
    if (state.cronHistoryTaskId != taskId) return state
    if (result.getOrNull()?.task?.id?.let { it.isNotBlank() && it != taskId } == true) return state.copy(
        cronHistoryLoading = false,
        cronExecutionLoading = false,
        cronHistoryError = "返回的任务与当前任务不一致",
        cronExecutionError = state.cronExecutionId?.let { "返回的任务与当前任务不一致" },
    )
    val executions = result.getOrNull()?.executions
        ?.filter { it.taskId.isBlank() || it.taskId == taskId }
        ?.sortedByDescending { it.scheduledAt }
    val selected = state.cronExecutionId?.let { id ->
        if (executions == null) state.cronExecution
        else executions.singleOrNull { it.id == id }
    }
    return state.copy(
        cronHistory = executions ?: state.cronHistory,
        cronHistoryLoading = false,
        cronHistoryError = result.exceptionOrNull()?.message
            ?.let { message -> "没能读取执行历史：$message" },
        cronExecution = selected,
        cronExecutionLoading = false,
        cronExecutionError = state.cronExecutionId?.let {
            when {
                result.isFailure -> result.exceptionOrNull()?.message ?: "没能读取定时执行"
                selected == null -> "这次定时执行已不可用"
                else -> null
            }
        },
    )
}

enum class TrajectoryFilter { All, Success, Failure }

enum class TaskFilter { All, Active, Completed, Failed, Cancelled }

enum class BackgroundFilter { All, Ready, Running, Blocked, Done }

internal fun ClientSettings.selectSessionFrom(origin: AppUiState, current: AppUiState, id: String): ClientSettings =
    if (origin.taskConnection == current.taskConnection && sameTaskConnection(origin.settings)) {
        copy(sessionId = id)
    } else this

/** Normalizes model output into the one-line commit-style title shown in the session list. */
internal fun normalizeAutoSessionTitle(raw: String): String? {
    val line = raw.lineSequence()
        .map { it.trim().trim('`', '*', '#', '-', '•') }
        .firstOrNull { it.isNotBlank() }
        ?.removePrefix("标题：")
        ?.removePrefix("标题:")
        ?.trim()
        ?: return null
    if (line.isBlank()) return null
    val prefixed = Regex("(?i)^(fix|feat|perf)\\s*(?:\\(\\s*android\\s*\\))?\\s*:\\s*(.+)$").matchEntire(line)
    val type = prefixed?.groupValues?.getOrNull(1)?.lowercase() ?: "feat"
    val summary = (prefixed?.groupValues?.getOrNull(2) ?: line)
        .trim()
        .trimEnd('.', '。', '!', '！')
        .replace(Regex("\\s+"), " ")
        .takeIf { it.isNotBlank() }
        ?: return null
    return "$type(android): $summary".take(80).trimEnd()
}

enum class ProgressStatus { Active, Complete, Failed, NotExecuted }

data class ChatProgressStep(
    val id: String,
    val label: String,
    val status: ProgressStatus,
)

data class ChatBubble(
    val id: String,
    val role: String,
    val content: String,
    val streaming: Boolean = false,
    /** The provider stopped before a complete answer was received. */
    val interrupted: Boolean = false,
    val createdAt: String? = null,
    val usage: TokenUsage? = null,
    val toolName: String? = null,
    val toolArgs: String? = null,
    val toolOutput: String? = null,
    val toolDone: Boolean = false,
    val toolSuccess: Boolean? = null,
    val toolAttempt: ToolAttempt? = null,
    val stepId: String? = null,
    val reasoningRound: Int? = null,
    val reasoningHasContent: Boolean = false,
    val attachments: List<ChatMedia> = emptyList(),
    val quote: MessageQuote? = null,
    /** Assistant commentary from a tool/continuation round belongs inside the process fold. */
    val isIntermediate: Boolean = false,
    /** Server preview, not the stored body. The UI can request the full page and swap this row. */
    val contentTruncated: Boolean = false,
    /** Oldest-first server index of the source message. -1 for live bubbles. */
    val historyIndex: Int = -1,
    /** Non-null only while a locally persisted user message awaits server history. */
    val outboundId: String? = null,
    val outboundStatus: OutboundQueueStatus? = null,
    val outboundError: String? = null,
    /**
     * Session-wide oldest-first index of the server message this bubble renders.
     * Null for rows that exist only in memory. This is the identity a refresh
     * reconciles against; a page offset moves, this does not.
     */
    val serverOrdinal: Int? = null,
    val openUi: com.luckyagent.android.data.openui.OpenUiDelta? = null,
    /** Original body for local search when [content] is capped for display; never rendered. */
    val searchText: String? = null,
)

data class ChatMedia(
    val descriptor: MediaAttachment,
    val localUri: String? = null,
)

enum class UpdatePhase { Idle, Checking, Available, Downloading, ReadyToInstall, UpToDate, Error }

data class AppUpdateUiState(
    val phase: UpdatePhase = UpdatePhase.Idle,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latest: AvailableUpdate? = null,
    val downloadedPath: String? = null,
    val downloadProgress: Int? = null,
    val installBlockReason: String? = null,
    val error: String? = null,
)

data class PendingMedia(
    val id: String,
    val uri: String,
    val fileName: String,
    val mimeType: String,
    val descriptor: MediaAttachment? = null,
    val error: String? = null,
    /** This pick skips ordinary-image compression. Not a global setting. */
    val sendOriginal: Boolean = false,
    /** Bumped when this pick is uploaded again. Stale results are ignored. */
    val uploadGeneration: Int = 0,
)

data class LuckyPendingSegment(
    val id: String,
    val sessionId: String,
    internal val owner: String,
    val preview: String,
    val message: String,
    val attachments: List<MediaAttachment> = emptyList(),
    val error: String? = null,
) {
    internal fun belongsTo(connection: ClientSettings, target: String = connection.sessionId): Boolean =
        sessionId == target && owner == sessionDraftStorageKey(connection)
}

data class AttachmentNotice(
    val text: String,
    val isError: Boolean = false,
    val isComplete: Boolean = false,
    val openUri: String? = null,
    val mimeType: String? = null,
)

enum class AttachmentDownloadPhase { Idle, Running, Done, Failed }

/** In-card download process. The bottom notice still announces 完成 / 失败. */
data class AttachmentDownloadUi(
    val phase: AttachmentDownloadPhase = AttachmentDownloadPhase.Idle,
    val bytesCopied: Long = 0L,
    val bytesTotal: Long? = null,
    val bytesPerSecond: Long = 0L,
    val error: String? = null,
    /** Local uri after a successful save. The file card opens this. */
    val savedUri: String? = null,
) {
    val percent: Int?
        get() = downloadPercent(bytesCopied, bytesTotal)

    val label: String
        get() = downloadProgressLabel(bytesCopied, bytesTotal, bytesPerSecond)
}

data class AppUiState(
    val settingsReady: Boolean = true,
    val settingsLoadFailed: Boolean = false,
    val destination: AppDestination = AppDestination.Chat,
    val settings: ClientSettings = ClientSettings(),
    val performanceDiagnosticsActive: Boolean = false,
    val standaloneNotice: String? = null,
    val standaloneTokens: Int = 0,
    val sessions: List<RuntimeSession> = emptyList(),
    val sessionRecap: SessionRecapPreview? = null,
    val mainSessionId: String? = null,
    val conversationInbox: ConversationInbox? = null,
    val conversationReturn: ConversationReturnOffer? = null,
    val sessionsLoading: Boolean = false,
    val sessionsError: String? = null,
    /** True when the visible sessions or history came from disk after a failed refresh. */
    val showingOfflineCache: Boolean = false,
    val sessionQuery: String = "",
    /** Session IDs currently running an agent turn (foreground or background). */
    val workingSessionIds: Set<String> = emptySet(),
    val bubbles: List<ChatBubble> = emptyList(),
    val historyLoading: Boolean = false,
    /** A real cached/API page (including an empty page) has established the current history. */
    val historyReady: Boolean = false,
    /** True while a pull-to-refresh is in flight, including when bubbles are already shown. */
    val historyRefreshing: Boolean = false,
    val historyLoadingMore: Boolean = false,
    val historyHasMore: Boolean = false,
    /**
     * Bumped whenever a page only added rows in front of the loaded ones.
     * The list keeps indices, so the screen uses this to put the reader back on
     * the row they were looking at.
     */
    val historyPrefixPushes: Int = 0,
    /** Server index whose full body is being fetched. -1 when idle. */
    val expandingHistoryIndex: Int = -1,
    val composer: String = "",
    val composerExpanding: Boolean = false,
    val composerExpandError: String? = null,
    val pendingMedia: List<PendingMedia> = emptyList(),
    /** Locally persisted outbound messages, including frames waiting for delivery or acknowledgement. */
    val outboundQueue: List<OutboundQueueItem> = emptyList(),
    val socketState: SocketState = SocketState.Idle,
    val socketError: String? = null,
    val reconnectInfo: String? = null,
    val healthText: String? = null,
    val healthOk: Boolean? = null,
    /** Sidebar host readings. Missing server fields stay as dashes. */
    val hostResourceLines: List<String> = formatHostResources(null).lines,
    /** Shown by the first-connection step. Null when that step has nothing new to say. */
    val connectionNotice: String? = null,
    /** Ready only after an authenticated request succeeds in this session. */
    val computerLink: ComputerLink = ComputerLink.Unknown,
    val memoryEntries: List<MemoryEntry> = emptyList(),
    val memoryStats: MemoryStats? = null,
    val memoryGraphNodes: List<MemoryGraphNode> = emptyList(),
    val memoryGraphEdges: List<MemoryGraphEdge> = emptyList(),
    val memoryGraphSummary: String? = null,
    val memoryGraphIsolated: Boolean = false,
    val memoryTraceQuery: String = "",
    val memoryTraceDepth: Int = 1,
    val memoryTrace: MemorySearchTrace? = null,
    val memoryTraceLoading: Boolean = false,
    val memoryTraceError: String? = null,
    val memoryLiveTraces: List<ReceivedMemoryTrace> = emptyList(),
    val memoryQuery: String = "project",
    val memoryLoading: Boolean = false,
    val memoryError: String? = null,
    val skillsJson: String? = null,
    val gatewaysJson: String? = null,
    val trajectoryJson: String? = null,
    val trajectory: SessionToolTrace? = null,
    val trajectoryLoading: Boolean = false,
    val trajectoryError: String? = null,
    val trajectoryFilter: TrajectoryFilter = TrajectoryFilter.All,
    val trajectoryQuery: String = "",
    val gateways: List<GatewayStatus> = emptyList(),
    val gatewaysLoading: Boolean = false,
    val gatewaysError: String? = null,
    /** True after the gateway list has been read once; before that every status is unknown. */
    val gatewaysLoaded: Boolean = false,
    /** Gateway name currently being started or stopped from the phone. */
    val gatewayAction: String? = null,
    val gatewayActionError: String? = null,
    val skills: List<SkillSummary> = emptyList(),
    val skillsDir: String? = null,
    val skillsLoading: Boolean = false,
    val skillsError: String? = null,
    val skillsQuery: String = "",
    val pluginManager: PluginManagerUiState = PluginManagerUiState(),
    val commands: List<RuntimeCommand> = emptyList(),
    val commandsError: String? = null,
    val commandExecuting: Boolean = false,
    val commandExecution: CommandExecution? = null,
    val activityLine: String? = null,
    /** Latest process summary shown on the chat fold until the answer lands. */
    val liveSummary: String? = null,
    /** Terminal fold label after cancel or failure. Null while a turn is running. */
    val processNotice: String? = null,
    val attachmentNotice: AttachmentNotice? = null,
    /** One download at a time. Key is [attachmentDownloadKey]. */
    val attachmentDownloadKey: String? = null,
    /** Per-file progress so a later download does not erase an earlier card. */
    val attachmentDownloads: Map<String, AttachmentDownloadUi> = emptyMap(),
    val attachmentDownload: AttachmentDownloadUi = AttachmentDownloadUi(),
    /** Dialog when the system has no app for a downloaded file. Includes the mime. */
    val fileOpenError: String? = null,
    /** Session ids whose local draft is newer than the last stored message. */
    val draftSessionIds: Set<String> = emptySet(),
    /** One-line draft preview keyed by session, for the list row. */
    val draftPreviews: Map<String, String> = emptyMap(),
    /** Last read message id for the open session. Other sessions stay in settings. */
    val readCursorMessageId: String? = null,
    /** Sessions that already have a stored read cursor. */
    val readSessionIds: Set<String> = emptySet(),
    val isResponding: Boolean = false,
    val progressSteps: List<ChatProgressStep> = emptyList(),
    val drawerOpenHint: Boolean = false,
    val tasks: List<TaskSummary> = emptyList(),
    val tasksLoading: Boolean = false,
    val tasksError: String? = null,
    val taskFilter: TaskFilter = TaskFilter.All,
    val taskQuery: String = "",
    val taskConnection: Long = 0,
    val taskVisit: Long = 0,
    val taskRequest: Long = 0,
    val taskDetailCancelling: Boolean = false,
    val taskTrialAllowed: Boolean = false,
    val taskTrialSnapshot: Map<String, Any>? = null,
    val selectedTaskId: String? = null,
    val selectedTask: TaskDetail? = null,
    val taskDetailLoading: Boolean = false,
    val taskDetailError: String? = null,
    val taskPolling: Boolean = false,
    val backgroundDashboard: AutonomyDashboardResponse? = null,
    val backgroundTasks: List<AutonomyTaskSummary> = emptyList(),
    val focusedWorkCardId: String? = null,
    val focusedWorkCardBackground: Boolean = false,
    val dismissedWorkCardIds: Set<String> = emptySet(),
    /** Session cards hidden on this phone. The computer still has the records. */
    val hiddenSessionCards: Set<String> = emptySet(),
    /** Chat bubbles hidden on this phone. The computer still has the messages. */
    val hiddenMessageIds: Set<String> = emptySet(),
    val backgroundLoading: Boolean = false,
    val backgroundError: String? = null,
    val backgroundFilter: BackgroundFilter = BackgroundFilter.All,
    val backgroundQuery: String = "",
    val selectedBackgroundTaskId: String? = null,
    val selectedBackgroundTask: AutonomyTaskDetailResponse? = null,
    val backgroundDetailLoading: Boolean = false,
    val backgroundDetailError: String? = null,
    val backgroundPolling: Boolean = false,
    val cronJobs: List<CronJob> = emptyList(),
    val cronRunning: Boolean = false,
    val cronCount: Int = 0,
    val cronLoading: Boolean = false,
    val cronError: String? = null,
    /** A cron run the person should see without opening the notification shade. */
    val cronPopup: CronPopup? = null,
    /** Execution selected by a cron-result notification deep link. */
    val cronExecutionId: String? = null,
    val cronExecution: CronExecution? = null,
    val cronExecutionLoading: Boolean = false,
    val cronExecutionError: String? = null,
    /** Task whose execution history is open, newest first. */
    val cronHistoryTaskId: String? = null,
    val cronHistory: List<CronExecution> = emptyList(),
    val cronHistoryLoading: Boolean = false,
    val cronHistoryError: String? = null,
    val pendingQuote: MessageQuote? = null,
    /** Server-owned /lucky collector for the visible session. */
    val luckyActive: Boolean = false,
    val luckySegments: Int = 0,
    val luckyAttachments: Int = 0,
    /** Segments accepted locally but not yet acknowledged by the runtime collector. */
    val luckyPending: List<LuckyPendingSegment> = emptyList(),
    val snackbarMessage: String? = null,
    /** Widget id chosen on an OpenUI node, keyed by openUiNodeKey(treeId, nodeId). */
    val openUiSelection: Map<String, String> = emptyMap(),
    /** OpenUI tree ids whose action send is currently in flight. */
    val openUiInFlightTreeIds: Set<String> = emptySet(),
    /** Server error for a chart Apply, keyed by openUiNodeKey(treeId, nodeId). */
    val openUiChartErrors: Map<String, String> = emptyMap(),
    /** Server error for a chart Apply that is still on the last good picture. */
    val openUiChartError: String? = null,
    val appearanceBusy: Boolean = false,
    val personaName: String = "",
    val models: List<ModelRef> = emptyList(),
    val activeModels: Map<String, ModelRef> = emptyMap(),
    val modelsLoaded: Boolean = false,
    val modelsLoading: Boolean = false,
    val modelsError: String? = null,
    val modelSwitchingKey: String? = null,
    val modelEffort: ModelEffortResponse? = null,
    val modelEffortLoading: Boolean = false,
    val modelEffortSaving: Boolean = false,
    val modelEffortError: String? = null,
    val runtimeConfig: RuntimeConfigSnapshot? = null,
    val runtimeConfigSchema: RuntimeConfigSchema? = null,
    val runtimeConfigDraft: JsonObject? = null,
    val runtimeConfigLoading: Boolean = false,
    val runtimeConfigSaving: Boolean = false,
    val runtimeConfigError: String? = null,
    val runtimeConfigPreview: RuntimeConfigPatchResponse? = null,
    val configRevision: Long = 0,
    val runtimeConfigEtag: String? = null,
    val contextInspect: ContextInspectResponse? = null,
    val contextInspectLoading: Boolean = false,
    val contextInspectError: String? = null,
    val pendingApprovals: List<PendingApproval> = emptyList(),
    val approvalsLoading: Boolean = false,
    val approvalsError: String? = null,
    val update: AppUpdateUiState = AppUpdateUiState(),
    val proactiveBanners: List<ClaimedRecommendationBanner> = emptyList(),
)

class AppViewModel(
    private val container: AppContainer,
) : ViewModel() {
    /** Survives configuration and layout changes; see [SessionSearchUiState]. */
    val sessionSearch = com.luckyagent.android.ui.screens.SessionSearchUiState()
    internal val tabOwner = com.luckyagent.android.ui.screens.TabOwner()
    private val _ui = MutableStateFlow(
        AppUiState(
            settingsReady = false,
            settings = container.settingsRepository.snapshot(),
            dismissedWorkCardIds = container.settingsRepository.dismissedWorkCardIds(),
            hiddenSessionCards = container.settingsRepository.hiddenSessionCards(),
            hiddenMessageIds = container.settingsRepository.hiddenMessageIds(),
        ),
    )
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()
    internal val shellUi: StateFlow<AppUiState> = ui
        .map { it.copy(bubbles = emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ui.value.copy(bubbles = emptyList()))

    private var eventsJob: Job? = null
    private var settingsReconnectJob: Job? = null
    private var connectionVerifyJob: Job? = null
    private var taskPollingJob: Job? = null
    private var backgroundPollingJob: Job? = null
    private var cronPollingJob: Job? = null
    private var cronRequest = 0L
    private var cronHistoryRequest = 0L
    private var proactivePollingJob: Job? = null
    private var hostResourceJob: Job? = null
    private var runRecoveryJob: Job? = null
    private val taskFingerprints = mutableMapOf<String, String>()
    private val backgroundFingerprints = mutableMapOf<String, String>()
    private val cronFingerprints = mutableMapOf<String, String>()
    private var progressWatchReady = false
    private var approvalPollingJob: Job? = null
    private var approvalFetch = 0L
    private var approvalRevision = 0L
    private val settlingApprovals = ApprovalSettlements(android.os.SystemClock::elapsedRealtime)
    private var proactiveRefreshJob: Job? = null
    private var sessionsRefreshJob: Job? = null
    private var cachedPerfSessionId: String? = null
    private var cachedPerfSessionHash: String = ""
    private var historyJob: Job? = null
    private var historyLoadError: String? = null
    /** Identifies the latest pull-to-refresh, so an older job cannot clear its indicator. */
    private var historyRefreshTicket = 0
    private var composerExpansionRevision = 0L
    private var contextInspectJob: Job? = null
    private var historySessionId: String? = null
    private var historyMessages: List<ProviderMessage> = emptyList()
    private var historyBodiesFull = true
    private var historyStartIndex = 0
    private var historyMessageCount = 0
    /**
     * True only after a history refresh for [historySessionId] finished with a
     * real count. An empty in-memory page is not that: a failed or still-running
     * load also leaves the count at 0, and that 0 must not anchor a live turn.
     */
    private var historyCountConfirmed: Boolean
        get() = _ui.value.historyReady
        set(value) { _ui.update { it.copy(historyReady = value) } }
    /** Server index whose full body is currently being fetched. -1 when idle. */
    private var expandingHistoryIndex = -1
    private var historyExpansionTicket = 0L
    private var assistantBufferId: String? = null
    private var assistantBufferIndex: Int? = null
    /** A tree that arrived before its answer bubble existed. */
    private var pendingOpenUi: OpenUiDelta? = null
    /** Turn that owns [pendingOpenUi]; a later turn must not inherit it. */
    private var pendingOpenUiTurnId: String? = null
    private val openUiWidgetStateStore = OpenUiWidgetStateStore()
    private val assistantPending = StringBuilder()
    private var assistantFlushJob: Job? = null
    private var currentTurnId = "turn-0"
    /**
     * Messages the runtime had stored when the current turn was sent. The first
     * stored row past it is that turn's user message.
     */
    private var turnSendBaseline: Int? = null
    /** Server ordinal of that user message, resolved once history catches up. */
    private var turnUserOrdinal: Int? = null
    private var completedReply: CompletedReply? = null
    /** In-progress turn for a session that is not on screen. Keyed by session id. */
    private val parkedTurns = mutableMapOf<String, ParkedTurn>()
    private val toolStepIndex = mutableMapOf<String, String>()
    private val mediaUploadSemaphore = Semaphore(1)
    private val outboundChatQueue = OutboundChatQueue()
    private var outboundRestored = false
    private var stoppedDuringRestore: MutableSet<String>? = null
    private val outboundPersistenceJobs = mutableMapOf<String, Job>()
    private val luckyPending = LinkedHashMap<String, LuckyPendingSegment>()
    /** New placeholder sessions get exactly one best-effort title attempt. */
    private val autoTitleCandidates = mutableSetOf<String>()
    private val autoTitleBlocked = mutableSetOf<String>()
    private val inboundEventGate = InboundEventGate()
    private data class ActiveRun(
        val handle: WsChatHandle,
        val initialOpen: Long,
        var historyOpen: Long = initialOpen,
        var checkedBeforeFailure: Boolean = false,
        var lastEventAt: Long = System.currentTimeMillis(),
        /** Last waiting notice bucket already surfaced, so polling does not re-render. */
        var awaitingNoticeBucket: Long = -1L,
    )

    private data class ParkedTurn(
        val turnId: String,
        val sendBaseline: Int?,
        val userOrdinal: Int?,
        val bufferId: String?,
        val pending: String,
        val bubbles: List<ChatBubble>,
        val progressSteps: List<ChatProgressStep>,
        val liveSummary: String?,
        val processNotice: String?,
    )

    private val activeRuns = mutableMapOf<String, LinkedHashMap<String, ActiveRun>>()
    private val foregroundRequestIds = mutableMapOf<String, String>()
    private val openUiActionRequestIds = mutableMapOf<String, OpenUiActionRequest>()
    private val hostCalls = OpenUiHostCalls()
    private var appInForeground = false
    private var conversationVisitJob: Job? = null
    private var conversationVisitOrigin: AppUiState? = null
    private var conversationInputRevision = 0L
    private var conversationInboxRevision = 0L

    private var updateDownloadJob: Job? = null
    private var attachmentNoticeJob: Job? = null
    private var attachmentDownloadJob: Job? = null
    internal val chatPickerRequests = ChatPickerRequests()
    private var pluginsLoadJob: Job? = null
    private var pluginsMutationJob: Job? = null
    /** In-flight slash command; cancelled when the phone leaves the computer connection. */
    private var runtimeCommandJob: Job? = null
    private val standaloneRequests = Mutex()
    @Volatile private var standaloneStopEpoch = 0
    private var standaloneRequestGeneration = 0
    private var standaloneRender = 0
    private var standaloneWrites = 0

    init {
        container.perfDiagnostics.contextProvider = {
            val state = _ui.value
            val sessionId = state.settings.sessionId
            val sessionHash = if (sessionId == cachedPerfSessionId) {
                cachedPerfSessionHash
            } else {
                com.luckyagent.android.perf.PerfDiagnosticsManager.stableHash(sessionId).also {
                    cachedPerfSessionId = sessionId
                    cachedPerfSessionHash = it
                }
            }
            mapOf(
                "message_count" to state.bubbles.size.toString(),
                "session_hash" to sessionHash,
            )
        }
        viewModelScope.launch {
            container.perfDiagnostics.active.collect { active ->
                _ui.update { it.copy(performanceDiagnosticsActive = active) }
            }
        }
        viewModelScope.launch {
            container.wsClient.state.collect { st ->
                if (!isStandaloneConnection()) {
                    _ui.update { applySocketStateToUi(it, st) }
                    if (st == SocketState.Connected || st == SocketState.Running) {
                        dispatchPendingSessions()
                        refreshReopenedChatHistory()
                    }
                }
            }
        }
        viewModelScope.launch {
            container.wsClient.lastError.collect { err ->
                if (isStandaloneConnection()) return@collect
                val rejected = err?.contains("认证失败") == true
                _ui.update {
                    it.copy(
                        socketError = err,
                        computerLink = if (rejected) ComputerLink.Failed else it.computerLink,
                        connectionNotice = if (rejected) {
                            "密钥没有通过这台电脑的验证。可以重试、改地址或重新扫码。"
                        } else {
                            it.connectionNotice
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            container.wsClient.reconnectInfo.collect { info ->
                if (!isStandaloneConnection()) {
                    _ui.update { it.copy(reconnectInfo = info) }
                }
            }
        }
        observeWs()
        startRunRecoveryWatch()
        viewModelScope.launch {
            try {
                container.settingsRepository.awaitReady()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _ui.update { it.copy(settingsLoadFailed = true) }
                return@launch
            }
            val initial = container.settingsRepository.snapshot()
            _ui.update { current ->
                current.copy(
                    settings = initial,
                    dismissedWorkCardIds = container.settingsRepository.dismissedWorkCardIds(),
                    hiddenSessionCards = container.settingsRepository.hiddenSessionCards(),
                    hiddenMessageIds = container.settingsRepository.hiddenMessageIds(),
                )
            }
            if (isStandaloneConnection()) {
                showStandaloneSession()
            } else {
                historySessionId = currentSessionId()
                restoreOutboundQueue()
                val restoredHistory = restoreCachedSession()
                refreshPersona()
                loadModels()
                if (initial.apiBase.isNotBlank() && initial.apiKey.isNotBlank()) {
                    verifyComputerConnection(connectedName = null, restoredHistory = restoredHistory)
                } else {
                    refreshSessions()
                    connectSocket()
                }
            }
            restoreComposerDraft(currentSessionId())
            _ui.update { it.copy(settingsReady = true) }
            if (appInForeground) setAppForeground(true)
            var previousSettings = initial
            container.settingsRepository.settings.collect { s ->
                if (s == previousSettings) return@collect
                previousSettings = s
                var endpointChanged = false
                val before = _ui.value
                val changedScope = !before.settings.sameTaskConnection(s) || before.settings.wsUrl != s.wsUrl ||
                    before.settings.standaloneApiBase != s.standaloneApiBase ||
                    before.settings.standaloneApiKey != s.standaloneApiKey
                val draftChanged = changedScope || before.settings.draftSessionId() != s.draftSessionId()
                val expansionScopeChanged = !before.settings.sameComposerExpansionScope(s)
                if (expansionScopeChanged) composerExpansionRevision++
                if (changedScope || before.settings.sessionId != s.sessionId) {
                    historyExpansionTicket++
                    expandingHistoryIndex = -1
                }
                if (changedScope) {
                    settlingApprovals.reset()
                    attachmentDownloadJob?.cancel()
                    attachmentNoticeJob?.cancel()
                }
                if (changedScope || before.settings.standaloneSessionId != s.standaloneSessionId) persistComposerDraft()
                if (changedScope) {
                    luckyPending.replaceAll { _, segment ->
                        if (segment.error == null && segment.belongsTo(before.settings, segment.sessionId)) {
                            segment.copy(error = "连接已切换，请核对后重试")
                        } else segment
                    }
                }
                _ui.update { current ->
                    endpointChanged = current.settings.apiBase != s.apiBase ||
                        current.settings.apiKey != s.apiKey ||
                        current.settings.useBearer != s.useBearer
                    val modelConnectionChanged = !current.settings.sameTaskConnection(s)
                    val next = if (modelConnectionChanged) current.resetTaskConnection() else current
                    val sessionChanged = current.settings.sessionId != s.sessionId
                    next.copy(
                        settings = s,
                        expandingHistoryIndex = if (changedScope || sessionChanged) -1 else next.expandingHistoryIndex,
                        composerExpanding = !expansionScopeChanged && next.composerExpanding,
                        composerExpandError = if (expansionScopeChanged) null else next.composerExpandError,
                        pendingApprovals = if (changedScope) emptyList() else next.pendingApprovals,
                        approvalsLoading = !changedScope && next.approvalsLoading,
                        approvalsError = if (changedScope) null else next.approvalsError,
                        attachmentDownloadKey = if (changedScope) null else next.attachmentDownloadKey,
                        attachmentNotice = if (changedScope) null else next.attachmentNotice,
                        attachmentDownloads = if (changedScope) emptyMap() else next.attachmentDownloads,
                        attachmentDownload = if (changedScope) AttachmentDownloadUi() else next.attachmentDownload,
                        trajectory = if (sessionChanged) null else next.trajectory,
                        trajectoryLoading = !sessionChanged && next.trajectoryLoading,
                        trajectoryError = if (sessionChanged) null else next.trajectoryError,
                        trajectoryJson = if (sessionChanged) null else next.trajectoryJson,
                        computerLink = if (endpointChanged) ComputerLink.Unknown else current.computerLink,
                        composer = if (changedScope) "" else current.composer,
                        pendingMedia = if (changedScope) emptyList() else current.pendingMedia,
                        pendingQuote = if (changedScope || sessionChanged) null else current.pendingQuote,
                        luckyPending = if (changedScope || sessionChanged) visibleLuckyPending(s) else current.luckyPending,
                        luckyActive = !changedScope && current.luckyActive,
                        luckySegments = if (changedScope) 0 else current.luckySegments,
                        luckyAttachments = if (changedScope) 0 else current.luckyAttachments,
                        models = if (modelConnectionChanged) emptyList() else current.models,
                        activeModels = if (modelConnectionChanged) emptyMap() else current.activeModels,
                        modelsLoaded = !modelConnectionChanged && current.modelsLoaded,
                        modelsLoading = !modelConnectionChanged && current.modelsLoading,
                        modelsError = if (modelConnectionChanged) null else current.modelsError,
                        modelSwitchingKey = if (modelConnectionChanged) null else current.modelSwitchingKey,
                        modelEffort = if (modelConnectionChanged) null else current.modelEffort,
                        modelEffortLoading = !modelConnectionChanged && current.modelEffortLoading,
                        modelEffortSaving = !modelConnectionChanged && current.modelEffortSaving,
                        modelEffortError = if (modelConnectionChanged) null else current.modelEffortError,
                    )
                }
                if (endpointChanged && s.connectionMode != "standalone") resetForEndpointChange(s)
                if (draftChanged) {
                    if (changedScope) _ui.update { it.copy(draftSessionIds = emptySet(), draftPreviews = emptyMap()) }
                    restoreComposerDraft(s.sessionId)
                }
                val shouldVerify = s.connectionMode != "standalone" &&
                    s.apiBase.isNotBlank() &&
                    s.apiKey.isNotBlank() &&
                    (endpointChanged || _ui.value.computerLink == ComputerLink.Unknown)
                if (shouldVerify) verifyComputerConnection()
            }
        }
    }

    /** Drop the previous runtime's in-memory history before loading the new namespace. */
    private fun resetForEndpointChange(settings: com.luckyagent.android.data.settings.ClientSettings) {
        if (settings.connectionMode == "standalone") return
        pluginsLoadJob?.cancel()
        pluginsMutationJob?.cancel()
        _ui.update { it.copy(pluginManager = PluginManagerUiState()) }
        cronFingerprints.clear()
        when (_ui.value.destination) {
            AppDestination.Plugins -> refreshPlugins()
            AppDestination.Skills -> refreshSkills()
            AppDestination.Gateways -> refreshGateways()
            AppDestination.Cron -> refreshCron()
            AppDestination.RuntimeConfig -> loadRuntimeConfig()
            else -> Unit
        }
        val target = settings.sessionId.ifBlank { "android-main" }
        historyJob?.cancel()
        contextInspectJob?.cancel()
        historySessionId = target
        historyMessages = emptyList()
        historyLoadError = null
        historyBodiesFull = true
        historyStartIndex = 0
        historyMessageCount = 0
        historyCountConfirmed = false
        outboundRestored = false
        outboundChatQueue.clear()
        turnSendBaseline = null
        turnUserOrdinal = null
        resetAssistantStream()
        toolStepIndex.clear()
        openUiActionRequestIds.clear()
        _ui.update {
            clearOpenUiOnEndpointChange(
                it.copy(
                    sessions = emptyList(),
                    sessionsLoading = true,
                    sessionsError = null,
                    showingOfflineCache = false,
                    bubbles = emptyList(),
                    historyLoading = true,
                    historyLoadingMore = false,
                    historyHasMore = false,
                ),
                openUiWidgetStateStore,
            ).copy(
                isResponding = false,
                outboundQueue = outboundChatQueue.items(target),
                pendingQuote = null,
                contextInspect = null,
                contextInspectError = null,
                contextInspectLoading = true,
                luckyActive = false,
                luckySegments = 0,
                luckyAttachments = 0,
                luckyPending = visibleLuckyPending(settings, target),
                progressSteps = emptyList(),
                liveSummary = null,
                processNotice = null,
                activityLine = "正在读取这轮对话",
            )
        }
        restoreOutboundQueue()
        loadHistory(target)
        refreshContextInspect(target)
    }

    private fun handleApprovalEvent(event: WsEvent) {
        if (!container.wsClient.matchesApprovalSource(event, _ui.value.settings)) return
        val data = event.envelope.data
        val obj = data as? kotlinx.serialization.json.JsonObject ?: return
        fun text(key: String): String? = (obj[key] as? kotlinx.serialization.json.JsonPrimitive)
            ?.content
            ?.takeIf { it.isNotBlank() }
        val id = text("request_id") ?: return
        if (settlingApprovals.isPending(id)) return
        val kind = text("kind") ?: "approval"
        val prompt = text("prompt") ?: text("reason") ?: text("summary")
        val tool = text("tool")
        val credential = kind.equals("credential", ignoreCase = true)
        val options = if (credential) {
            listOf(
                ApprovalOption(id = "submit", label = "保存凭据", kind = "submit"),
                ApprovalOption(id = "cancel", label = "取消", kind = "cancel"),
            )
        } else if (kind.equals("input", ignoreCase = true)) {
            listOf(
                ApprovalOption(id = "submit", label = "提交", kind = "submit"),
                ApprovalOption(id = "cancel", label = "取消", kind = "cancel"),
            )
        } else {
            approvalDecisions(text("action"))
        }
        val approval = PendingApproval(
            provider = text("provider") ?: "runtime",
            id = id,
            method = kind,
            sessionId = text("session_id") ?: event.sessionId,
            reason = prompt,
            summary = text("summary") ?: prompt,
            params = buildJsonObject {
                prompt?.let { put("prompt", it) }
                tool?.let { put("tool", it) }
                put("kind", kind)
                if (credential) put("secure", true)
                (obj["fields"] as? kotlinx.serialization.json.JsonObject)?.let { put("fields", it) }
            },
            options = options,
        )
        approvalRevision++
        _ui.update { state ->
            state.copy(
                pendingApprovals = listOf(approval) + state.pendingApprovals.filterNot { it.id == id },
                approvalsError = null,
                activityLine = when {
                    credential -> "需要填写凭据"
                    kind.equals("input", ignoreCase = true) -> "需要你补充信息"
                    else -> "需要审批"
                },
            )
        }
    }

    private fun startApprovalPolling() {
        if (!appInForeground || isStandaloneConnection()) return
        if (approvalPollingJob?.isActive == true) return
        approvalPollingJob = viewModelScope.launch {
            while (isActive && appInForeground && !isStandaloneConnection()) {
                refreshApprovalsInternal()
                delay(1500)
            }
        }
    }

    private fun stopApprovalPolling() {
        approvalPollingJob?.cancel()
        approvalPollingJob = null
    }

    private fun approvalConnectionMatches(origin: AppUiState): Boolean =
        taskConnectionMatches(origin) && origin.settings.wsUrl == _ui.value.settings.wsUrl &&
            origin.settings.wsUrl == container.settingsRepository.snapshot().wsUrl &&
            !isStandaloneConnection()

    private fun handleApprovalResolved(event: WsEvent) {
        if (!container.wsClient.matchesApprovalSource(event, _ui.value.settings)) return
        val id = extractField(event.envelope.data, "request_id")
        if (!id.isNullOrBlank()) {
            settlingApprovals.awaitConfirmation(id)
            approvalRevision++
            _ui.update { state -> state.copy(pendingApprovals = state.pendingApprovals.filterNot { it.id == id }) }
        }
        refreshApprovals()
    }

    private suspend fun refreshApprovalsInternal() {
        val origin = _ui.value
        if (!approvalConnectionMatches(origin)) return
        val fetch = ++approvalFetch
        val revision = approvalRevision
        val generation = settlingApprovals.generation
        val showLoading = origin.pendingApprovals.isEmpty() && !origin.approvalsLoading
        if (showLoading) _ui.update { it.copy(approvalsLoading = true, approvalsError = null) }
        container.api.listApprovals(origin.settings)
            .onSuccess { approvals ->
                if (fetch != approvalFetch || generation != settlingApprovals.generation || !approvalConnectionMatches(origin)) return@onSuccess
                val current = _ui.value
                val received = if (revision != approvalRevision) current.pendingApprovals else approvals.filterNot { item ->
                    settlingApprovals.isPending(item.id)
                }
                val nextError = if (revision == approvalRevision) null else current.approvalsError
                if (!samePolledList(current.pendingApprovals, received, current.approvalsLoading, false, current.approvalsError, nextError)) {
                    _ui.update {
                        it.copy(
                            pendingApprovals = received,
                            approvalsLoading = false,
                            approvalsError = nextError,
                        )
                    }
                }
            }
            .onFailure { error ->
                if (fetch != approvalFetch || generation != settlingApprovals.generation || !approvalConnectionMatches(origin)) return@onFailure
                val current = _ui.value
                val nextError = if (revision == approvalRevision) error.message ?: "无法读取待审批请求" else current.approvalsError
                if (current.approvalsLoading || current.approvalsError != nextError) {
                    _ui.update { it.copy(approvalsLoading = false, approvalsError = nextError) }
                }
            }
    }

    fun refreshApprovals() {
        viewModelScope.launch { refreshApprovalsInternal() }
    }

    fun resolveApproval(approval: PendingApproval, decision: String, input: String = "") {
        viewModelScope.launch { submitApproval(approval, decision, input) }
    }

    private suspend fun submitApproval(approval: PendingApproval, decision: String, input: String): Result<Unit> {
        val origin = _ui.value
        val stale = Result.failure<Unit>(IllegalStateException("审批已失效或正在处理"))
        if (!approvalConnectionMatches(origin) ||
            origin.pendingApprovals.singleOrNull { it.id == approval.id } != approval ||
            approval.options.count { it.id.isNotBlank() && it.id == decision } != 1
        ) return stale
        val generation = settlingApprovals.generation
        if (!settlingApprovals.begin(approval.id)) return stale
        approvalRevision++
        _ui.update { it.copy(approvalsError = null, pendingApprovals = it.pendingApprovals.filterNot { item -> item.id == approval.id }) }
        var deferredConfirmation = false
        try {
            if (generation != settlingApprovals.generation || !approvalConnectionMatches(origin)) return stale
            val sent = container.wsClient.sendApprovalResponse(
                sessionId = approval.sessionId?.takeIf { it.isNotBlank() } ?: origin.settings.sessionId.ifBlank { "android-main" },
                requestId = approval.id,
                provider = approval.provider,
                decision = decision,
                input = input,
                origin = origin.settings,
            )
            val result = if (sent) Result.success(Unit) else container.api.resolveApproval(approval, decision, input, origin.settings)
            if (generation != settlingApprovals.generation || !approvalConnectionMatches(origin)) return stale
            if (result.isSuccess) {
                settlingApprovals.awaitConfirmation(approval.id)
                deferredConfirmation = true
                refreshApprovalsInternal()
            } else {
                approvalRevision++
                _ui.update {
                    if (it.pendingApprovals.any { item -> item.id == approval.id }) it
                    else it.copy(pendingApprovals = listOf(approval) + it.pendingApprovals, approvalsError = "审批处理失败")
                }
            }
            return result
        } finally {
            if (generation == settlingApprovals.generation && !deferredConfirmation) settlingApprovals.complete(approval.id)
        }
    }

    private fun observeWs() {
        eventsJob?.cancel()
        container.wsClient.deferCursorCommits(true)
        eventsJob = viewModelScope.launch {
            container.wsClient.events.collect { event ->
                if (isStandaloneConnection()) return@collect
                if (!inboundEventGate.admit(event, container.wsClient::isSupersededConnection)) return@collect
                try {
                    val env = event.envelope
                    if (isRunCancellation(event)) {
                        applyRunCancellation(event)
                        return@collect
                    }
                    ensureReplayedRun(event)
                    touchRun(event)
                    markOutboundAccepted(event)
                    val foreground = isForegroundEvent(event)
                    when (env.type) {
                        "ui_delta" -> {
                            val reqId = eventRequestId(event)
                            val tree = env.data.asOpenUiDelta() ?: return@collect
                            if (!shouldAcceptOpenUiDelta(event.sessionId, currentSessionId(), foreground, reqId, tree, openUiActionRequestIds)) {
                                return@collect
                            }
                            attachOpenUi(tree, reqId)
                        }
                        "stream_chunk", "assistant_delta", "delta", "chunk" -> {
                            if (!foreground) return@collect
                            val piece = extractText(env.data) ?: return@collect
                            if (assistantBufferId == null) updatePhase("response", "Preparing response")
                            appendAssistant(piece)
                        }
                        "stream_end", "assistant_message", "final", "done", "chat_done", "message" -> {
                            val requestId = terminalRequestId(event)
                            val visibleTurn = hasVisibleTurn(event.sessionId)
                            val terminalForeground = isForegroundEvent(event, requestId)
                            if (isConcurrentOpenUiTerminal(requestId, event.sessionId, terminalForeground, openUiActionRequestIds)) {
                                completeRun(event, requestId)
                                settleOpenUiActions(event.sessionId, requestId, failed = false)
                                return@collect
                            }
                            if (!terminalFrameShouldSettle(visibleTurn, requestId)) {
                                val piece = extractFullResponse(env.data) ?: extractText(env.data)
                                if (!piece.isNullOrBlank()) {
                                    if (event.sessionId == currentSessionId()) {
                                        pushBubble(ChatBubble(id = env.id ?: "cron-${System.currentTimeMillis()}", role = "assistant", content = piece, createdAt = env.timestamp))
                                        refreshSessions()
                                    }
                                    notifyCronMessage(event.sessionId, env.id ?: env.eventId, piece)
                                }
                                return@collect
                            }
                            if (!completeRun(event, requestId) && !visibleTurn) return@collect
                            settleOpenUiActions(event.sessionId, requestId, failed = false)
                            finishOutboundRequest(event.sessionId, requestId, success = true)
                            val piece = extractFullResponse(env.data) ?: extractText(env.data)
                            val attachments = distinctMedia(extractAttachments(env.data))
                            scheduleAutoSessionTitle(event.sessionId, requestId, piece)
                            if (terminalForeground || visibleTurn && event.sessionId == currentSessionId()) {
                                finishAssistant(
                                    full = piece,
                                    createdAt = extractField(env.data, "created_at") ?: env.timestamp,
                                    usage = extractUsage(env.data),
                                    attachments = attachments,
                                    completedRequestId = requestId,
                                )
                                notifyChatCompleted(event.sessionId, requestId, piece ?: _ui.value.bubbles.lastOrNull { it.role == "assistant" }?.content, true)
                                _ui.update { it.copy(isResponding = false) }
                                prepareNextForeground(event.sessionId)
                            } else {
                                notifyChatCompleted(event.sessionId, requestId, piece, false)
                                finishBackgroundRun(event.sessionId)
                            }
                            refreshSessions()
                            if (terminalForeground || visibleTurn && event.sessionId == currentSessionId()) refreshContextInspect()
                        }
                        "tool_call", "tool" -> if (foreground) handleToolCall(env.runId, env.data)
                        "tool_result" -> if (foreground) handleToolResult(env.runId, env.data)
                        "approval", "approval_required" -> handleApprovalEvent(event)
                        "approval_resolved" -> handleApprovalResolved(event)
                        "error" -> {
                            val requestId = terminalRequestId(event)
                            val msg = errorText(env)
                            if (isConcurrentOpenUiTerminal(requestId, event.sessionId, foreground, openUiActionRequestIds)) {
                                completeRun(event, requestId)
                                val settled = settleOpenUiActions(event.sessionId, requestId, failed = true)
                                if (event.sessionId == currentSessionId() && settled?.isChartApply == true) {
                                    failOpenUiChart(msg, settled.selectionKey)
                                }
                                return@collect
                            }
                            val matched = completeRun(event, requestId)
                            val visibleStuck = !matched &&
                                event.sessionId == currentSessionId() &&
                                (
                                    isCurrentSessionRunActive() ||
                                        _ui.value.isResponding ||
                                        _ui.value.bubbles.any { it.streaming }
                                    )
                            if (visibleStuck) {
                                // The frame may omit the request id after a journal
                                // gap. The visible session still has to leave 「生成中」.
                                // Anything visibly working is proof enough; an id alone
                                // is not, or a replayed old error would invent a failure.
                                clearRuns(event.sessionId)
                            } else if (!matched) {
                                // Nothing on screen to fix, but a send may still be
                                // queued as Sending with no id to close it by lookup.
                                // Leaving it open would block every later message in
                                // this session, since firstQueued() skips Sending.
                                failInFlightOutbound(event.sessionId, msg)
                                return@collect
                            }
                            val settled = settleOpenUiActions(event.sessionId, requestId, failed = true)
                            if (event.sessionId == currentSessionId() && settled?.isChartApply == true) {
                                failOpenUiChart(msg, settled.selectionKey)
                            }
                            finishOutboundRequest(event.sessionId, requestId, success = false, error = msg)
                            if (foreground || visibleStuck) {
                                finishInterruptedAssistant()
                                pushBubble(
                                    ChatBubble(
                                        id = "err-${System.currentTimeMillis()}",
                                        role = "error",
                                        content = msg,
                                    ),
                                )
                                _ui.update {
                                    it.copy(
                                        activityLine = "请求失败 · ${failureNextStep(msg)}",
                                        isResponding = false,
                                        liveSummary = null,
                                        processNotice = "请求失败",
                                        progressSteps = it.progressSteps.map { step ->
                                            if (step.status == ProgressStatus.Active) step.copy(label = "请求失败", status = ProgressStatus.Failed) else step
                                        },
                                    )
                                }
                                prepareNextForeground(event.sessionId)
                            } else {
                                finishBackgroundRun(event.sessionId)
                            }
                        }
                        // Compaction runs over HTTP and registers no ActiveRun, so
                        // there is no foreground id to match. Gate on the session
                        // instead, the same way the lucky branch does.
                        "compact" -> if (event.sessionId == currentSessionId()) handleCompactEvent(env.data)
                        "task_event" -> handleTaskEvent(env.data)
                        "status", "info" -> {
                            val state = extractField(env.data, "state")
                            val message = extractField(env.data, "message") ?: extractText(env.data)
                            when (state?.lowercase()) {
                                "approval_resolved" -> handleApprovalResolved(event)
                                "thinking" -> if (foreground) updatePhase("thinking", "Thinking through the request")
                                "executing" -> if (foreground) updatePhase("executing", "Working on your request")
                                "lucky" -> if (event.sessionId == currentSessionId() && !message.isNullOrBlank()) {
                                    // Lucky acknowledgements have no active run ID,
                                    // so they are not foreground events. They still
                                    // belong to the visible session.
                                    val requestId = event.envelope.parentId
                                    if (requestId != null && message.contains("已收集")) {
                                        acknowledgeLuckySegment(requestId)
                                    }
                                    applyLuckyStatus(message)
                                    if (!message.contains("已收集")) {
                                        pushBubble(
                                            ChatBubble(
                                                id = "lucky-${System.currentTimeMillis()}",
                                                role = "assistant",
                                                content = message,
                                                createdAt = nowIsoTimestamp(),
                                            ),
                                        )
                                    }
                                }
                                "idle" -> {
                                    val requestId = terminalRequestId(event)
                                    val visibleTurn = hasVisibleTurn(event.sessionId)
                                    val terminalForeground = isForegroundEvent(event, requestId)
                                    if (isConcurrentOpenUiTerminal(requestId, event.sessionId, terminalForeground, openUiActionRequestIds)) {
                                        completeRun(event, requestId)
                                        settleOpenUiActions(event.sessionId, requestId, failed = false)
                                        return@collect
                                    }
                                    if (!completeRun(event, requestId) && !visibleTurn) return@collect
                                    settleOpenUiActions(event.sessionId, requestId, failed = false)
                                    finishOutboundRequest(event.sessionId, requestId, success = true)
                                    scheduleAutoSessionTitle(event.sessionId, requestId, null)
                                    if (terminalForeground || visibleTurn && event.sessionId == currentSessionId()) {
                                        finishAssistant(null, completedRequestId = requestId)
                                        notifyChatCompleted(event.sessionId, requestId, _ui.value.bubbles.lastOrNull { it.role == "assistant" }?.content, true)
                                        _ui.update { current ->
                                            current.copy(
                                                isResponding = false,
                                                activityLine = "已回复",
                                                liveSummary = null,
                                                processNotice = null,
                                                progressSteps = current.progressSteps.map { step ->
                                                    if (step.status == ProgressStatus.Active) step.copy(status = ProgressStatus.Complete) else step
                                                },
                                            )
                                        }
                                        prepareNextForeground(event.sessionId)
                                    } else {
                                        notifyChatCompleted(event.sessionId, requestId, null, false)
                                        finishBackgroundRun(event.sessionId)
                                    }
                                }
                                else -> if (foreground) {
                                    val summary = extractField(env.data, "summary")?.trim().orEmpty()
                                    val line = summary.ifBlank { message?.trim().orEmpty() }
                                    if (line.isNotEmpty()) updatePhase("status", line)
                                    else _ui.update { it.copy(activityLine = "正在回复") }
                                }
                            }
                        }
                        "reasoning" -> {
                            if (!foreground) return@collect
                            val stage = extractField(env.data, "stage").orEmpty()
                            val round = extractField(env.data, "round")?.toIntOrNull()
                            val summary = extractField(env.data, "summary")?.trim().orEmpty()
                            // Reasoning content chunks are verbatim append-only deltas; keep leading spaces and newlines intact.
                            val content = extractField(env.data, "content").orEmpty()
                            if (stage == "continue") foldAssistantRound()
                            val label = when {
                                summary.isNotEmpty() -> summary
                                stage == "continue" -> "Reviewing tool results"
                                else -> "Analyzing the request"
                            }
                            if (stage == "content") {
                                if (content.isNotEmpty()) upsertReasoningBubble(round, content, true)
                                // Content stays in the sheet. Only a real summary replaces the fold.
                                if (summary.isNotEmpty()) updatePhase("reasoning-${round ?: 0}", summary)
                            } else {
                                upsertReasoningBubble(round, label, false)
                                updatePhase("reasoning-${round ?: 0}", label)
                            }
                        }
                        else -> {
                            if (foreground && env.error != null) {
                                _ui.update { it.copy(activityLine = "回复失败。回到聊天后重试这一条。") }
                            }
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    // A malformed replay event must not cancel the collector and
                    // take down the whole ViewModel. Keep the error generic because
                    // event payloads can contain credentials or user content.
                    _ui.update {
                        it.copy(activityLine = "没能读到这条状态。重新连接后再试。")
                    }
                } finally {
                    container.wsClient.commitEventCursor(event)
                }
            }
        }
    }

    private fun isStandaloneConnection(): Boolean =
        container.settingsRepository.snapshot().connectionMode == "standalone"

    private fun isStandaloneRequestCurrent(settings: StandaloneSettings): Boolean {
        val current = container.settingsRepository.snapshot()
        return current.connectionMode == "standalone" &&
            current.standaloneApiBase == settings.apiBase &&
            current.standaloneApiKey == settings.apiKey &&
            current.standaloneSessionId == settings.sessionId
    }

    /**
     * The stored transcript belongs to a session, not to the credentials it was
     * fetched with: editing the URL or Key must not hide a reply already paid for.
     */
    private fun isStandaloneSessionCurrent(sessionId: String): Boolean {
        val current = container.settingsRepository.snapshot()
        return current.connectionMode == "standalone" && current.standaloneSessionId == sessionId
    }

    private fun currentSessionId(): String =
        container.settingsRepository.snapshot().sessionId.ifBlank { "android-main" }

    private fun currentCacheConnectionMatches(apiBase: String, apiKey: String): Boolean {
        val current = container.settingsRepository.snapshot()
        return current.apiBase.trim().trimEnd('/').equals(apiBase.trim().trimEnd('/'), ignoreCase = true) &&
            current.apiKey.trim() == apiKey.trim()
    }

    private fun restoreOutboundQueue() {
        val stopped = mutableSetOf<String>()
        stoppedDuringRestore = stopped
        viewModelScope.launch {
            val settings = container.settingsRepository.snapshot()
            val restored = runCatching {
                container.sessionCache.listOutbound(settings.apiBase, settings.apiKey)
            }.getOrDefault(emptyList())
            if (!currentCacheConnectionMatches(settings.apiBase, settings.apiKey)) return@launch
            if (stoppedDuringRestore !== stopped) return@launch
            stoppedDuringRestore = null
            val restoredItems = restored.map { cached ->
                OutboundQueueItem(
                    id = cached.clientMessageId,
                    sessionId = cached.sessionId,
                    preview = cached.preview,
                    message = cached.message,
                    attachments = cached.attachments,
                    // A process restart cannot know whether a previous frame
                    // reached the computer. Replay the same client id. This is
                    // safe only while the runtime dedupes on client_message_id,
                    // including after the idempotency window expires. Accepted,
                    // ServerQueued, and Running are replayed too; there is no
                    // local proof they were stored.
                    requestId = null,
                    status = if (cached.status == OutboundQueueStatus.Failed.name) {
                        OutboundQueueStatus.Failed
                    } else {
                        OutboundQueueStatus.Queued
                    },
                    error = cached.error,
                    createdAt = cached.createdAt,
                )
            }
            // Stop may have run while listOutbound was reading an older snapshot.
            val (cancelled, pending) = restoredItems.partition {
                it.id in stopped && outboundChatQueue.findByRequestOrId(it.sessionId, it.id) == null
            }
            cancelled.forEach { removePersistedOutbound(it) }
            val inMemoryItems = outboundChatQueue.sessionIds().flatMap(outboundChatQueue::items)
            outboundChatQueue.replace(
                (pending + inMemoryItems)
                    .associateBy(OutboundQueueItem::id)
                    .values
                    .sortedBy(OutboundQueueItem::createdAt),
            )
            outboundRestored = true
            val current = currentSessionId()
            val cachedPage = runCatching {
                container.sessionCache.loadPage(settings.apiBase, current, settings.apiKey)
            }.getOrNull()
            if (cachedPage != null) {
                confirmedOutbound(current, cachedPage.messages).forEach { id ->
                    outboundChatQueue.remove(id)?.let(::removePersistedOutbound)
                }
            }
            publishOutboundQueue(currentSessionId())
            dispatchPendingSessions()
        }
    }

    private fun persistOutbound(item: OutboundQueueItem) {
        val settings = container.settingsRepository.snapshot()
        enqueueOutboundPersistence(item.id) {
            val initial = item.status == OutboundQueueStatus.Persisting
            val saved = writeOutboxRow {
                container.sessionCache.saveOutbound(
                    apiBase = settings.apiBase,
                    apiKey = settings.apiKey,
                    item = CachedOutboundMessage(
                        sessionId = item.sessionId,
                        clientMessageId = item.id,
                        preview = item.preview,
                        message = item.message,
                        attachments = item.attachments,
                        status = if (initial) OutboundQueueStatus.Queued.name else item.status.name,
                        requestId = item.requestId,
                        error = item.error,
                        createdAt = item.createdAt,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            if (!saved && !initial && currentCacheConnectionMatches(settings.apiBase, settings.apiKey)) {
                _ui.update { it.copy(snackbarMessage = "待发状态未保存，重连时请核对消息") }
            }
            if (initial) withContext(Dispatchers.Main.immediate) {
                if (!currentCacheConnectionMatches(settings.apiBase, settings.apiKey)) return@withContext
                val row = outboundChatQueue.finishPersistence(item, saved) ?: return@withContext
                if (!saved) {
                    if (!isCurrentSessionRunActive()) noteOutboundSendFailure(row, row.error.orEmpty())
                }
                publishOutboundQueue(item.sessionId)
                dispatchNextOutbound(item.sessionId)
            }
        }
    }

    private fun removePersistedOutbound(item: OutboundQueueItem): Job {
        val settings = container.settingsRepository.snapshot()
        return enqueueOutboundPersistence(item.id) {
            val removed = writeOutboxRow {
                container.sessionCache.removeOutbound(
                    apiBase = settings.apiBase,
                    apiKey = settings.apiKey,
                    sessionId = item.sessionId,
                    clientMessageId = item.id,
                )
            }
            if (!removed && currentCacheConnectionMatches(settings.apiBase, settings.apiKey)) {
                _ui.update { it.copy(snackbarMessage = "未能清除本地待发记录，请在重启前核对消息") }
            }
        }
    }

    private fun enqueueOutboundPersistence(
        clientMessageId: String,
        operation: suspend () -> Unit,
    ): Job {
        lateinit var next: Job
        synchronized(outboundPersistenceJobs) {
            val previous = outboundPersistenceJobs[clientMessageId]
            next = viewModelScope.launch(Dispatchers.IO) {
                previous?.join()
                operation()
            }
            outboundPersistenceJobs[clientMessageId] = next
        }
        next.invokeOnCompletion {
            synchronized(outboundPersistenceJobs) {
                if (outboundPersistenceJobs[clientMessageId] === next) {
                    outboundPersistenceJobs.remove(clientMessageId)
                }
            }
        }
        return next
    }

    private fun publishOutboundQueue(sessionId: String = currentSessionId()) {
        val items = outboundChatQueue.items(sessionId)
        _ui.update { current ->
            if (currentSessionId() != sessionId) {
                current
            } else {
                val byId = items.associateBy(OutboundQueueItem::id)
                current.copy(
                    outboundQueue = items,
                    bubbles = current.bubbles.map { bubble ->
                        val outboundId = bubble.outboundId ?: return@map bubble
                        val item = byId[outboundId]
                        if (item == null) {
                            bubble.copy(outboundStatus = null, outboundError = null)
                        } else {
                            bubble.copy(
                                outboundStatus = item.status,
                                outboundError = item.error,
                            )
                        }
                    },
                )
            }
        }
    }

    private fun queueItemId(): String = "outbound-${System.currentTimeMillis()}-${UUID.randomUUID()}"

    private fun dispatchNextOutbound(sessionId: String) {
        if (!outboundRestored) return
        outboundChatQueue.drain(sessionId, ::trySendOutbound)
    }

    private fun trySendOutbound(item: OutboundQueueItem): Boolean {
        val origin = _ui.value
        if (!taskConnectionMatches(origin) || origin.settings.wsUrl != container.settingsRepository.snapshot().wsUrl) return false
        val sessionId = item.sessionId
        val handle = container.wsClient.sendChat(
            item.message,
            attachments = item.attachments,
            sessionId = sessionId,
            origin = origin.settings,
            requestId = item.id,
        )
        if (handle != null) {
            inboundEventGate.reopenRun(handle.sessionId, handle.requestId, handle.cursorKey)
            markOutboundSent(item.id, handle)
            registerRun(handle)
            if (activeRuns[sessionId]?.size == 1) anchorForegroundTurn()
            return true
        }

        // The socket is not upgraded yet. Leave the row queued. Do not persist
        // Failed, do not put the draft back, and do not awaitConnected on this
        // session's only dispatch job (that used to block the next send for 20s).
        // The socket-state collector sends the row once the connection is up.
        val activity = holdOutboundUntilSocketReady { force ->
            container.wsClient.connect(sessionId, force = force)
        }
        if (sessionId == currentSessionId()) {
            _ui.update { state ->
                if (state.activityLine?.startsWith("发送失败") == true) state
                else state.copy(activityLine = activity)
            }
        }
        return false
    }

    private fun markOutboundSent(itemId: String, handle: WsChatHandle) {
        val updated = outboundChatQueue.update(
            id = itemId,
            status = OutboundQueueStatus.Sending,
            requestId = handle.requestId,
            clearError = true,
        )
        if (updated != null) persistOutbound(updated)
        publishOutboundQueue(handle.sessionId)
    }

    private fun finishOutboundRequest(
        sessionId: String,
        requestId: String?,
        success: Boolean,
        error: String? = null,
    ) {
        val item = requestId
            ?.takeIf(String::isNotBlank)
            ?.let { outboundChatQueue.findByRequestOrId(sessionId, it) }
            ?: outboundChatQueue.firstInFlight(sessionId)
            ?: run {
                dispatchNextOutbound(sessionId)
                return
            }
        if (success || !item.status.neverLeftDevice()) {
            // The frame reached the socket, or the turn already ended. Drop the
            // chip. A server-side failure stays on the activity line; painting
            // 「未送达」 here made history look stuck behind a send that landed.
            outboundChatQueue.remove(item.id)?.let(::removePersistedOutbound)
            if (!success && sessionId == currentSessionId()) {
                _ui.update { state ->
                    state.copy(activityLine = "发送失败 · ${error ?: "消息发送失败"}")
                }
            }
        } else {
            val failed = outboundChatQueue.update(
                item.id,
                status = OutboundQueueStatus.Failed,
                error = error ?: "消息发送失败",
            )
            if (failed != null) persistOutbound(failed)
            noteOutboundSendFailure(item, error ?: "消息发送失败")
        }
        publishOutboundQueue(sessionId)
        if (success && sessionId == currentSessionId()) {
            loadHistory(sessionId, reset = true, forceSync = true)
        }
        dispatchNextOutbound(sessionId)
    }

    private fun noteOutboundSendFailure(item: OutboundQueueItem, error: String) {
        if (item.sessionId != currentSessionId()) return
        // Keep the user bubble and the composer. Putting the text back used to
        // turn one failed send into a second identical message.
        _ui.update { state ->
            state.copy(
                activityLine = "发送失败 · $error",
                isResponding = false,
            )
        }
    }

    fun retryOutboundMessage(itemId: String) {
        if (!composerConnectionCurrent(_ui.value)) return
        val item = outboundChatQueue.items(currentSessionId()).firstOrNull { it.id == itemId }
            ?: return
        if (item.status != OutboundQueueStatus.Failed) return
        // Reuse the current socket. connect(force = true) used to tear down a
        // connection that was already delivering the reply.
        holdOutboundUntilSocketReady { force ->
            container.wsClient.connect(item.sessionId, force = force)
        }
        val retried = outboundChatQueue.update(item.id, status = OutboundQueueStatus.Persisting, clearError = true)
        if (retried != null) persistOutbound(retried)
        publishOutboundQueue(item.sessionId)
    }

    /** Removes one outbound item (including stuck in-flight indicators) without touching the rest of the FIFO. */
    fun removeQueuedOutboundMessage(itemId: String) {
        val item = outboundChatQueue.items(currentSessionId()).firstOrNull { it.id == itemId } ?: return
        outboundChatQueue.remove(item.id)?.let(::removePersistedOutbound)
        val dropBubble = !item.status.isInFlight()
        _ui.update { state ->
            state.copy(
                bubbles = if (dropBubble) {
                    state.bubbles.filterNot { it.outboundId == item.id }
                } else {
                    state.bubbles.map { bubble ->
                        if (bubble.outboundId == item.id) {
                            bubble.copy(outboundStatus = null, outboundError = null)
                        } else {
                            bubble
                        }
                    }
                },
                outboundQueue = outboundChatQueue.items(item.sessionId),
            )
        }
        dispatchNextOutbound(item.sessionId)
    }

    /** Returns one queued/failed message to the composer and removes its row. */
    fun restoreQueuedOutboundMessage(itemId: String) {
        val item = outboundChatQueue.items(currentSessionId()).firstOrNull { it.id == itemId } ?: return
        if (item.status.isInFlight()) return
        outboundChatQueue.remove(item.id)?.let(::removePersistedOutbound)
        _ui.update { state ->
            state.copy(
                composer = item.message,
                pendingMedia = emptyList(),
                pendingQuote = null,
                bubbles = state.bubbles.filterNot { it.outboundId == item.id },
                outboundQueue = outboundChatQueue.items(item.sessionId),
                activityLine = null,
            )
        }
        dispatchNextOutbound(item.sessionId)
    }

    private fun sessionRuns(sessionId: String): LinkedHashMap<String, ActiveRun> =
        activeRuns.getOrPut(sessionId) { LinkedHashMap() }

    private fun isCurrentSessionRunActive(): Boolean = activeRuns[currentSessionId()]?.isNotEmpty() == true

    private fun workingSessionIdsSnapshot(): Set<String> =
        activeRuns.filterValues { it.isNotEmpty() }.keys.toSet()

    private fun publishWorkingSessions() {
        val working = workingSessionIdsSnapshot()
        _ui.update { current ->
            if (current.workingSessionIds == working) current
            else current.copy(workingSessionIds = working)
        }
    }

    private fun registerRun(handle: WsChatHandle) {
        val runs = sessionRuns(handle.sessionId)
        val existing = runs[handle.requestId]
        if (existing != null) {
            if (handle.ownsLease && !existing.handle.ownsLease) {
                runs[handle.requestId] = ActiveRun(handle, container.wsClient.connectionLiveness(handle.connectionId).openedAtMs)
                publishWorkingSessions()
            }
            return
        }
        runs[handle.requestId] = ActiveRun(handle, container.wsClient.connectionLiveness(handle.connectionId).openedAtMs)
        foregroundRequestIds.putIfAbsent(handle.sessionId, handle.requestId)
        publishWorkingSessions()
        refreshApprovals()
    }

    private fun eventRequestId(event: WsEvent): String? =
        event.envelope.parentId
            ?: event.envelope.runId?.takeIf { id -> activeRuns[event.sessionId]?.containsKey(id) == true }

    private fun isForegroundEvent(event: WsEvent, requestIdOverride: String? = null): Boolean {
        if (event.sessionId != currentSessionId()) return false
        val requestId = requestIdOverride ?: if (isTerminalEvent(event)) terminalRequestId(event) else eventRequestId(event)
        // A reconnect notice has no request id. Comparing it with a missing
        // foreground id used to treat "connected" as the live turn.
        if (connectionStatusLightsTurn(event.envelope.type, extractField(event.envelope.data, "state"), requestId)) {
            return false
        }
        if (requestId == null) return false
        return requestId == foregroundRequestIds[event.sessionId]
    }

    private fun isTerminalEvent(event: WsEvent): Boolean = isTerminalFrame(event)

    private fun terminalRequestId(event: WsEvent): String? {
        if (!isTerminalEvent(event)) return eventRequestId(event)
        val explicit = event.envelope.parentId?.takeIf(String::isNotBlank)
            ?: event.envelope.runId?.takeIf(String::isNotBlank)
        val runs = activeRuns[event.sessionId].orEmpty()
        return selectTerminalRunId(explicit, runs.keys, foregroundRequestIds[event.sessionId])
    }

    private fun hasVisibleTurn(sessionId: String): Boolean {
        if (activeRuns[sessionId]?.isNotEmpty() == true) return true
        if (outboundChatQueue.firstInFlight(sessionId) != null) return true
        if (sessionId != currentSessionId()) return false
        val state = _ui.value
        return state.isResponding || state.bubbles.any { it.streaming }
    }

    private fun touchRun(event: WsEvent) {
        val requestId = event.envelope.parentId?.takeIf(String::isNotBlank)
            ?: event.envelope.runId?.takeIf(String::isNotBlank)
            ?: foregroundRequestIds[event.sessionId]
        if (requestId == null) return
        if (connectionStatusLightsTurn(event.envelope.type, extractField(event.envelope.data, "state"), event.envelope.parentId)) return
        activeRuns[event.sessionId]?.get(requestId)?.let { run ->
            run.lastEventAt = System.currentTimeMillis()
            // A fresh silence starts a fresh waiting-notice cadence.
            run.awaitingNoticeBucket = -1L
        }
    }

    private fun completeRun(event: WsEvent, requestId: String? = terminalRequestId(event)): Boolean =
        completeRun(event.sessionId, requestId)

    private fun completeRun(sessionId: String, requestId: String?): Boolean {
        val runs = activeRuns[sessionId] ?: return false
        val selectedId = requestId ?: return false
        val run = runs.remove(selectedId) ?: return false
        if (run.handle.ownsLease) container.wsClient.release(run.handle.connectionId)
        if (runs.isEmpty()) {
            activeRuns.remove(sessionId)
            foregroundRequestIds.remove(sessionId)
        } else if (foregroundRequestIds[sessionId] == selectedId) {
            foregroundRequestIds[sessionId] = runs.keys.first()
        }
        publishWorkingSessions()
        return true
    }

    private fun clearRuns(sessionId: String) {
        val runs = activeRuns.remove(sessionId).orEmpty()
        runs.values.forEach { run ->
            if (run.handle.ownsLease) container.wsClient.release(run.handle.connectionId)
        }
        foregroundRequestIds.remove(sessionId)
        publishWorkingSessions()
    }

    private fun finishBackgroundRun(sessionId: String) {
        if (sessionId != currentSessionId()) return
        resetAssistantStream()
        loadHistory(sessionId)
    }

    private fun refreshReopenedChatHistory() {
        if (isStandaloneConnection() || historyJob?.isActive == true) return
        val session = currentSessionId()
        val owned = activeRuns[session]?.values ?: return
        var needsHistory = false
        for (run in owned) {
            if (!run.handle.ownsLease) continue
            val link = container.wsClient.connectionLiveness(run.handle.connectionId)
            if (reopenedSinceHistoryCheck(link, run.historyOpen)) {
                run.historyOpen = link.openedAtMs
                run.checkedBeforeFailure = false
                needsHistory = true
            }
        }
        if (needsHistory) loadHistory(session, reset = true, forceSync = true)
    }

    private fun recoveryCandidates(sessionId: String, messages: List<ProviderMessage>): List<WsChatHandle> {
        val handles = activeRuns[sessionId]?.values.orEmpty().filter {
            it.handle.ownsLease && it.historyOpen > it.initialOpen
        }.map { it.handle }
        if (handles.isEmpty()) return emptyList()
        val completed = storedFinalRunIds(messages)
        return handles.filter { it.runId in completed }
    }

    /** The turn may have completed or been replaced while the history page was projected. */
    private fun settleReopenedHistory(sessionId: String, candidates: List<WsChatHandle>) {
        val foreground = foregroundRequestIds[sessionId]
        var settledForeground = false
        for (handle in candidates) {
            if (activeRuns[sessionId]?.get(handle.requestId)?.handle !== handle) continue
            if (!completeRun(sessionId, handle.requestId)) continue
            if (handle.requestId == foreground) settledForeground = true
            inboundEventGate.markHistoryCompleted(handle)
            outboundChatQueue.remove(handle.requestId)?.let(::removePersistedOutbound)
            settleOpenUiActions(sessionId, handle.requestId, failed = false)
        }
        if (settledForeground) {
            resetAssistantStream()
            prepareNextForeground(sessionId)
        }
    }

    /**
     * A socket can disappear after the runtime accepted a turn. If replay does
     * not produce another event, leave the user a retryable state instead of
     * keeping the composer locked forever.
     */
    private fun startRunRecoveryWatch() {
        if (runRecoveryJob?.isActive == true) return
        runRecoveryJob = viewModelScope.launch {
            while (isActive) {
                delay(RUN_RECOVERY_POLL_INTERVAL_MS)
                val now = System.currentTimeMillis()
                refreshReopenedChatHistory()
                val stale = activeRuns.flatMap { (sessionId, runs) ->
                    staleRunIds(
                        lastEventAt = runs.mapValues { (_, run) -> run.lastEventAt },
                        now = now,
                        timeoutMs = RUN_IDLE_TIMEOUT_MS,
                    ).map { requestId -> sessionId to requestId }
                }
                stale.forEach { (sessionId, requestId) -> settleStaleRun(sessionId, requestId) }
            }
        }
    }

    /**
     * Silence is not failure. A long tool call keeps the runtime working while
     * emitting no frames, so a healthy socket means the turn is still running:
     * report it as waiting and leave the outbox pending instead of failing it
     * and releasing the next turn. Only a dead transport, a run silent past the
     * hard limit, or a run that stays silent after a reconnect settles the
     * request. See [staleRunAction].
     */
    private fun settleStaleRun(sessionId: String, requestId: String) {
        val run = activeRuns[sessionId]?.get(requestId) ?: return
        val now = System.currentTimeMillis()
        val idleFor = now - run.lastEventAt
        when (
            staleRunAction(
                now = now,
                lastEventAt = run.lastEventAt,
                liveness = container.wsClient.connectionLiveness(run.handle.connectionId),
                idleTimeoutMs = RUN_IDLE_TIMEOUT_MS,
                hardLimitMs = RUN_STALL_HARD_LIMIT_MS,
                reconnectGraceMs = RUN_RECONNECT_GRACE_MS,
                postReconnectQuietMs = RUN_POST_RECONNECT_QUIET_MS,
            )
        ) {
            StaleRunAction.None -> return
            StaleRunAction.AwaitingServer -> noteRunAwaitingServer(sessionId, run, idleFor)
            StaleRunAction.Failed -> {
                if (sessionId == currentSessionId() && run.historyOpen > run.initialOpen &&
                    idleFor < RUN_STALL_HARD_LIMIT_MS
                ) {
                    // History may lag the upgrade, or its first HTTP request may have failed.
                    if (historyJob?.isActive == true) return
                    if (!run.checkedBeforeFailure) {
                        activeRuns[sessionId]?.values?.filter { it.historyOpen > it.initialOpen }
                            ?.forEach { it.checkedBeforeFailure = true }
                        loadHistory(sessionId, reset = true, forceSync = true)
                        return
                    }
                }
                failStaleRun(sessionId, requestId, idleFor)
            }
        }
    }

    /** Surface a quiet-but-alive turn without touching its outbox entry. */
    private fun noteRunAwaitingServer(sessionId: String, run: ActiveRun, idleFor: Long) {
        val bucket = idleFor / RUN_AWAITING_NOTICE_INTERVAL_MS
        if (run.awaitingNoticeBucket == bucket) return
        run.awaitingNoticeBucket = bucket
        if (sessionId != currentSessionId()) return
        val waited = (idleFor / 1_000).coerceAtLeast(1)
        _ui.update { state ->
            state.copy(
                isResponding = true,
                activityLine = "服务端仍在执行 · 已等待 ${waited}s",
                processNotice = "服务端仍在执行，长时间工具调用不会中断",
            )
        }
    }

    private fun failStaleRun(sessionId: String, requestId: String, idleFor: Long) {
        if (!completeRun(sessionId, requestId)) return
        settleOpenUiActions(sessionId, requestId, failed = true)
        val stale = idleFor >= RUN_STALL_HARD_LIMIT_MS
        val message = if (stale) {
            "服务端超过 ${RUN_STALL_HARD_LIMIT_MS / 60_000} 分钟没有回应。"
        } else {
            "与服务器的连接已断开，这一条可能没有完整送达。"
        }
        finishOutboundRequest(sessionId, requestId, success = false, error = message)
        if (sessionId != currentSessionId()) {
            finishBackgroundRun(sessionId)
            return
        }
        finishAssistant(null)
        clearStreamingBubbles()
        pushBubble(
            ChatBubble(
                id = "timeout-${System.currentTimeMillis()}",
                role = "error",
                content = "$message 请重试这一条。",
            ),
        )
        val headline = if (stale) "服务端无回应" else "连接已断开"
        _ui.update { state ->
            state.copy(
                isResponding = activeRuns[sessionId]?.isNotEmpty() == true,
                activityLine = "$headline · 请重试这一条",
                liveSummary = null,
                processNotice = headline,
                progressSteps = state.progressSteps.map { step ->
                    if (step.status == ProgressStatus.Active) step.copy(label = headline, status = ProgressStatus.Failed) else step
                },
            )
        }
        prepareNextForeground(sessionId)
    }

    private fun notifyChatCompleted(sessionId: String, requestId: String?, content: String?, foreground: Boolean) {
        val settings = container.settingsRepository.snapshot()
        if (!settings.notifyOnChatCompleted) return
        val viewingCurrentChat = appInForeground && foreground && sessionId == currentSessionId() && _ui.value.destination == AppDestination.Chat
        if (!viewingCurrentChat) container.notifications.notifyCompleted(sessionId, requestId, content)
    }

    private fun noteTaskProgress(tasks: List<TaskSummary>) {
        val settings = container.settingsRepository.snapshot()
        val seen = tasks.map { it.id }.toSet()
        tasks.forEach { task ->
            val fingerprint = listOf(task.status, task.progress, task.runningChildren, task.completedChildren, task.failedChildren, task.lastActivityAt, task.error).joinToString("|")
            val previous = taskFingerprints.put(task.id, fingerprint)
            if (!progressWatchReady || previous == null || previous == fingerprint) return@forEach
            val subagent = !task.parentId.isNullOrBlank() || task.source.equals("tool", true) || task.mode in setOf("single", "parallel", "pipeline", "debate", "auto")
            val kind = if (subagent) RuntimeNoticeKind.Subagent else RuntimeNoticeKind.Background
            val enabled = if (subagent) settings.notifyOnSubagent else settings.notifyOnBackground
            val viewing = appInForeground && (
                (subagent && _ui.value.destination == AppDestination.Tasks && _ui.value.selectedTaskId == task.id) ||
                    (!subagent && _ui.value.destination == AppDestination.Background)
                )
            val terminal = task.status.isTerminalTaskStatus()
            val worthy = RuntimeNoticePolicy.taskWorthy(task.status, includeProgress = settings.notifyOnProgress)
            if (!enabled || viewing || !worthy) {
                if (terminal) container.notifications.cancelTask(kind, task.id)
                return@forEach
            }
            val name = task.description.ifBlank { task.id }
            val title = RuntimeNoticePolicy.taskHeadline(if (subagent) "子代理" else "任务", name, task.status)
            val children = if (task.childCount > 0) "${task.completedChildren}/${task.childCount}" else null
            val body = RuntimeNoticePolicy.taskBody(task.status, task.error.orEmpty(), task.progress, children)
            container.notifications.notifyTask(kind, task.id, title, body, task.executionSession().orEmpty(), terminal, background = false)
        }
        taskFingerprints.keys.retainAll(seen)
        if (tasks.isNotEmpty() || progressWatchReady) progressWatchReady = true
    }

    private fun noteBackgroundProgress(tasks: List<AutonomyTaskSummary>) {
        val settings = container.settingsRepository.snapshot()
        val seen = tasks.map { it.id }.toSet()
        val viewing = appInForeground && _ui.value.destination == AppDestination.Background
        tasks.forEach { task ->
            val fingerprint = listOf(task.state, task.attempts, task.continuations, task.lastActivityAt, task.error, task.resultPreview, task.verified).joinToString("|")
            val previous = backgroundFingerprints.put(task.id, fingerprint)
            if (!progressWatchReady || previous == null || previous == fingerprint || !settings.notifyOnBackground || viewing) return@forEach
            val terminal = task.state.isTerminalTaskStatus() || task.state.equals("done", true) || task.state.equals("succeeded", true)
            if (!RuntimeNoticePolicy.backgroundWorthy(task.state, settings.notifyOnProgress)) {
                if (terminal) container.notifications.cancelTask(RuntimeNoticeKind.Background, task.id)
                return@forEach
            }
            val name = task.title.ifBlank { task.id }
            val title = RuntimeNoticePolicy.taskHeadline("后台任务", name, task.state)
            val detail = task.error?.takeIf { it.isNotBlank() } ?: task.resultPreview.orEmpty()
            val body = RuntimeNoticePolicy.taskBody(task.state, detail)
            container.notifications.notifyTask(RuntimeNoticeKind.Background, task.id, title, body, task.autonomyExecutionSession().orEmpty(), terminal)
        }
        backgroundFingerprints.keys.retainAll(seen)
    }

    private fun noteCronProgress(jobs: List<CronJob>) {
        val settings = container.settingsRepository.snapshot()
        val seen = jobs.map { it.id }.toSet()
        var popup: CronPopup? = null
        jobs.forEach { job ->
            // The run key is what the person has not seen yet; the popup is only
            // how that same run is shown while a page is already open.
            val runKey = "${job.id}:${job.lastRun.orEmpty()}:${job.runCount}"
            val previous = cronFingerprints.put(job.id, runKey)
            if (cronUsesDurableDelivery(job)) return@forEach
            if (!settings.notifyOnCron || !RuntimeNoticePolicy.cronRunWorthy(previous, runKey)) return@forEach
            val sessionId = job.metadata["session_id"].orEmpty()
            if (cronPopupSuppressed(appInForeground, _ui.value.destination == AppDestination.Chat, currentSessionId(), sessionId)) return@forEach
            val failed = job.errorCount > 0 && !job.lastError.isNullOrBlank()
            val name = job.name.ifBlank { job.id }
            val body = RuntimeNoticePolicy.cronBody(name, failed, job.lastError.orEmpty())
            container.notifications.notifyCron(sessionId, runKey, body, failed)
            if (appInForeground) {
                popup = CronPopup(
                    jobId = job.id,
                    sessionId = sessionId,
                    title = RuntimeNoticePolicy.cronHeadline(name, failed),
                    body = body,
                    eventId = runKey,
                )
            }
        }
        cronFingerprints.keys.retainAll(seen)
        if (popup != null) _ui.update { it.copy(cronPopup = popup) }
    }

    fun dismissCronPopup() {
        _ui.update { it.copy(cronPopup = null) }
    }

    fun openCronPopup() {
        val popup = _ui.value.cronPopup ?: return
        _ui.update { it.copy(cronPopup = null) }
        if (popup.sessionId.isNotBlank()) openSessionFromNotification(popup.sessionId)
        else navigate(AppDestination.Cron)
    }

    private fun notifyCronMessage(sessionId: String, eventId: String?, content: String) {
        val settings = container.settingsRepository.snapshot()
        if (!settings.notifyOnCron) return
        if (cronPopupSuppressed(appInForeground, _ui.value.destination == AppDestination.Chat, currentSessionId(), sessionId)) return
        container.notifications.notifyCron(sessionId, eventId, content)
        if (appInForeground) {
            _ui.update {
                it.copy(cronPopup = CronPopup(
                    jobId = eventId.orEmpty(),
                    sessionId = sessionId,
                    title = "定时消息",
                    body = content.ifBlank { "定时任务有新结果" },
                    eventId = eventId.orEmpty(),
                ))
            }
        }
    }

    private fun handleTaskEvent(data: kotlinx.serialization.json.JsonElement?) {
        val taskId = extractField(data, "task_id").orEmpty()
        if (taskId.isBlank()) return
        val type = extractField(data, "type").orEmpty()
        val status = extractField(data, "status").orEmpty()
        val message = extractField(data, "message").orEmpty()
        val description = extractField(data, "description").orEmpty()
        val sessionId = extractTaskEventSessionId(data)
        val parentId = extractField(data, "parent_id").orEmpty()
        val progress = extractField(data, "progress")?.toDoubleOrNull()
        val terminal = status.isTerminalTaskStatus() || type.endsWith("completed") || type.endsWith("failed") || type.endsWith("cancelled")
        val subagent = parentId.isNotBlank() || type.startsWith("task.child") || extractField(data, "mode").orEmpty() in setOf("single", "parallel", "pipeline", "debate", "auto")
        if (_ui.value.destination == AppDestination.Tasks || subagent) {
            viewModelScope.launch { refreshTasksNow() }
        }
        if (_ui.value.destination == AppDestination.Background) {
            viewModelScope.launch { refreshBackgroundNow() }
        }
        val settings = container.settingsRepository.snapshot()
        val kind = if (subagent) RuntimeNoticeKind.Subagent else RuntimeNoticeKind.Background
        val enabled = if (subagent) settings.notifyOnSubagent else settings.notifyOnBackground
        val viewing = appInForeground && (
            (subagent && _ui.value.destination == AppDestination.Tasks) ||
                (!subagent && _ui.value.destination == AppDestination.Background)
            )
        val worthy = RuntimeNoticePolicy.eventWorthy(status, type, settings.notifyOnProgress)
        if (!enabled || viewing || !worthy) {
            if (terminal) container.notifications.cancelTask(kind, taskId)
            return
        }
        val titleName = description.ifBlank { taskId }
        val outcome = status.ifBlank { if (terminal) type.substringAfterLast('.') else "running" }
        val title = RuntimeNoticePolicy.taskHeadline(if (subagent) "子代理" else "后台任务", titleName, outcome)
        val body = RuntimeNoticePolicy.taskBody(outcome, message, progress)
        container.notifications.notifyTask(kind, taskId, title, body, sessionId, terminal, background = false)
    }

    /** Reads both explicit and legacy metadata session links from task events. */
    private fun extractTaskEventSessionId(data: kotlinx.serialization.json.JsonElement?): String {
        val obj = data as? JsonObject ?: return ""
        val metadata = obj["metadata"] as? JsonObject
        return sequenceOf(
            extractField(data, "execution_session_id"),
            extractField(data, "session_id"),
            extractField(data, "owner_session_id"),
            (metadata?.get("execution_session_id") as? JsonPrimitive)?.contentOrNull,
            (metadata?.get("session_id") as? JsonPrimitive)?.contentOrNull,
            (metadata?.get("owner_session_id") as? JsonPrimitive)?.contentOrNull,
        ).mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }.firstOrNull().orEmpty()
    }

    private fun ensureReplayedRun(event: WsEvent) {
        val requestId = event.envelope.parentId ?: return
        if (event.envelope.runId.isNullOrBlank()) return
        if (activeRuns[event.sessionId]?.containsKey(requestId) == true) return
        // Replay updates records. Only an explicit still-executing mark may
        // light 「生成中」. A historical status or reasoning frame must not.
        if (!replayRegistersLiveRun(event.envelope)) return
        registerRun(container.wsClient.replayHandle(event, requestId))
    }

    private fun errorText(env: com.luckyagent.android.data.api.WsEnvelope): String =
        env.error
            ?: extractField(env.data, "message")
            ?: extractText(env.data)
            ?: "Unknown error"

    /** Shown after a failed turn so 「生成中」 is replaced by a next step. */
    private fun failureNextStep(message: String): String = when {
        message.contains("journal sequence gap", ignoreCase = true) -> "这次回复没有送达，请再发一次"
        message.contains("too large", ignoreCase = true) -> "消息过大，缩短后再发"
        else -> "请再发一次"
    }

    private fun clearStreamingBubbles() {
        _ui.update { current ->
            if (current.bubbles.none { it.streaming }) return@update current
            current.copy(
                bubbles = current.bubbles.map { bubble ->
                    if (bubble.streaming) bubble.copy(streaming = false) else bubble
                },
                isResponding = false,
            )
        }
    }

    /** Keep the text already received when the provider closes the stream. */
    private fun finishInterruptedAssistant() {
        assistantFlushJob?.cancel()
        assistantFlushJob = null
        flushAssistantPending()
        val id = assistantBufferId
        _ui.update { state ->
            state.copy(
                bubbles = state.bubbles.map { bubble ->
                    if (id != null && bubble.id == id) bubble.copy(streaming = false, interrupted = true) else bubble
                },
                isResponding = false,
                liveSummary = null,
                processNotice = null,
            )
        }
        resetAssistantStream()
        turnSendBaseline = null
        turnUserOrdinal = null
    }

    private fun ownsOutboundLease(sessionId: String): Boolean =
        activeRuns[sessionId]?.values?.any { it.handle.ownsLease } == true

    /**
     * An error frame without a request id cannot close its queue item by lookup,
     * so the message the user just sent would stay on 「发送中」 while the composer
     * already says the request failed. Fail whatever is still awaiting a receipt
     * by id, using the same persisted row so a retry keeps its client id.
     */
    private fun failInFlightOutbound(sessionId: String, message: String) {
        val stuck = outboundChatQueue.items(sessionId).filter { it.status.isInFlight() }
        if (stuck.isEmpty()) return
        stuck.forEach { item ->
            val failed = outboundChatQueue.update(item.id, status = OutboundQueueStatus.Failed, error = message)
            if (failed != null) persistOutbound(failed)
        }
        publishOutboundQueue(sessionId)
        dispatchNextOutbound(sessionId)
    }

    private fun markOutboundAccepted(event: WsEvent) {
        val requestId = eventRequestId(event) ?: return
        val item = outboundChatQueue.findByRequestOrId(event.sessionId, requestId) ?: return
        val type = event.envelope.type.lowercase()
        if (type == "error" || isTerminalEvent(event)) return
        val state = extractField(event.envelope.data, "state")?.lowercase().orEmpty()
        val next = when {
            state in QUEUED_STATES || type in QUEUED_TYPES -> OutboundQueueStatus.ServerQueued
            state in RUNNING_STATES || type in RUNNING_TYPES -> OutboundQueueStatus.Running
            else -> {
                val message = (
                    extractField(event.envelope.data, "message")
                        ?: extractField(event.envelope.data, "summary")
                        ?: extractText(event.envelope.data)
                    ).orEmpty().lowercase()
                when {
                    message.contains("queued") -> OutboundQueueStatus.ServerQueued
                    type in ACCEPTED_TYPES || event.envelope.parentId != null -> OutboundQueueStatus.Accepted
                    else -> return
                }
            }
        }
        if (item.status == next) return
        val updated = outboundChatQueue.update(
            item.id,
            status = next,
            requestId = requestId,
            clearError = true,
        ) ?: return
        persistOutbound(updated)
        publishOutboundQueue(event.sessionId)
    }

    private fun prepareNextForeground(sessionId: String) {
        if (sessionId != currentSessionId() || activeRuns[sessionId].isNullOrEmpty()) return
        resetAssistantStream()
        currentTurnId = "turn-${System.currentTimeMillis()}"
        anchorForegroundTurn()
        _ui.update { it.copy(isResponding = true, activityLine = "正在回复") }
    }

    /**
     * Message count at the moment a queued item becomes the foreground turn.
     * The count taken when it was only queued is stale once the previous turn
     * has been stored.
     */
    private fun anchorForegroundTurn() {
        turnSendBaseline = confirmedTurnBaseline()
        turnUserOrdinal = null
        toolStepIndex.clear()
    }

    /**
     * Count of messages already stored when this turn starts, or null while that
     * count is still unknown. Zero is valid only after a successful load of an
     * empty session. A failed or unfinished load also reports zero in memory.
     */
    private fun confirmedTurnBaseline(): Int? {
        if (!historyCountConfirmed || historySessionId != currentSessionId()) return null
        return historyMessageCount.coerceAtLeast(historyStartIndex + historyMessages.size)
    }

    private fun handleToolCall(runId: String?, data: kotlinx.serialization.json.JsonElement?) {
        foldAssistantRound()
        val name = extractToolName(data) ?: "tool"
        // The tree reaches the client as `ui_delta`; showing the raw call would
        // dump the whole catalog into the process fold.
        if (name == "present_ui") return
        val stepId = extractField(data, "step_id").orEmpty()
        val args = extractToolArgs(data)
        val stepKey = toolStepKey(currentTurnId, runId, stepId, extractField(data, "tool_call_id"))
        val id = when {
            stepKey != null -> toolStepIndex[stepKey] ?: "tool-$stepKey".also { toolStepIndex[stepKey] = it }
            else -> "tool-$currentTurnId-${System.currentTimeMillis()}"
        }
        upsertToolBubble(
            id = id,
            name = name,
            args = args,
            done = false,
            success = null,
            output = null,
        )
        upsertProgress(ChatProgressStep("tool-$id", "Using $name", ProgressStatus.Active))
        _ui.update { it.copy(activityLine = "正在使用$name") }
    }

    private fun handleToolResult(runId: String?, data: kotlinx.serialization.json.JsonElement?) {
        val name = extractToolName(data) ?: "tool"
        // Its acknowledgement is a rendering instruction, not a result to read.
        if (name == "present_ui") return
        if (name == "__memory_trace") {
            val rawElement = (data as? JsonObject)?.get("output") ?: (data as? JsonObject)?.get("display")
            val raw = when (rawElement) {
                is JsonPrimitive -> rawElement.contentOrNull
                is JsonObject, is JsonArray -> rawElement.toString()
                else -> extractText(data)
            }
            val trace = raw?.let { runCatching { sharedJson.decodeFromString(MemorySearchTrace.serializer(), it) }.getOrNull() }
            if (trace != null) {
                _ui.update { it.copy(memoryLiveTraces = (listOf(ReceivedMemoryTrace(trace, System.currentTimeMillis())) + it.memoryLiveTraces).take(20)) }
            }
            return
        }
        val stepId = extractField(data, "step_id").orEmpty()
        val output = (extractField(data, "output")
            ?: extractField(data, "display")
            ?: extractText(data)
            ?: "")
        val attempt = liveToolAttempt(runId, data)
        val success = attempt.liveSuccess(data, output)
        val attachments = if (attempt.queued) emptyList() else distinctMedia(extractAttachments(data))
        val stepKey = toolStepKey(currentTurnId, runId, stepId, extractField(data, "tool_call_id"))
        val originalId = when {
            stepKey != null -> toolStepIndex[stepKey] ?: "tool-$stepKey".also { toolStepIndex[stepKey] = it }
            else -> _ui.value.bubbles.lastOrNull { it.role == "tool" && it.toolName == name && !it.toolDone }?.id
                ?: "tool-${System.currentTimeMillis()}"
        }
        val id = _ui.value.bubbles.toolResultId(originalId, attempt)
        upsertToolBubble(
            id = id,
            name = name,
            args = null,
            done = true,
            success = success,
            output = output,
            attempt = attempt,
            attachments = attachments,
        )
        upsertProgress(
            ChatProgressStep(
                id = "tool-$id",
                label = when (success) {
                    true -> "$name finished"
                    false -> "$name failed"
                    null -> "$name · ${attempt.preparationLabel}"
                },
                status = when (success) {
                    true -> ProgressStatus.Complete
                    false -> ProgressStatus.Failed
                    null -> ProgressStatus.NotExecuted
                },
            ),
        )
        _ui.update {
            it.copy(activityLine = when (success) {
                true -> "已完成$name"
                false -> "${name}失败。回到聊天后重试这一条。"
                null -> "$name · ${attempt.preparationLabel}"
            })
        }
    }



    private fun handleCompactEvent(data: kotlinx.serialization.json.JsonElement?) {
        if (data == null) return
        val phase = extractField(data, "phase")?.lowercase().orEmpty()
        val message = extractField(data, "message")
            ?.takeIf { it.isNotBlank() }
            ?: when (phase) {
                "start" -> "Compressing conversation context…"
                "progress" -> "Compressing conversation context…"
                "done" -> "Context compressed"
                "degraded" -> "Context compressed (local fallback)"
                "failed" -> "Context compression failed"
                else -> "Compressing context…"
            }
        val pre = extractField(data, "pre_token_estimate")?.toIntOrNull()
        val post = extractField(data, "post_token_estimate")?.toIntOrNull()
        val detail = buildString {
            append(message)
            if (pre != null && post != null && pre > 0) {
                append(" · ")
                append(TokenFormat.compact(pre))
                append("→")
                append(TokenFormat.compact(post))
            }
        }
        when (phase) {
            "done", "degraded" -> {
                upsertProgress(ChatProgressStep("compact", detail, ProgressStatus.Complete))
                _ui.update { it.copy(activityLine = detail) }
            }
            "failed" -> {
                upsertProgress(ChatProgressStep("compact", detail, ProgressStatus.Failed))
                _ui.update { it.copy(activityLine = detail) }
            }
            else -> {
                upsertProgress(ChatProgressStep("compact", detail, ProgressStatus.Active))
                _ui.update { it.copy(isResponding = true, activityLine = detail) }
            }
        }
    }

    fun compactCurrentSession(forceLocal: Boolean = false) {
        compactSession(currentSessionId(), forceLocal = forceLocal)
    }

    fun compactSession(sessionId: String, forceLocal: Boolean = false) {
        val id = sessionId.trim().ifBlank { currentSessionId() }
        val title = _ui.value.sessions.firstOrNull { it.id == id }?.title?.takeIf { it.isNotBlank() } ?: id
        viewModelScope.launch {
            upsertProgress(ChatProgressStep("compact", "正在压缩「$title」", ProgressStatus.Active))
            if (id == currentSessionId()) {
                pushBubble(ChatBubble(id = "compact-$id", role = "compact", content = "正在压缩", streaming = true))
            }
            _ui.update { it.copy(activityLine = "正在压缩「$title」") }
            val result = container.api.compactSession(id, forceLocal = forceLocal)
            result.fold(
                onSuccess = { body ->
                    val line = compactResultLine(title, body)
                    upsertProgress(ChatProgressStep("compact", line, ProgressStatus.Complete))
                    replaceCompactBubble(id, line, streaming = false)
                    _ui.update { it.copy(activityLine = line, isResponding = false) }
                    if (id == currentSessionId()) {
                        loadHistory(id, reset = true)
                        refreshContextInspect(id)
                    }
                    refreshSessions()
                },
                onFailure = { err ->
                    val line = "压缩失败 · ${err.message ?: "请求失败"}"
                    upsertProgress(ChatProgressStep("compact", line, ProgressStatus.Failed))
                    replaceCompactBubble(id, line, streaming = false)
                    _ui.update { it.copy(activityLine = line, isResponding = false) }
                },
            )
        }
    }

    private fun replaceCompactBubble(sessionId: String, label: String, streaming: Boolean) {
        if (sessionId != currentSessionId()) return
        _ui.update { current ->
            val next = current.bubbles.toMutableList()
            val index = next.indexOfLast { it.role == "compact" && it.id == "compact-$sessionId" }
            val bubble = ChatBubble(id = "compact-$sessionId", role = "compact", content = label, streaming = streaming)
            if (index >= 0) next[index] = bubble else next += bubble
            current.copy(bubbles = next)
        }
    }

    private fun compactResultLine(title: String, body: com.luckyagent.android.data.api.CompactSessionResult): String {
        val pre = body.preTokenEstimate
        val post = body.postTokenEstimate
        val dropped = body.droppedMessages
        val source = body.summarySource?.takeIf { it.isNotBlank() }
        val parts = buildList {
            if (pre != null && post != null) add("${TokenFormat.compact(pre)} → ${TokenFormat.compact(post)}")
            if (dropped != null) add("去掉 $dropped 条")
            if (source != null) add(source)
        }
        val detail = body.display?.message?.takeIf { it.isNotBlank() }
            ?: parts.joinToString(" · ").ifBlank { body.display?.subtitle }
        return if (detail.isNullOrBlank()) "已压缩「$title」" else "已压缩「$title」 · $detail"
    }
    private fun updatePhase(id: String, label: String) {
        _ui.update { current ->
            if (current.progressSteps.any { it.id == "phase-$id" && it.label == label && it.status == ProgressStatus.Active }) {
                return@update current
            }
            val previous = current.progressSteps.map { step ->
                if (step.id.startsWith("phase-") && step.status == ProgressStatus.Active) {
                    step.copy(status = ProgressStatus.Complete)
                } else {
                    step
                }
            }
            val next = upsertProgressStep(previous, ChatProgressStep("phase-$id", label, ProgressStatus.Active))
            current.copy(
                isResponding = true,
                activityLine = label,
                liveSummary = label.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(160),
                processNotice = null,
                progressSteps = next,
            )
        }
    }

    private fun upsertProgress(step: ChatProgressStep) {
        _ui.update { current -> current.copy(progressSteps = upsertProgressStep(current.progressSteps, step)) }
    }

    private fun upsertProgressStep(
        steps: List<ChatProgressStep>,
        step: ChatProgressStep,
    ): List<ChatProgressStep> {
        val updated = steps.toMutableList()
        val index = updated.indexOfFirst { it.id == step.id }
        if (index >= 0) updated.removeAt(index)
        updated += step
        return updated.takeLast(8)
    }

    private fun upsertToolBubble(
        id: String,
        name: String,
        args: String?,
        done: Boolean,
        success: Boolean?,
        output: String?,
        attempt: ToolAttempt? = null,
        attachments: List<ChatMedia> = emptyList(),
    ) {
        val safeArgs = args
        val safeOutput = output
        val safeAttachments = attachments.take(MAX_UI_ATTACHMENTS)
        _ui.update { st ->
            val list = st.bubbles.toMutableList()
            val idx = list.indexOfLast { it.id == id }
            if (idx >= 0) {
                val old = list[idx]
                val result = attempt ?: old.toolAttempt
                list[idx] = old.copy(
                    role = "tool",
                    toolAttempt = result,
                    toolName = name,
                    toolArgs = safeArgs?.takeIf { it.isNotBlank() } ?: old.toolArgs,
                    toolOutput = safeOutput?.takeIf { it.isNotBlank() } ?: old.toolOutput,
                    toolDone = done || old.toolDone,
                    toolSuccess = if (done) success else old.toolSuccess,
                    attachments = if (safeAttachments.isNotEmpty()) safeAttachments else old.attachments,
                    content = buildToolContent(
                        name = name,
                        args = safeArgs?.takeIf { it.isNotBlank() } ?: old.toolArgs,
                        output = safeOutput?.takeIf { it.isNotBlank() } ?: old.toolOutput,
                        done = done || old.toolDone,
                        success = if (done) success else old.toolSuccess,
                        preparation = result?.preparationLabel,
                    ),
                    searchText = null,
                    stepId = old.stepId,
                )
            } else {
                list.insertBeforeStreamingAnswer(
                    ChatBubble(
                        id = id,
                        role = "tool",
                        content = buildToolContent(name, safeArgs, safeOutput, done, success, attempt?.preparationLabel),
                        toolAttempt = attempt,
                        toolName = name,
                        toolArgs = safeArgs,
                        toolOutput = safeOutput,
                        toolDone = done,
                        toolSuccess = success,
                        attachments = safeAttachments,
                        stepId = id.removePrefix("tool-").takeIf { it != id },
                    ),
                )
            }
            if (done) list.annotateQueuedTools(currentTurnOnly = true)
            if (done && name == "terminal") {
                list.firstOrNull { it.id == id }?.terminalMonitor()?.let { card ->
                    if (list.none { it.id == card.id }) list.insertBeforeStreamingAnswer(card)
                }
            }
            st.copy(bubbles = list)
        }
    }

    private fun upsertReasoningBubble(round: Int?, text: String, hasContent: Boolean) {
        val id = "reasoning-$currentTurnId-${round ?: 0}"
        val activeAssistantId = assistantBufferId
        _ui.update { state ->
            state.copy(
                bubbles = upsertReasoningStepBubble(
                    bubbles = state.bubbles,
                    bubbleId = id,
                    round = round,
                    text = text,
                    hasContent = hasContent,
                    assistantBufferId = activeAssistantId,
                    maxChars = MAX_UI_MESSAGE_CHARS,
                ),
            )
        }
    }

    private fun MutableList<ChatBubble>.insertBeforeStreamingAnswer(bubble: ChatBubble) {
        val answerIndex = assistantBufferId?.let { id -> indexOfLast { it.id == id } } ?: -1
        if (answerIndex >= 0) add(answerIndex, bubble) else add(bubble)
    }

    private fun extractText(data: kotlinx.serialization.json.JsonElement?): String? {
        if (data == null) return null
        return when (data) {
            is JsonPrimitive -> data.textOrNull()
            is JsonObject -> {
                sequenceOf("content", "text", "delta", "message", "response", "full_response")
                    .mapNotNull { key -> data[key].textOrNull() }
                    .firstOrNull()
            }
            else -> data.toString()
        }
    }

    private fun extractFullResponse(data: kotlinx.serialization.json.JsonElement?): String? {
        val o = data as? JsonObject ?: return null
        return o["full_response"].textOrNull()
    }

    private fun extractField(data: kotlinx.serialization.json.JsonElement?, key: String): String? {
        val o = data as? JsonObject ?: return null
        return o[key].textOrNull()
    }

    private fun extractAttachments(data: kotlinx.serialization.json.JsonElement?): List<ChatMedia> =
        data?.let { chatMediaFromAttachmentElement(it) }.orEmpty().map { media ->
            media.copy(descriptor = media.descriptor.copy(type = normalizeMediaType(media.descriptor.type)))
        }

    private fun artifactDescriptor(
        path: String,
        apiBase: String = container.settingsRepository.snapshot().apiBase,
    ): MediaAttachment? {
        val downloadUrl = artifactDownloadUrl(path, apiBase) ?: return null
        val fileName = path.replace('\\', '/').substringAfterLast('/').takeIf { it.isNotBlank() } ?: return null
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
            fileName.substringAfterLast('.', "").lowercase(),
        ) ?: "application/octet-stream"
        return MediaAttachment(
            type = normalizeMediaType(mimeType),
            fileUrl = downloadUrl,
            fileName = fileName,
            mimeType = mimeType,
        )
    }

    private fun distinctMedia(items: List<ChatMedia>): List<ChatMedia> {
        val seen = mutableSetOf<String>()
        return items.filter { media ->
            val key = mediaKey(media).ifBlank { media.localUri.orEmpty() }
            if (key.isBlank()) return@filter false
            seen.add(key)
        }
    }

    private fun normalizeMediaType(type: String): String = when {
        type.equals("image", ignoreCase = true) || type.startsWith("image/", ignoreCase = true) -> "image"
        type.equals("audio", ignoreCase = true) || type.startsWith("audio/", ignoreCase = true) -> "audio"
        type.equals("video", ignoreCase = true) || type.startsWith("video/", ignoreCase = true) -> "video"
        else -> "document"
    }

    private fun extractUsage(data: kotlinx.serialization.json.JsonElement?): TokenUsage? {
        val o = data as? JsonObject ?: return null
        val usage = o["usage"] as? JsonObject ?: return null
        fun int(key: String): Int = usage[key].intOrNullSafe() ?: 0
        val result = TokenUsage(
            inputTokens = int("input_tokens"),
            outputTokens = int("output_tokens"),
            totalTokens = int("total_tokens"),
            cachedInputTokens = int("cached_input_tokens"),
            model = usage["model"].textOrNull(),
        )
        return result.takeIf {
            it.totalTokens > 0 || it.inputTokens > 0 || it.outputTokens > 0 || it.cachedInputTokens > 0 || !it.model.isNullOrBlank()
        }
    }

    private fun nowIsoTimestamp(): String = java.time.Instant.now().toString()

    private fun extractToolName(data: kotlinx.serialization.json.JsonElement?): String? {
        val o = data as? JsonObject ?: return null
        return o["name"].textOrNull()
            ?: o["tool"].textOrNull()
    }

    private fun extractToolArgs(data: kotlinx.serialization.json.JsonElement?): String? {
        val o = data as? JsonObject ?: return null
        o["args"].textOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        o["display"].textOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        val params = o["params"]
        return when (params) {
            null -> null
            is JsonPrimitive -> params.contentOrNull
            is JsonObject, is JsonArray -> params.toString()
            else -> params.toString()
        }
    }


    private fun registerOpenUiActionRun(handle: WsChatHandle, request: OpenUiActionRequest) {
        val wasRunning = activeRuns[handle.sessionId]?.isNotEmpty() == true
        openUiActionRequestIds[handle.requestId] = request
        inboundEventGate.reopenRun(handle.sessionId, handle.requestId, handle.cursorKey)
        registerRun(handle)
        if (!wasRunning) {
            foregroundRequestIds[handle.sessionId] = handle.requestId
            if (handle.sessionId == currentSessionId()) {
                resetAssistantStream()
                currentTurnId = "turn-${System.currentTimeMillis()}"
                anchorForegroundTurn()
            }
        }
    }

    private fun settleOpenUiActions(
        sessionId: String,
        requestId: String? = null,
        extraTreeId: String? = null,
        failed: Boolean = false,
    ): OpenUiActionRequest? {
        if (sessionId != currentSessionId()) {
            val (_, settled) = settleOpenUiActionsInState(
                state = _ui.value,
                requests = openUiActionRequestIds,
                sessionId = sessionId,
                requestId = requestId,
                extraTreeId = extraTreeId,
                failed = failed,
            )
            return settled
        }
        var settled: OpenUiActionRequest? = null
        _ui.update { state ->
            val (nextState, primary) = settleOpenUiActionsInState(
                state = state,
                requests = openUiActionRequestIds,
                sessionId = sessionId,
                requestId = requestId,
                extraTreeId = extraTreeId,
                failed = failed,
            )
            settled = primary
            nextState
        }
        return settled
    }

    private fun attachOpenUi(tree: OpenUiDelta, requestId: String? = null) {
        val sessionId = currentSessionId()
        val updatedBubbles = attachOpenUiDeltaToBubbles(_ui.value.bubbles, tree)
        if (updatedBubbles != null) {
            _ui.update { it.copy(bubbles = updatedBubbles) }
            if (!tree.state.equals("streaming", ignoreCase = true)) {
                settleOpenUiActions(
                    sessionId = sessionId,
                    requestId = requestId,
                    extraTreeId = tree.treeId,
                    failed = false,
                )
            }
            return
        }
        val currentPending = pendingOpenUi
        if (tree.nodes.isEmpty()) {
            if (currentPending != null &&
                pendingOpenUiTurnId == currentTurnId &&
                tree.treeId.isNotBlank() &&
                currentPending.treeId == tree.treeId
            ) {
                pendingOpenUi = if (tree.patch) {
                    currentPending.mergePatch(tree)
                } else {
                    currentPending.copy(state = tree.state.ifBlank { currentPending.state }, patch = false)
                }
            }
        } else {
            pendingOpenUi = if (tree.patch && currentPending != null &&
                pendingOpenUiTurnId == currentTurnId && currentPending.treeId == tree.treeId
            ) {
                currentPending.mergePatch(tree)
            } else {
                tree
            }
            pendingOpenUiTurnId = currentTurnId
        }
        if (!tree.state.equals("streaming", ignoreCase = true)) {
            settleOpenUiActions(
                sessionId = sessionId,
                requestId = requestId,
                extraTreeId = tree.treeId,
                failed = false,
            )
        }
    }

    /** Hands the waiting tree to the answer bubble, once, inside its own turn. */
    private fun consumePendingOpenUi(): OpenUiDelta? {
        val tree = pendingOpenUi?.takeIf { pendingOpenUiTurnId == currentTurnId } ?: return null
        pendingOpenUi = null
        pendingOpenUiTurnId = null
        return tree
    }

    private fun appendAssistant(piece: String) {
        if (piece.isEmpty()) return
        if (assistantBufferId == null) assistantBufferId = "a-${UUID.randomUUID()}"
        // Retain one extra character so the flush can show a truncation marker.
        val remaining = (MAX_UI_MESSAGE_CHARS + 1 - assistantPending.length).coerceAtLeast(0)
        if (remaining == 0) return
        assistantPending.append(piece.take(remaining))
        if (assistantFlushJob == null) {
            assistantFlushJob = viewModelScope.launch {
                kotlinx.coroutines.delay(40)
                assistantFlushJob = null
                flushAssistantPending()
            }
        }
    }

    private fun flushAssistantPending() {
        val id = assistantBufferId ?: return
        if (assistantPending.isEmpty()) return
        val piece = assistantPending.toString()
        assistantPending.setLength(0)
        val waitingTree = consumePendingOpenUi()
        _ui.update { st ->
            val (list, nextIndex) = appendAssistantChunkToBubbles(
                bubbles = st.bubbles,
                bufferId = id,
                cachedIndex = assistantBufferIndex,
                piece = piece,
                waitingTree = waitingTree,
                maxChars = MAX_UI_MESSAGE_CHARS,
            )
            assistantBufferIndex = nextIndex
            st.copy(bubbles = list, isResponding = true)
        }
    }

    private fun finishAssistant(
        full: String?,
        createdAt: String? = null,
        usage: TokenUsage? = null,
        attachments: List<ChatMedia> = emptyList(),
        completedRequestId: String? = null,
    ) {
        assistantFlushJob?.cancel()
        assistantFlushJob = null
        val pending = assistantPending.toString()
        assistantPending.setLength(0)
        val id = assistantBufferId
        val finalId = id ?: "a-${System.currentTimeMillis()}"
        val waitingTree = consumePendingOpenUi()
        _ui.update { st ->
            val updated = finalizeAssistantBubbles(
                bubbles = st.bubbles,
                bufferId = id,
                pending = pending,
                full = full,
                createdAt = createdAt,
                usage = usage,
                attachments = attachments,
                waitingTree = waitingTree,
                maxChars = MAX_UI_MESSAGE_CHARS,
                maxAttachments = MAX_UI_ATTACHMENTS,
                fallbackBubbleId = finalId,
                isPlaceholder = ::isEmptyTurnStatusPlaceholder,
            )
            st.copy(
                bubbles = updated,
                isResponding = false,
                liveSummary = null,
                processNotice = null,
            )
        }
        assistantBufferId = null
        assistantBufferIndex = null
        if (completedRequestId != null && _ui.value.bubbles.lastOrNull()?.id == finalId) {
            completedReply = CompletedReply(
                currentSessionId(), completedRequestId, finalId, turnUserOrdinal ?: turnSendBaseline,
            )
        }
        // The turn is over, so its anchor no longer applies to the next one.
        turnSendBaseline = null
        turnUserOrdinal = null
    }

    /** The status box opened before any reasoning arrived. It is not a stored step. */
    private fun isEmptyTurnStatusPlaceholder(bubble: ChatBubble): Boolean =
        com.luckyagent.android.ui.screens.isTurnStatusPlaceholder(bubble)

    private fun mediaKey(media: ChatMedia): String {
        val descriptor = media.descriptor
        return listOf(descriptor.fileUrl, descriptor.filePath, descriptor.fileId, descriptor.fileName)
            .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
            .map(::canonicalMediaKey)
            .firstOrNull()
            .orEmpty()
    }

    private fun resetAssistantStream() {
        assistantFlushJob?.cancel()
        assistantFlushJob = null
        assistantPending.setLength(0)
        assistantBufferId = null
        assistantBufferIndex = null
        // The open turn is gone, so a tree still waiting for it has nowhere to go.
        pendingOpenUi = null
        pendingOpenUiTurnId = null
    }

    private fun foldAssistantRound() {
        val id = assistantBufferId ?: return
        assistantFlushJob?.cancel()
        assistantFlushJob = null
        // Tool events can arrive before the 40 ms stream flush. Preserve that text
        // before closing this round and starting the next assistant buffer.
        flushAssistantPending()
        _ui.update { state ->
            state.copy(bubbles = foldIntermediateAssistantBubble(state.bubbles, id))
        }
        resetAssistantStream()
    }

    /**
     * A new turn gets its own status fold before the first reasoning or tool
     * event, so its status never lands in the previous turn's fold. The id is the
     * one [upsertReasoningBubble] uses for round 0, so real reasoning replaces
     * this box instead of opening a second one.
     */
    private fun openTurnStatusBox() {
        val id = "reasoning-$currentTurnId-0"
        _ui.update { state ->
            if (state.bubbles.any { it.id == id }) return@update state
            state.copy(
                bubbles = state.bubbles + ChatBubble(
                    id = id,
                    role = "reasoning",
                    content = "",
                    reasoningRound = 0,
                    reasoningHasContent = false,
                ),
            )
        }
    }

    private fun pushBubble(bubble: ChatBubble) {
        val safeBubble = bubble.copy(
            content = capUiText(bubble.content, MAX_UI_MESSAGE_CHARS),
            searchText = bubble.searchText ?: bubble.content.takeIf { it.length > MAX_UI_MESSAGE_CHARS },
            attachments = bubble.attachments.take(MAX_UI_ATTACHMENTS),
        )
        _ui.update { it.copy(bubbles = it.bubbles + safeBubble) }
    }

    fun navigate(dest: AppDestination) {
        if (_ui.value.destination == AppDestination.Chat &&
            dest != AppDestination.Chat
        ) persistComposerDraft()
        _ui.update {
            val next = if (dest != AppDestination.Tasks && it.selectedTaskId != null) it.withoutTask() else it
            val page = if (dest != AppDestination.Background && next.selectedBackgroundTaskId != null) {
                next.withoutBackgroundTask()
            } else next
            page.copy(destination = dest)
        }
        if (dest != AppDestination.Tasks) stopTaskPolling()
        if (dest != AppDestination.Background) stopBackgroundPolling()
        if (dest != AppDestination.Cron) stopCronPolling()
        if (isStandaloneConnection()) return
        ensureRuntimeWatch()
        when (dest) {
            AppDestination.Tasks -> {
                startTaskPolling()
            }
            AppDestination.Background -> {
                startBackgroundPolling()
            }
            AppDestination.Cron -> refreshCron()
            AppDestination.Memory -> refreshMemory()
            AppDestination.Skills -> refreshSkills()
            AppDestination.Plugins -> refreshPlugins()
            AppDestination.Gateways -> refreshGateways()
            AppDestination.Trajectory -> refreshTrajectory()
            AppDestination.Chat -> Unit
            AppDestination.Settings -> Unit
            AppDestination.RuntimeConfig -> loadRuntimeConfig()
        }
    }

    /**
     * Closes a detail page first; otherwise any secondary page returns to Chat.
     * Pages are siblings reached from the drawer, so there is no deeper history to walk.
     */
    fun handleSystemBack(): Boolean {
        if (_ui.value.selectedTaskId != null) {
            clearSelectedTask()
            return true
        }
        if (_ui.value.destination == AppDestination.Background && _ui.value.selectedBackgroundTaskId != null) {
            clearSelectedBackgroundTask()
            return true
        }
        if (_ui.value.destination == AppDestination.RuntimeConfig || _ui.value.destination == AppDestination.Gateways) {
            navigate(AppDestination.Settings)
            return true
        }
        if (_ui.value.destination == AppDestination.Chat) return false
        navigate(AppDestination.Chat)
        return true
    }

    fun setAppForeground(value: Boolean) {
        appInForeground = value
        if (!_ui.value.settingsReady) return
        if (!value) {
            persistComposerDraft()
            _ui.update { it.copy(conversationReturn = null) }
        }
        if (value) {
            ensureRuntimeWatch()
            startApprovalPolling()
            refreshForegroundCronPending()
            startProactiveBannerPolling()
            visitConversation()
        } else {
            stopRuntimeWatch()
            stopApprovalPolling()
            stopHostResourceWatch()
            stopProactiveBannerPolling()
        }
    }

    /**
     * One pending check while a page is open. Shows the newest durable result
     * and leaves the rest for the background worker. A failure stays quiet;
     * the worker retries. This is not FCM and does not clear stored tasks.
     */
    private fun refreshForegroundCronPending() {
        val origin = _ui.value
        fun current() = taskConnectionMatches(origin) && container.settingsRepository.snapshot().notifyOnCron
        if (!current()) return
        if (isStandaloneConnection()) return
        viewModelScope.launch {
            val capability = container.notifications.cronNotificationCapability()
            if (!capability.notificationsEnabled || !capability.channelEnabled) return@launch
            val deviceId = container.appContext
                .getSharedPreferences(com.luckyagent.android.data.work.CronWatchWorker.PREFS, android.content.Context.MODE_PRIVATE)
                .getString(com.luckyagent.android.data.work.CronWatchWorker.KEY_DEVICE_ID, null)
                ?: return@launch
            if (!current()) return@launch
            val pending = container.api.pendingCronResults(deviceId, limit = 10, origin = origin.settings).getOrNull() ?: return@launch
            if (!current()) return@launch
            val item = newestPending(pending.items) ?: return@launch
            val prefs = container.appContext.getSharedPreferences(
                com.luckyagent.android.data.work.CronWatchWorker.PREFS,
                android.content.Context.MODE_PRIVATE,
            )
            val posted = com.luckyagent.android.data.work.PostedCronNotifications.decode(
                prefs.getString(com.luckyagent.android.data.work.CronWatchWorker.KEY_POSTED_EXECUTIONS, null),
            )
            // Already submitted on this device: retry the ACK only. Do not
            // raise the in-app card or the system notification again.
            if (posted.contains(item.execution.id)) {
                container.api.ackCronDelivery(item.delivery.id, deviceId, origin.settings)
                return@launch
            }
            val failed = item.execution.status.equals("failed", ignoreCase = true)
            val name = item.task.name.ifBlank { item.task.id }
            val detail = item.execution.error.ifBlank { item.execution.result }
            val body = RuntimeNoticePolicy.cronBody(name, failed, detail)
            val shown = container.notifications.notifyCron(
                sessionId = "",
                eventId = item.execution.id,
                content = body,
                failed = failed,
                taskId = item.task.id,
                executionId = item.execution.id,
            )
            if (!shown) return@launch
            prefs.edit()
                .putString(
                    com.luckyagent.android.data.work.CronWatchWorker.KEY_POSTED_EXECUTIONS,
                    posted.remember(item.execution.id).encoded(),
                )
                .apply()
            container.api.ackCronDelivery(item.delivery.id, deviceId, origin.settings)
            if (!current()) return@launch
            _ui.update {
                it.copy(cronPopup = CronPopup(
                    jobId = item.task.id,
                    sessionId = "",
                    title = RuntimeNoticePolicy.cronHeadline(name, failed),
                    body = body,
                    eventId = item.execution.id,
                ))
            }
        }
    }

    fun checkForUpdates() {
        _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.Checking, error = null)) }
        viewModelScope.launch {
            container.updates.checkLatest(force = true).onSuccess { available ->
                _ui.update { state ->
                    state.copy(update = state.update.copy(
                        phase = if (available == null) UpdatePhase.UpToDate else UpdatePhase.Available,
                        latest = available,
                        downloadedPath = null,
                        downloadProgress = null,
                        installBlockReason = null,
                        error = null,
                    ))
                }
            }.onFailure { error ->
                _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.Error, error = error.message ?: "检查更新失败")) }
            }
        }
    }

    fun downloadUpdate() {
        val available = _ui.value.update.latest ?: return
        _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.Downloading, error = null)) }
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            container.updates.download(available) { progress ->
                _ui.update { it.copy(update = it.update.copy(downloadProgress = progress)) }
            }.onSuccess { file ->
                val blockReason = container.updates.installBlockReason(file).fold(
                    onSuccess = { it },
                    onFailure = { error -> error.message ?: "Unable to verify downloaded APK" },
                )
                _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.ReadyToInstall, downloadedPath = file.absolutePath, installBlockReason = blockReason, error = null)) }
            }.onFailure { error ->
                _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.Error, error = error.message ?: "下载更新失败")) }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _ui.update { it.copy(update = it.update.copy(phase = if (it.update.latest == null) UpdatePhase.Idle else UpdatePhase.Available, downloadProgress = null)) }
    }

    fun installUpdate() {
        val path = _ui.value.update.downloadedPath ?: return
        val update = _ui.value.update
        if (update.installBlockReason != null) {
            _ui.update { it.copy(update = it.update.copy(phase = UpdatePhase.Error, error = update.installBlockReason)) }
            return
        }
        container.updates.install(File(path)).onFailure { error ->
            _ui.update { it.copy(update = it.update.copy(error = error.message ?: "无法打开安装器")) }
        }
    }

    fun openReleasePage() {
        container.updates.openReleasePage(_ui.value.update.latest)
    }

    fun openSessionFromNotification(sessionId: String) {
        openSession(sessionId, keepWorkCard = focusedCardBelongsTo(sessionId))
    }

    private val proactiveStorage: ProactiveBannerStorage by lazy {
        val prefs = container.appContext.getSharedPreferences(
            "luckyagent_proactive_banners",
            android.content.Context.MODE_PRIVATE,
        )
        object : ProactiveBannerStorage {
            override fun getDismissedIds(): Set<String> =
                prefs.getStringSet("dismissed_ids", emptySet())?.toSet() ?: emptySet()

            override fun addDismissedId(recommendationId: String) {
                val next = getDismissedIds().toMutableSet().apply { add(recommendationId) }
                prefs.edit().putStringSet("dismissed_ids", next).apply()
            }

            override fun getAckedIds(): Set<String> =
                prefs.getStringSet("acked_ids", emptySet())?.toSet() ?: emptySet()

            override fun addAckedId(recommendationId: String) {
                val next = getAckedIds().toMutableSet().apply { add(recommendationId) }
                prefs.edit().putStringSet("acked_ids", next).apply()
            }

            override fun getPendingAcks(): List<PendingProactiveAck> {
                val raw = prefs.getString("pending_acks", null) ?: return emptyList()
                return runCatching {
                    val arr = org.json.JSONArray(raw)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                PendingProactiveAck(
                                    recommendationId = obj.optString("recommendationId"),
                                    scopeId = obj.optString("scopeId"),
                                    deviceId = obj.optString("deviceId"),
                                    claimToken = obj.optString("claimToken"),
                                ),
                            )
                        }
                    }.filter { it.recommendationId.isNotBlank() && it.claimToken.isNotBlank() }
                }.getOrElse { emptyList() }
            }

            override fun savePendingAcks(items: List<PendingProactiveAck>) {
                val arr = org.json.JSONArray()
                for (item in items) {
                    val obj = org.json.JSONObject()
                    obj.put("recommendationId", item.recommendationId)
                    obj.put("scopeId", item.scopeId)
                    obj.put("deviceId", item.deviceId)
                    obj.put("claimToken", item.claimToken)
                    arr.put(obj)
                }
                prefs.edit().putString("pending_acks", arr.toString()).apply()
            }
        }
    }

    private val proactiveCoordinator: ProactiveBannerCoordinator by lazy {
        ProactiveBannerCoordinator(
            storage = proactiveStorage,
            transport = object : ProactiveBannerTransport {
                override suspend fun ackDelivery(
                    recommendationId: String,
                    deviceId: String,
                    claimToken: String,
                ): Result<Unit> =
                    container.api.ackProactiveRecommendation(recommendationId, deviceId, claimToken).map { Unit }

                override suspend fun markSessionViewed(sessionId: String): Result<Unit> =
                    container.api.markSessionViewed(sessionId).map { Unit }
            },
        )
    }

    private fun proactiveDeviceId(): String {
        val prefs = container.appContext.getSharedPreferences(
            com.luckyagent.android.data.work.CronWatchWorker.PREFS,
            android.content.Context.MODE_PRIVATE,
        )
        return prefs.getString(com.luckyagent.android.data.work.CronWatchWorker.KEY_DEVICE_ID, null)
            ?.takeIf { it.isNotBlank() }
            ?: java.util.UUID.randomUUID().toString().also {
                prefs.edit().putString(com.luckyagent.android.data.work.CronWatchWorker.KEY_DEVICE_ID, it).apply()
            }
    }

    private fun startProactiveBannerPolling() {
        if (proactivePollingJob?.isActive == true) return
        proactivePollingJob = viewModelScope.launch {
            while (isActive && appInForeground) {
                val origin = _ui.value
                if (origin.mainSessionId != null && origin.destination == AppDestination.Chat) {
                    refreshConversationInbox(origin)
                }
                refreshProactiveBannersInternal()
                delay(15_000L)
            }
        }
    }

    private fun stopProactiveBannerPolling() {
        proactivePollingJob?.cancel()
        proactivePollingJob = null
        proactiveRefreshJob?.cancel()
        proactiveRefreshJob = null
    }

    fun visitConversation() {
        val origin = _ui.value
        if (!origin.settingsReady || !appInForeground || isStandaloneConnection() ||
            origin.destination != AppDestination.Chat
        ) return
        if (conversationVisitJob?.isActive == true && conversationVisitOrigin?.let(::chatCurrent) == true) return
        conversationVisitJob?.cancel()
        conversationVisitOrigin = origin
        val input = conversationInputRevision
        conversationVisitJob = viewModelScope.launch {
            val mainId = container.api.mainConversation(origin.settings).getOrNull()?.sessionId?.takeIf { it.isNotBlank() }
                ?: return@launch
            if (!chatCurrent(origin) || !appInForeground) return@launch
            _ui.update { it.copy(mainSessionId = mainId) }
            val selected = origin.settings.sessionId
            if (selected == "android-main" && _ui.value.bubbles.isEmpty() && returnIdle(origin, input) &&
                container.api.defaultConversationAbsent(origin.settings).getOrNull() == true &&
                _ui.value.bubbles.isEmpty() && returnIdle(origin, input)
            ) {
                selectSession(mainId)
                return@launch
            }
            launch { refreshConversationInbox(origin) }
            if (mainId != selected || origin.settings.mainReturnMode == "off") return@launch
            delay(300L)
            if (!returnIdle(origin, input)) return@launch
            val deviceId = withContext(Dispatchers.IO) { proactiveDeviceId() }
            val offer = container.api.claimConversationReturn(selected, deviceId, origin.settings)
                .getOrNull()?.offer ?: return@launch
            val show = returnIdle(origin, input)
            val ack = container.api.ackConversationReturn(selected, deviceId, offer.ticket, show, origin.settings)
            if (show && ack.getOrNull()?.shown == true && returnIdle(origin, input)) {
                _ui.update { it.copy(conversationReturn = offer) }
            }
        }
    }

    private fun returnIdle(origin: AppUiState, input: Long): Boolean {
        val current = _ui.value
        return appInForeground && chatCurrent(origin) && current.destination == AppDestination.Chat &&
            container.settingsRepository.snapshot().mainReturnMode == origin.settings.mainReturnMode &&
            conversationInputRevision == input && current.composer.isBlank() && current.pendingMedia.isEmpty() &&
            current.outboundQueue.isEmpty() && !current.isResponding
    }

    private suspend fun refreshConversationInbox(origin: AppUiState) {
        val id = origin.settings.sessionId
        val revision = ++conversationInboxRevision
        val inbox = container.api.conversationInbox(id, origin.settings).getOrNull() ?: return
        if (revision == conversationInboxRevision && chatCurrent(origin) && appInForeground) {
            _ui.update { current ->
                val through = maxOf(inbox.readThrough, current.conversationInbox?.readThrough ?: 0L)
                current.copy(conversationInbox = inbox.copy(readThrough = through))
            }
        }
    }

    fun markConversationInboxRead() {
        val origin = _ui.value
        val through = origin.conversationInbox?.items?.maxOfOrNull { it.sequence } ?: return
        viewModelScope.launch {
            val ack = container.api.ackConversationInbox(origin.settings.sessionId, through, origin.settings).getOrNull()
            if (ack?.acked == true && chatCurrent(origin)) {
                _ui.update { current ->
                    current.copy(conversationInbox = current.conversationInbox?.let {
                        it.copy(readThrough = maxOf(it.readThrough, through))
                    })
                }
            }
        }
    }

    fun stopConversationTask(task: ConversationTask) {
        val origin = _ui.value
        if (task.deliverySessionId != origin.settings.sessionId) return
        viewModelScope.launch {
            val ack = container.api.cancelConversationTask(task.deliverySessionId, task.taskId, origin.settings).getOrNull()
            if (!chatCurrent(origin)) return@launch
            if (ack?.cancelled != true) showSnackbar("任务未停止，请刷新进度")
            refreshConversationInbox(origin)
        }
    }

    fun dismissConversationReturn() {
        _ui.update { it.copy(conversationReturn = null) }
    }

    fun giveConversationFeedback(offer: ConversationReturnOffer, helpful: Boolean? = null, intrusive: Boolean? = null) {
        val origin = _ui.value
        if (origin.conversationReturn?.ticket != offer.ticket) return
        viewModelScope.launch {
            val feedback = container.api.conversationReturnFeedback(
                origin.settings.sessionId, offer.ticket, helpful, intrusive, origin.settings,
            ).getOrNull()
            if (chatCurrent(origin)) {
                showSnackbar(if (feedback?.recorded == true) "已记录反馈" else "暂时无法保存反馈")
            }
        }
    }

    fun refreshProactiveBannersOnce() {
        if (isStandaloneConnection()) return
        if (proactiveRefreshJob?.isActive == true) return
        proactiveRefreshJob = viewModelScope.launch {
            refreshProactiveBannersInternal()
        }
    }

    private suspend fun refreshProactiveBannersInternal() {
        if (isStandaloneConnection()) return
        val deviceId = withContext(Dispatchers.IO) { proactiveDeviceId() }
        proactiveCoordinator.reconcilePendingAcks(deviceId)
        val listResp = container.api.getProactiveRecommendations(deviceId).getOrNull() ?: return
        val recommendations = listResp.recommendations.filterNot {
            it.sessionId?.startsWith("la-main-") == true && !it.taskId.isNullOrBlank()
        }
        val claimed = listResp.claims.toMutableList()
        val alreadyClaimedRecs = claimed
            .filter { it.deviceId == deviceId && it.claimToken.isNotBlank() && (it.state == "claimed" || it.state == "acked") }
            .map { it.recommendationId }
            .toSet()
        val dismissed = withContext(Dispatchers.IO) { proactiveStorage.getDismissedIds() }
        val toClaim = recommendations.filter { rec ->
            rec.recommendationId.isNotBlank() &&
                !dismissed.contains(rec.recommendationId) &&
                !alreadyClaimedRecs.contains(rec.recommendationId)
        }
        if (toClaim.isNotEmpty()) {
            val newClaims = coroutineScope {
                toClaim.map { rec ->
                    async { container.api.claimProactiveRecommendation(rec.recommendationId, deviceId).getOrNull()?.claim }
                }.mapNotNull { it.await() }.filter { it.claimToken.isNotBlank() }
            }
            claimed += newClaims
        }
        val visible = proactiveCoordinator.selectVisibleBanners(
            recommendations = recommendations,
            claims = claimed,
            currentDeviceId = deviceId,
        )
        if (visible.isNotEmpty()) {
            coroutineScope {
                visible.map { banner -> async { proactiveCoordinator.commitDisplayAndAck(banner) } }
                    .forEach { it.await() }
            }
        }
        _ui.update { current ->
            if (current.proactiveBanners == visible) current else current.copy(proactiveBanners = visible)
        }
    }

    fun openProactiveBanner(banner: ClaimedRecommendationBanner) {
        viewModelScope.launch {
            proactiveCoordinator.openSession(banner) { sessionId ->
                openSession(sessionId)
            }
            _ui.update { state ->
                state.copy(
                    proactiveBanners = state.proactiveBanners.filterNot {
                        it.recommendationId == banner.recommendationId
                    },
                )
            }
        }
    }

    fun dismissProactiveBanner(banner: ClaimedRecommendationBanner) {
        proactiveCoordinator.dismissBanner(banner)
        _ui.update { state ->
            state.copy(
                proactiveBanners = state.proactiveBanners.filterNot {
                    it.recommendationId == banner.recommendationId
                },
            )
        }
    }

    /**
     * Opens a runtime conversation from any task or notification deep link.
     * Task detail state is cleared first so Android back returns to the normal
     * chat screen instead of a stale task detail overlay.
     */
    fun openSession(sessionId: String?, keepWorkCard: Boolean = false) {
        val target = sessionId?.trim().orEmpty()
        if (target.isBlank()) {
            _ui.update { it.copy(snackbarMessage = "这个任务还没有关联执行会话") }
            return
        }
        clearSelectedTask()
        clearSelectedBackgroundTask()
        navigate(AppDestination.Chat)
        selectSession(target, keepWorkCard = keepWorkCard && focusedCardBelongsTo(target))
    }

    private fun focusedCardBelongsTo(sessionId: String): Boolean {
        val state = _ui.value
        return keepFocusedWorkCard(
            state.focusedWorkCardId,
            state.focusedWorkCardBackground,
            sessionId,
            state.tasks,
            state.backgroundTasks,
        )
    }

    /** Opens the execution conversation associated with a unified or legacy task. */
    fun openTaskSession(task: TaskSummary) {
        openSession(task.executionSession())
    }

    /** Opens the conversation used by an autonomy queue task, when present. */
    fun openBackgroundSession(sessionId: String?) {
        openSession(sessionId)
    }

    /**
     * Opens the one card a notification is about. The module list stays
     * available from navigation; this path does not land there.
     */
    fun openWorkCardFromNotification(taskId: String, background: Boolean) {
        val id = taskId.trim()
        if (id.isBlank()) return
        focusWorkCard(id, background)
        navigate(AppDestination.Chat)
        viewModelScope.launch {
            refreshTasksNow()
            refreshBackgroundNow()
        }
    }

    fun focusWorkCard(taskId: String, background: Boolean) {
        val id = taskId.trim()
        if (id.isBlank()) return
        _ui.update {
            it.copy(
                focusedWorkCardId = id,
                focusedWorkCardBackground = background,
            )
        }
    }

    private enum class CancelSurface { Card, Detail }

    fun clearFocusedWorkCard() {
        _ui.update { it.copy(focusedWorkCardId = null, focusedWorkCardBackground = false) }
    }

    /** Hides this card in chat. The task remains in the task list and on the computer. */
    fun dismissWorkCard(taskId: String) {
        val id = taskId.trim()
        if (id.isBlank()) return
        val state = _ui.value
        val placeholder = state.focusedWorkCardId == id && visibleWorkCard(
            id,
            state.focusedWorkCardBackground,
            state.tasks,
            state.backgroundTasks,
            state.settings.sessionId,
            state.dismissedWorkCardIds,
        )?.loading == true
        if (placeholder) {
            clearFocusedWorkCard()
            return
        }
        container.settingsRepository.dismissWorkCard(id)
        _ui.update {
            it.copy(
                dismissedWorkCardIds = dismissedWorkCardIds(it.dismissedWorkCardIds, id),
                focusedWorkCardId = if (it.focusedWorkCardId == id) null else it.focusedWorkCardId,
                focusedWorkCardBackground = if (it.focusedWorkCardId == id) false else it.focusedWorkCardBackground,
            )
        }
    }

    /** Hides one session card on this phone. The computer's record stays. */
    fun hideSessionCard(sessionId: String, kind: SessionCardKind, id: String) {
        val key = sessionCardKey(sessionId, kind, id)
        if (key.isEmpty()) return
        container.settingsRepository.hideSessionCard(key)
        _ui.update { it.copy(hiddenSessionCards = it.hiddenSessionCards + key) }
    }

    fun openDestinationFromNotification(destination: String) {
        when (destination) {
            "tasks" -> navigate(AppDestination.Tasks)
            "background" -> navigate(AppDestination.Background)
            "cron" -> navigate(AppDestination.Cron)
            "plugins" -> navigate(AppDestination.Plugins)
            "chat" -> navigate(AppDestination.Chat)
        }
    }

    fun quoteMessage(bubble: ChatBubble) {
        val quote = quoteFromBubble(
            id = bubble.id,
            role = bubble.role,
            content = bubble.content,
            toolName = bubble.toolName,
            toolArgs = bubble.toolArgs,
            toolOutput = bubble.toolOutput,
        ) ?: return
        _ui.update { it.copy(pendingQuote = quote, snackbarMessage = null) }
    }

    fun clearQuote() {
        _ui.update { it.copy(pendingQuote = null) }
    }

    fun copyBubbleText(bubble: ChatBubble): String =
        bubbleCopyText(
            role = bubble.role,
            content = bubble.content,
            toolName = bubble.toolName,
            toolArgs = bubble.toolArgs,
            toolOutput = bubble.toolOutput,
        )

    fun readOpenUiWidgetState(
        treeId: String,
        widgetId: String,
        sessionId: String = currentSessionId(),
    ): String? = openUiWidgetStateStore.read(sessionId, treeId, widgetId)

    fun writeOpenUiWidgetState(
        treeId: String,
        widgetId: String,
        stateJson: String,
        sessionId: String = currentSessionId(),
    ): Boolean = openUiWidgetStateStore.write(sessionId, treeId, widgetId, stateJson)

    fun sendOpenUiAction(treeId: String, widgetId: String, label: String) {
        sendOpenUiAction(treeId, widgetId, widgetId, label)
    }

    fun sendOpenUiAction(treeId: String, nodeId: String, widgetId: String, label: String) {
        if (treeId.isBlank() || nodeId.isBlank() || widgetId.isBlank()) return
        if (treeId in _ui.value.openUiInFlightTreeIds) return
        val sessionId = currentSessionId()
        val selectionKey = openUiNodeKey(treeId, nodeId)
        val previous = _ui.value.openUiSelection[selectionKey]
        _ui.update {
            it.copy(
                openUiSelection = it.openUiSelection + (selectionKey to widgetId),
                openUiInFlightTreeIds = it.openUiInFlightTreeIds + treeId,
            )
        }
        val values = if (label.isBlank()) emptyMap() else mapOf("label" to label)
        val handle = container.wsClient.sendUiActionHandle(sessionId, treeId, widgetId, values)
        if (handle == null) {
            _ui.update { state ->
                val next = state.openUiSelection.toMutableMap()
                if (previous == null) next.remove(selectionKey) else next[selectionKey] = previous
                state.copy(
                    openUiSelection = next,
                    openUiInFlightTreeIds = state.openUiInFlightTreeIds - treeId,
                    snackbarMessage = "无法发送选项，请检查连接",
                )
            }
            return
        }
        registerOpenUiActionRun(
            handle = handle,
            request = OpenUiActionRequest(
                sessionId = handle.sessionId,
                treeId = treeId,
                selectionKey = selectionKey,
                previousSelection = previous,
                isChartApply = false,
            ),
        )
    }

    fun sendOpenUiStructuredAction(action: OpenUiAction): Boolean {
        // Host actions require the bound native confirmation path in OpenUiTree.
        if (OpenUiHostRpcDispatcher.isDeterministicAction(action)) return false
        if (action.treeId.isBlank() || action.widgetId.isBlank()) return false
        if (action.treeId in _ui.value.openUiInFlightTreeIds) return false
        val sessionId = currentSessionId()
        _ui.update { it.copy(openUiInFlightTreeIds = it.openUiInFlightTreeIds + action.treeId) }
        val handle = container.wsClient.sendUiActionHandle(
            sessionId,
            action.treeId,
            action.widgetId,
            action.values,
            action,
        )
        if (handle == null) {
            _ui.update { it.copy(openUiInFlightTreeIds = it.openUiInFlightTreeIds - action.treeId) }
            return false
        }
        registerOpenUiActionRun(
            handle = handle,
            request = OpenUiActionRequest(
                sessionId = handle.sessionId,
                treeId = action.treeId,
                isChartApply = false,
            ),
        )
        return true
    }

    internal fun openUiHostBackendFor(origin: AppUiState): OpenUiHostBackend = createOpenUiHostBackend(
        api = container.api,
        origin = origin,
        artifactDescriptorFor = { path, apiBase -> artifactDescriptor(path, apiBase) },
        downloadAttachment = { descriptor, settings ->
            container.api.downloadAttachment(container.appContext, descriptor, settings)
        },
        downloadDeliverableBundle = { deliverables, bundleName, settings ->
            container.api.downloadDeliverableBundle(
                deliverables = deliverables,
                bundleName = bundleName,
                context = container.appContext,
                origin = settings,
            )
        },
        isTaskCurrent = { taskConnectionMatches(origin) },
        submitApproval = ::submitApproval,
        currentSessionIdProvider = { origin.settings.sessionId.ifBlank { currentSessionId() } },
        onSwitchModelSuccess = { kind, model ->
            showSnackbar("${modelKindLabel(kind)}模型已切换：$model")
            loadModels(force = true)
        },
        onSetModelEffortSuccess = { next ->
            _ui.update {
                it.copy(
                    modelEffort = next,
                    modelEffortError = null,
                    snackbarMessage = "思维强度已更新",
                )
            }
        },
        onPatchRuntimeConfigSuccess = { result ->
            _ui.update { current ->
                current.copy(
                    runtimeConfig = result.config?.let { RuntimeConfigSnapshot(it, result.version) } ?: current.runtimeConfig,
                    runtimeConfigEtag = result.version.ifBlank { current.runtimeConfigEtag },
                    runtimeConfigDraft = result.config ?: current.runtimeConfigDraft,
                    runtimeConfigPreview = result,
                    configRevision = current.configRevision + 1,
                    snackbarMessage = "配置已保存",
                )
            }
            if (result.config == null) loadRuntimeConfig(force = true)
        },
        onSetPluginEnabledSuccess = { name, enabled ->
            val label = if (enabled) "已设为启用" else "已设为停用"
            showSnackbar("$label $name")
            refreshPlugins()
        },
        onSetSkillEnabledSuccess = { name, enabled ->
            val label = if (enabled) "已启用技能" else "已停用技能"
            showSnackbar("$label $name")
            refreshSkills()
        },
        onStartGatewaySuccess = { platform ->
            showSnackbar("$platform 已启动")
            refreshGateways()
        },
        onStopGatewaySuccess = { platform ->
            showSnackbar("$platform 已停止")
            refreshGateways()
        },
        onCompactSessionSuccess = { targetId, result ->
            val title = origin.sessions.firstOrNull { it.id == targetId }?.title?.takeIf { it.isNotBlank() } ?: targetId
            showSnackbar(compactResultLine(title, result))
            if (targetId == currentSessionId()) {
                loadHistory(targetId, reset = true)
                refreshContextInspect(targetId)
            }
            refreshSessions()
        },
        onAttachmentDownloaded = { saved, mimeType ->
            val prefix = if (mimeType == "application/zip") "打包下载完成" else "下载完成"
            publishAttachmentNotice(
                text = "$prefix · ${saved.displayName} · ${attachmentDownloadLocation(container.appContext, saved.displayName)}",
                isComplete = true,
                openUri = saved.uri.toString(),
                mimeType = mimeType,
            )
        },
    )

    internal fun invokeOpenUiRpc(origin: AppUiState, bubble: ChatBubble, call: OpenUiHostCall) {
        val blocked = openUiRpcBlockReason(
            isStandalone = isStandaloneConnection(),
            apiBaseBlank = origin.settings.apiBase.isBlank(),
            connectionMatches = chatCurrent(origin),
            op = call.operation,
            isInteractive = origin.validCard(bubble, call.node, write = true),
        )
        if (blocked != null) {
            call.reply(Result.failure(blocked))
            return
        }
        viewModelScope.launch {
            val result = hostCalls.execute(
                origin, bubble, call,
                current = { _ui.value.takeIf { chatCurrent(origin) && !isStandaloneConnection() } },
                backend = { openUiHostBackendFor(origin) },
            )
            call.reply(result)
        }
    }

    fun loadDeliverableShareLinks(onResult: (Result<List<DeliverableLinkSummary>>) -> Unit) {
        val origin = _ui.value
        if (isStandaloneConnection() || !taskConnectionMatches(origin)) {
            onResult(Result.failure(IllegalStateException("请先连接电脑")))
            return
        }
        viewModelScope.launch {
            val result = container.api.listDeliverables(origin.settings).map { it.links }
            if (!taskConnectionMatches(origin)) {
                onResult(Result.failure(IllegalStateException("连接已切换")))
                return@launch
            }
            onResult(result)
        }
    }

    fun createDeliverableShareLink(
        deliverable: String,
        ttlSeconds: Long? = null,
        onResult: (Result<DeliverableLinkResponse>) -> Unit,
    ) {
        val origin = _ui.value
        if (isStandaloneConnection()) {
            onResult(Result.failure(IllegalStateException("独立模式不支持创建分享链接")))
            return
        }
        if (!taskConnectionMatches(origin)) {
            onResult(Result.failure(IllegalStateException("连接已切换")))
            return
        }
        viewModelScope.launch {
            val result = container.api.createDeliverableLink(deliverable, ttlSeconds, origin.settings)
            if (!taskConnectionMatches(origin)) {
                onResult(Result.failure(IllegalStateException("连接已切换")))
                return@launch
            }
            onResult(result)
        }
    }

    fun revokeDeliverableShareLink(
        token: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        val origin = _ui.value
        if (isStandaloneConnection()) {
            onResult(Result.failure(IllegalStateException("独立模式不支持撤销分享链接")))
            return
        }
        if (!taskConnectionMatches(origin)) {
            onResult(Result.failure(IllegalStateException("连接已切换")))
            return
        }
        viewModelScope.launch {
            val result = container.api.revokeDeliverableLink(token, origin.settings)
            if (!taskConnectionMatches(origin)) {
                onResult(Result.failure(IllegalStateException("连接已切换")))
                return@launch
            }
            if (result.isSuccess) {
                showSnackbar("分享链接已撤销")
            }
            onResult(result)
        }
    }

    fun downloadDeliverablesZip(
        context: Context,
        deliverables: List<String>,
        bundleName: String = "",
        onResult: (Result<AttachmentDownload>) -> Unit = {},
    ) {
        val origin = _ui.value
        if (isStandaloneConnection()) {
            val err = IllegalStateException("独立模式不支持打包下载")
            publishAttachmentNotice(err.message ?: "打包下载失败", isError = true)
            onResult(Result.failure(err))
            return
        }
        if (!taskConnectionMatches(origin)) {
            onResult(Result.failure(IllegalStateException("连接已切换")))
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = container.api.downloadDeliverableBundle(
                deliverables = deliverables,
                bundleName = bundleName,
                context = appContext,
                origin = origin.settings,
            )
            if (!taskConnectionMatches(origin)) {
                onResult(Result.failure(IllegalStateException("连接已切换")))
                return@launch
            }
            result.onSuccess { saved ->
                publishAttachmentNotice(
                    text = "打包下载完成 · ${saved.displayName} · ${attachmentDownloadLocation(appContext, saved.displayName)}",
                    isComplete = true,
                    openUri = saved.uri.toString(),
                    mimeType = "application/zip",
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                publishAttachmentNotice("打包下载失败 · ${error.message ?: "未知错误"}", isError = true)
            }
            onResult(result)
        }
    }

    /** Chart apply may be sent again. It does not lock Actions selection. */
    fun sendOpenUiChartApply(
        treeId: String,
        widgetId: String,
        values: Map<String, String>,
        chart: com.luckyagent.android.data.openui.OpenUiAction? = null,
    ): Boolean {
        if (treeId.isBlank() || widgetId.isBlank()) return false
        val sessionId = currentSessionId()
        val key = openUiNodeKey(treeId, widgetId)
        val handle = container.wsClient.sendUiActionHandle(sessionId, treeId, widgetId, values, chart)
            ?: return false
        registerOpenUiActionRun(
            handle = handle,
            request = OpenUiActionRequest(
                sessionId = handle.sessionId,
                treeId = treeId,
                selectionKey = key,
                isChartApply = true,
            ),
        )
        _ui.update {
            it.copy(
                openUiChartError = null,
                openUiChartErrors = it.openUiChartErrors - key,
            )
        }
        return true
    }

    /** A chart Apply failed on the server. The last picture stays; the form reopens. */
    fun failOpenUiChart(message: String, selectionKey: String? = null) {
        _ui.update { state -> failOpenUiChartInState(state, message, selectionKey) }
    }

    fun notifyCopied() {
        _ui.update { it.copy(snackbarMessage = "已复制") }
    }

    /**
     * Hides one bubble on this phone and remembers it. A later history refresh
     * still drops the same id. The server copy is left in place.
     */
    fun deleteBubble(id: String) {
        if (id.isBlank()) return
        val sessionId = currentSessionId()
        container.settingsRepository.hideMessage(sessionId, id)
        val key = com.luckyagent.android.data.settings.hiddenMessageKey(sessionId, id)
        _ui.update { state ->
            state.copy(
                bubbles = state.bubbles.filterNot { it.id == id },
                hiddenMessageIds = if (key.isEmpty()) state.hiddenMessageIds else state.hiddenMessageIds + key,
            )
        }
    }

    /**
     * Re-sends the user message that produced [assistantId]. A later user turn
     * in the same thread is not this reply, so it is not sent. No matching
     * user message means nothing is sent.
     */
    fun retryAssistantResponse(assistantId: String) {
        val source = com.luckyagent.android.ui.retrySourceForAssistant(_ui.value.bubbles, assistantId) ?: return
        val text = source.content.trim()
        if (text.isBlank()) return
        _ui.update { it.copy(composer = text, pendingQuote = source.quote, snackbarMessage = null) }
        sendComposer()
    }

    /** Best-effort continuation for an answer whose stream ended mid-message. */
    fun retryAssistantResponseFromPartial(assistantId: String) {
        val source = com.luckyagent.android.ui.retrySourceForAssistant(_ui.value.bubbles, assistantId) ?: return
        val partial = _ui.value.bubbles.firstOrNull { it.id == assistantId }?.content?.trim().orEmpty()
        if (source.content.isBlank() || partial.isBlank()) return
        _ui.update {
            it.copy(
                composer = "请从上一条回复中断的位置继续，避免重复已经显示的内容：\n$partial",
                pendingQuote = null,
                snackbarMessage = null,
            )
        }
        sendComposer()
    }

    fun consumeSnackbar() {
        _ui.update { it.copy(snackbarMessage = null) }
    }

    fun showSnackbar(message: String) {
        _ui.update { it.copy(snackbarMessage = message) }
    }

    fun loadModels(force: Boolean = false) {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        if (origin.modelsLoading || (!force && origin.modelsLoaded) || !taskConnectionMatches(origin)) return
        _ui.update { it.copy(modelsLoading = true, modelsError = null) }
        viewModelScope.launch {
            // Opening the sheet and tapping retry both ask the server to query
            // the current chat key. A plain list is the local catalog.
            if (!taskConnectionMatches(origin)) return@launch
            container.api.listModels(refresh = true, origin = origin.settings).onSuccess { payload ->
                if (!taskConnectionMatches(origin)) return@onSuccess
                val models = payload.models
                val active = models
                    .filter { it.current }
                    .associateBy { it.kind.trim().lowercase() }
                _ui.update {
                    it.copy(
                        models = models,
                        activeModels = active,
                        modelsLoaded = true,
                        modelsLoading = false,
                        modelsError = null,
                    )
                }
                loadModelEffort(force = true)
            }.onFailure { error ->
                if (!taskConnectionMatches(origin)) return@onFailure
                _ui.update {
                    it.copy(
                        modelsLoaded = true,
                        modelsLoading = false,
                        modelsError = error.message ?: "加载模型列表失败",
                    )
                }
            }
        }
    }

    fun loadModelEffort(force: Boolean = false) {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        if (origin.modelEffortLoading || (!force && origin.modelEffort != null) ||
            !taskConnectionMatches(origin)
        ) return
        _ui.update { it.copy(modelEffortLoading = true, modelEffortError = null) }
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            container.api.getModelEffort(origin.settings).onSuccess { effort ->
                if (!taskConnectionMatches(origin)) return@onSuccess
                _ui.update { it.copy(modelEffort = effort, modelEffortLoading = false, modelEffortError = null) }
            }.onFailure { error ->
                if (!taskConnectionMatches(origin)) return@onFailure
                _ui.update { it.copy(modelEffortLoading = false, modelEffortError = error.message ?: "读取思维强度失败") }
            }
        }
    }

    fun setModelEffort(value: String) {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        val effort = value.trim().lowercase()
        if (effort.isBlank() || origin.modelEffortSaving || !taskConnectionMatches(origin)) return
        val current = origin.modelEffort
        if (current != null && !current.options.contains(effort) && effort != "auto") return
        _ui.update { it.copy(modelEffortSaving = true, modelEffortError = null) }
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            container.api.setModelEffort(effort, origin.settings).onSuccess { next ->
                if (!taskConnectionMatches(origin)) return@onSuccess
                _ui.update {
                    it.copy(modelEffort = next, modelEffortSaving = false, modelEffortError = null, snackbarMessage = "思维强度已更新")
                }
            }.onFailure { error ->
                if (!taskConnectionMatches(origin)) return@onFailure
                _ui.update { it.copy(modelEffortSaving = false, modelEffortError = error.message ?: "保存思维强度失败") }
            }
        }
    }

    fun loadRuntimeConfig(force: Boolean = false) {
        val current = _ui.value
        if (current.runtimeConfigSaving || current.runtimeConfigLoading || (!force && current.runtimeConfig != null && current.runtimeConfigSchema != null)) return
        if (!taskConnectionMatches(current)) return
        _ui.update { it.copy(runtimeConfigLoading = true, runtimeConfigError = null) }
        viewModelScope.launch {
            coroutineScope {
                val config = async { container.api.getRuntimeConfig() }
                val schema = async { container.api.getRuntimeConfigSchema() }
                val c = config.await(); val s = schema.await()
                if (!taskConnectionMatches(current)) return@coroutineScope
                if (c.isSuccess && s.isSuccess) {
                    val snapshot = c.getOrThrow()
                    _ui.update { it.copy(runtimeConfig = snapshot, configRevision = it.configRevision + 1, runtimeConfigPreview = null, runtimeConfigEtag = snapshot.etag, runtimeConfigSchema = s.getOrThrow(), runtimeConfigDraft = snapshot.config, runtimeConfigLoading = false, runtimeConfigError = null) }
                } else {
                    _ui.update { it.copy(runtimeConfigLoading = false, runtimeConfigError = c.exceptionOrNull()?.message ?: s.exceptionOrNull()?.message ?: "加载配置失败") }
                }
            }
        }
    }

    fun updateRuntimeConfigDraft(path: String, value: JsonElement?) {
        val root = (_ui.value.runtimeConfigDraft ?: JsonObject(emptyMap())).toMutableMap()
        val parts = path.split('.').filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        var obj = root
        parts.dropLast(1).forEach { part ->
            val next = (obj[part] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            obj[part] = JsonObject(next); obj = next
        }
        if (value == null) obj.remove(parts.last()) else obj[parts.last()] = value
        _ui.update { it.copy(runtimeConfigDraft = JsonObject(root), runtimeConfigPreview = null) }
    }

    fun previewRuntimeConfig() = submitRuntimeConfig(dryRun = true)

    fun saveRuntimeConfig(clearSecrets: List<String> = emptyList()) = submitRuntimeConfig(dryRun = false, clearSecrets = clearSecrets)

    internal fun submitRuntimeConfig(
        dryRun: Boolean,
        clearSecrets: List<String> = emptyList(),
        edits: JsonObject? = null,
    ) {
        val origin = _ui.value
        val patch = edits ?: origin.runtimeConfigDraft ?: return
        if (origin.runtimeConfigLoading || origin.runtimeConfigSaving || !taskConnectionMatches(origin)) return
        _ui.update { it.copy(
            runtimeConfigSaving = edits == null, runtimeConfigLoading = edits != null,
            runtimeConfigError = null, runtimeConfigPreview = null,
        ) }
        viewModelScope.launch {
            val response = container.api.patchRuntimeConfig(patch, clearSecrets, origin.runtimeConfigEtag, dryRun)
            if (!taskConnectionMatches(origin)) return@launch
            val result = response.getOrNull()
            _ui.update { current ->
                val idle = current.copy(runtimeConfigSaving = false, runtimeConfigLoading = false)
                when {
                    result == null || (!dryRun && result.dryRun) -> idle.copy(
                        runtimeConfigError = if (edits == null) response.exceptionOrNull()?.message ?: "保存配置失败"
                            else "配置提交失败，请核对修改或刷新后重试",
                    )
                    dryRun -> idle.copy(runtimeConfigPreview = result)
                    else -> idle.copy(
                        runtimeConfig = result.config?.let { RuntimeConfigSnapshot(it, result.version) } ?: current.runtimeConfig,
                        runtimeConfigEtag = result.version.ifBlank { current.runtimeConfigEtag },
                        runtimeConfigDraft = result.config ?: current.runtimeConfigDraft,
                        runtimeConfigPreview = result, configRevision = current.configRevision + 1,
                        snackbarMessage = "配置已保存",
                    )
                }
            }
            if (!dryRun && result != null && !result.dryRun && result.config == null) loadRuntimeConfig(force = true)
        }
    }

    fun reloadRuntimeConfig() {
        val origin = _ui.value
        if (origin.runtimeConfigLoading || origin.runtimeConfigSaving || !taskConnectionMatches(origin)) return
        _ui.update { it.copy(runtimeConfigLoading = true, runtimeConfigError = null, runtimeConfigPreview = null) }
        viewModelScope.launch {
            val response = container.api.reloadRuntimeConfig()
            if (!taskConnectionMatches(origin)) return@launch
            _ui.update { it.copy(runtimeConfigLoading = false, runtimeConfigError = if (response.isFailure) "重载配置失败" else null) }
            if (response.isSuccess) loadRuntimeConfig(force = true)
        }
    }

    fun switchModel(model: ModelRef) {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        val kind = model.kind.trim().lowercase()
        val key = "$kind|${model.id}"
        if (kind.isBlank() || model.id.isBlank() || origin.modelSwitchingKey != null ||
            !taskConnectionMatches(origin)
        ) return
        if (origin.activeModels[kind]?.id == model.id) return
        _ui.update { it.copy(modelSwitchingKey = key, modelsError = null) }
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            container.api.switchModel(kind = kind, model = model.id, provider = model.provider, origin = origin.settings)
                .onSuccess {
                    if (!taskConnectionMatches(origin)) return@onSuccess
                    _ui.update { state ->
                        val nextModels = state.models.map { item ->
                            when {
                                item.kind.trim().lowercase() != kind -> item
                                item.id == model.id -> item.copy(current = true)
                                else -> item.copy(current = false)
                            }
                        }
                        state.copy(
                            models = nextModels,
                            activeModels = state.activeModels + (kind to model.copy(current = true)),
                            modelSwitchingKey = null,
                            snackbarMessage = "${modelKindLabel(kind)}模型已切换：${model.displayName ?: model.id}",
                        )
                    }
                    // Re-read server state so persisted selections and provider metadata stay authoritative.
                    loadModels(force = true)
                }
                .onFailure { error ->
                    if (!taskConnectionMatches(origin)) return@onFailure
                    _ui.update {
                        it.copy(
                            modelSwitchingKey = null,
                            snackbarMessage = "切换${modelKindLabel(kind)}模型失败：${error.message ?: "请求失败"}",
                        )
                    }
                }
        }
    }

    internal fun chatCurrent(start: AppUiState): Boolean {
        val stored = container.settingsRepository.snapshot()
        return _ui.value.matchesChat(start) && stored.sameTaskConnection(start.settings) &&
            stored.wsUrl == start.settings.wsUrl && stored.sessionId == start.settings.sessionId &&
            stored.standaloneApiBase == start.settings.standaloneApiBase &&
            stored.standaloneApiKey == start.settings.standaloneApiKey
    }

    internal fun chatRunToken(): String = if (isStandaloneConnection()) {
        standaloneRequestGeneration.toString()
    } else {
        currentTurnId + ":" + (activeRuns[currentSessionId()]?.keys?.firstOrNull() ?: foregroundOutboundId().orEmpty())
    }

    internal fun stopStandaloneChat() {
        if (isStandaloneConnection()) stopStandalone()
    }

    fun updateComposer(value: String) {
        if (value != _ui.value.composer) conversationInputRevision++
        _ui.update { it.copy(composer = value, conversationReturn = it.conversationReturn.takeIf { value.isBlank() }) }
    }

    private fun invalidateComposerExpansion() {
        composerExpansionRevision++
        _ui.update { it.copy(composerExpanding = false, composerExpandError = null) }
    }

    /**
     * Expands the current draft in place. Attachments, quotes, and the chat
     * transcript stay untouched. A failure leaves the original draft.
     */
    fun expandComposer() {
        val origin = _ui.value
        val draft = origin.composer
        if (draft.isBlank() || origin.composerExpanding ||
            !origin.acceptsComposerExpansion(origin, container.settingsRepository.snapshot())
        ) return
        val revision = ++composerExpansionRevision
        _ui.update { it.copy(composerExpanding = true, composerExpandError = null) }
        viewModelScope.launch {
            val selected = container.settingsRepository.snapshot()
            if (revision != composerExpansionRevision || !_ui.value.acceptsComposerExpansion(origin, selected)) return@launch
            val result = container.api.expandDraft(draft, origin = origin.settings)
            val active = container.settingsRepository.snapshot()
            _ui.update { state ->
                if (revision != composerExpansionRevision || !state.acceptsComposerExpansion(origin, active)) {
                    state
                } else if (state.composer != draft) {
                    state.copy(composerExpanding = false)
                } else {
                    result.fold(
                        onSuccess = { state.copy(composer = it, composerExpanding = false, composerExpandError = null) },
                        onFailure = { error ->
                            state.copy(
                                composerExpanding = false,
                                composerExpandError = error.message?.takeIf { it.isNotBlank() } ?: "扩写失败",
                            )
                        },
                    )
                }
            }
        }
    }

    fun addPickedMedia(resolver: ContentResolver, uris: List<Uri>) {
        uris.forEach { uri ->
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "attachment"
            val id = "media-${System.nanoTime()}"
            val mime = resolver.getType(uri)
                ?: name.substringAfterLast('.', missingDelimiterValue = "")
                    .takeIf { it.isNotBlank() && it != name }
                    ?.lowercase()
                    ?.let { ext -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }
                ?: "application/octet-stream"
            val item = PendingMedia(
                id,
                uri.toString(),
                name,
                mime,
                sendOriginal = _ui.value.pendingMedia.any { it.sendOriginal },
            )
            _ui.update { state -> state.copy(pendingMedia = state.pendingMedia + item) }
            startPreparedUpload(resolver, id, uri, name, mime, item.uploadGeneration)
        }
    }

    /**
     * Original-image switch for the whole pending batch. Default off.
     * Turning it on re-uploads originals; turning it off re-compresses.
     * In-flight uploads for this batch are cancelled first so one batch
     * cannot mix compressed and original files.
     */
    fun setSendOriginalImage(resolver: ContentResolver, enabled: Boolean) {
        val batch = _ui.value.pendingMedia
        if (batch.isEmpty() || batch.all { it.sendOriginal == enabled }) {
            _ui.update { state ->
                state.copy(pendingMedia = state.pendingMedia.map { it.copy(sendOriginal = enabled) })
            }
            return
        }
        mediaUploadJobs.values.forEach { it.cancel() }
        mediaUploadJobs.clear()
        val next = batch.map { item ->
            item.copy(
                sendOriginal = enabled,
                descriptor = null,
                error = null,
                uploadGeneration = item.uploadGeneration + 1,
            )
        }
        _ui.update { state -> state.copy(pendingMedia = next) }
        next.forEach { item ->
            startPreparedUpload(resolver, item.id, Uri.parse(item.uri), item.fileName, item.mimeType, item.uploadGeneration)
        }
    }

    fun removePendingMedia(id: String) {
        mediaUploadJobs.remove(id)?.cancel()
        _ui.update { it.copy(pendingMedia = it.pendingMedia.filterNot { media -> media.id == id }) }
    }

    fun retryPendingMedia(resolver: ContentResolver, id: String) {
        val item = _ui.value.pendingMedia.firstOrNull { it.id == id } ?: return
        val generation = item.uploadGeneration + 1
        _ui.update { state ->
            state.copy(pendingMedia = state.pendingMedia.map {
                if (it.id == id) it.copy(descriptor = null, error = null, uploadGeneration = generation) else it
            })
        }
        startPreparedUpload(resolver, id, Uri.parse(item.uri), item.fileName, item.mimeType, generation)
    }

    private val mediaUploadJobs = mutableMapOf<String, Job>()

    private fun startPreparedUpload(
        resolver: ContentResolver,
        id: String,
        uri: Uri,
        fileName: String,
        mimeType: String,
        generation: Int,
    ) {
        mediaUploadJobs[id]?.cancel()
        val origin = _ui.value
        mediaUploadJobs[id] = viewModelScope.launch {
            try {
                uploadPreparedMedia(resolver, id, uri, fileName, mimeType, generation, origin)
            } finally {
                if (mediaUploadJobs[id] == coroutineContext[Job]) mediaUploadJobs.remove(id)
            }
        }
    }

    /**
     * Compresses a decodeable bitmap before upload when this pick is not marked
     * original. Decode and JPEG run off the main dispatcher. A compress error
     * fails this attachment; the original is not uploaded in its place.
     */
    private suspend fun uploadPreparedMedia(
        resolver: ContentResolver,
        id: String,
        uri: Uri,
        fileName: String,
        mimeType: String,
        generation: Int,
        origin: AppUiState,
    ) {
        val current = _ui.value.pendingMedia.firstOrNull { it.id == id } ?: return
        if (current.uploadGeneration != generation) return
        val sendOriginal = current.sendOriginal
        val cacheDir = chatImageCacheDir()
        val prepared = withContext(Dispatchers.IO) {
            ChatImageUpload.prepare(
                resolver = resolver,
                uri = uri,
                fileName = fileName,
                mimeType = mimeType,
                sendOriginal = sendOriginal,
                cacheDir = cacheDir,
            )
        }
        val upload = prepared.fold(
            onSuccess = { ready ->
                try {
                    mediaUploadSemaphore.withPermit {
                        if (!sameUploadConnection(origin)) return
                        container.api.uploadAttachment(resolver, ready.uri, ready.fileName, origin.settings)
                    }
                } finally {
                    ready.cleanup?.delete()
                }
            },
            onFailure = { Result.failure(it) },
        )
        if (!sameUploadConnection(origin)) return
        upload.onSuccess { descriptor ->
            _ui.update { state ->
                state.copy(pendingMedia = state.pendingMedia.map {
                    if (it.id == id && it.uploadGeneration == generation) it.copy(descriptor = descriptor, error = null) else it
                })
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            _ui.update { state ->
                state.copy(pendingMedia = state.pendingMedia.map {
                    if (it.id == id && it.uploadGeneration == generation) it.copy(error = error.message ?: "上传失败") else it
                })
            }
        }
    }

    private fun sameUploadConnection(origin: AppUiState): Boolean =
        _ui.value.taskConnection == origin.taskConnection &&
            container.settingsRepository.snapshot().sameTaskConnection(origin.settings)

    private fun chatImageCacheDir(): java.io.File {
        val dir = java.io.File(container.appContext.cacheDir, "chat-images")
        if (!dir.isDirectory) dir.mkdirs()
        return dir
    }

    fun updateSessionQuery(value: String) {
        _ui.update { it.copy(sessionQuery = value) }
    }

    fun updateMemoryQuery(value: String) {
        _ui.update { it.copy(memoryQuery = value) }
    }

    fun saveSettings(
        apiBase: String,
        apiKey: String,
        sessionId: String,
        useBearer: Boolean,
        wsUrl: String = container.settingsRepository.snapshot().wsUrl,
    ) {
        updateSettings {
            it.copy(
                apiBase = apiBase,
                apiKey = apiKey,
                sessionId = sessionId,
                useBearer = useBearer,
                wsUrl = wsUrl,
            )
        }
        refreshSessions()
    }

    fun reportPairingScanFailed(message: String = "这张图里没有二维码") {
        _ui.update { it.copy(activityLine = message, connectionNotice = message, healthOk = false) }
    }

    fun applyPairingQr(raw: String) {
        val endpoint = try {
            com.luckyagent.android.data.settings.PairingQr.parse(raw).toEndpoint()
        } catch (error: Exception) {
            _ui.update {
                it.copy(
                    activityLine = error.message ?: "这不是 LuckyAgent 配对码",
                    connectionNotice = error.message ?: "这不是 LuckyAgent 配对码。可以重新扫码，或改成手动填写。",
                    healthOk = false,
                )
            }
            return
        }
        updateSettings { settings ->
            val endpoints = settings.runtimeEndpoints + endpoint
            settings.copy(runtimeEndpoints = endpoints, activeRuntimeEndpointId = endpoint.id)
        }
        verifyComputerConnection(endpoint.name)
    }

    fun submitFirstConnection(address: String, key: String) {
        val parsed = manualConnection(address, key)
        if (parsed == null) {
            _ui.update {
                it.copy(
                    healthOk = false,
                    connectionNotice = "地址需要以 http:// 或 https:// 开头，并填写密钥。",
                )
            }
            return
        }
        val label = connectionHostLabel(parsed.apiBase)
        updateSettings { settings ->
            val currentId = settings.activeRuntimeEndpointId.ifBlank { "endpoint-default" }
            val endpoint = RuntimeEndpoint(
                id = currentId,
                name = label,
                apiBase = parsed.apiBase,
                apiKey = parsed.apiKey,
                useBearer = parsed.useBearer,
            )
            val endpoints = if (settings.runtimeEndpoints.any { it.id == currentId }) {
                settings.runtimeEndpoints.map { if (it.id == currentId) endpoint else it }
            } else {
                settings.runtimeEndpoints + endpoint
            }
            settings.copy(runtimeEndpoints = endpoints, activeRuntimeEndpointId = currentId)
        }
        verifyComputerConnection(label)
    }

    fun saveRuntimeEndpoint(endpoint: RuntimeEndpoint) {
        val normalized = endpoint.copy(
            name = endpoint.name.trim().ifBlank { "Runtime" },
            apiBase = endpoint.apiBase.trim().trimEnd('/'),
            apiKey = endpoint.apiKey.trim(),
            wsUrl = endpoint.wsUrl.trim(),
        )
        if (normalized.apiBase.isBlank()) {
            _ui.update { it.copy(activityLine = "未连接。打开设置填写服务地址。") }
            return
        }
        updateSettings { settings ->
            val exists = settings.runtimeEndpoints.any { it.id == normalized.id }
            val endpoints = if (exists) {
                settings.runtimeEndpoints.map { if (it.id == normalized.id) normalized else it }
            } else {
                settings.runtimeEndpoints + normalized
            }
            settings.copy(runtimeEndpoints = endpoints)
        }
    }

    fun activateRuntimeEndpoint(id: String) {
        val endpoint = container.settingsRepository.snapshot().runtimeEndpoints.firstOrNull { it.id == id } ?: return
        updateSettings { it.copy(activeRuntimeEndpointId = endpoint.id) }
        refreshSessions()
    }

    fun deleteRuntimeEndpoint(id: String) {
        val settings = container.settingsRepository.snapshot()
        if (settings.runtimeEndpoints.size <= 1) {
            _ui.update { it.copy(activityLine = "至少保留一台电脑。") }
            return
        }
        val endpoints = settings.runtimeEndpoints.filterNot { it.id == id }
        val activeId = if (settings.activeRuntimeEndpointId == id) endpoints.first().id else settings.activeRuntimeEndpointId
        updateSettings { it.copy(runtimeEndpoints = endpoints, activeRuntimeEndpointId = activeId) }
        if (settings.activeRuntimeEndpointId == id) refreshSessions()
    }

    fun setChatBackground(uri: android.net.Uri?) = setChatBackground(uri, preset = "")

    internal fun setChatBackground(preset: com.luckyagent.android.data.settings.V5Wallpaper) =
        setChatBackground(preset.resourceUri(container.appContext), preset.key)

    private fun setChatBackground(uri: android.net.Uri?, preset: String) {
        importAppearance(
            uri = uri,
            fileName = com.luckyagent.android.data.settings.AppearanceStore.BACKGROUND_FILE,
            maxEdge = 1600,
            apply = { settings, savedName -> settings.copy(chatBackgroundFile = savedName, chatBackgroundPreset = preset) },
            cleared = "已恢复默认聊天背景",
            saved = "聊天背景已更换，回到对话页就能看到",
            failed = "这张图片没能换成背景，换一张 JPG 或 PNG 再试",
        )
    }

    fun setChatBackgroundDim(dim: Int) {
        updateSettings { it.copy(chatBackgroundDim = dim.coerceIn(0, 70)) }
    }

    fun setAvatar(uri: android.net.Uri?) {
        importAppearance(
            uri = uri,
            fileName = com.luckyagent.android.data.settings.AppearanceStore.AVATAR_FILE,
            maxEdge = 512,
            apply = { settings, savedName -> settings.copy(avatarFile = savedName) },
            cleared = "已恢复默认头像",
            saved = "头像已更换",
            failed = "这张图片没能换成头像，换一张 JPG 或 PNG 再试",
        )
    }

    private fun importAppearance(
        uri: android.net.Uri?,
        fileName: String,
        maxEdge: Int,
        apply: (com.luckyagent.android.data.settings.ClientSettings, String) -> com.luckyagent.android.data.settings.ClientSettings,
        cleared: String,
        saved: String,
        failed: String,
    ) {
        if (_ui.value.appearanceBusy) return
        val context = container.appContext
        if (uri == null) {
            _ui.update { it.copy(appearanceBusy = true) }
            viewModelScope.launch {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    com.luckyagent.android.data.settings.AppearanceStore.clear(context, fileName)
                }
                updateSettings { apply(it, "") }
                _ui.update { it.copy(appearanceBusy = false, snackbarMessage = cleared) }
            }
            return
        }
        _ui.update { it.copy(appearanceBusy = true, snackbarMessage = "正在处理图片…") }
        viewModelScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.luckyagent.android.data.settings.AppearanceStore.importImage(context, uri, fileName, maxEdge)
            }
            if (ok) {
            updateSettings { current ->
                val applied = apply(current, fileName)
                if (fileName == com.luckyagent.android.data.settings.AppearanceStore.BACKGROUND_FILE &&
                    current.chatBackgroundFile.isBlank()
                ) {
                    applied.copy(chatBackgroundDim = 12)
                } else {
                    applied
                }
            }
        }
            _ui.update { it.copy(appearanceBusy = false, snackbarMessage = if (ok) saved else failed) }
        }
    }

    fun updateSettings(transform: (com.luckyagent.android.data.settings.ClientSettings) -> com.luckyagent.android.data.settings.ClientSettings) {
        val prev = container.settingsRepository.snapshot()
        persistComposerDraft()
        container.settingsRepository.update(transform)
        val next = container.settingsRepository.snapshot()
        if (!prev.sameComposerExpansionScope(next)) invalidateComposerExpansion()
        container.perfDiagnostics.onSettingsChanged(prev, next)
        val endpointChanged =
            prev.apiBase != next.apiBase ||
                prev.wsUrl != next.wsUrl ||
                prev.apiKey != next.apiKey ||
                prev.useBearer != next.useBearer ||
                prev.connectionMode != next.connectionMode ||
                prev.activeRuntimeEndpointId != next.activeRuntimeEndpointId
        if (endpointChanged) {
            openUiActionRequestIds.clear()
            _ui.update {
                clearOpenUiOnEndpointChange(it, openUiWidgetStateStore)
                    .copy(mainSessionId = null, conversationInbox = null, conversationReturn = null)
            }
        }
        if (next.mainReturnMode == "off") _ui.update { it.copy(conversationReturn = null) }
        if (prev.notifyOnCron != next.notifyOnCron) {
            if (next.notifyOnCron && next.connectionMode == "runtime") {
                CronWatchWork.enqueue(container.appContext, _ui.value.cronJobs)
            } else {
                CronWatchWork.cancel(container.appContext)
            }
        }
        val connectionModeChanged = prev.connectionMode != next.connectionMode
        val settingsChanged =
            prev.apiBase != next.apiBase ||
                prev.wsUrl != next.wsUrl ||
                prev.sessionId != next.sessionId ||
                prev.apiKey != next.apiKey ||
                prev.useBearer != next.useBearer
        if (prev.sessionId != next.sessionId) {
            _ui.update {
                it.copy(
                    luckyActive = false,
                    luckySegments = 0,
                    luckyAttachments = 0,
                    luckyPending = visibleLuckyPending(next),
                )
            }
        }
        if (connectionModeChanged) {
            settingsReconnectJob?.cancel()
            settingsReconnectJob = null
            if (next.connectionMode == "standalone") {
                stopRuntimeWatch()
                stopHostResourceWatch()
                approvalPollingJob?.cancel()
                approvalPollingJob = null
                historyJob?.cancel()
                contextInspectJob?.cancel()
                pluginsLoadJob?.cancel()
                pluginsMutationJob?.cancel()
                runtimeCommandJob?.cancel()
                runtimeCommandJob = null
                historySessionId = null
                historyMessages = emptyList()
                historyLoadError = null
                historyBodiesFull = true
                historyStartIndex = 0
                historyMessageCount = 0
                historyCountConfirmed = false
                resetAssistantStream()
                toolStepIndex.clear()
                openUiActionRequestIds.clear()
                container.wsClient.disconnect()
                _ui.update {
                    clearOpenUiState(it).copy(
                        bubbles = emptyList(),
                        historyLoading = false,
                        historyLoadingMore = false,
                        historyHasMore = false,
                        isResponding = false,
                        commandExecuting = false,
                        commandExecution = null,
                        commandsError = null,
                        pendingQuote = null,
                        contextInspect = null,
                        contextInspectError = null,
                        contextInspectLoading = false,
                        liveSummary = null,
                        processNotice = null,
                        outboundQueue = emptyList(),
                        sessions = emptyList(),
                        sessionsLoading = false,
                        sessionsError = null,
                        showingOfflineCache = false,
                        socketState = SocketState.Closed,
                        socketError = null,
                        reconnectInfo = null,
                        healthText = null,
                        healthOk = null,
                        hostResourceLines = formatHostResources(null).lines,
                        pendingApprovals = emptyList(),
                        approvalsLoading = false,
                        approvalsError = null,
                        models = emptyList(),
                        activeModels = emptyMap(),
                        modelsLoaded = false,
                        modelsLoading = false,
                        modelsError = null,
                        modelEffort = null,
                        modelEffortLoading = false,
                        modelEffortSaving = false,
                        modelEffortError = null,
                    )
                }
                showStandaloneSession()
            } else {
                // Leaving standalone proves the phone is done with that attempt.
                invalidateStandaloneRequests()
                val runtimeSessionId = next.sessionId.ifBlank { "android-main" }
                historySessionId = runtimeSessionId
                historyMessages = emptyList()
                historyLoadError = null
                historyBodiesFull = true
                historyStartIndex = 0
                historyMessageCount = 0
                historyCountConfirmed = false
                _ui.update {
                    it.copy(
                        bubbles = emptyList(),
                        historyLoading = true,
                        historyLoadingMore = false,
                        historyHasMore = false,
                        isResponding = false,
                        standaloneNotice = null,
                        standaloneTokens = 0,
                        outboundQueue = outboundChatQueue.items(runtimeSessionId),
                    )
                }
                restoreCachedSession()
                refreshSessions()
                refreshPersona()
                connectSocket()
                startApprovalPolling()
                loadModels()
            }
        }
        if (settingsChanged && next.connectionMode == "runtime" && !connectionModeChanged) {
            settingsReconnectJob?.cancel()
            settingsReconnectJob = viewModelScope.launch {
                kotlinx.coroutines.delay(SETTINGS_RECONNECT_DEBOUNCE_MS)
                connectSocket()
                settingsReconnectJob = null
            }
        }
    }

    fun startPerformanceDiagnostics() {
        container.perfDiagnostics.startCapture()
    }

    fun stopPerformanceDiagnostics() {
        container.perfDiagnostics.stopCapture()
    }

    fun probeHealth() {
        if (isStandaloneConnection()) return
        viewModelScope.launch {
            val result = container.api.healthLive()
            val resources = readHostResources()
            if (isStandaloneConnection()) return@launch
            _ui.update {
                it.copy(
                    healthOk = result.isSuccess,
                    healthText = result.getOrElse { error -> error.message ?: "没能连上这台电脑" },
                    hostResourceLines = resources.lines,
                    activityLine = if (result.isSuccess) "已连接" else "未连接。重新连接后再试。",
                )
            }
        }
    }

    /** Reads optional process RSS, CPU, disk, and Go heap. Missing keys stay as dashes. */
    private suspend fun readHostResources(): HostResourceLines {
        val detail = container.api.healthDetailTimed()
        return detail.getOrNull()?.let { reading ->
            runCatching {
                hostResourcesFromDetail(
                    sharedJson.parseToJsonElement(reading.body) as? JsonObject,
                    reading.rttMs,
                )
            }.getOrNull()
        } ?: formatHostResources(null)
    }

    /**
     * Confirms the saved address and key with an authenticated request.
     * /health/live does not check the key, so it cannot open the chat gate.
     */
    fun verifyComputerConnection(connectedName: String? = null) {
        verifyComputerConnection(connectedName, restoredHistory = null)
    }

    private fun verifyComputerConnection(connectedName: String?, restoredHistory: Job?) {
        val settings = container.settingsRepository.snapshot()
        if (settings.connectionMode == "standalone") return
        fun connectionMatches(): Boolean = settings.sameTaskConnection(container.settingsRepository.snapshot())
        if (settings.apiBase.isBlank() || settings.apiKey.isBlank()) {
            _ui.update {
                it.copy(
                    computerLink = ComputerLink.Failed,
                    connectionNotice = "先填写电脑地址和密钥。",
                )
            }
            return
        }
        val name = connectionHostLabel(settings.apiBase, connectedName)
        connectionVerifyJob?.cancel()
        _ui.update { it.copy(computerLink = ComputerLink.Checking, connectionNotice = "正在连接…") }
        connectionVerifyJob = viewModelScope.launch {
            // Let the drawer paint its cached list while the authentication request runs.
            launch paintCachedSessions@{
                val cached = runCatching {
                    dedupeSessions(container.sessionCache.listSessions(settings.apiBase, settings.apiKey))
                }.getOrDefault(emptyList())
                if (!isActive || cached.isEmpty() || isStandaloneConnection() ||
                    !connectionMatches()
                ) return@paintCachedSessions
                _ui.update { current ->
                    if (current.computerLink != ComputerLink.Ready &&
                        current.sessions.isEmpty() && current.sessionQuery.isBlank()
                    ) current.copy(sessions = cached) else current
                }
            }
            val result = container.api.listSessions(origin = settings)
            if (isStandaloneConnection() || !connectionMatches()) return@launch
            val connected = "已连接 $name"
            val failed = connectionFailureMessage(result.exceptionOrNull())
            // Reuse the verification listing for the drawer. Reconciliation
            // never prunes from this background probe.
            val remote = result.getOrNull()?.let { dedupeSessions(it) }
            _ui.update {
                it.copy(
                    computerLink = if (result.isSuccess) ComputerLink.Ready else ComputerLink.Failed,
                    connectionNotice = if (result.isSuccess) connected else failed,
                    snackbarMessage = if (result.isSuccess) connected else it.snackbarMessage,
                    activityLine = if (result.isSuccess) connected else failed,
                    healthText = result.exceptionOrNull()?.message ?: it.healthText,
                    sessions = if (remote != null && it.sessionQuery.isBlank()) remote else it.sessions,
                    sessionsLoading = if (remote != null) false else it.sessionsLoading,
                    sessionsError = if (remote != null) null else it.sessionsError,
                    sessionRecap = if (remote != null && it.sessionQuery.isBlank()) {
                        remote.firstOrNull { session -> session.id == it.settings.sessionId }
                            ?.let { session -> SessionRecapPreview(session.id, settings.apiBase, session.recap) }
                            ?: it.sessionRecap
                    } else it.sessionRecap,
                )
            }
            if (remote == null) return@launch
            connectSocket(force = true)
            try {
                container.sessionCache.saveSessionList(settings.apiBase, remote, apiKey = settings.apiKey, pruneMissing = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A cache write failure cannot invalidate a successful connection.
            }
            restoredHistory?.join()
            if (!connectionMatches() || isStandaloneConnection()) return@launch
            reconcileOpenHistory(settings.apiBase, settings.apiKey, remote)
            val selected = currentSessionId()
            if (remote.none { it.id == selected }) {
                val history = container.api.sessionHistory(selected, limit = 1, origin = settings).getOrNull()?.history
                if (history != null && connectionMatches() && currentSessionId() == selected) {
                    _ui.update { it.copy(sessionRecap = SessionRecapPreview(selected, settings.apiBase, history.recap)) }
                }
            }
        }
    }

    private fun refreshPersona() {
        if (isStandaloneConnection()) return
        viewModelScope.launch {
            container.api.soul().onSuccess { info ->
                if (isStandaloneConnection()) return@onSuccess
                val name = info.name.trim().ifBlank { personaNameFromPrompt(info.systemPrompt) }
                if (name.isNotBlank()) _ui.update { it.copy(personaName = name) }
            }
        }
    }

    fun refreshSessions() {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        sessionsRefreshJob?.cancel()
        sessionsRefreshJob = viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val connection = origin.settings
            val apiBase = connection.apiBase
            val apiKey = connection.apiKey
            val cached = runCatching { dedupeSessions(container.sessionCache.listSessions(apiBase, apiKey)) }
                .getOrDefault(emptyList())
            // Reading the cache is a suspension point: the phone may have switched
            // to standalone while it ran, where computer sessions do not belong.
            if (isStandaloneConnection()) return@launch
            if (!taskConnectionMatches(origin) || !currentCacheConnectionMatches(apiBase, apiKey)) return@launch
            _ui.update { state ->
                state.copy(
                    sessionsLoading = true,
                    sessionsError = null,
                    sessions = if (cached.isNotEmpty() && state.sessionQuery.isBlank()) cached else state.sessions,
                )
            }
            val q = _ui.value.sessionQuery
            val result = container.api.listSessions(q, connection)
            if (isStandaloneConnection()) return@launch
            if (!taskConnectionMatches(origin) || !currentCacheConnectionMatches(apiBase, apiKey)) return@launch
            if (result.isSuccess) {
                val remote = dedupeSessions(result.getOrDefault(emptyList()))
                if (q.isBlank()) {
                    runCatching { container.sessionCache.saveSessionList(apiBase, remote, apiKey = apiKey) }
                }
                if (!taskConnectionMatches(origin) || !currentCacheConnectionMatches(apiBase, apiKey)) return@launch
                _ui.update {
                    it.copy(
                        sessionsLoading = false,
                        sessions = remote,
                        sessionRecap = remote.firstOrNull { session -> session.id == it.settings.sessionId }
                            ?.let { session -> SessionRecapPreview(session.id, apiBase, session.recap) }
                            ?: it.sessionRecap,
                        sessionsError = null,
                        showingOfflineCache = false,
                    )
                }
                if (q.isBlank()) reconcileOpenHistory(apiBase, apiKey, remote)
                // Search/pagination can omit the open conversation. Refresh its
                // preview independently without scanning or replacing history.
                if (!taskConnectionMatches(origin)) return@launch
                val selected = currentSessionId()
                if (remote.none { it.id == selected }) {
                    val history = container.api.sessionHistory(selected, limit = 1, origin = connection).getOrNull()?.history
                    if (history != null && taskConnectionMatches(origin) && currentCacheConnectionMatches(apiBase, apiKey) && currentSessionId() == selected) {
                        _ui.update { it.copy(sessionRecap = SessionRecapPreview(selected, apiBase, history.recap)) }
                    }
                }
            } else if (cached.isNotEmpty() && q.isBlank()) {
                if (!taskConnectionMatches(origin) || !currentCacheConnectionMatches(apiBase, apiKey)) return@launch
                _ui.update {
                    it.copy(
                        sessionsLoading = false,
                        sessions = cached,
                        sessionsError = null,
                        showingOfflineCache = true,
                        activityLine = SessionCachePolicy.OFFLINE_LABEL,
                    )
                }
            } else {
                if (!taskConnectionMatches(origin) || !currentCacheConnectionMatches(apiBase, apiKey)) return@launch
                // Keep the previous list so errors don't look like an empty workspace.
                val keepCachedList = q.isBlank() && _ui.value.sessions.isNotEmpty()
                _ui.update {
                    it.copy(
                        sessionsLoading = false,
                        sessionsError = if (keepCachedList) null else result.exceptionOrNull()?.message ?: "Failed to load sessions",
                        showingOfflineCache = keepCachedList,
                        activityLine = if (keepCachedList) SessionCachePolicy.OFFLINE_LABEL else it.activityLine,
                    )
                }
            }
        }
    }

    fun selectSession(id: String, keepWorkCard: Boolean = false) {
        if (isStandaloneConnection()) return
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        val target = id.ifBlank { "android-main" }
        val leaving = currentSessionId()
        if (leaving != target) {
            persistComposerDraft()
            parkCurrentTurn(leaving)
        }
        val connection = origin.settings
        historyJob?.cancel()
        contextInspectJob?.cancel()
        historySessionId = target
        historyMessages = emptyList()
        historyLoadError = null
        historyBodiesFull = true
        historyStartIndex = 0
        historyMessageCount = 0
        historyCountConfirmed = false
        viewModelScope.launch {
            runCatching { container.sessionCache.touchOpened(connection.apiBase, target, apiKey = connection.apiKey) }
        }
        if (!setSelectedSession(origin, target)) return
        if (leaving != target && !keepWorkCard) clearFocusedWorkCard()
        resetAssistantStream()
        toolStepIndex.clear()
        openUiActionRequestIds.clear()
        val parked = parkedTurns.remove(target)
        if (parked != null && activeRuns[target]?.isNotEmpty() == true) {
            currentTurnId = parked.turnId
            turnSendBaseline = parked.sendBaseline
            turnUserOrdinal = parked.userOrdinal
            assistantBufferId = parked.bufferId
            assistantPending.append(parked.pending)
        } else {
            turnSendBaseline = null
            turnUserOrdinal = null
        }
        _ui.update {
            clearOpenUiOnSessionSwitch(
                it.copy(
                    bubbles = if (parked != null && activeRuns[target]?.isNotEmpty() == true) {
                        parked.bubbles
                    } else {
                        pendingOutboundBubbles(target)
                    },
                    historyLoading = true,
                    historyLoadingMore = false,
                    historyHasMore = false,
                    isResponding = activeRuns[target]?.isNotEmpty() == true,
                outboundQueue = outboundChatQueue.items(target),
                progressSteps = if (parked != null && activeRuns[target]?.isNotEmpty() == true) parked.progressSteps else emptyList(),
                liveSummary = if (parked != null && activeRuns[target]?.isNotEmpty() == true) parked.liveSummary else null,
                processNotice = if (parked != null && activeRuns[target]?.isNotEmpty() == true) parked.processNotice else null,
                contextInspect = null,

                conversationInbox = it.conversationInbox.takeIf { leaving == target },
                conversationReturn = it.conversationReturn.takeIf { leaving == target },
                sessionRecap = it.sessions.firstOrNull { session -> session.id == target }
                    ?.let { session -> SessionRecapPreview(target, connection.apiBase, session.recap) },
                contextInspectError = null,
                contextInspectLoading = true,
                luckyActive = false,
                luckySegments = 0,
                luckyAttachments = 0,
                luckyPending = visibleLuckyPending(connection, target),
                activityLine = "正在读取这轮对话",
            ))
        }
        restoreComposerDraft(target)
        container.wsClient.replaySession(target)
        dispatchPendingSessions()
        loadHistory(target)
        refreshContextInspect()
    }

    fun loadHistory(
        sessionId: String = currentSessionId(),
        reset: Boolean = true,
        forceSync: Boolean = false,
    ) {
        if (isStandaloneConnection()) return
        val target = sessionId.ifBlank { "android-main" }
        if (target != currentSessionId()) return
        if (!reset && (_ui.value.historyLoading || _ui.value.historyLoadingMore || !_ui.value.historyHasMore)) return
        historyLoadError = null

        if (reset) {
            historyJob?.cancel()
            historySessionId = target
            historyExpansionTicket++
            expandingHistoryIndex = -1
        }
        // A newer reset owns the refresh indicator; only the job holding this
        // ticket may clear it.
        val refreshTicket = if (reset) ++historyRefreshTicket else historyRefreshTicket
        val loadingMore = !reset
        val refreshing = reset && _ui.value.bubbles.isNotEmpty()
        _ui.update {
            it.copy(
                historyLoading = reset && it.bubbles.isEmpty(),
                expandingHistoryIndex = if (reset) -1 else it.expandingHistoryIndex,
                historyRefreshing = refreshing,
                historyLoadingMore = loadingMore,
                activityLine = if (reset) {
                    if (it.bubbles.isEmpty()) "正在读取这轮对话" else "正在刷新"
                } else {
                    "正在读取更早的对话"
                },
            )
        }

        historyJob = viewModelScope.launch {
            val connection = container.settingsRepository.snapshot()
            val apiBase = connection.apiBase
            val apiKey = connection.apiKey
            try {
                // A disk snapshot or cache miss must not erase a newer socket reply.
                if (reset && !(refreshing && forceSync)) {
                    val painted = paintCachedHistory(apiBase, apiKey, target)
                    if (!painted && currentSessionId() == target && _ui.value.bubbles.isEmpty()) {
                        historyMessages = emptyList()
                        historyLoadError = null
                        historyBodiesFull = true
                        historyStartIndex = 0
                        historyMessageCount = 0
                        historyCountConfirmed = false
                        _ui.update {
                            it.copy(
                                bubbles = pendingOutboundBubbles(target),
                                historyLoading = true,
                                activityLine = "正在读取这轮对话",
                            )
                        }
                    }
                }
                if (!currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != target || historySessionId != target) {
                    stopHistoryRefresh(target, refreshTicket)
                    return@launch
                }
                if (reset) {
                    syncLatestHistory(apiBase, apiKey, target, forceSync = forceSync)
                } else {
                    syncOlderHistory(apiBase, apiKey, target)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentSessionId() == target && historySessionId == target && currentCacheConnectionMatches(apiBase, apiKey)) {
                    failHistoryRefresh(target, error.message)
                }
            }
        }
    }

    fun loadMoreHistory() {
        loadHistory(currentSessionId(), reset = false)
    }

    fun historyReadyFor(sessionId: String, apiBase: String, apiKey: String): Boolean {
        if (currentSessionId() != sessionId || !currentCacheConnectionMatches(apiBase, apiKey)) return false
        return isStandaloneConnection() || (historySessionId == sessionId && historyCountConfirmed)
    }

    /**
     * The caller owns the search, while [historyJob] remains owned by the screen.
     * Cancelling a query stops waiting without cancelling a shared refresh/page.
     */
    suspend fun loadMoreHistoryForSearch(
        sessionId: String,
        apiBase: String,
        apiKey: String,
    ): Result<Boolean> = withContext(Dispatchers.Main.immediate) {
        coroutineContext.ensureActive()
        if (currentSessionId() != sessionId || !currentCacheConnectionMatches(apiBase, apiKey)) {
            throw CancellationException("搜索所属的会话或连接已切换")
        }
        if (isStandaloneConnection()) return@withContext Result.success(false)
        suspend fun ensureSearchIsCurrent() {
            coroutineContext.ensureActive()
            if (isStandaloneConnection() || currentSessionId() != sessionId ||
                historySessionId != sessionId || !currentCacheConnectionMatches(apiBase, apiKey)
            ) {
                throw CancellationException("搜索所属的会话或连接已切换")
            }
        }
        suspend fun awaitSharedHistory() {
            while (true) {
                ensureSearchIsCurrent()
                val pending = historyJob ?: return
                if (pending.isCompleted) return
                pending.join()
                ensureSearchIsCurrent()
                if (historyJob === pending) return
            }
        }

        awaitSharedHistory()
        ensureSearchIsCurrent()
        // Old preview caches can have unchanged list metadata. Retry the full
        // body once, rather than reporting that its missing tail has no match.
        if (!historyBodiesFull || historyMessages.any { it.contentTruncated } ||
            historyLoadError != null || !historyCountConfirmed
        ) {
            loadHistory(sessionId, reset = true, forceSync = true)
            awaitSharedHistory()
            ensureSearchIsCurrent()
        }
        historyLoadError?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (!historyBodiesFull || historyMessages.any { it.contentTruncated }) {
            return@withContext Result.failure(IllegalStateException("服务端仍返回截断正文，搜索结果不完整"))
        }
        if (!historyCountConfirmed) {
            return@withContext Result.failure(IllegalStateException("历史尚未加载完成，请重试搜索"))
        }
        if (historyStartIndex <= 0) return@withContext Result.success(false)

        val previousStart = historyStartIndex
        loadHistory(sessionId, reset = false)
        awaitSharedHistory()
        ensureSearchIsCurrent()
        historyLoadError?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (!historyBodiesFull || historyMessages.any { it.contentTruncated }) {
            return@withContext Result.failure(IllegalStateException("服务端仍返回截断正文，搜索结果不完整"))
        }
        searchHistoryPageProgress(previousStart, historyStartIndex)
    }

    fun refreshContextInspect(sessionId: String = currentSessionId()) {
        if (isStandaloneConnection()) return
        val target = sessionId.trim().ifBlank { currentSessionId() }
        contextInspectJob?.cancel()
        contextInspectJob = viewModelScope.launch {
            _ui.update { it.copy(contextInspectLoading = true, contextInspectError = null) }
            val result = container.api.inspectContext(target)
            if (isStandaloneConnection() || currentSessionId() != target) return@launch
            _ui.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        contextInspect = result.getOrNull(),
                        contextInspectLoading = false,
                        contextInspectError = null,
                    )
                } else {
                    state.copy(
                        contextInspectLoading = false,
                        contextInspectError = result.exceptionOrNull()?.message ?: "无法读取上下文",
                    )
                }
            }
        }
    }

    private fun restoreCachedSession(): Job? {
        if (isStandaloneConnection()) return null
        return viewModelScope.launch {
            val settings = container.settingsRepository.snapshot()
            val target = settings.sessionId.ifBlank { return@launch }
            if (historyMessages.isNotEmpty() || _ui.value.bubbles.isNotEmpty()) return@launch
            paintCachedHistory(settings.apiBase, settings.apiKey, target)
        }
    }

    private suspend fun paintCachedHistory(apiBase: String, apiKey: String, sessionId: String): Boolean {
        if (isStandaloneConnection()) return false
        val page = runCatching { container.sessionCache.loadPage(apiBase, sessionId, apiKey) }.getOrNull() ?: return false
        if (!currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return false
        if (historyMessages.isNotEmpty()) return true
        applyHistoryPage(sessionId, page, offline = _ui.value.showingOfflineCache)
        runCatching { container.sessionCache.touchOpened(apiBase, sessionId, apiKey = apiKey) }
        return true
    }

    private suspend fun syncLatestHistory(
        apiBase: String,
        apiKey: String,
        sessionId: String,
        forceSync: Boolean = false,
    ) {
        if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey)) return
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        val cached = runCatching { container.sessionCache.sessionMeta(apiBase, sessionId, apiKey) }.getOrNull()
        if (!taskConnectionMatches(origin) || currentSessionId() != sessionId || historySessionId != sessionId) return
        val remote = _ui.value.sessions.firstOrNull { it.id == sessionId }
        val action = when {
            !historyBodiesFull || historyMessages.any { it.contentTruncated } -> HistorySync.Invalidate
            historyMessages.isEmpty() && (remote?.messageCount ?: cached?.messageCount ?: 0) > 0 ->
                HistorySync.Invalidate
            else -> historySyncAction(cached, remote ?: RuntimeSession(id = sessionId), hasCompleteHistoryTail(cached))
        }
        // A turn that just finished, or an explicit pull, can land before the
        // session list reflects it. Do not trust an "unchanged" verdict then.
        if (action == HistorySync.Unchanged && !forceSync &&
            (historyMessages.isNotEmpty() || cached?.messageCount == 0)
        ) {
            finishHistoryRefresh(sessionId, offline = false, activity = historyLoadedLine(sessionId))
            return
        }
        if (action == HistorySync.Invalidate) {
            syncFullHistory(apiBase, apiKey, sessionId)
            return
        }

        // The in-memory session list can lag behind messages pushed over the
        // WebSocket, but a contiguous cache only needs the latest full-content
        // page when its metadata says the count grew.
        val result = container.api.sessionHistory(
            sessionId,
            limit = SessionCachePolicy.LATEST_PAGE,
            offset = 0,
            includeFull = true,
            origin = origin.settings,
        )
        if (!taskConnectionMatches(origin) || isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return
        result.onSuccess { fetch ->
            if (isStandaloneConnection()) return@onSuccess
            if (fetch.notModified) {
                finishHistoryRefresh(sessionId, offline = false, activity = historyLoadedLine(sessionId))
                return@onSuccess
            }
            val history = fetch.history ?: return@onSuccess failHistoryRefresh(sessionId, "empty history")
            if (history.id != null && history.id != sessionId) return@onSuccess failHistoryRefresh(sessionId, "history session mismatch")
            _ui.update { it.copy(sessionRecap = SessionRecapPreview(sessionId, apiBase, history.recap)) }
            val completed = recoveryCandidates(sessionId, history.messages)
            val remoteCount = history.messageCount ?: (historyMessages.size + history.messages.size)
            val cachedPage = currentHistoryPage().takeIf { historyMessages.isNotEmpty() }
            val stored = runCatching { container.sessionCache.loadPage(apiBase, sessionId, apiKey) }.getOrNull()
            if (stored != null && latestPageAlreadyStored(stored, history.messages, remoteCount)) {
                if (completed.isNotEmpty()) applyHistoryPage(sessionId, stored, offline = false, completed = completed) {
                        taskConnectionMatches(origin) && container.settingsRepository.snapshot().wsUrl == origin.settings.wsUrl
                    }
                else finishHistoryRefresh(sessionId, offline = false, activity = historyLoadedLine(sessionId))
                return@onSuccess
            }
            when (val merged = mergeLatestPage(cachedPage, history.messages, remoteCount)) {
                is LatestMerge.Invalidate -> syncFullHistory(apiBase, apiKey, sessionId)
                is LatestMerge.Appended -> {
                    val page = merged.page.copy(
                        reachedOldest = merged.page.reachedOldest ||
                            (history.hasMore != true && merged.page.startIndex == 0),
                    ).withContentTruncation(history.contentTruncated == true)
                    persistHistoryPage(
                        apiBase,
                        apiKey,
                        sessionId,
                        history.title,
                        history.updatedAt,
                        page,
                        stored = stored,
                    )
                    if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return@onSuccess
                    applyHistoryPage(sessionId, page, offline = false, completed = completed) {
                        taskConnectionMatches(origin) && container.settingsRepository.snapshot().wsUrl == origin.settings.wsUrl
                    }
                }
            }
        }.onFailure { error ->
            if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId) return@onFailure
            failHistoryRefresh(sessionId, error.message)
        }
    }

    private suspend fun syncFullHistory(apiBase: String, apiKey: String, sessionId: String) {
        if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey)) return
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        val result = container.api.sessionHistory(
            sessionId,
            limit = null,
            offset = 0,
            includeFull = true,
            origin = origin.settings,
        )
        if (!taskConnectionMatches(origin) || isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return
        result.onSuccess { fetch ->
            if (fetch.notModified) {
                finishHistoryRefresh(sessionId, offline = false, activity = historyLoadedLine(sessionId))
                return@onSuccess
            }
            val history = fetch.history ?: return@onSuccess failHistoryRefresh(sessionId, "empty history")
            if (history.id != null && history.id != sessionId) return@onSuccess failHistoryRefresh(sessionId, "history session mismatch")
            _ui.update { it.copy(sessionRecap = SessionRecapPreview(sessionId, apiBase, history.recap)) }
            val completed = recoveryCandidates(sessionId, history.messages)
            val remoteCount = history.messageCount ?: history.messages.size
            val start = (remoteCount - history.messages.size).coerceAtLeast(0)
            val page = MessagePage(
                messages = history.messages,
                startIndex = start,
                messageCount = remoteCount,
                reachedOldest = start == 0 && history.hasMore != true && history.contentTruncated != true,
            ).withContentTruncation(history.contentTruncated == true)
            persistHistoryPage(
                apiBase,
                apiKey,
                sessionId,
                history.title,
                history.updatedAt,
                page,
            )
            if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return@onSuccess
            applyHistoryPage(sessionId, page, offline = false, completed = completed) {
                        taskConnectionMatches(origin) && container.settingsRepository.snapshot().wsUrl == origin.settings.wsUrl
                    }
        }.onFailure { error ->
            if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId) return@onFailure
            failHistoryRefresh(sessionId, error.message)
        }
    }

    private fun failHistoryRefresh(sessionId: String, message: String?) {
        if (currentSessionId() != sessionId || historySessionId != sessionId) return
        historyLoadError = message ?: "历史加载失败，请重试搜索"
        if (historyMessages.isEmpty()) {
            _ui.update {
                it.copy(
                    historyLoading = false,
                    historyRefreshing = false,
                    historyLoadingMore = false,
                    activityLine = "没能读到这轮对话。回到聊天后重试这一条。",
                )
            }
        } else {
            _ui.update {
                it.copy(
                    historyLoading = false,
                    historyRefreshing = false,
                    historyLoadingMore = false,
                    showingOfflineCache = true,
                    activityLine = SessionCachePolicy.REFRESH_FAILED_LABEL,
                )
            }
        }
    }

    private fun finishHistoryRefresh(sessionId: String, offline: Boolean, activity: String) {
        if (currentSessionId() != sessionId || historySessionId != sessionId) return
        if (!offline) {
            historyLoadError = null
            reconcileConfirmedOutbound(sessionId)
        }
        _ui.update {
            it.copy(
                historyLoading = false,
                historyRefreshing = false,
                historyLoadingMore = false,
                showingOfflineCache = offline,
                activityLine = activity,
            )
        }
    }

    private fun reconcileConfirmedOutbound(sessionId: String) {
        val confirmedIds = confirmedOutbound(sessionId, historyMessages)
        if (confirmedIds.isEmpty()) return
        confirmedIds.forEach { id ->
            outboundChatQueue.remove(id)?.let(::removePersistedOutbound)
        }
        publishOutboundQueue(sessionId)
    }

    /**
     * Drop this refresh's indicator when it cannot finish normally, for example
     * when the connection changed under it. A newer refresh keeps its own.
     */
    private fun stopHistoryRefresh(sessionId: String, ticket: Int) {
        if (ticket != historyRefreshTicket || currentSessionId() != sessionId) return
        _ui.update {
            it.copy(
                historyLoading = false,
                historyRefreshing = false,
                historyLoadingMore = false,
            )
        }
    }

    private suspend fun syncOlderHistory(apiBase: String, apiKey: String, sessionId: String) {
        if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey)) return
        if (historyMessages.isEmpty()) {
            syncLatestHistory(apiBase, apiKey, sessionId)
            return
        }
        if (historyStartIndex <= 0) {
            _ui.update { it.copy(historyLoadingMore = false, historyHasMore = false) }
            return
        }
        // The offset counts from the newest row, so it has to be derived from the
        // server total, not from how many rows happen to be cached. Messages that
        // arrived since the cache was painted would otherwise push the page past
        // the window start and turn one "load older" into a full refetch.
        val origin = _ui.value
        val cached = currentHistoryPage()
        var offset = olderHistoryOffset(cached.messageCount, cached.startIndex)
        var attempts = 0
        while (true) {
            if (!taskConnectionMatches(origin)) return
            val result = container.api.sessionHistory(
                sessionId,
                limit = SessionCachePolicy.LATEST_PAGE,
                offset = offset,
                includeFull = true,
                origin = origin.settings,
            )
            if (!taskConnectionMatches(origin) || isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId || historySessionId != sessionId) return
            val failure = result.exceptionOrNull()
            if (failure != null) {
                if (isStandaloneConnection() || !currentCacheConnectionMatches(apiBase, apiKey) || currentSessionId() != sessionId) return
                historyLoadError = failure.message ?: "更早的历史加载失败，请重试搜索"
                _ui.update {
                    it.copy(
                        historyLoading = false,
                        historyRefreshing = false,
                        historyLoadingMore = false,
                        activityLine = if (historyMessages.isNotEmpty()) {
                            SessionCachePolicy.REFRESH_FAILED_LABEL
                        } else {
                            "没能读到这轮对话。回到聊天后重试这一条。"
                        },
                        showingOfflineCache = historyMessages.isNotEmpty(),
                    )
                }
                return
            }
            val fetch = result.getOrThrow()
            if (fetch.notModified) {
                finishHistoryRefresh(sessionId, offline = false, activity = historyLoadedLine(sessionId))
                return
            }
            val history = fetch.history ?: run {
                failHistoryRefresh(sessionId, "empty history")
                return
            }
            val remoteCount = history.messageCount ?: historyStartIndex + historyMessages.size
            val current = currentHistoryPage()
            // Realign once against the total the server just reported. Any drift
            // since the cache was painted is now known exactly, so the retry ends
            // on the cache boundary instead of discarding the cached prefix.
            val realigned = olderHistoryOffset(remoteCount, current.startIndex)
            if (realigned != offset && attempts < 1 && olderPageEnd(remoteCount, offset) != current.startIndex) {
                offset = realigned
                attempts += 1
                continue
            }
            when (
                val merged = prependOlderPage(
                    current,
                    history.messages,
                    remoteCount,
                    history.hasMore == true,
                    requestedOffset = offset,
                ).let { result ->
                    if (result is LatestMerge.Appended) {
                        LatestMerge.Appended(result.page.withContentTruncation(history.contentTruncated == true))
                    } else {
                        result
                    }
                }
            ) {
                is LatestMerge.Invalidate -> {
                    // Only an inconsistent cache (shrunk session, offset past the
                    // start) gets here now. Rebuilding is the safe reset.
                    if (isStandaloneConnection() ||
                        !currentCacheConnectionMatches(apiBase, apiKey) ||
                        currentSessionId() != sessionId ||
                        historySessionId != sessionId
                    ) {
                        return
                    }
                    historyMessages = emptyList()
                    historyLoadError = null
                    historyBodiesFull = true
                    historyStartIndex = 0
                    historyMessageCount = 0
                    historyCountConfirmed = false
                    syncFullHistory(apiBase, apiKey, sessionId)
                }
                is LatestMerge.Appended -> {
                    persistHistoryPage(apiBase, apiKey, sessionId, history.title, history.updatedAt, merged.page)
                    if (isStandaloneConnection() ||
                        !currentCacheConnectionMatches(apiBase, apiKey) ||
                        currentSessionId() != sessionId ||
                        historySessionId != sessionId
                    ) {
                        return
                    }
                    applyHistoryPage(sessionId, merged.page, offline = false)
                }
            }
            return
        }
    }

    private suspend fun reconcileOpenHistory(apiBase: String, apiKey: String, remote: List<RuntimeSession>) {
        if (!currentCacheConnectionMatches(apiBase, apiKey)) return
        val sessionId = historySessionId ?: return
        if (currentSessionId() != sessionId || historyMessages.isEmpty()) return
        val match = remote.firstOrNull { it.id == sessionId } ?: return
        val meta = runCatching { container.sessionCache.sessionMeta(apiBase, sessionId, apiKey) }.getOrNull()
        if (historySyncAction(meta, match, hasCompleteHistoryTail(meta)) == HistorySync.Unchanged) return
        if (historyJob?.isActive == true) return
        syncLatestHistory(apiBase, apiKey, sessionId)
    }

    private fun hasCompleteHistoryTail(meta: CachedSessionMeta?): Boolean =
        meta != null && historyBodiesFull && historyCountConfirmed &&
            historyMessageCount == meta.messageCount &&
            historyStartIndex.toLong() + historyMessages.size == meta.messageCount.toLong()

    private fun currentHistoryPage(): MessagePage = MessagePage(
        messages = historyMessages,
        startIndex = historyStartIndex,
        messageCount = historyMessageCount.coerceAtLeast(historyStartIndex + historyMessages.size),
        reachedOldest = historyStartIndex == 0,
    )

    private fun parkCurrentTurn(sessionId: String) {
        if (activeRuns[sessionId].isNullOrEmpty()) {
            parkedTurns.remove(sessionId)
            return
        }
        flushAssistantPending()
        val state = _ui.value
        parkedTurns[sessionId] = ParkedTurn(
            turnId = currentTurnId,
            sendBaseline = turnSendBaseline,
            userOrdinal = turnUserOrdinal,
            bufferId = assistantBufferId,
            pending = assistantPending.toString(),
            bubbles = state.bubbles,
            progressSteps = state.progressSteps,
            liveSummary = state.liveSummary,
            processNotice = state.processNotice,
        )
    }

    private suspend fun applyHistoryPage(
        sessionId: String,
        page: MessagePage,
        offline: Boolean,
        completed: List<WsChatHandle> = emptyList(),
        canApply: () -> Boolean = { true },
    ) {
        if (currentSessionId() != sessionId || historySessionId != sessionId || !canApply()) return
        val historyBubbles = withContext(Dispatchers.Default) {
            historyToBubbles(page.messages, page.startIndex)
        }
        // History projection runs off the main thread. Bubble ids are only touched on main.
        withContext(Dispatchers.Main.immediate) {
            if (currentSessionId() != sessionId || historySessionId != sessionId || !canApply()) return@withContext
            val ownedBefore = ownsOutboundLease(sessionId)
            if (completed.isNotEmpty()) settleReopenedHistory(sessionId, completed)
            val keepLiveTurn = !offline && activeRuns[sessionId]?.isNotEmpty() == true
            if (!keepLiveTurn) {
                resetAssistantStream()
                toolStepIndex.clear()
                parkedTurns.remove(sessionId)
            }
            // The viewport re-anchors only when a growing prefix moves row indices.
            val pushedPrefix = historyMessages.isNotEmpty() && page.startIndex < historyStartIndex
            historyMessages = page.messages
            historyBodiesFull = !page.contentTruncated && page.messages.none { it.contentTruncated }
            historyStartIndex = page.startIndex
            historyMessageCount = page.messageCount
            // Cached pages also have a real count and can anchor a pending turn.
            historyCountConfirmed = true
            val settleUnowned = historyPageEndsWithFinalAssistant(historyMessages)
            if (
                historySettlesUnownedTurn(
                    settleUnowned,
                    ownedBefore,
                )
            ) {
                // The page already has the final reply and this phone did not
                // send the turn. Drop the replayed run so history cannot keep 「生成中」.
                clearRuns(sessionId)
                resetAssistantStream()
            }
            val stillOwned = ownsOutboundLease(sessionId) && activeRuns[sessionId]?.isNotEmpty() == true
            if (keepLiveTurn && stillOwned) {
                turnUserOrdinal = resolveTurnOrdinal(page) ?: turnUserOrdinal
            } else {
                turnSendBaseline = null
                turnUserOrdinal = null
            }
            val shownActivity = if (offline) {
                SessionCachePolicy.OFFLINE_LABEL
            } else if (activeRuns[sessionId]?.isNotEmpty() == true) {
                "正在回复"
            } else {
                "loaded ${historyMessages.size} messages"
            }
            publishHistory(
                sessionId = sessionId,
                offline = offline,
                activity = shownActivity,
                historyBubbles = historyBubbles,
                preserveLiveTurn = keepLiveTurn && stillOwned,
                prefixPushed = pushedPrefix,
            )
        }
    }

    /**
     * The stored user message that opened the current turn, or null while the
     * runtime has not written it yet.
     *
     * [turnSendBaseline] is the message count when the turn was sent, so the row
     * at that ordinal is the candidate. It must still be a user row carrying this
     * turn's text: a stale count or an older identical message must not make the
     * live turn look stored.
     */
    private fun resolveTurnOrdinal(page: MessagePage): Int? {
        val baseline = turnSendBaseline ?: return null
        // The count is only an anchor after history includes the rows that existed
        // when this turn started. An older count can land on a previous user row.
        val covered = page.messageCount.coerceAtLeast(page.startIndex + page.messages.size)
        if (covered < baseline) return null
        val offset = baseline - page.startIndex
        if (offset < 0 || offset >= page.messages.size) return null
        val candidate = page.messages[offset]
        if (!candidate.role.equals("user", ignoreCase = true)) return null
        val outboundId = foregroundOutboundId()
        val sameRequest = !candidate.clientMessageId.isNullOrBlank() &&
            candidate.clientMessageId == outboundId
        if (sameRequest) return baseline
        // A command or continuation has no user bubble. Text equality cannot
        // prove it is this request, so leave the live rows in place.
        if (outboundId != null && _ui.value.bubbles.none { it.outboundId == outboundId && it.role.equals("user", ignoreCase = true) }) {
            return null
        }
        val live = com.luckyagent.android.ui.screens.liveTurnBubbles(
            _ui.value.bubbles,
            currentTurnId,
            assistantBufferId,
        ).firstOrNull { it.role.equals("user", ignoreCase = true) } ?: return null
        val storedText = candidate.content?.trim().orEmpty()
        if (storedText != live.content.trim()) return null
        // The runtime does not persist client_message_id, so text is the only
        // evidence left. Repeated prompts ("继续", a retried line) make it
        // ambiguous: pinning the wrong row moves this answer onto the previous
        // question. Leave the live rows alone instead of guessing.
        val sameTextRows = page.messages.count { message ->
            message.role.equals("user", ignoreCase = true) &&
                message.content?.trim() == storedText
        }
        if (sameTextRows > 1) return null
        return baseline
    }

    /** Client id of the outbound item this phone is currently sending. */
    private fun foregroundOutboundId(): String? =
        outboundChatQueue.items(currentSessionId()).firstOrNull { item ->
            item.status == OutboundQueueStatus.Sending || item.status == OutboundQueueStatus.Running
        }?.id
            ?: outboundChatQueue.items(currentSessionId()).lastOrNull { item ->
                item.status == OutboundQueueStatus.Accepted || item.status == OutboundQueueStatus.ServerQueued
            }?.id

    private fun publishHistory(
        sessionId: String,
        offline: Boolean,
        activity: String,
        historyBubbles: List<ChatBubble>,
        preserveLiveTurn: Boolean = false,
        prefixPushed: Boolean = false,
    ) {
        if (!offline) historyLoadError = null
        val bubbles = historyBubbles
        val confirmedIds = confirmedOutbound(sessionId, historyMessages)
        confirmedIds.forEach { id ->
            outboundChatQueue.remove(id)?.let(::removePersistedOutbound)
        }
        val pendingItems = outboundChatQueue.items(sessionId)
            .filter { item -> item.id !in confirmedIds }
        val pendingBubbles = pendingOutboundBubbles(sessionId, confirmedIds)
        val running = activeRuns[sessionId]?.isNotEmpty() == true
        _ui.update { current ->
            val live = if (preserveLiveTurn && running) {
                com.luckyagent.android.ui.screens.dedupeLiveTurn(
                    bubbles,
                    com.luckyagent.android.ui.screens.liveTurnBubbles(current.bubbles, currentTurnId, assistantBufferId),
                    turnUserOrdinal,
                )
            } else {
                emptyList()
            }
            // A stored row and its still-pending outbox copy are one message.
            // Appending the copy put it under its own answer.
            val recent = completedReply?.missingRows(sessionId, current.bubbles, bubbles).orEmpty()
            val stored = (bubbles + recent + live).distinctBy { it.id }
            val hidden = current.hiddenMessageIds
            val visible = stored.filterNot { bubble ->
                com.luckyagent.android.data.settings.hiddenMessageKey(sessionId, bubble.id) in hidden
            }
            val shown = interleavePendingOutbound(visible, pendingBubbles).distinctBy { it.id }
            current.copy(
                bubbles = shown,
                outboundQueue = pendingItems,
                activityLine = if (running && !offline) "正在回复" else activity,
                isResponding = running,
                historyLoading = false,
                historyRefreshing = false,
                historyLoadingMore = false,
                historyHasMore = historyStartIndex > 0,
                historyPrefixPushes = current.historyPrefixPushes + if (prefixPushed) 1 else 0,
                showingOfflineCache = offline,
                progressSteps = if (preserveLiveTurn && running) current.progressSteps else emptyList(),
                liveSummary = if (preserveLiveTurn && running) current.liveSummary else null,
                processNotice = if (preserveLiveTurn && running) current.processNotice else null,
                pendingQuote = null,
            )
        }
    }

    /**
     * Outbox rows the server already stored, by request id or a later identical text.
     */
    private fun confirmedOutbound(sessionId: String, messages: List<ProviderMessage>): Set<String> {
        val recovering = activeRuns[sessionId]?.values.orEmpty()
            .filter { it.handle.ownsLease && it.historyOpen > it.initialOpen }
            .mapTo(mutableSetOf()) { it.handle.requestId }
        return confirmedOutboundIds(outboundChatQueue.items(sessionId), messages, recovering)
    }

    private fun pendingOutboundBubbles(
        sessionId: String,
        excludedIds: Set<String> = emptySet(),
    ): List<ChatBubble> = outboundChatQueue.items(sessionId)
        .filter { item -> item.id !in excludedIds }
        .map { item ->
            ChatBubble(
                id = item.id,
                role = "user",
                content = capUiText(item.preview.ifBlank { item.message }, MAX_UI_MESSAGE_CHARS),
                searchText = item.message,
                createdAt = java.time.Instant.ofEpochMilli(item.createdAt).toString(),
                attachments = item.attachments.map(::ChatMedia),
                outboundId = item.id,
                outboundStatus = item.status,
                outboundError = item.error,
            )
        }

    private suspend fun persistHistoryPage(
        apiBase: String,
        apiKey: String,
        sessionId: String,
        title: String?,
        updatedAt: String?,
        page: MessagePage,
        stored: MessagePage? = null,
    ) {
        val known = _ui.value.sessions.firstOrNull { it.id == sessionId }
        runCatching {
            container.sessionCache.savePage(
                apiBase = apiBase,
                sessionId = sessionId,
                apiKey = apiKey,
                title = title ?: known?.title,
                updatedAt = updatedAt,
                createdAt = known?.createdAt,
                page = page,
                opened = true,
                stored = stored,
            )
        }
    }

    /**
     * The history API only serves full bodies for a whole page. Fetch that page
     * and swap the one truncated row. Other preview rows stay preview, and only
     * the complete body is written back into the cache.
     */
    fun expandTruncatedMessage(bubble: ChatBubble) {
        val origin = _ui.value
        val index = bubble.historyIndex
        if (!bubble.contentTruncated || index < 0 || expandingHistoryIndex == index) return
        val local = index - historyStartIndex
        if (local !in historyMessages.indices || !historyMessages[local].contentTruncated) return
        val expected = historyMessages[local]
        val sessionId = historySessionId ?: return
        if (!taskConnectionMatches(origin) || currentSessionId() != sessionId) return
        val connection = origin.settings
        val total = currentHistoryPage().messageCount
        // History offset skips the newest N messages. Walk back from the session
        // end in page-sized steps until this row is inside the fetched page.
        val pageEnd = total - ((total - 1 - index) / SessionCachePolicy.LATEST_PAGE) * SessionCachePolicy.LATEST_PAGE
        val offset = (total - pageEnd).coerceAtLeast(0)
        val limit = (pageEnd - (pageEnd - SessionCachePolicy.LATEST_PAGE).coerceAtLeast(0)).coerceIn(1, SessionCachePolicy.LATEST_PAGE)
        val ticket = ++historyExpansionTicket
        fun active() = ticket == historyExpansionTicket && taskConnectionMatches(origin) &&
            container.settingsRepository.snapshot().wsUrl == connection.wsUrl &&
            currentSessionId() == sessionId && historySessionId == sessionId

        expandingHistoryIndex = index
        _ui.update { it.copy(expandingHistoryIndex = index, activityLine = "正在加载全文") }
        viewModelScope.launch {
            try {
                if (!active()) return@launch
                val result = container.api.sessionHistory(
                    sessionId,
                    limit = limit,
                    offset = offset,
                    includeFull = true,
                    origin = connection,
                )
                if (!active()) return@launch
                val fetch = result.getOrElse {
                    _ui.update { it.copy(activityLine = "全文加载失败，请重试") }
                    return@launch
                }
                val history = fetch.history ?: run {
                    _ui.update { it.copy(activityLine = "服务端未返回完整正文") }
                    return@launch
                }
                if (history.contentTruncated == true) {
                    _ui.update { it.copy(activityLine = "服务端未返回完整正文") }
                    return@launch
                }
                val remoteCount = history.messageCount ?: currentHistoryPage().messageCount
                if (remoteCount != total) {
                    _ui.update { it.copy(activityLine = "会话已更新，请重新展开") }
                    return@launch
                }
                val pageStart = remoteCount - offset - history.messages.size
                val full = history.messages.getOrNull(index - pageStart) ?: run {
                    _ui.update { it.copy(activityLine = "服务端未返回完整正文") }
                    return@launch
                }
                if (!sameExpandedRow(expected, full)) {
                    _ui.update { it.copy(activityLine = "会话已更新，请重新展开") }
                    return@launch
                }
                val slot = index - historyStartIndex
                if (slot !in historyMessages.indices || historyMessages[slot] != expected) return@launch
                val sourceRows = historyMessages
                val sourceStart = historyStartIndex
                val updated = sourceRows.toMutableList()
                val clientCapped = full.content.orEmpty().length > MAX_UI_MESSAGE_CHARS
                updated[slot] = full.copy(contentTruncated = clientCapped)
                val page = currentHistoryPage().copy(
                    messages = updated,
                    messageCount = remoteCount,
                    contentTruncated = updated.any { it.contentTruncated },
                )
                fun canApply() = active() && historyMessages === sourceRows && historyStartIndex == sourceStart
                val stored = runCatching {
                    container.sessionCache.loadPage(connection.apiBase, sessionId, connection.apiKey)
                }.getOrNull()
                if (!canApply()) return@launch
                persistHistoryPage(
                    connection.apiBase,
                    connection.apiKey,
                    sessionId,
                    null,
                    // Expanding one row does not validate the rest of the
                    // snapshot against a newer session-list timestamp.
                    null,
                    page,
                    stored = stored,
                )
                applyHistoryPage(sessionId, page, offline = false, canApply = ::canApply)
                if (active() && historyMessages === page.messages) {
                    _ui.update { it.copy(activityLine = "已展开全文") }
                }
            } finally {
                if (active()) {
                    expandingHistoryIndex = -1
                    _ui.update { state ->
                        if (state.expandingHistoryIndex == index) state.copy(expandingHistoryIndex = -1) else state
                    }
                }
            }
        }
    }

    /** The fetched row is the one the user tapped, not a neighbor shifted by a new message. */
    private fun sameExpandedRow(expected: ProviderMessage, fetched: ProviderMessage): Boolean {
        if (expected.role != fetched.role) return false
        if (expected.createdAt != fetched.createdAt) return false
        val expectedTool = expected.toolCallId?.trim().orEmpty()
        val fetchedTool = fetched.toolCallId?.trim().orEmpty()
        if (expectedTool.isNotEmpty() || fetchedTool.isNotEmpty()) return expectedTool == fetchedTool
        val preview = expected.content.orEmpty()
        val full = fetched.content.orEmpty()
        val marker = "\n...[truncated]"
        if (!preview.endsWith(marker)) return preview == full
        return full.startsWith(preview.removeSuffix(marker))
    }

    private fun historyLoadedLine(sessionId: String): String {
        val running = activeRuns[sessionId]?.isNotEmpty() == true
        return if (running) "正在回复" else "已读到这轮对话"
    }

    private fun historyToBubbles(messages: List<ProviderMessage>, startIndex: Int = 0): List<ChatBubble> =
        projectHistoryBubbles(messages, startIndex) { message, index ->
            message.toBubbles(index)
        }

    private fun ProviderMessage.toBubbles(idx: Int): List<ChatBubble> {
        val role = role ?: "assistant"
        val base = capUiText(content.orEmpty(), MAX_UI_MESSAGE_CHARS)
        val messageAttachments = distinctMedia(attachments.map(::ChatMedia) + contentParts.mapNotNull { part ->
            val image = part.image ?: return@mapNotNull null
            if (image.url.isNullOrBlank() && image.filePath.isNullOrBlank()) return@mapNotNull null
            ChatMedia(
                MediaAttachment(
                    type = "image",
                    fileUrl = image.url,
                    filePath = image.filePath,
                    mimeType = image.mimeType,
                ),
            )
        }).take(MAX_UI_ATTACHMENTS)
        return toHistoryBubbles(
            idx = idx,
            messageAttachments = messageAttachments,
            compactLabel = if (role == "system" && looksLikeCompactTrace(base)) compactTraceLabel(base) else null,
        )
    }

    private fun looksLikeCompactTrace(content: String): Boolean {
        val trimmed = content.trim()
        return trimmed.startsWith("{") &&
            trimmed.contains("\"summary\"") &&
            (trimmed.contains("\"trigger\"") || trimmed.contains("compact-"))
    }

    private fun compactTraceLabel(content: String): String {
        val parsed = runCatching {
            sharedJson.decodeFromString(CompactTraceRecord.serializer(), content)
        }.getOrNull()
        val pre = parsed?.preTokenEstimate
        val post = parsed?.postTokenEstimate
        val dropped = parsed?.droppedMessages
        val source = parsed?.summarySource?.takeIf { it.isNotBlank() }
        val parts = buildList {
            if (pre != null && post != null) add("${TokenFormat.compact(pre)} → ${TokenFormat.compact(post)}")
            if (dropped != null && dropped > 0) add("去掉 $dropped 条")
            if (source != null) add(source)
        }
        return if (parts.isEmpty()) "已压缩这段会话" else "已压缩 · ${parts.joinToString(" · ")}"
    }

    fun connectSocket(force: Boolean = false) {
        if (isStandaloneConnection()) return
        settingsReconnectJob?.cancel()
        settingsReconnectJob = null
        container.wsClient.connect(currentSessionId(), force = force)
    }

    fun cancelAttachmentDownload(media: ChatMedia) {
        val key = attachmentDownloadKey(media)
        val current = _ui.value
        if (current.attachmentDownloadKey == key) {
            attachmentDownloadJob?.cancel()
            attachmentDownloadJob = null
        }
        _ui.update { state ->
            state.copy(
                attachmentDownloadKey = if (state.attachmentDownloadKey == key) null else state.attachmentDownloadKey,
                attachmentDownload = if (state.attachmentDownloadKey == key) AttachmentDownloadUi() else state.attachmentDownload,
                attachmentDownloads = state.attachmentDownloads - key,
            )
        }
    }

    fun downloadAttachment(context: Context, media: ChatMedia) {
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        val key = attachmentDownloadKey(media)
        if (_ui.value.attachmentDownloads[key]?.phase == AttachmentDownloadPhase.Running) return
        if (_ui.value.attachmentDownload.phase == AttachmentDownloadPhase.Running) return
        val descriptor = media.descriptor
        val downloadUrl = descriptor.fileUrl?.takeIf { it.isNotBlank() }
            ?: descriptor.filePath?.let { artifactDescriptor(it, origin.settings.apiBase)?.fileUrl }
        if (downloadUrl.isNullOrBlank()) {
            publishAttachmentNotice("附件没有可下载的地址", isError = true)
            return
        }
        val safeName = com.luckyagent.android.ui.util.sanitizeFileName(descriptor.fileName)
        val downloadDescriptor = (if (descriptor.fileUrl == downloadUrl) descriptor else descriptor.copy(fileUrl = downloadUrl))
            .copy(fileName = safeName)
        val appContext = context.applicationContext
        val startedAt = android.os.SystemClock.elapsedRealtime()
        _ui.update { attachmentRunningUpdate(it, key) }
        attachmentDownloadJob = viewModelScope.launch {
            container.api.downloadAttachment(appContext, downloadDescriptor, origin.settings) progress@{ copied, total ->
                if (!taskConnectionMatches(origin)) return@progress
                val elapsed = (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                val progress = AttachmentDownloadUi(
                    phase = AttachmentDownloadPhase.Running,
                    bytesCopied = copied,
                    bytesTotal = total,
                    bytesPerSecond = downloadSpeedBytesPerSecond(copied, elapsed),
                )
                _ui.update { state ->
                    if (state.attachmentDownloadKey != key) state
                    else state.copy(
                        attachmentDownload = progress,
                        attachmentDownloads = state.attachmentDownloads + (key to progress),
                    )
                }
            }
                .onSuccess { saved ->
                    if (!taskConnectionMatches(origin) || _ui.value.attachmentDownloadKey != key) return@onSuccess
                    _ui.update { state ->
                        if (state.attachmentDownloadKey != key) state
                        else {
                            val done = state.attachmentDownload.copy(
                                phase = AttachmentDownloadPhase.Done,
                                bytesPerSecond = 0L,
                                error = null,
                                savedUri = saved.uri.toString(),
                            )
                            state.copy(
                                attachmentDownload = done,
                                attachmentDownloads = state.attachmentDownloads + (key to done),
                            )
                        }
                    }
                    publishAttachmentNotice(
                        text = "下载完成 · ${saved.displayName} · ${attachmentDownloadLocation(appContext, saved.displayName)}",
                        isComplete = true,
                        openUri = saved.uri.toString(),
                        mimeType = descriptor.mimeType,
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    if (!taskConnectionMatches(origin) || _ui.value.attachmentDownloadKey != key) return@onFailure
                    val message = error.message ?: "未知错误"
                    _ui.update { state ->
                        if (state.attachmentDownloadKey != key) state
                        else state.copy(
                            attachmentDownload = state.attachmentDownload.copy(
                                phase = AttachmentDownloadPhase.Failed,
                                bytesPerSecond = 0L,
                                error = message,
                            ),
                            attachmentDownloads = state.attachmentDownloads + (key to state.attachmentDownload.copy(
                                phase = AttachmentDownloadPhase.Failed,
                                bytesPerSecond = 0L,
                                error = message,
                            )),
                        )
                    }
                    publishAttachmentNotice("下载失败 · $message", isError = true)
                }
        }
    }

    fun downloadUiFor(media: ChatMedia): AttachmentDownloadUi? {
        val state = _ui.value
        val key = attachmentDownloadKey(media)
        state.attachmentDownloads[key]?.let { return it }
        if (state.attachmentDownload.phase == AttachmentDownloadPhase.Idle) return null
        if (state.attachmentDownloadKey != key) return null
        return state.attachmentDownload
    }

    /** Stable id for the card that owns the current download. */
    fun attachmentDownloadKey(media: ChatMedia): String {
        val fromMedia = mediaKey(media)
        if (fromMedia.isNotBlank()) return fromMedia
        return media.localUri?.trim().orEmpty().ifBlank { media.descriptor.fileName.orEmpty() }
    }

    private fun publishAttachmentNotice(
        text: String,
        isError: Boolean = false,
        isComplete: Boolean = false,
        openUri: String? = null,
        mimeType: String? = null,
    ) {
        attachmentNoticeJob?.cancel()
        _ui.update {
            it.copy(
                attachmentNotice = attachmentTerminalNotice(
                    text = text,
                    isError = isError,
                    isComplete = isComplete,
                    openUri = openUri,
                    mimeType = mimeType,
                ),
            )
        }
        if (isComplete || isError) {
            val expected = text
            attachmentNoticeJob = viewModelScope.launch {
                delay(5000)
                _ui.update { state ->
                    if (state.attachmentNotice?.text == expected) state.copy(attachmentNotice = null) else state
                }
            }
        }
    }

    private fun attachmentDownloadLocation(context: Context, fileName: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Downloads/$fileName"
        } else {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?.let { File(it, fileName).absolutePath }
                ?: "应用文件/$fileName"
        }

    fun openDownloadedAttachment(context: Context, uriString: String, mimeType: String?) {
        val opened = runCatching {
            val uri = Uri.parse(uriString)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType?.takeIf { it.isNotBlank() } ?: "*/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
        if (opened.isFailure) {
            val message = com.luckyagent.android.ui.util.openFailureMessage(
                mimeType,
                opened.exceptionOrNull()?.message ?: "没有可用的查看应用",
            )
            _ui.update { it.copy(fileOpenError = message) }
        }
    }

    fun dismissFileOpenError() {
        _ui.update { it.copy(fileOpenError = null) }
    }

    /** Sends a finished voice note as a chat message. It does not stay in the composer. */
    fun sendVoiceMessage(resolver: ContentResolver, uri: Uri, fileName: String, mimeType: String) {
        val origin = _ui.value
        if (origin.settings.connectionMode == "standalone") return
        val sessionId = currentSessionId()
        fun canSend() = taskConnectionMatches(origin) && currentSessionId() == sessionId &&
            origin.settings.wsUrl == container.settingsRepository.snapshot().wsUrl
        viewModelScope.launch {
            val uploaded = mediaUploadSemaphore.withPermit {
                if (!canSend()) return@launch
                container.api.uploadAttachment(resolver, uri, fileName, origin.settings)
            }
            if (!canSend()) {
                if (taskConnectionMatches(origin)) showSnackbar("会话已切换，这段录音未发送")
                return@launch
            }
            uploaded.onSuccess { descriptor ->
                val media = ChatMedia(descriptor, uri.toString())
                enqueueOutboundMessage(
                    sessionId = sessionId,
                    displayText = "",
                    message = "请查看附件",
                    descriptors = listOf(descriptor),
                    media = listOf(media),
                    showUserBubble = true,
                    clearComposer = false,
                )
            }.onFailure {
                _ui.update { it.copy(activityLine = "录音发送失败，请重试") }
            }
        }
    }

    fun scrollAnchor(sessionId: String): Pair<Int, Int>? = container.settingsRepository.scrollAnchor(sessionId)

    fun scrollAnchorRecord(sessionId: String): com.luckyagent.android.ui.util.ScrollAnchor? =
        container.settingsRepository.scrollAnchorRecord(sessionId)

    fun saveScrollAnchor(
        sessionId: String,
        index: Int,
        offset: Int,
        messageId: String = "",
        followLatest: Boolean = true,
    ) {
        container.settingsRepository.saveScrollAnchor(
            sessionId,
            com.luckyagent.android.ui.util.ScrollAnchor(
                messageId = messageId,
                index = index,
                offset = offset,
                followLatest = followLatest,
            ),
        )
    }

    fun readCursorMessageId(sessionId: String): String? =
        container.settingsRepository.readCursor(sessionId)?.messageId

    fun saveReadCursor(sessionId: String, messageId: String) {
        container.settingsRepository.saveReadCursor(sessionId, messageId)
        if (sessionId == currentSessionId()) {
            _ui.update { it.copy(readCursorMessageId = messageId, readSessionIds = it.readSessionIds + sessionId) }
        } else {
            _ui.update { it.copy(readSessionIds = it.readSessionIds + sessionId) }
        }
    }

    fun sessionDraft(sessionId: String): com.luckyagent.android.ui.util.SessionDraft? =
        container.settingsRepository.sessionDraft(sessionId)

    fun persistComposerDraft() {
        val state = _ui.value
        if (!state.settingsReady) return
        val sessionId = state.settings.draftSessionId()
        if (sessionId.isBlank()) return
        val media = state.pendingMedia.map { item ->
            com.luckyagent.android.ui.util.draftMediaFrom(item.uri, item.fileName, item.mimeType, item.descriptor, item.sendOriginal)
        }
        val quote = state.pendingQuote
        val draft = com.luckyagent.android.ui.util.SessionDraft(
            sessionId = sessionId,
            text = state.composer,
            quoteMessageId = quote?.messageId.orEmpty(),
            quoteRole = quote?.role.orEmpty(),
            quoteContent = quote?.content.orEmpty(),
            media = media,
            savedAtMs = System.currentTimeMillis(),
        )
        container.settingsRepository.saveSessionDraft(draft, state.settings)
        _ui.update { current ->
            val preview = com.luckyagent.android.ui.util.draftPreview(draft)
            val ids = if (draft.isEmpty()) current.draftSessionIds - sessionId else current.draftSessionIds + sessionId
            val previews = if (preview.isEmpty()) current.draftPreviews - sessionId else current.draftPreviews + (sessionId to preview)
            current.copy(draftSessionIds = ids, draftPreviews = previews)
        }
    }

    private fun ClientSettings.draftSessionId() = if (connectionMode == "standalone") standaloneSessionId else sessionId

    private fun restoreComposerDraft(target: String) {
        val owner = _ui.value.settings
        val sessionId = if (owner.connectionMode == "standalone") owner.standaloneSessionId else target
        if (sessionDraftStorageKey(owner) != sessionDraftStorageKey(container.settingsRepository.snapshot())) return
        val draft = container.settingsRepository.sessionDraft(sessionId, owner)
        val quote = draft?.takeIf { it.quoteMessageId.isNotBlank() }?.let {
            MessageQuote(it.quoteMessageId, it.quoteRole, it.quoteContent)
        }
        val media = draft?.media.orEmpty().mapIndexed { index, item ->
            PendingMedia(
                id = "draft-${item.uri.hashCode()}-$index",
                uri = item.uri,
                fileName = item.fileName,
                mimeType = item.mimeType,
                sendOriginal = item.sendOriginal,
                error = if (item.fileUrl == null) "附件尚未上传，请重试" else null,
                descriptor = item.fileUrl?.let {
                    com.luckyagent.android.data.api.MediaAttachment(
                        type = item.type,
                        fileId = item.fileId,
                        fileUrl = item.fileUrl,
                        filePath = item.filePath,
                        fileName = item.fileName,
                        mimeType = item.mimeType,
                        fileSize = item.fileSize,
                    )
                },
            )
        }
        _ui.update {
            it.copy(
                composer = draft?.text.orEmpty(),
                pendingQuote = quote,
                pendingMedia = media,
                readCursorMessageId = container.settingsRepository.readCursor(sessionId)?.messageId,
            )
        }
    }

    /**
     * A Lucky button sends the command without using the composer. An unsent
     * draft, its attachments, and its quote stay where the user left them.
     */
    fun runLuckyCommand(rawText: String) {
        if (_ui.value.settings.connectionMode == "standalone") return
        val command = parseLuckyCommand(rawText) ?: return
        val draft = _ui.value
        handleLuckyCommand(rawText.trim(), command)
        _ui.update {
            it.copy(
                composer = composerAfterLuckyCommand(draft.composer),
                pendingMedia = draft.pendingMedia,
                pendingQuote = draft.pendingQuote,
            )
        }
    }

    private fun composerConnectionCurrent(origin: AppUiState): Boolean {
        val stored = container.settingsRepository.snapshot()
        return taskConnectionMatches(origin) && stored.wsUrl == origin.settings.wsUrl &&
            stored.sessionId == origin.settings.sessionId && stored.standaloneApiBase == origin.settings.standaloneApiBase &&
            stored.standaloneApiKey == origin.settings.standaloneApiKey
    }

    fun sendComposer() {
        if (!composerConnectionCurrent(_ui.value)) return
        if (_ui.value.settings.connectionMode == "standalone") {
            if (_ui.value.composer.trim().equals("/stop", ignoreCase = true)) {
                _ui.update { it.copy(composer = "") }
                stopStandalone()
                return
            }
            sendStandalone()
            return
        }
        val text = _ui.value.composer.trim()
        val pending = _ui.value.pendingMedia
        val hasQuote = _ui.value.pendingQuote != null
        if (text.isEmpty() && pending.isEmpty() && !hasQuote) return
        val parsedCommand = parseRuntimeCommand(text)
        val luckyCommand = if (!hasQuote) parseLuckyCommand(text) else null
        val runtimeCommand = if (pending.isEmpty()) parsedCommand else null
        if (parsedCommand?.name?.equals("stop", ignoreCase = true) == true) {
            pushBubble(ChatBubble(id = "u-${System.currentTimeMillis()}", role = "user", content = text, createdAt = nowIsoTimestamp()))
            _ui.update { it.copy(composer = "", pendingMedia = emptyList()) }
            cancelRun()
            return
        }
        if (pending.any { it.descriptor == null }) {
            _ui.update { it.copy(activityLine = if (pending.any { media -> media.error != null }) "请移除上传失败的附件" else "附件仍在上传中") }
            return
        }
        val sessionId = currentSessionId()
        if (luckyCommand != null && pending.isNotEmpty()) {
            _ui.update { it.copy(activityLine = "/lucky 命令不能附带附件，请先发送或移除附件") }
            return
        }
        if (luckyCommand != null) {
            handleLuckyCommand(text, luckyCommand)
            return
        }
        if (_ui.value.luckyActive) {
            // While /lucky is on, messages are collected by the runtime and sent
            // as one turn on /lucky off. They must not enter the per-message queue.
            sendLuckySegment(
                sessionId = sessionId,
                displayText = text.ifBlank { if (pending.isNotEmpty()) "请查看附件" else "" },
                message = buildOutboundMessage(
                    text.ifBlank { if (pending.isNotEmpty()) "请查看附件" else "" },
                    _ui.value.pendingQuote,
                ),
                descriptors = pending.mapNotNull { it.descriptor },
                media = pending.mapNotNull { item -> item.descriptor?.let { ChatMedia(it, item.uri) } },
                quote = _ui.value.pendingQuote,
            )
            return
        }
        if (runtimeCommand != null) {
            sendRuntimeCommand(text, runtimeCommand)
            return
        }
        val pendingQuote = _ui.value.pendingQuote
        val baseMessage = text.ifBlank {
            when {
                pending.isNotEmpty() -> "请查看附件"
                pendingQuote != null -> "" // quote block alone is enough for the model
                else -> ""
            }
        }
        val message = buildOutboundMessage(baseMessage, pendingQuote)
        val descriptors = pending.mapNotNull { it.descriptor }
        val media = pending.mapNotNull { item -> item.descriptor?.let { ChatMedia(it, item.uri) } }
        enqueueOutboundMessage(
            sessionId = sessionId,
            displayText = text,
            message = message,
            descriptors = descriptors,
            media = media,
            quote = pendingQuote,
        )
    }

    fun saveStandaloneSettings(apiBase: String, apiKey: String, model: String) {
        // New credentials make the attempt in flight obsolete; releasing it here keeps
        // 「正在回复」 from outliving a request the user is no longer waiting for.
        stopStandalone(notice = null)
        updateSettings {
            it.copy(
                connectionMode = "standalone",
                standaloneApiBase = apiBase,
                standaloneApiKey = apiKey,
                standaloneModel = model,
            )
        }
        checkStandalone()
    }

    private fun invalidateStandaloneRequests() {
        standaloneStopEpoch++
        standaloneRequestGeneration++
        standaloneRender++
        container.standalone.cancel()
    }

    private fun stopStandalone(notice: String? = "已停止") {
        invalidateStandaloneRequests()
        _ui.update { it.copy(isResponding = false, standaloneNotice = notice) }
    }

    fun useRuntimeConnection() {
        updateSettings { it.copy(connectionMode = "runtime") }
    }

    fun useStandaloneConnection() {
        updateSettings { it.copy(connectionMode = "standalone") }
    }

    fun compactStandalone() {
        if (!isStandaloneConnection()) return
        if (_ui.value.isResponding || standaloneWrites != 0) {
            _ui.update { it.copy(standaloneNotice = "请在回复结束后压缩") }
            return
        }
        val settings = standaloneSettings()
        val render = ++standaloneRender
        viewModelScope.launch {
            try {
                val compacted = container.standaloneStore.update(settings.sessionId) {
                    compactStandaloneSession(it, keepRecentTokens = 800)
                }
                if (render != standaloneRender || !isStandaloneRequestCurrent(settings)) return@launch
                if (compacted != null) renderStandaloneSession(compacted, render)
                if (render != standaloneRender || !isStandaloneRequestCurrent(settings)) return@launch
                _ui.update { it.copy(standaloneNotice = if (compacted == null) "还没有足够的旧消息可以压缩" else "已压缩更早的对话，最近几条还在") }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (render == standaloneRender) standaloneStorageError()
            }
        }
    }

    private fun checkStandalone() {
        val settings = standaloneSettings()
        // The probe shares the client's active call, so a stop cancels it too.
        // Capture the generation: a cancelled probe must not report a failure.
        val generation = standaloneRequestGeneration
        viewModelScope.launch {
            val probe = standaloneRequests.withLock {
                if (generation != standaloneRequestGeneration || !isStandaloneRequestCurrent(settings)) return@launch
                withContext(Dispatchers.IO) { container.standalone.check(settings) }
            }
            probe.onSuccess { resolvedModel ->
                if (generation != standaloneRequestGeneration) return@onSuccess
                if (!isStandaloneRequestCurrent(settings)) return@onSuccess
                if (settings.model.isBlank() && resolvedModel.isNotBlank()) {
                    updateSettings { current ->
                        if (
                            current.connectionMode == "standalone" &&
                            current.standaloneApiBase == settings.apiBase &&
                            current.standaloneApiKey == settings.apiKey &&
                            current.standaloneModel.isBlank()
                        ) {
                            current.copy(standaloneModel = resolvedModel)
                        } else {
                            current
                        }
                    }
                }
                if (generation != standaloneRequestGeneration) return@onSuccess
                if (!isStandaloneRequestCurrent(settings)) return@onSuccess
                _ui.update { it.copy(standaloneNotice = "模型已连通", healthOk = true) }
            }.onFailure { error ->
                if (generation != standaloneRequestGeneration) return@onFailure
                if (!isStandaloneRequestCurrent(settings)) return@onFailure
                _ui.update { it.copy(standaloneNotice = error.message ?: "模型没有连通", healthOk = false) }
            }
        }
    }

    private fun sendStandalone() {
        val text = _ui.value.composer.trim()
        if (text.isEmpty()) return
        val settings = standaloneSettings()
        if (settings.apiBase.isBlank() || settings.apiKey.isBlank()) {
            _ui.update { it.copy(standaloneNotice = "先在设置里填写模型 Key 和 URL") }
            return
        }
        val sessionId = settings.sessionId
        val turnId = UUID.randomUUID().toString()
        val searchQuery = text.removePrefix("/search").trim().takeIf { text.startsWith("/search") && it.isNotBlank() }
        val userBubble = ChatBubble(
            id = "su-$turnId",
            role = "user",
            content = text,
            createdAt = nowIsoTimestamp(),
        )
        pushBubble(userBubble)
        _ui.update { it.copy(composer = "", isResponding = true, standaloneNotice = if (searchQuery != null) "正在搜索" else "正在回复") }
        val generation = ++standaloneRequestGeneration
        val epoch = standaloneStopEpoch
        standaloneRender++
        standaloneWrites++
        viewModelScope.launch {
            val store = container.standaloneStore
            fun stopped() = epoch != standaloneStopEpoch || !isStandaloneSessionCurrent(sessionId)
            var persisted = false
            try {
                try {
                    store.addUser(sessionId, turnId, text)
                    persisted = true
                } finally {
                    standaloneWrites--
                }
                // The network client has one cancellable call. Queue replies, but
                // allow later user turns to reach disk while the first call waits.
                standaloneRequests.withLock {
                    if (stopped() || !isStandaloneRequestCurrent(settings)) return@launch
                    val history = store.load(sessionId)
                    val prior = withContext(Dispatchers.Default) {
                        val index = history.messages.indexOfFirst { it.turnId == turnId }
                        if (index < 0) null else history.copy(messages = history.messages.take(index))
                    } ?: return@launch
                    if (stopped()) return@launch
                    val search = searchQuery?.let { query ->
                        withContext(Dispatchers.IO) {
                            container.standalone.search(query).getOrElse { "这次没有拿到外部结果：${it.message ?: "搜索失败"}" }
                        }
                    }
                    if (stopped() || !isStandaloneRequestCurrent(settings)) return@launch
                    val result = withContext(Dispatchers.IO) {
                        val question = if (search != null) "请结合这次搜索结果回答：\n$search\n\n用户问题：$text" else text
                        container.standalone.complete(settings, buildStandaloneMessages(prior, question))
                    }
                    if (stopped()) return@launch
                    val saved = if (result.isSuccess || search != null) {
                        store.addReply(sessionId, turnId, search, result.getOrNull(), ::stopped)
                    } else store.load(sessionId)
                    if (saved != null && !stopped() && standaloneWrites == 0) {
                        renderStandaloneSession(saved, ++standaloneRender)
                    }
                    if (!stopped() && generation == standaloneRequestGeneration) {
                        val notice = when {
                            result.isFailure -> result.exceptionOrNull()?.message ?: "模型请求失败，已有消息还在"
                            saved != null && saved.summary != history.summary -> "上下文已自动压缩"
                            else -> null
                        }
                        _ui.update { it.copy(standaloneNotice = notice) }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (isStandaloneRequestCurrent(settings)) {
                    if (!persisted) _ui.update { state ->
                        state.copy(
                            composer = listOf(text, state.composer).filter(String::isNotEmpty).joinToString("\n"),
                            bubbles = state.bubbles.filterNot { it.id == userBubble.id },
                        )
                    }
                    standaloneStorageError()
                }
            } finally {
                if (generation == standaloneRequestGeneration) _ui.update { it.copy(isResponding = false) }
            }
        }
    }

    private fun standaloneStorageError() {
        _ui.update { it.copy(historyLoading = false, standaloneNotice = "会话读写失败，原文件已保留，请检查存储空间") }
    }

    private fun showStandaloneSession() {
        if (!isStandaloneConnection()) return
        val settings = standaloneSettings()
        val render = ++standaloneRender
        viewModelScope.launch {
            try {
                renderStandaloneSession(container.standaloneStore.load(settings.sessionId), render)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (render == standaloneRender && isStandaloneRequestCurrent(settings)) standaloneStorageError()
            }
        }
    }

    private suspend fun renderStandaloneSession(loaded: StandaloneSession, render: Int) {
        val (bubbles, tokens) = withContext(Dispatchers.Default) {
            loaded.messages.mapIndexed { index, message ->
                ChatBubble(
                    id = "standalone-$index-${message.content.hashCode()}",
                    role = if (message.kind == "search") "search" else message.role,
                    content = message.content,
                )
            } to standaloneContextTokens(loaded)
        }
        if (render != standaloneRender || !isStandaloneSessionCurrent(loaded.id)) return
        _ui.update { it.copy(bubbles = bubbles, standaloneTokens = tokens, historyLoading = false) }
    }

    private fun standaloneSettings(): StandaloneSettings {
        val settings = container.settingsRepository.snapshot()
        return StandaloneSettings(
            apiBase = settings.standaloneApiBase,
            apiKey = settings.standaloneApiKey,
            model = settings.standaloneModel,
            sessionId = settings.standaloneSessionId,
        )
    }

    private fun enqueueOutboundMessage(
        sessionId: String,
        displayText: String,
        message: String,
        descriptors: List<MediaAttachment>,
        media: List<ChatMedia>,
        quote: MessageQuote? = null,
        showUserBubble: Boolean = true,
        clearComposer: Boolean = true,
    ) {
        val wasRunning = isCurrentSessionRunActive()
        val outboundId = queueItemId()
        val preview = displayText.ifBlank {
            when {
                descriptors.isNotEmpty() -> "请查看附件"
                quote != null -> "引用消息"
                else -> message
            }
        }.take(120)
        val item = OutboundQueueItem(
            id = outboundId,
            sessionId = sessionId,
            preview = preview,
            message = message,
            attachments = descriptors,
            status = OutboundQueueStatus.Persisting,
        )
        outboundChatQueue.add(item)
        if (!wasRunning) {
            currentTurnId = "turn-${System.currentTimeMillis()}"
            turnSendBaseline = confirmedTurnBaseline()
            turnUserOrdinal = null
            toolStepIndex.clear()
            resetAssistantStream()
        }
        if (showUserBubble) {
            pushBubble(
                ChatBubble(
                    id = outboundId,
                    role = "user",
                    content = displayText.ifBlank { if (descriptors.isNotEmpty()) "请查看附件" else message },
                    createdAt = java.time.Instant.ofEpochMilli(item.createdAt).toString(),
                    attachments = media,
                    quote = quote,
                    outboundId = outboundId,
                    outboundStatus = item.status,
                ),
            )
            // The new turn gets its own status box now. Without it the status of
            // this turn paints into the previous turn's fold.
            if (!wasRunning) openTurnStatusBox()
        }
        _ui.update {
            it.copy(
                composer = if (clearComposer) "" else it.composer,
                pendingMedia = if (clearComposer) emptyList() else it.pendingMedia,
                pendingQuote = if (clearComposer) null else it.pendingQuote,
                isResponding = true,
                liveSummary = null,
                processNotice = null,
                outboundQueue = outboundChatQueue.items(sessionId),
                activityLine = if (wasRunning) {
                    "消息已排队 · 当前队列 ${outboundChatQueue.items(sessionId).count { item -> item.status == OutboundQueueStatus.Sending || item.status == OutboundQueueStatus.Queued || item.status == OutboundQueueStatus.Persisting }} 条"
                } else {
                    it.activityLine
                },
                progressSteps = listOf(ChatProgressStep("phase-thinking", "Thinking through the request", ProgressStatus.Active)),
            )
        }
        persistOutbound(item)
    }

    private fun dispatchPendingSessions() {
        outboundChatQueue.sessionIds().forEach(::dispatchNextOutbound)
    }

    private fun luckyWireAction(action: LuckyAction): String = when (action) {
        LuckyAction.On -> "on"
        LuckyAction.Off -> "off"
        LuckyAction.Status -> "status"
        LuckyAction.Cancel -> "cancel"
        LuckyAction.Unknown -> ""
    }

    private fun applyLuckyStatus(message: String) {
        val count = Regex("(\\d+)\\s*段").find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val attachments = Regex("附件\\s*(\\d+)").find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val active = when {
            message.contains("未开启") || message.contains("没有正在") || message.contains("已取消") || message.contains("没有收集到") || message.contains("已提交") -> false
            message.contains("已开启") || message.contains("正在收集") || message.contains("已经在收集") || message.contains("已收集") -> true
            else -> _ui.value.luckyActive
        }
        _ui.update {
            it.copy(
                luckyActive = active,
                luckySegments = if (active) count ?: it.luckySegments else 0,
                luckyAttachments = if (active) attachments ?: it.luckyAttachments else 0,
                activityLine = message,
            )
        }
    }

    private fun sendLuckySegment(
        sessionId: String,
        displayText: String,
        message: String,
        descriptors: List<MediaAttachment>,
        media: List<ChatMedia>,
        quote: MessageQuote?,
    ) {
        val id = "lucky-${System.currentTimeMillis()}-${UUID.randomUUID()}"
        val segment = LuckyPendingSegment(
            id = id,
            sessionId = sessionId,
            owner = sessionDraftStorageKey(_ui.value.settings),
            preview = displayText.ifBlank { "附件" }.take(80),
            message = message,
            attachments = descriptors,
        )
        luckyPending[id] = segment
        pushBubble(
            ChatBubble(
                id = "u-$id",
                role = "user",
                content = displayText,
                createdAt = nowIsoTimestamp(),
                attachments = media,
                quote = quote,
            ),
        )
        _ui.update {
            it.copy(
                composer = "",
                pendingMedia = emptyList(),
                pendingQuote = null,
                luckyPending = visibleLuckyPending(),
                activityLine = "正在送进 Lucky 收集",
            )
        }
        deliverLuckySegment(segment)
    }

    private fun deliverLuckySegment(segment: LuckyPendingSegment) {
        val origin = _ui.value
        fun current() = composerConnectionCurrent(origin) && segment.belongsTo(origin.settings) && luckyPending[segment.id] === segment
        if (!current()) return
        val handle = container.wsClient.sendChat(
            segment.message,
            attachments = segment.attachments,
            sessionId = segment.sessionId,
            trackLease = false,
            requestId = segment.id,
            origin = origin.settings,
        )
        if (handle != null) {
            inboundEventGate.reopenRun(handle.sessionId, handle.requestId, handle.cursorKey)
            return
        }
        viewModelScope.launch {
            if (!current()) return@launch
            val connected = container.wsClient.awaitConnected(segment.sessionId)
            if (!current()) {
                if (luckyPending[segment.id] === segment) markLuckySegmentFailed(segment.id, "会话已切换，请核对后重试")
                return@launch
            }
            if (!connected) {
                markLuckySegmentFailed(segment.id, container.wsClient.lastError.value ?: "连接超时，没有送进收集，点重试")
                return@launch
            }
            val retry = container.wsClient.sendChat(
                segment.message,
                attachments = segment.attachments,
                sessionId = segment.sessionId,
                trackLease = false,
                requestId = segment.id,
                origin = origin.settings,
            )
            if (retry == null) markLuckySegmentFailed(segment.id, "没有送进收集，点重试")
            else inboundEventGate.reopenRun(retry.sessionId, retry.requestId, retry.cursorKey)
        }
    }

    private fun acknowledgeLuckySegment(id: String) {
        if (luckyPending.remove(id) == null) return
        publishLuckyPending()
    }

    private fun markLuckySegmentFailed(id: String, error: String) {
        val current = luckyPending[id] ?: return
        luckyPending[id] = current.copy(error = error)
        if (current.belongsTo(_ui.value.settings)) publishLuckyPending(error)
    }

    private fun publishLuckyPending(activity: String? = null) {
        val visible = visibleLuckyPending()
        _ui.update { state ->
            state.copy(
                luckyPending = visible,
                activityLine = activity ?: state.activityLine,
            )
        }
    }

    private fun visibleLuckyPending(
        settings: ClientSettings = _ui.value.settings,
        target: String = settings.sessionId,
    ): List<LuckyPendingSegment> {
        if (luckyPending.isEmpty()) return emptyList()
        val owner = sessionDraftStorageKey(settings)
        return luckyPending.values.filter { it.sessionId == target && it.owner == owner }
    }

    fun retryLuckySegment(id: String) {
        val segment = luckyPending[id] ?: return
        val origin = _ui.value
        if (segment.error == null || !composerConnectionCurrent(origin) || !segment.belongsTo(origin.settings)) return
        container.wsClient.connect(segment.sessionId, force = true)
        luckyPending[id] = segment.copy(error = null)
        publishLuckyPending("正在重新送进 Lucky 收集")
        deliverLuckySegment(luckyPending[id] ?: return)
    }

    private fun handleLuckyCommand(rawText: String, command: LuckyCommand) {
        val now = System.currentTimeMillis()
        val sessionId = currentSessionId()
        val previousLuckyActive = _ui.value.luckyActive
        pushBubble(ChatBubble(id = "u-$now", role = "user", content = rawText, createdAt = nowIsoTimestamp()))
        _ui.update { it.copy(composer = "", pendingMedia = emptyList(), pendingQuote = null) }
        val action = luckyWireAction(command.action)
        if (action == "off" && visibleLuckyPending().isNotEmpty()) {
            visibleLuckyPending().filter { it.error != null }.forEach { deliverLuckySegment(it.copy(error = null)) }
            val notice = "还有 ${visibleLuckyPending().size} 段没进收集，确认后再提交"
            pushBubble(ChatBubble(id = "lucky-wait-$now", role = "assistant", content = notice, createdAt = nowIsoTimestamp()))
            _ui.update { it.copy(activityLine = notice, luckyPending = visibleLuckyPending()) }
            return
        }
        if (action == "cancel") {
            luckyPending.entries.removeIf { it.value.belongsTo(_ui.value.settings, sessionId) }
        }
        when (action) {
            "on" -> _ui.update { it.copy(luckyActive = true, activityLine = "Lucky 已开启，接下来的消息会先收集") }
            "cancel" -> _ui.update { it.copy(luckyActive = false, luckySegments = 0, luckyAttachments = 0, luckyPending = emptyList()) }
        }
        if (action.isEmpty()) {
            val notice = "用法：/lucky on | /lucky off | /lucky status | /lucky cancel"
            pushBubble(ChatBubble(id = "lucky-$now", role = "assistant", content = notice, createdAt = nowIsoTimestamp()))
            _ui.update { it.copy(activityLine = notice) }
            return
        }
        if (!container.wsClient.sendLucky(sessionId, action)) {
            viewModelScope.launch {
                if (!container.wsClient.awaitConnected(sessionId) || !container.wsClient.sendLucky(sessionId, action)) {
                    val notice = "Lucky 命令没有发出，请检查连接"
                    if (currentSessionId() == sessionId) {
                        pushBubble(ChatBubble(id = "lucky-err-$now", role = "assistant", content = notice, createdAt = nowIsoTimestamp()))
                        // The local "on" state is optimistic. If neither the
                        // immediate send nor the reconnect retry accepts it,
                        // ordinary messages must not be trapped in a collector
                        // that the runtime never received.
                        _ui.update {
                            it.copy(
                                luckyActive = if (action == "on") previousLuckyActive else it.luckyActive,
                                activityLine = notice,
                            )
                        }
                    }
                }
            }
        }
    }

    private data class ParsedRuntimeCommand(val name: String, val args: String)

    private fun parseRuntimeCommand(text: String): ParsedRuntimeCommand? {
        val input = text.trim()
        if (!input.startsWith("/") || input.startsWith("//")) return null
        val commandText = input.drop(1)
        val separator = commandText.indexOfFirst(Char::isWhitespace)
        val name = if (separator < 0) commandText else commandText.substring(0, separator)
        if (!name.matches(Regex("[A-Za-z][A-Za-z0-9_-]*"))) return null
        val args = if (separator < 0) "" else commandText.substring(separator).trim()
        return ParsedRuntimeCommand(name, args)
    }

    private fun sendRuntimeCommand(rawText: String, command: ParsedRuntimeCommand) {
        if (isCurrentSessionRunActive()) {
            _ui.update { it.copy(activityLine = "正在回复。等这一轮结束，或发送 /stop。") }
            return
        }
        if (_ui.value.commandExecuting) return
        val startedAt = System.currentTimeMillis()
        resetAssistantStream()
        pushBubble(ChatBubble(id = "u-$startedAt", role = "user", content = rawText, createdAt = nowIsoTimestamp()))
        _ui.update {
            it.copy(
                composer = "",
                isResponding = false,
                commandExecuting = true,
                commandExecution = null,
                commandsError = null,
                activityLine = "正在执行 /${command.name}",
                progressSteps = emptyList(),
            )
        }

        runtimeCommandJob = viewModelScope.launch {
            val catalogResult = container.api.listCommands()
            val commands = catalogResult.getOrNull()
            if (commands == null) {
                val error = catalogResult.exceptionOrNull()?.message ?: "无法读取 Runtime 命令列表"
                finishRuntimeCommand(
                    command = command.name,
                    output = "无法读取 Runtime 命令列表：$error",
                    success = false,
                    error = error,
                )
                return@launch
            }
            _ui.update { it.copy(commands = commands, commandsError = null) }

            val runtimeCommand = commands.firstOrNull { it.name == command.name }
            if (runtimeCommand == null) {
                finishRuntimeCommand(
                    command = command.name,
                    output = "未找到 Runtime 命令 /${command.name}。请检查命令名或当前服务支持的命令。",
                    success = false,
                )
                return@launch
            }

            val result = container.api.runCommand(runtimeCommand.name, command.args, _ui.value.settings.sessionId)
            val execution = result.getOrNull()
            if (execution == null) {
                val error = result.exceptionOrNull()?.message ?: "命令执行失败"
                finishRuntimeCommand(
                    command = runtimeCommand.name,
                    output = "执行 /${runtimeCommand.name} 失败：$error",
                    success = false,
                    error = error,
                )
                return@launch
            }

            val success = execution.ok
            val status = if (success) "执行完成" else "执行失败"
            finishRuntimeCommand(
                command = runtimeCommand.name,
                output = buildString {
                    append("/${runtimeCommand.name} · $status")
                    if (execution.output.isNotBlank()) append("\n\n${execution.output}")
                },
                success = success,
                execution = execution,
            )
            if (success) refreshAfterCommand(runtimeCommand.name)
        }
    }

    private fun finishRuntimeCommand(
        command: String,
        output: String,
        success: Boolean,
        error: String? = null,
        execution: CommandExecution? = null,
    ) {
        // A command that outlives the computer connection must not append its
        // result to the standalone transcript the user is reading now.
        if (isStandaloneConnection()) return
        val now = System.currentTimeMillis()
        pushBubble(ChatBubble(id = "runtime-command-$now", role = "assistant", content = output, createdAt = nowIsoTimestamp()))
        _ui.update {
            it.copy(
                isResponding = false,
                commandExecuting = false,
                commandExecution = execution,
                commandsError = error,
                activityLine = if (success) "已完成 /$command" else "/$command 失败。重试这一条。",
                progressSteps = emptyList(),
            )
        }
    }

    private fun refreshAfterCommand(command: String) {
        when (command) {
            "remember", "remember_long", "memdecay", "promote" -> refreshMemory()
            "rename" -> refreshSessions()
        }
    }

    private fun applyRunCancellation(event: WsEvent) {
        val sessionId = event.sessionId
        // Never fall back to an unrelated foreground or the first in-flight row.
        val run = activeRuns[sessionId]?.values?.singleOrNull { it.handle.matchesCancellation(event) } ?: return
        val requestId = run.handle.requestId
        val foreground = foregroundRequestIds[sessionId] == requestId
        if (!completeRun(sessionId, requestId)) return
        inboundEventGate.markCancelled(sessionId, requestId)
        settleOpenUiActions(sessionId, requestId, failed = true)
        val item = outboundChatQueue.findByRequestOrId(sessionId, requestId)
        if (item != null) {
            stoppedDuringRestore?.add(item.id)
            outboundChatQueue.remove(item.id)?.let(::removePersistedOutbound)
            publishOutboundQueue(sessionId)
        }
        if (foreground && sessionId == currentSessionId()) {
            finishAssistant(null)
            _ui.update {
                it.copy(
                    activityLine = "已取消。可以重新发送这一条。",
                    isResponding = false,
                    liveSummary = null,
                    processNotice = "已取消",
                    progressSteps = it.progressSteps.map { step ->
                        if (step.status == ProgressStatus.Active) step.copy(label = "已取消", status = ProgressStatus.Complete) else step
                    },
                )
            }
            prepareNextForeground(sessionId)
        }
        if (item != null) dispatchNextOutbound(sessionId)
    }

    fun cancelRun() {
        val sessionId = currentSessionId()
        val runs = activeRuns[sessionId]
        if (runs.isNullOrEmpty()) {
            // No server target. Stop at most one local unsent item, including
            // a pending disk write. Leave unrelated queued and failed rows intact.
            val local = outboundChatQueue.items(sessionId).firstOrNull {
                it.status == OutboundQueueStatus.Persisting || it.status == OutboundQueueStatus.Queued
            }
            if (local == null) {
                _ui.update { it.copy(activityLine = "没有可定位的回复，未发送取消请求") }
                return
            }
            stoppedDuringRestore?.add(local.id)
            outboundChatQueue.remove(local.id)?.let(::removePersistedOutbound)
            publishOutboundQueue(sessionId)
            _ui.update { state ->
                val pending = state.outboundQueue.any { it.status != OutboundQueueStatus.Failed }
                state.copy(
                    activityLine = "已取消本地待发消息",
                    isResponding = pending,
                    progressSteps = if (pending) state.progressSteps else emptyList(),
                )
            }
            dispatchNextOutbound(sessionId)
            return
        }
        val run = foregroundRequestIds[sessionId]?.let { runs[it] } ?: runs.values.singleOrNull()
        val sent = run != null && container.wsClient.cancel(run.handle)
        // A successful WebSocket write is not a cancellation acknowledgement.
        _ui.update {
            it.copy(activityLine = if (sent) "正在等待服务端确认取消" else "取消未送达，请在连接恢复后重试")
        }
    }

    private var memoryRequest = 0L
    private var graphRequestId = 0L
    private var traceRequest = 0L
    private var trajectoryRequest = 0L
    private var dashboardRequest = 0L
    private var backgroundDetailRequest = 0L

    fun refreshMemory() {
        val start = _ui.value
        val request = ++memoryRequest
        val graphId = ++graphRequestId
        viewModelScope.launch {
            _ui.update { it.copy(memoryLoading = true, memoryError = null) }
            val q = _ui.value.memoryQuery
            val includeIsolated = _ui.value.memoryGraphIsolated
            val (stats, recall, graph) = coroutineScope {
                val statsRequest = async { container.api.memoryStats() }
                val recallRequest = async { container.api.recallMemory(q) }
                val graphRequest = async { container.api.memoryGraph(includeIsolated = includeIsolated) }
                Triple(statsRequest.await(), recallRequest.await(), graphRequest.await())
            }
            if (request != memoryRequest || !taskConnectionMatches(start)) return@launch
            val latestGraph = graph.getOrNull()?.takeIf { graphId == graphRequestId }
            _ui.update {
                it.copy(
                    memoryLoading = if (graphId == graphRequestId) false else it.memoryLoading,
                    memoryStats = stats.getOrNull() ?: it.memoryStats,
                    memoryEntries = recall.getOrNull() ?: it.memoryEntries,
                    memoryGraphNodes = latestGraph?.nodes ?: it.memoryGraphNodes,
                    memoryGraphEdges = latestGraph?.edges ?: it.memoryGraphEdges,
                    memoryGraphSummary = latestGraph?.let { g ->
                        "nodes=${g.nodes.size} edges=${g.edges.size} isolated=${g.isolatedCount ?: 0} notes=${g.totalNotes ?: "?"} unresolved=${g.unresolved ?: 0}" +
                            if (g.truncated == true) " truncated" else ""
                    } ?: it.memoryGraphSummary,
                    memoryError = recall.exceptionOrNull()?.message
                        ?: (if (graphId == graphRequestId) graph.exceptionOrNull()?.message else it.memoryError)
                        ?: stats.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun updateMemoryTraceQuery(value: String) { _ui.update { it.copy(memoryTraceQuery = value) } }

    fun setMemoryTraceDepth(value: Int) { _ui.update { it.copy(memoryTraceDepth = value.coerceIn(1, 3)) } }

    fun setMemoryGraphIsolated(value: Boolean) {
        val start = _ui.value
        val graphId = ++graphRequestId
        _ui.update { it.copy(memoryGraphIsolated = value, memoryLoading = true, memoryError = null) }
        viewModelScope.launch {
            val graph = container.api.memoryGraph(includeIsolated = value)
            if (graphId != graphRequestId || !taskConnectionMatches(start)) return@launch
            _ui.update { current ->
                val result = graph.getOrNull()
                current.copy(
                    memoryLoading = false,
                    memoryGraphNodes = result?.nodes ?: current.memoryGraphNodes,
                    memoryGraphEdges = result?.edges ?: current.memoryGraphEdges,
                    memoryGraphSummary = result?.let { "nodes=${it.nodes.size} edges=${it.edges.size} isolated=${it.isolatedCount ?: 0} notes=${it.totalNotes ?: "?"} unresolved=${it.unresolved ?: 0}" + if (it.truncated == true) " truncated" else "" },
                    memoryError = graph.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun runMemoryTrace(query: String = _ui.value.memoryTraceQuery) {
        val q = query.trim()
        if (q.isEmpty()) return
        val start = _ui.value
        val request = ++traceRequest
        val depth = start.memoryTraceDepth
        _ui.update { it.copy(memoryTraceQuery = q, memoryTraceLoading = true, memoryTraceError = null) }
        viewModelScope.launch {
            val result = container.api.memoryRecallTrace(q, depth)
            if (request != traceRequest || !taskConnectionMatches(start)) return@launch
            _ui.update { it.copy(memoryTraceLoading = false, memoryTrace = result.getOrNull() ?: it.memoryTrace, memoryTraceError = result.exceptionOrNull()?.message) }
        }
    }

    fun selectMemoryTrace(trace: MemorySearchTrace?) {
        traceRequest++
        _ui.update { it.copy(memoryTrace = trace, memoryTraceLoading = false, memoryTraceError = null) }
    }


    fun updateTrajectoryQuery(value: String) {
        _ui.update { it.copy(trajectoryQuery = value) }
    }

    fun setTrajectoryFilter(filter: TrajectoryFilter) {
        _ui.update { it.copy(trajectoryFilter = filter) }
    }

    fun updateTaskQuery(value: String) {
        _ui.update { it.copy(taskQuery = value) }
    }

    fun setTaskFilter(filter: TaskFilter) {
        _ui.update { it.copy(taskFilter = filter) }
    }

    fun refreshTasks() {
        viewModelScope.launch { refreshTasksNow() }
    }

    private var taskListRequest = 0L
    private var completeTerminalTaskVisit: Long? = null

    private suspend fun refreshTasksNow(forSelection: Boolean = false) {
        val start = _ui.value
        // A cold deep link needs the legacy list before falling back to the Unified record endpoint.
        if (!forSelection && start.awaitingTaskListForSelection()) return
        val request = ++taskListRequest
        _ui.update { it.copy(tasksLoading = true, tasksError = null) }
        val (unified, legacy) = coroutineScope {
            val unifiedRequest = async { container.api.listTaskRecords(connection = start.settings) }
            val legacyRequest = async { container.api.listLegacyTasks(connection = start.settings) }
            unifiedRequest.await() to legacyRequest.await()
        }
        if (taskListRequest != request || !taskConnectionMatches(start)) return
        val unifiedRecords = unified.getOrNull().orEmpty()
        val unifiedIds = unifiedRecords.mapTo(mutableSetOf()) { it.id }
        val unifiedSummaries = unifiedRecords.map { it.toTaskSummary() }
        val legacySummaries = legacy.getOrNull()
            .orEmpty()
            .filterNot { it.id in unifiedIds }
            .map { it.toTaskNode().summary }
        val merged = addChildCounts((unifiedSummaries + legacySummaries)
            .sortedByDescending { it.lastActivityAt.orEmpty() })
        noteTaskProgress(merged)
        val errors = listOfNotNull(
            unified.exceptionOrNull()?.message?.let { "tasks: $it" },
            legacy.exceptionOrNull()?.message?.let { "legacy: $it" },
        )
        val hasData = unified.isSuccess || legacy.isSuccess
        val selectedId = _ui.value.selectedTaskId
        val nextTasks = if (hasData) merged else _ui.value.tasks
        val nextError = errors.takeIf { messages -> messages.isNotEmpty() }?.joinToString(" · ")
        // The 3s list poll already sees in-flight tasks. Do not also start a 5s
        // detail worker for each of them from this beat.
        if (!samePolledList(_ui.value.tasks, nextTasks, _ui.value.tasksLoading, false, _ui.value.tasksError, nextError)) {
            _ui.update {
                it.copy(
                    tasksLoading = false,
                    tasks = nextTasks,
                    tasksError = nextError,
                )
            }
        } else if (_ui.value.tasksLoading) {
            _ui.update { it.copy(tasksLoading = false) }
        }
        if (selectedId != null && merged.any { it.id == selectedId } &&
            !_ui.value.taskDetailLoading && _ui.value.taskRequest == start.taskRequest &&
            _ui.value.taskVisit == start.taskVisit
        ) {
            loadTaskDetailNow(selectedId)
        }
    }

    private fun addChildCounts(tasks: List<TaskSummary>): List<TaskSummary> {
        val counts = tasks.mapNotNull { it.parentId?.takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
        return tasks.map { task ->
            task.copy(childCount = maxOf(task.childCount, counts[task.id] ?: 0))
        }
    }

    private fun ensureRuntimeWatch() {
        if (!appInForeground || isStandaloneConnection()) return
        when (_ui.value.destination) {
            AppDestination.Tasks -> startTaskPolling()
            AppDestination.Background -> startBackgroundPolling()
            AppDestination.Cron -> startCronPolling()
            else -> Unit
        }
        startHostResourceWatch()
    }

    /** Sidebar host readings. Tens of seconds, not a live graph. */
    private fun startHostResourceWatch() {
        if (!appInForeground || isStandaloneConnection()) return
        if (hostResourceJob?.isActive == true) return
        hostResourceJob = viewModelScope.launch {
            while (isActive && appInForeground && !isStandaloneConnection()) {
                val lines = readHostResources().lines
                _ui.update { state ->
                    if (state.hostResourceLines == lines) state else state.copy(hostResourceLines = lines)
                }
                delay(HOST_RESOURCE_INTERVAL_MS)
            }
        }
    }

    private fun stopHostResourceWatch() {
        hostResourceJob?.cancel()
        hostResourceJob = null
    }

    private fun stopRuntimeWatch() {
        stopTaskPolling()
        stopBackgroundPolling()
        stopCronPolling()
        val settings = container.settingsRepository.snapshot()
        if (settings.notifyOnCron && settings.connectionMode == "runtime") {
            CronWatchWork.enqueue(container.appContext, _ui.value.cronJobs)
        }
    }

    private fun startTaskPolling() {
        if (taskPollingJob?.isActive == true) return
        taskPollingJob = viewModelScope.launch {
            _ui.update { it.copy(taskPolling = true) }
            while (isActive && appInForeground && _ui.value.destination == AppDestination.Tasks) {
                refreshTasksNow()
                delay(TASK_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopTaskPolling() {
        taskPollingJob?.cancel()
        taskPollingJob = null
        _ui.update { it.copy(taskPolling = false) }
    }

    internal fun taskConnectionMatches(start: AppUiState) =
        start.taskConnection == _ui.value.taskConnection &&
            start.settings.sameTaskConnection(container.settingsRepository.snapshot())

    fun taskTrialEnabled(): Boolean = BuildConfig.FLUTTER_TASK_DETAIL &&
        container.appContext.getSharedPreferences("m1_flutter", 0).getBoolean("enabled", false)

    fun setTaskTrialEnabled(enabled: Boolean) {
        if (!BuildConfig.FLUTTER_TASK_DETAIL) return
        container.appContext.getSharedPreferences("m1_flutter", 0).edit().putBoolean("enabled", enabled).apply()
        if (!enabled) fallbackTaskTrial(_ui.value.taskVisit)
    }

    fun fallbackTaskTrial(visit: Long) {
        _ui.update { if (it.taskVisit == visit) it.copy(taskTrialAllowed = false, taskTrialSnapshot = null) else it }
    }

    internal fun handleTaskTrialAction(start: AppUiState, name: String, path: String) {
        val state = _ui.value
        if (state.destination != AppDestination.Tasks || state.taskVisit != start.taskVisit ||
            state.taskTrialSnapshot == null || state.taskTrialSnapshot != start.taskTrialSnapshot ||
            !taskConnectionMatches(start) || state.settings.sessionId != start.settings.sessionId
        ) return
        val detail = state.selectedTask ?: return
        val root = detail.root
        if (root.summary.id != state.selectedTaskId) return
        when (name) {
            "taskResult" -> {
                val node = if (path.isEmpty()) root else root.findDetailNode(path) ?: return
                openTaskSession(node.summary)
            }
            "taskCancel" -> if (path.isEmpty()) cancelTask(root.summary)
            "taskChat" -> if (detail.origin == TaskOrigin.Legacy && detail.events.isEmpty() && path.isEmpty()) {
                navigate(AppDestination.Chat)
            }
        }
    }

    fun selectTask(id: String, tryDetail: Boolean = taskTrialEnabled()) {
        if (id.isBlank()) return
        val trial = BuildConfig.FLUTTER_TASK_DETAIL && tryDetail
        _ui.update {
            it.withoutTask().copy(
                selectedTaskId = id,
                taskDetailLoading = true,
                taskTrialAllowed = trial,
            )
        }
        refreshSelectedTask()
    }

    fun refreshSelectedTask() {
        val id = _ui.value.selectedTaskId ?: return
        _ui.update { it.copy(taskDetailLoading = true, taskDetailError = null) }
        viewModelScope.launch { loadTaskDetailNow(id, populateList = true) }
    }

    fun clearSelectedTask() {
        _ui.update { it.withoutTask() }
    }

    private suspend fun loadTaskDetailNow(id: String, populateList: Boolean = false) {
        if (_ui.value.selectedTaskId != id) return
        _ui.update { it.copy(taskRequest = it.taskRequest + 1) }
        val start = _ui.value
        fun active() = taskConnectionMatches(start) && _ui.value.acceptsTaskResponse(start)
        if (!active()) return
        // Deep links may precede the first list poll.
        if (populateList && start.tasks.none { it.id == id }) refreshTasksNow(forSelection = true)
        if (!active()) return
        val summary = _ui.value.tasks.firstOrNull { it.id == id }
            ?: container.api.getTaskRecord(id, connection = start.settings).getOrNull()?.toTaskSummary()
        if (!active()) return
        if (summary == null || summary.id != id) {
            _ui.update { it.finishTaskLoad(start, null, "没找到这个任务。回到聊天后重试这一条。") }
            return
        }
        val loadedSummary = start.selectedTask?.root?.summary
        if (!populateList && start.taskDetailError == null && completeTerminalTaskVisit == start.taskVisit &&
            loadedSummary?.id == id && summary.status.isTerminalTaskStatus() &&
            loadedSummary.status.equals(summary.status, ignoreCase = true) &&
            (summary.completedAt == null || loadedSummary.completedAt == summary.completedAt)
        ) return

        var partial = false
        val detailResult = if (summary.origin == TaskOrigin.Legacy) {
            coroutineScope {
                val legacyRequest = async { container.api.getLegacyTask(id, connection = start.settings) }
                val messagesRequest = async { container.api.listAgentMessages(id, connection = start.settings) }
                val legacy = legacyRequest.await()
                val messages = messagesRequest.await()
                partial = messages.isFailure
                legacy.map {
                    TaskDetail(
                        root = it.toTaskNode(),
                        result = it.result,
                        messages = messages.getOrDefault(emptyList()),
                        origin = TaskOrigin.Legacy,
                    )
                }
            }
        } else {
            val tree = container.api.getTaskTree(id, connection = start.settings)
            if (tree.isFailure) {
                tree.map { node -> TaskDetail(root = node.toTaskNode(), origin = TaskOrigin.Unified) }
            } else {
                if (!active()) return
                coroutineScope {
                    val eventsRequest = async { container.api.getTaskEvents(id, connection = start.settings) }
                    val resultRequest = async { container.api.getTaskResult(id, connection = start.settings) }
                    val blackboardRequest = async { container.api.listBlackboard(id, connection = start.settings) }
                    val messagesRequest = async { container.api.listAgentMessages(id, connection = start.settings) }
                    val traceRequest = async { container.api.getTaskTrace(id, connection = start.settings) }
                    val events = eventsRequest.await()
                    val result = resultRequest.await()
                    val blackboard = blackboardRequest.await()
                    val messages = messagesRequest.await()
                    val trace = traceRequest.await()
                    partial = events.isFailure || result.isFailure || blackboard.isFailure || messages.isFailure ||
                        (trace.isFailure && trace.exceptionOrNull()?.message?.startsWith("task trace 404:") != true)
                    tree.map { node ->
                        TaskDetail(
                            root = node.toTaskNode(result.getOrNull()),
                            events = events.getOrDefault(emptyList()),
                            result = result.getOrNull(),
                            blackboard = blackboard.getOrDefault(emptyList()),
                            messages = messages.getOrDefault(emptyList()),
                            plannerTrace = trace.getOrNull(),
                            origin = TaskOrigin.Unified,
                        )
                    }
                }
            }
        }
        if (!active()) return
        val detail = detailResult.getOrNull()?.takeIf { it.root.summary.id == id }
        val error = if (detail == null) "任务详情读取失败，请刷新重试。" else null
        completeTerminalTaskVisit = start.taskVisit.takeIf { !partial && detail?.root?.summary?.status?.isTerminalTaskStatus() == true }
        _ui.update { it.finishTaskLoad(start, detail, error, eligible = true, partial = partial) }
    }

    /** Cancels the task behind the pinned chat card. Detail pages stay closed. */
    fun cancelWorkCard(taskId: String) {
        val task = _ui.value.tasks.firstOrNull { it.id == taskId }
        if (task == null) {
            _ui.update { it.copy(snackbarMessage = "列表里已经没有这条，没法从卡片取消。") }
            return
        }
        cancelTask(task, surface = CancelSurface.Card)
    }

    fun cancelTask(task: TaskSummary) {
        cancelTask(task, surface = CancelSurface.Detail)
    }

    private fun cancelTask(task: TaskSummary, surface: CancelSurface) {
        if (task.status.isTerminalTaskStatus()) return
        val start = _ui.value
        val detail = surface == CancelSurface.Detail
        if (detail && (start.selectedTaskId != task.id || start.taskDetailCancelling)) return
        if (detail) _ui.update { it.copy(taskDetailCancelling = true, taskDetailError = null) }
        fun stillSelected() = taskConnectionMatches(start) && _ui.value.taskVisit == start.taskVisit &&
            _ui.value.selectedTaskId == task.id
        viewModelScope.launch {
            try {
                val result = container.api.cancelTask(task.id, task.origin, connection = start.settings)
                if (!taskConnectionMatches(start)) return@launch
                if (result.isSuccess) {
                    refreshTasksNow()
                    if (!taskConnectionMatches(start)) return@launch
                    if (!detail) _ui.update { it.copy(snackbarMessage = "已取消") }
                } else if (!detail) {
                    _ui.update { it.copy(snackbarMessage = "没能取消。重试这一条。") }
                } else if (stillSelected()) {
                    _ui.update {
                        it.copy(taskDetailError = result.exceptionOrNull()?.message ?: "没能取消。重试这一条。")
                    }
                }
            } finally {
                if (detail && stillSelected()) _ui.update { it.copy(taskDetailCancelling = false) }
            }
        }
    }
    fun updateBackgroundQuery(value: String) {
        _ui.update { it.copy(backgroundQuery = value) }
    }

    fun setBackgroundFilter(filter: BackgroundFilter) {
        _ui.update { it.copy(backgroundFilter = filter) }
    }

    fun refreshBackground() {
        viewModelScope.launch { refreshBackgroundNow() }
    }

    fun refreshCron() {
        viewModelScope.launch { refreshCronNow() }
    }

    fun openCronExecutionFromNotification(taskId: String, executionId: String) {
        val task = taskId.trim()
        val execution = executionId.trim()
        if (task.isBlank() || execution.isBlank()) return
        _ui.update {
            it.copy(
                cronExecutionId = execution,
                cronExecution = null,
                cronExecutionLoading = true,
                cronExecutionError = null,
                // The notification opens one run, but the person should also see
                // the task's other runs. Both come from the same executions call.
                cronHistoryTaskId = task,
                cronHistory = emptyList(),
                cronHistoryLoading = true,
                cronHistoryError = null,
            )
        }
        navigate(AppDestination.Cron)
        requestCronHistory(task)
    }

    /** Opens one task's execution history, newest first. */
    fun openCronTaskHistory(taskId: String) {
        val task = taskId.trim()
        if (task.isBlank()) return
        _ui.update {
            it.copy(
                cronHistoryTaskId = task,
                cronHistory = emptyList(),
                cronHistoryLoading = true,
                cronHistoryError = null,
                cronExecutionId = null,
                cronExecution = null,
                cronExecutionLoading = false,
                cronExecutionError = null,
            )
        }
        requestCronHistory(task)
    }

    fun selectCronExecution(taskId: String, executionId: String) {
        _ui.update { current ->
            if (current.destination != AppDestination.Cron || current.cronHistoryTaskId != taskId ||
                current.cronHistoryLoading || executionId.isBlank()
            ) return@update current
            val run = current.cronHistory.singleOrNull {
                it.id == executionId && (it.taskId.isBlank() || it.taskId == taskId)
            } ?: return@update current
            current.copy(cronExecutionId = run.id, cronExecution = run, cronExecutionError = null)
        }
    }

    fun closeCronExecution() {
        _ui.update {
            it.copy(cronExecutionId = null, cronExecution = null, cronExecutionLoading = false, cronExecutionError = null)
        }
    }

    fun closeCronTaskHistory() {
        ++cronHistoryRequest
        _ui.update {
            it.copy(
                cronHistoryTaskId = null,
                cronHistory = emptyList(),
                cronHistoryLoading = false,
                cronHistoryError = null,
                cronExecutionId = null,
                cronExecution = null,
                cronExecutionLoading = false,
                cronExecutionError = null,
            )
        }
    }

    fun refreshCronHistory() {
        val task = _ui.value.cronHistoryTaskId ?: return
        _ui.update {
            it.copy(
                cronHistoryLoading = true, cronHistoryError = null,
                cronExecutionLoading = it.cronExecutionId != null, cronExecutionError = null,
            )
        }
        requestCronHistory(task)
    }

    private fun requestCronHistory(taskId: String) {
        val request = ++cronHistoryRequest
        val origin = _ui.value
        viewModelScope.launch {
            val result = container.api.cronExecutions(taskId)
            if (request != cronHistoryRequest || !taskConnectionMatches(origin)) return@launch
            _ui.update { applyCronHistory(it, taskId, result) }
        }
    }

    fun createCronJob(
        name: String,
        schedule: String,
        command: String,
        description: String,
    ) {
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        viewModelScope.launch {
            ++cronRequest
            _ui.update { it.copy(cronLoading = true, cronError = null) }
            val sessionId = currentSessionId().trim()
            val result = if (sessionId.isBlank()) {
                Result.failure(IllegalStateException("请先打开一个会话，再创建定时任务"))
            } else {
                container.api.createCronJob(
                    CronCreateRequest(
                        name = name.trim(),
                        schedule = schedule.trim(),
                        command = command.trim(),
                        description = description.trim(),
                        metadata = mapOf("session_id" to sessionId, "platform" to "android"),
                    ),
                )
            }
            if (!taskConnectionMatches(origin)) return@launch
            if (result.isSuccess) refreshCronNow()
            else _ui.update { it.copy(cronLoading = false, cronError = result.exceptionOrNull()?.message ?: "创建定时任务失败") }
        }
    }

    fun pauseCronJob(id: String) {
        mutateCronJob(id, "pause")
    }

    fun resumeCronJob(id: String) {
        mutateCronJob(id, "resume")
    }

    fun deleteCronJob(id: String) {
        val origin = _ui.value
        if (!taskConnectionMatches(origin)) return
        viewModelScope.launch {
            ++cronRequest
            _ui.update { it.copy(cronLoading = true, cronError = null) }
            val result = container.api.deleteCronJob(id)
            if (!taskConnectionMatches(origin)) return@launch
            if (result.isSuccess) refreshCronNow()
            else _ui.update { it.copy(cronLoading = false, cronError = result.exceptionOrNull()?.message ?: "删除定时任务失败") }
        }
    }

    private fun mutateCronJob(id: String, action: String) {
        viewModelScope.launch {
            _ui.update { it.copy(cronLoading = true, cronError = null) }
            ++cronRequest
            val origin = _ui.value
            val result = container.api.updateCronJob(id, action)
            if (!taskConnectionMatches(origin)) return@launch
            if (result.isSuccess) refreshCronNow()
            else _ui.update { it.copy(cronLoading = false, cronError = result.exceptionOrNull()?.message ?: "更新定时任务失败") }
        }
    }

    private suspend fun refreshCronNow(silent: Boolean = false) {
        // A periodic refresh must not interrupt an open confirmation or race a mutation.
        if (silent && _ui.value.cronLoading) return
        val request = ++cronRequest
        if (!silent) _ui.update { it.copy(cronLoading = true, cronError = null) }
        val origin = _ui.value
        val result = container.api.listCronJobs()
        if (request != cronRequest || !taskConnectionMatches(origin) || (silent && _ui.value.cronLoading)) return
        val payload = result.getOrNull()
        val jobs = payload?.jobs ?: _ui.value.cronJobs
        noteCronProgress(jobs)
        val current = _ui.value
        val nextError = result.exceptionOrNull()?.message
        val nextRunning = payload?.running ?: current.cronRunning
        val nextCount = payload?.count ?: current.cronCount
        if (
            samePolledList(current.cronJobs, jobs, current.cronLoading, false, current.cronError, nextError) &&
            current.cronRunning == nextRunning &&
            current.cronCount == nextCount
        ) {
            if (current.cronLoading) _ui.update { it.copy(cronLoading = false) }
            return
        }
        _ui.update {
            it.copy(
                cronLoading = false,
                cronJobs = jobs,
                cronRunning = nextRunning,
                cronCount = nextCount,
                cronError = nextError,
            )
        }
    }

    private fun startCronPolling() {
        if (cronPollingJob?.isActive == true) return
        cronPollingJob = viewModelScope.launch {
            while (isActive && appInForeground && _ui.value.destination == AppDestination.Cron) {
                delay(BACKGROUND_POLL_INTERVAL_MS)
                if (appInForeground && _ui.value.destination == AppDestination.Cron) refreshCronNow(silent = true)
            }
        }
    }

    private fun stopCronPolling() {
        cronPollingJob?.cancel()
        cronPollingJob = null
    }

    private suspend fun refreshBackgroundNow() {
        val start = _ui.value
        val request = ++dashboardRequest
        _ui.update { it.copy(backgroundLoading = true, backgroundError = null) }
        val result = container.api.getAutonomyDashboard()
        if (request != dashboardRequest || !taskConnectionMatches(start)) return
        val dashboard = result.getOrNull()
        val current = _ui.value
        val nextTasks = dashboard?.tasks ?: current.backgroundTasks
        val nextError = result.exceptionOrNull()?.message
        if (!samePolledList(current.backgroundTasks, nextTasks, current.backgroundLoading, false, current.backgroundError, nextError) ||
            (dashboard != null && dashboard != current.backgroundDashboard)
        ) {
            _ui.update {
                it.copy(
                    backgroundLoading = false,
                    backgroundDashboard = dashboard ?: it.backgroundDashboard,
                    backgroundTasks = nextTasks,
                    backgroundError = nextError,
                )
            }
        } else if (current.backgroundLoading) {
            _ui.update { it.copy(backgroundLoading = false) }
        }
        noteBackgroundProgress(dashboard?.tasks.orEmpty())
        val selectedId = _ui.value.selectedBackgroundTaskId
        if (selectedId != null && dashboard?.tasks?.any { task -> task.id == selectedId } == true) {
            loadBackgroundTaskNow(selectedId, showLoading = false)
        }
    }

    private fun startBackgroundPolling() {
        if (backgroundPollingJob?.isActive == true) return
        backgroundPollingJob = viewModelScope.launch {
            _ui.update { it.copy(backgroundPolling = true) }
            while (isActive && appInForeground && _ui.value.destination == AppDestination.Background) {
                refreshBackgroundNow()
                delay(BACKGROUND_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopBackgroundPolling() {
        backgroundPollingJob?.cancel()
        backgroundPollingJob = null
        _ui.update { it.copy(backgroundPolling = false) }
    }

    fun selectBackgroundTask(id: String) {
        if (id.isBlank()) return
        _ui.update {
            it.copy(
                selectedBackgroundTaskId = id,
                selectedBackgroundTask = if (it.selectedBackgroundTaskId == id) it.selectedBackgroundTask else null,
                backgroundDetailLoading = true,
                backgroundDetailError = null,
            )
        }
        viewModelScope.launch { loadBackgroundTaskNow(id, showLoading = false) }
    }

    fun clearSelectedBackgroundTask() {
        _ui.update { it.withoutBackgroundTask() }
    }

    private suspend fun loadBackgroundTaskNow(id: String, showLoading: Boolean) {
        val start = _ui.value
        val request = ++backgroundDetailRequest
        if (showLoading) _ui.update { it.copy(backgroundDetailLoading = true, backgroundDetailError = null) }
        val result = container.api.getAutonomyTask(id, connection = start.settings)
        if (request != backgroundDetailRequest || !taskConnectionMatches(start)) return
        _ui.update { current ->
            if (current.selectedBackgroundTaskId != id) current else current.copy(
                selectedBackgroundTask = result.getOrNull() ?: current.selectedBackgroundTask,
                backgroundDetailLoading = false,
                backgroundDetailError = result.exceptionOrNull()?.message,
            )
        }
    }

    fun updateSkillsQuery(value: String) {
        _ui.update { it.copy(skillsQuery = value) }
    }

    fun runCommand(command: RuntimeCommand, args: String) {
        viewModelScope.launch {
            _ui.update { it.copy(commandExecuting = true, commandExecution = null, commandsError = null) }
            val sessionId = _ui.value.settings.sessionId
            val result = container.api.runCommand(command.name, args.trim(), sessionId)
            _ui.update {
                it.copy(
                    commandExecuting = false,
                    commandExecution = result.getOrNull(),
                    commandsError = result.exceptionOrNull()?.message,
                    activityLine = result.getOrNull()?.let { execution ->
                        if (execution.ok) "/${execution.command} completed" else "/${execution.command} returned an error"
                    } ?: it.activityLine,
                )
            }
            if (result.getOrNull()?.ok == true) {
                refreshAfterCommand(command.name)
            }
        }
    }


    /** Starts one non-blocking, best-effort title request after a new session's first reply. */
    private fun scheduleAutoSessionTitle(sessionId: String, requestId: String?, assistant: String?) {
        if (sessionId in autoTitleBlocked) return
        if (!autoTitleCandidates.remove(sessionId)) return
        val user = outboundChatQueue.items(sessionId)
            .firstOrNull { item -> item.id == requestId || item.requestId == requestId }
            ?.message
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?: _ui.value.bubbles
                .asReversed()
                .firstOrNull { bubble -> bubble.role == "user" && sessionId == currentSessionId() }
                ?.content
                ?.trim()
                ?.takeIf(String::isNotBlank)
        val reply = assistant?.trim()?.takeIf(String::isNotBlank)
            ?: _ui.value.bubbles
                .asReversed()
                .firstOrNull { bubble -> bubble.role == "assistant" && !bubble.isIntermediate }
                ?.content
                ?.trim()
                ?.takeIf(String::isNotBlank)
        if (user.isNullOrBlank() || reply.isNullOrBlank()) return
        val prompt = """
            请根据下面这一轮 Android 客户端对话生成一个 git commit 标题。
            只输出一行，格式必须是 type(android): 简体中文摘要。
            type 只能用 fix、feat 或 perf；不要句号、正文或署名。

            用户：${user.take(MAX_AUTO_TITLE_SOURCE_CHARS)}
            助手：${reply.take(MAX_AUTO_TITLE_SOURCE_CHARS)}
        """.trimIndent()
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val title = withTimeoutOrNull(AUTO_TITLE_TIMEOUT_MS) {
                container.api.expandDraft(prompt, timeoutMs = AUTO_TITLE_TIMEOUT_MS, origin = origin.settings)
                    .getOrNull()
                    ?.let(::normalizeAutoSessionTitle)
            } ?: return@launch
            if (!taskConnectionMatches(origin) || title.isNullOrBlank() || sessionId in autoTitleBlocked) return@launch
            val current = _ui.value.sessions.firstOrNull { it.id == sessionId }?.title
            if (!current.isNullOrBlank() && !isPlaceholderSessionTitle(current)) return@launch
            container.api.renameSession(sessionId, title, origin.settings)
                .onSuccess { if (taskConnectionMatches(origin)) refreshSessions() }
        }
    }

    private fun isPlaceholderSessionTitle(title: String?): Boolean =
        title.isNullOrBlank() || title.trim() == DEFAULT_SESSION_TITLE

    private fun setSelectedSession(origin: AppUiState, id: String): Boolean {
        if (!taskConnectionMatches(origin)) return false
        val selected = container.settingsRepository.snapshot()
        container.settingsRepository.update { current ->
            current.selectSessionFrom(origin, _ui.value, id)
        }
        if (!selected.sameComposerExpansionScope(container.settingsRepository.snapshot())) invalidateComposerExpansion()
        return taskConnectionMatches(origin)
    }

    fun createSession(title: String = DEFAULT_SESSION_TITLE, project: String? = null) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        val trimmedProject = project?.trim()?.takeIf { it.isNotEmpty() }
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val result = container.api.createSession(trimmedTitle, origin.settings)
            if (!taskConnectionMatches(origin)) return@launch
            result.onSuccess { session ->
                var projectFailed = false
                if (trimmedProject != null) {
                    projectFailed = container.api.patchSession(
                        session.id,
                        SessionPatchRequest(project = trimmedProject),
                        origin.settings,
                    ).isFailure
                    if (!taskConnectionMatches(origin)) return@launch
                }
                historyJob?.cancel()
                contextInspectJob?.cancel()
                historySessionId = session.id
                historyMessages = emptyList()
                historyLoadError = null
                historyBodiesFull = true
                historyStartIndex = 0
                historyMessageCount = 0
                // The server just created this session, so zero is a real count.
                historyCountConfirmed = true
                autoTitleBlocked.remove(session.id)
                if (isPlaceholderSessionTitle(session.title ?: title)) autoTitleCandidates += session.id
                persistComposerDraft()
                if (!setSelectedSession(origin, session.id)) return@launch
                foregroundRequestIds.remove(session.id)
                resetAssistantStream()
                toolStepIndex.clear()
                openUiActionRequestIds.clear()
                _ui.update {
                    clearOpenUiOnSessionCreate(
                        it.copy(
                            bubbles = emptyList(),
                            historyLoading = false,
                            historyRefreshing = false,
                            historyLoadingMore = false,
                            historyHasMore = false,
                            isResponding = activeRuns[session.id]?.isNotEmpty() == true,
                            outboundQueue = outboundChatQueue.items(session.id),
                            activityLine = if (projectFailed) {
                                "会话已新建，但没能归到「$trimmedProject」分类。请在会话菜单里重试分类。"
                            } else {
                                "已新建会话"
                            },
                            pendingQuote = null,
                            contextInspect = null,
                            contextInspectError = null,
                        ),
                    )
                }
                connectSocket()
                refreshSessions()
                refreshContextInspect()
            }.onFailure { e ->
                _ui.update { it.copy(activityLine = "没能新建会话。重试这一条。") }
            }
        }
    }

    fun renameSession(id: String, title: String) {
        val trimmed = title.trim()
        if (id.isBlank() || trimmed.isEmpty()) return
        autoTitleCandidates.remove(id)
        autoTitleBlocked += id
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val result = container.api.renameSession(id, trimmed, origin.settings)
            if (!taskConnectionMatches(origin)) return@launch
            result.onSuccess {
                _ui.update { it.copy(activityLine = "已重命名") }
                refreshSessions()
            }.onFailure { e ->
                _ui.update { it.copy(activityLine = "没能重命名。重试这一条。") }
            }
        }
    }

    fun setSessionPinned(id: String, pinned: Boolean) {
        if (id.isBlank()) return
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val result = container.api.patchSession(id, SessionPatchRequest(pinned = pinned), origin.settings)
            if (!taskConnectionMatches(origin)) return@launch
            result
                .onSuccess {
                    _ui.update { state ->
                        state.copy(
                            sessions = state.sessions.map { session ->
                                if (session.id == id) session.copy(pinned = pinned) else session
                            },
                            activityLine = if (pinned) "已置顶" else "已取消置顶",
                        )
                    }
                    refreshSessions()
                }
                .onFailure { e ->
                    _ui.update { it.copy(activityLine = "没能改置顶。重试这一条。") }
                }
        }
    }

    fun setSessionProject(id: String, project: String) {
        if (id.isBlank()) return
        val trimmed = project.trim()
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val result = container.api.patchSession(id, SessionPatchRequest(project = trimmed), origin.settings)
            if (!taskConnectionMatches(origin)) return@launch
            result
                .onSuccess {
                    _ui.update { state ->
                        state.copy(
                            sessions = state.sessions.map { session ->
                                if (session.id == id) session.copy(project = trimmed.ifBlank { null }) else session
                            },
                            activityLine = if (trimmed.isEmpty()) "已清除项目分类" else "已保存项目分类",
                        )
                    }
                    refreshSessions()
                }
                .onFailure { e ->
                    _ui.update { it.copy(activityLine = "没能保存项目分类。重试这一条。") }
                }
        }
    }

    fun deleteSession(id: String) {
        if (id.isBlank()) return
        val origin = _ui.value
        viewModelScope.launch {
            if (!taskConnectionMatches(origin)) return@launch
            val result = container.api.deleteSession(id, origin.settings)
            if (!taskConnectionMatches(origin)) return@launch
            result
                .onSuccess {
                    val connection = origin.settings
                    runCatching { container.sessionCache.removeSession(connection.apiBase, id, connection.apiKey) }
                    if (!taskConnectionMatches(origin)) return@launch
                    parkedTurns.remove(id)
                    activeRuns.remove(id)
                    foregroundRequestIds.remove(id)
                    val remaining = _ui.value.sessions.filter { it.id != id }
                    val current = container.settingsRepository.snapshot().sessionId
                    if (current == id) {
                        val next = remaining.firstOrNull()?.id.orEmpty()
                        if (next.isNotEmpty()) {
                            selectSession(next)
                            if (!taskConnectionMatches(origin)) return@launch
                        } else {
                            historyJob?.cancel()
                            historySessionId = ""
                            historyMessages = emptyList()
                            historyLoadError = null
                            historyBodiesFull = true
                            historyStartIndex = 0
                            historyMessageCount = 0
                            historyCountConfirmed = false
                            if (!setSelectedSession(origin, "")) return@launch
                            openUiActionRequestIds.clear()
                            _ui.update {
                                clearOpenUiState(it).copy(
                                    bubbles = emptyList(),
                                    historyLoading = false,
                                    historyRefreshing = false,
                                    historyHasMore = false,
                                    activityLine = "已删除会话",
                                )
                            }
                        }
                    }
                    _ui.update {
                        it.copy(
                            sessions = remaining,
                            activityLine = "已删除会话",
                        )
                    }
                    refreshSessions()
                }
                .onFailure { e ->
                    _ui.update { it.copy(activityLine = "没能删除会话。重试这一条。") }
                }
        }
    }

    private fun pluginConnectionMatches(connection: ClientSettings): Boolean {
        val current = container.settingsRepository.snapshot()
        return current.apiBase == connection.apiBase && current.apiKey == connection.apiKey && current.useBearer == connection.useBearer
    }

    fun refreshPlugins() {
        if (_ui.value.pluginManager.operation != null) return
        pluginsLoadJob?.cancel()
        val connection = container.settingsRepository.snapshot()
        _ui.update { it.copy(pluginManager = it.pluginManager.copy(loading = true, loadError = null)) }
        pluginsLoadJob = viewModelScope.launch {
            val result = container.api.listPlugins()
            if (!pluginConnectionMatches(connection)) return@launch
            _ui.update { current ->
                current.copy(pluginManager = result.fold(
                    onSuccess = { current.pluginManager.copy(plugins = it.plugins, loaded = true, loading = false, loadError = null) },
                    onFailure = { current.pluginManager.copy(loaded = true, loading = false, loadError = it.message ?: "读取插件失败") },
                ))
            }
        }
    }

    fun installPlugin(source: String, ref: String, subdir: String, trust: Boolean) {
        runPluginOperation("install") {
            container.api.installPlugin(PluginInstallRequest(source.trim(), ref.trim(), subdir.trim(), trust))
        }
    }

    fun setPluginEnabled(name: String, enabled: Boolean) {
        runPluginOperation(if (enabled) "enable:$name" else "disable:$name") { container.api.setPluginEnabled(name, enabled) }
    }

    fun updatePlugin(name: String, trust: Boolean) {
        runPluginOperation("update:$name") { container.api.updatePlugin(name, trust) }
    }

    fun removePlugin(name: String) {
        runPluginOperation("remove:$name") { container.api.removePlugin(name) }
    }

    fun clearPluginOperationError() {
        _ui.update { it.copy(pluginManager = it.pluginManager.copy(operationError = null)) }
    }

    private fun runPluginOperation(action: String, operation: suspend () -> Result<PluginChangeResponse>) {
        if (_ui.value.pluginManager.operation != null) return
        pluginsLoadJob?.cancel()
        val connection = container.settingsRepository.snapshot()
        _ui.update { it.copy(pluginManager = it.pluginManager.copy(operation = action, operationError = null, loading = false, message = null)) }
        pluginsMutationJob = viewModelScope.launch {
            val result = try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            if (!pluginConnectionMatches(connection)) return@launch
            result.onSuccess { changed ->
                _ui.update { current ->
                    val previous = current.pluginManager
                    val plugins = previous.plugins.filterNot { it.name == changed.name }.toMutableList()
                    changed.plugin?.let(plugins::add)
                    val label = when (changed.action) {
                        "install" -> "已安装"
                        "update" -> "已更新"
                        "enable" -> "已设为启用"
                        "disable" -> "已设为停用"
                        "remove" -> "已卸载"
                        else -> "已保存"
                    }
                    current.copy(pluginManager = previous.copy(
                        plugins = plugins.sortedBy { it.name }, operation = null,
                        message = "$label ${changed.name}。${changed.message}",
                        restartRequired = previous.restartRequired || changed.runtimeRestartRequired,
                        changeCount = previous.changeCount + 1,
                    ))
                }
                refreshPlugins()
            }.onFailure { error ->
                _ui.update { it.copy(pluginManager = it.pluginManager.copy(operation = null, operationError = error.message ?: "插件操作失败")) }
                // A lost response can arrive after the server saved the change.
                // Refresh state without automatically repeating a mutation.
                refreshPlugins()
            }
        }
    }

    fun refreshSkills() {
        viewModelScope.launch {
            _ui.update { it.copy(skillsLoading = true, skillsError = null) }
            val origin = _ui.value
            val result = container.api.listSkills()
            if (!taskConnectionMatches(origin)) return@launch
            _ui.update {
                if (result.isSuccess) {
                    val payload = result.getOrNull() ?: SkillsResponse()
                    it.copy(
                        skillsLoading = false,
                        skills = payload.skills,
                        skillsDir = payload.skillsDir,
                        skillsJson = null,
                        skillsError = null,
                        activityLine = "已读到技能",
                    )
                } else {
                    it.copy(
                        skillsLoading = false,
                        skillsError = result.exceptionOrNull()?.message,
                        skillsJson = result.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun refreshGateways() {
        viewModelScope.launch {
            _ui.update { it.copy(gatewaysLoading = true, gatewaysError = null, gatewayActionError = null) }
            val origin = _ui.value
            val result = container.api.listGateways()
            if (!taskConnectionMatches(origin)) return@launch
            _ui.update {
                if (result.isSuccess) {
                    val list = result.getOrDefault(emptyList())
                    it.copy(
                        gatewaysLoading = false,
                        gateways = list,
                        gatewaysLoaded = true,
                        gatewaysJson = null,
                        gatewaysError = null,
                        activityLine = "已读到渠道",
                    )
                } else {
                    it.copy(
                        gatewaysLoading = false,
                        gatewaysError = result.exceptionOrNull()?.message,
                        gatewaysJson = result.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    fun startGateway(platform: String, token: String? = null) {
        val name = platform.trim().lowercase()
        if (name.isBlank() || _ui.value.gatewayAction != null) return
        _ui.update { it.copy(gatewayAction = name, gatewayActionError = null, gatewaysError = null) }
        viewModelScope.launch {
            val origin = _ui.value
            val result = container.api.startGateway(name, token)
            if (!taskConnectionMatches(origin)) return@launch
            if (result.isSuccess) {
                _ui.update {
                    it.copy(
                        gatewayAction = null,
                        gatewayActionError = null,
                        activityLine = "渠道已启动",
                        snackbarMessage = "$name 已启动",
                    )
                }
                refreshGateways()
            } else {
                _ui.update {
                    it.copy(
                        gatewayAction = null,
                        gatewayActionError = result.exceptionOrNull()?.message ?: "没能启动 $name。重试这一条。",
                        activityLine = "渠道没能启动。重试这一条。",
                    )
                }
            }
        }
    }

    fun stopGateway(platform: String) {
        val name = platform.trim().lowercase()
        if (name.isBlank() || _ui.value.gatewayAction != null) return
        _ui.update { it.copy(gatewayAction = name, gatewayActionError = null, gatewaysError = null) }
        viewModelScope.launch {
            val origin = _ui.value
            val result = container.api.stopGateway(name)
            if (!taskConnectionMatches(origin)) return@launch
            if (result.isSuccess) {
                _ui.update {
                    it.copy(
                        gatewayAction = null,
                        gatewayActionError = null,
                        activityLine = "渠道已停止",
                        snackbarMessage = "$name 已停止",
                    )
                }
                refreshGateways()
            } else {
                _ui.update {
                    it.copy(
                        gatewayAction = null,
                        gatewayActionError = result.exceptionOrNull()?.message ?: "没能停止 $name。重试这一条。",
                        activityLine = "渠道没能停止。重试这一条。",
                    )
                }
            }
        }
    }

    fun refreshTrajectory() {
        val start = _ui.value
        val request = ++trajectoryRequest
        viewModelScope.launch {
            val sessionId = start.settings.sessionId
            if (sessionId.isBlank()) {
                _ui.update {
                    it.copy(
                        trajectory = null,
                        trajectoryError = "先回聊天打开一个会话。",
                        trajectoryLoading = false,
                        trajectoryJson = null,
                    )
                }
                return@launch
            }
            _ui.update { it.copy(trajectoryLoading = true, trajectoryError = null) }
            val result = container.api.sessionToolTrace(sessionId, limit = 100, offset = 0)
            if (request != trajectoryRequest || !taskConnectionMatches(start) ||
                _ui.value.settings.sessionId != sessionId
            ) return@launch
            _ui.update {
                if (result.isSuccess) {
                    val trace = result.getOrNull()
                    it.copy(
                        trajectoryLoading = false,
                        trajectory = trace?.copy(sessionId = trace.sessionId ?: sessionId),
                        trajectoryJson = null,
                        trajectoryError = null,
                        activityLine = "已读到本轮轨迹",
                    )
                } else {
                    it.copy(
                        trajectoryLoading = false,
                        trajectory = null,
                        trajectoryError = result.exceptionOrNull()?.message,
                        trajectoryJson = result.exceptionOrNull()?.message,
                    )
                }
            }
        }
    }

    private companion object {
        val sharedJson = Json { ignoreUnknownKeys = true }
        val QUEUED_STATES = setOf("queued", "pending", "waiting", "enqueued")
        val QUEUED_TYPES = setOf("queued", "message_queued", "run_queued")
        val RUNNING_STATES = setOf("thinking", "executing", "running", "processing")
        val RUNNING_TYPES = setOf(
            "running",
            "stream_chunk",
            "assistant_delta",
            "delta",
            "chunk",
            "tool_call",
            "tool",
            "tool_result",
            "reasoning",
        )
        val ACCEPTED_TYPES = setOf("ack", "accepted", "run_accepted", "chat_accepted", "message_accepted")

        const val DEFAULT_SESSION_TITLE = "Android session"
        const val AUTO_TITLE_TIMEOUT_MS = 30_000L
        const val MAX_AUTO_TITLE_SOURCE_CHARS = 2_000
        fun personaNameFromPrompt(prompt: String): String {
            val identity = Regex("(?m)^-\\s*Name:\\s*([^\\n（(]+)").find(prompt)?.groupValues?.getOrNull(1)?.trim()
            if (!identity.isNullOrBlank()) return identity
            return Regex("\\*\\*([^*\\n（(]+)").find(prompt)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        const val HOST_RESOURCE_INTERVAL_MS = 30_000L
        const val TASK_POLL_INTERVAL_MS = 3_000L
        const val BACKGROUND_POLL_INTERVAL_MS = 3_000L
        const val RUN_RECOVERY_POLL_INTERVAL_MS = 10_000L

        /** Silence past this window on a healthy socket only reports waiting. */
        const val RUN_IDLE_TIMEOUT_MS = 60_000L

        /** Past this much silence even a healthy socket settles the request. */
        const val RUN_STALL_HARD_LIMIT_MS = 15 * 60_000L

        /** A socket that is down and retrying gets this long before its runs fail. */
        const val RUN_RECONNECT_GRACE_MS = 30_000L

        /** After a reconnect a run has this long to show any frame, replay included. */
        const val RUN_POST_RECONNECT_QUIET_MS = 60_000L

        /** Waiting notices refresh at most once per bucket, not once per poll. */
        const val RUN_AWAITING_NOTICE_INTERVAL_MS = 30_000L
        const val SETTINGS_RECONNECT_DEBOUNCE_MS = 450L
    }

    override fun onCleared() {
        chatPickerRequests.dispose()
        stopHostResourceWatch()
        stopTaskPolling()
        stopBackgroundPolling()
        stopCronPolling()
        stopApprovalPolling()
        stopProactiveBannerPolling()
        runRecoveryJob?.cancel()
        container.wsClient.disconnect()
        super.onCleared()
    }
}

class AppViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
            return AppViewModel(container) as T
        }
        throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
    }
}

internal class OpenUiWidgetStateStore(
    private val maxEntries: Int = 64,
    private val maxEntryBytes: Int = 64 * 1024,
) {
    private val entries = LinkedHashMap<Triple<String, String, String>, String>(maxEntries.coerceAtLeast(1), 0.75f, true)

    @Synchronized
    fun read(sessionId: String, treeId: String, widgetId: String): String? =
        if (widgetId.isBlank()) null else entries[Triple(sessionId, treeId, widgetId)]

    @Synchronized
    fun write(sessionId: String, treeId: String, widgetId: String, stateJson: String): Boolean {
        if (widgetId.isBlank() || stateJson.toByteArray(Charsets.UTF_8).size > maxEntryBytes) return false
        entries[Triple(sessionId, treeId, widgetId)] = stateJson
        while (entries.size > maxEntries) {
            val iterator = entries.entries.iterator()
            if (!iterator.hasNext()) break
            iterator.next()
            iterator.remove()
        }
        return true
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size
}

internal data class OpenUiActionRequest(
    val sessionId: String,
    val treeId: String,
    val selectionKey: String? = null,
    val previousSelection: String? = null,
    val isChartApply: Boolean = false,
)

internal fun failOpenUiChartInState(
    state: AppUiState,
    message: String,
    selectionKey: String? = null,
): AppUiState {
    val text = message.trim().ifBlank { "计算失败" }
    return if (selectionKey.isNullOrBlank()) {
        state.copy(openUiChartError = text)
    } else {
        state.copy(openUiChartErrors = state.openUiChartErrors + (selectionKey to text))
    }
}

internal fun isConcurrentOpenUiTerminal(
    requestId: String?,
    sessionId: String,
    terminalForeground: Boolean,
    requests: Map<String, OpenUiActionRequest>,
): Boolean = !terminalForeground &&
    !requestId.isNullOrBlank() &&
    requests[requestId]?.sessionId == sessionId

internal fun shouldAcceptOpenUiDelta(
    eventSessionId: String,
    currentSessionId: String,
    foreground: Boolean,
    requestId: String?,
    tree: OpenUiDelta,
    requests: Map<String, OpenUiActionRequest>,
): Boolean {
    val isActionReply = !requestId.isNullOrBlank() &&
        requests[requestId]?.sessionId == eventSessionId &&
        eventSessionId == currentSessionId
    if (!foreground && !isActionReply) return false
    if (tree.nodes.isNotEmpty()) return true
    return tree.treeId.isNotBlank() &&
        (tree.patch || tree.state.lowercase() in setOf("complete", "waiting_input", "streaming"))
}

internal fun settleOpenUiActionsInState(
    state: AppUiState,
    requests: MutableMap<String, OpenUiActionRequest>,
    sessionId: String,
    requestId: String? = null,
    extraTreeId: String? = null,
    failed: Boolean = false,
): Pair<AppUiState, OpenUiActionRequest?> {
    val matchedEntries = when {
        !requestId.isNullOrBlank() -> {
            val hit = requests[requestId]?.takeIf { it.sessionId == sessionId }
            if (hit != null) listOf(requestId to hit) else emptyList()
        }
        !extraTreeId.isNullOrBlank() -> {
            requests.entries.filter { (_, req) -> req.sessionId == sessionId && req.treeId == extraTreeId }
                .map { it.key to it.value }
        }
        else -> {
            requests.entries.filter { (_, req) -> req.sessionId == sessionId }
                .map { it.key to it.value }
        }
    }
    matchedEntries.forEach { (id, _) -> requests.remove(id) }
    val primary = matchedEntries.firstOrNull()?.second
    val clearedTreeIds = buildSet {
        matchedEntries.forEach { (_, req) ->
            if (req.treeId.isNotBlank()) add(req.treeId)
        }
        if (!extraTreeId.isNullOrBlank()) add(extraTreeId)
    }
    val nextInFlight = if (requestId == null && extraTreeId == null) {
        emptySet()
    } else {
        state.openUiInFlightTreeIds - clearedTreeIds
    }
    var nextSelection = state.openUiSelection
    var nextChartErrors = state.openUiChartErrors
    var nextChartError = state.openUiChartError
    if (failed) {
        val rolledBack = nextSelection.toMutableMap()
        var changed = false
        matchedEntries.forEach { (_, req) ->
            val key = req.selectionKey ?: return@forEach
            if (!req.isChartApply) {
                if (req.previousSelection == null) rolledBack.remove(key) else rolledBack[key] = req.previousSelection
                changed = true
            }
        }
        if (changed) nextSelection = rolledBack
    } else {
        val keysToClear = matchedEntries.mapNotNull { (_, req) -> req.selectionKey?.takeIf { req.isChartApply } }.toSet()
        if (keysToClear.isNotEmpty() || clearedTreeIds.isNotEmpty()) {
            nextChartErrors = nextChartErrors.filterKeys { key ->
                key !in keysToClear && clearedTreeIds.none { tid -> openUiNodeKeyMatchesTree(key, tid) }
            }
        }
        nextChartError = null
    }
    val nextState = state.copy(
        openUiSelection = nextSelection,
        openUiInFlightTreeIds = nextInFlight,
        openUiChartErrors = nextChartErrors,
        openUiChartError = nextChartError,
    )
    return nextState to primary
}

internal fun attachOpenUiDeltaToBubbles(
    bubbles: List<ChatBubble>,
    tree: OpenUiDelta,
): List<ChatBubble>? {
    val updated = bubbles.toMutableList()
    if (tree.nodes.isEmpty()) {
        if (tree.treeId.isBlank()) return null
        val matchIdx = updated.indexOfLast { it.openUi?.treeId == tree.treeId }
        if (matchIdx < 0) return null
        val existing = updated[matchIdx].openUi!!
        val next = if (tree.patch) {
            existing.mergePatch(tree)
        } else {
            existing.copy(state = tree.state.ifBlank { existing.state }, patch = false)
        }
        updated[matchIdx] = updated[matchIdx].copy(openUi = next)
        return updated
    }
    if (tree.patch && tree.treeId.isNotBlank()) {
        val patchIdx = updated.indexOfLast { it.openUi?.treeId == tree.treeId }
        if (patchIdx >= 0) {
            updated[patchIdx] = updated[patchIdx].copy(openUi = updated[patchIdx].openUi!!.mergePatch(tree))
            return updated
        }
    }
    val lastUserIdx = updated.indexOfLast { it.role.equals("user", true) }
    val searchStart = (lastUserIdx + 1).coerceAtLeast(0)
    val idx = (updated.lastIndex downTo searchStart).firstOrNull { i ->
        val b = updated[i]
        b.role.equals("assistant", true) && !b.isIntermediate && (b.streaming || b.openUi != null)
    } ?: return null
    val existing = updated[idx].openUi
    if (tree.patch) {
        if (existing == null || (existing.treeId != tree.treeId && existing.treeId.isNotBlank() && tree.treeId.isNotBlank())) {
            return null
        }
        updated[idx] = updated[idx].copy(openUi = existing.mergePatch(tree))
        return updated
    }
    if (existing != null &&
        !existing.state.equals("streaming", ignoreCase = true) &&
        existing.treeId.isNotBlank() &&
        tree.treeId.isNotBlank() &&
        existing.treeId != tree.treeId
    ) {
        return null
    }
    updated[idx] = updated[idx].copy(openUi = tree)
    return updated
}

internal fun clearOpenUiState(state: AppUiState): AppUiState = state.copy(
    openUiSelection = emptyMap(),
    openUiInFlightTreeIds = emptySet(),
    openUiChartErrors = emptyMap(),
    openUiChartError = null,
)

internal fun clearOpenUiOnEndpointChange(
    state: AppUiState,
    store: OpenUiWidgetStateStore,
): AppUiState {
    store.clearAll()
    return clearOpenUiState(state)
}

internal fun clearOpenUiOnSessionSwitch(state: AppUiState): AppUiState =
    clearOpenUiState(state)

internal fun clearOpenUiOnSessionCreate(state: AppUiState): AppUiState =
    clearOpenUiState(state)

internal fun applySocketStateToUi(
    state: AppUiState,
    nextSocketState: SocketState,
): AppUiState {
    val disconnected = nextSocketState == SocketState.Idle ||
        nextSocketState == SocketState.Reconnecting ||
        nextSocketState == SocketState.Error ||
        nextSocketState == SocketState.Closed
    return state.copy(
        socketState = nextSocketState,
        openUiInFlightTreeIds = if (disconnected) emptySet() else state.openUiInFlightTreeIds,
    )
}

internal enum class OpenUiStructuredActionRoute { DeterministicHost, WebSocketTurn }

internal fun classifyOpenUiStructuredAction(action: OpenUiAction): OpenUiStructuredActionRoute =
    if (OpenUiHostRpcDispatcher.isDeterministicAction(action)) {
        OpenUiStructuredActionRoute.DeterministicHost
    } else {
        OpenUiStructuredActionRoute.WebSocketTurn
    }

internal fun openUiRpcBlockReason(
    isStandalone: Boolean,
    apiBaseBlank: Boolean,
    connectionMatches: Boolean = true,
    op: String,
    isInteractive: Boolean,
): Throwable? {
    if (isStandalone) return IllegalStateException("独立模式不支持宿主机调用")
    if (apiBaseBlank) return IllegalStateException("未配置服务器地址")
    if (!connectionMatches) return IllegalStateException("连接已切换")
    val trimmed = op.trim()
    if (OpenUiHostRpcDispatcher.isMutationOperation(trimmed) && !isInteractive) {
        return IllegalArgumentException("非交互状态下禁止执行变更操作: $trimmed")
    }
    return null
}

private val OpenUiRpcJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun createOpenUiHostBackend(
    api: LuckyAgentApi,
    origin: AppUiState,
    artifactDescriptorFor: (path: String, apiBase: String) -> MediaAttachment? = { path, apiBase ->
        artifactDownloadUrl(path, apiBase)?.let { url ->
            MediaAttachment(
                fileUrl = url,
                filePath = path,
                fileName = sanitizeFileName(path.replace('\\', '/').substringAfterLast('/')),
            )
        }
    },
    downloadAttachment: suspend (MediaAttachment, ClientSettings) -> Result<AttachmentDownload>,
    downloadDeliverableBundle: suspend (List<String>, String, ClientSettings) -> Result<AttachmentDownload>,
    isTaskCurrent: () -> Boolean = { true },
    submitApproval: suspend (PendingApproval, String, String) -> Result<Unit> = { _, _, _ ->
        Result.failure(IllegalStateException("当前没有可用的审批入口"))
    },
    currentSessionIdProvider: () -> String = { origin.settings.sessionId.ifBlank { "android-main" } },
    onSwitchModelSuccess: (kind: String, model: String) -> Unit = { _, _ -> },
    onSetModelEffortSuccess: (ModelEffortResponse) -> Unit = {},
    onPatchRuntimeConfigSuccess: (RuntimeConfigPatchResponse) -> Unit = {},
    onSetPluginEnabledSuccess: (name: String, enabled: Boolean) -> Unit = { _, _ -> },
    onSetSkillEnabledSuccess: (name: String, enabled: Boolean) -> Unit = { _, _ -> },
    onStartGatewaySuccess: (platform: String) -> Unit = {},
    onStopGatewaySuccess: (platform: String) -> Unit = {},
    onCompactSessionSuccess: (targetId: String, CompactSessionResult) -> Unit = { _, _ -> },
    onAttachmentDownloaded: (AttachmentDownload, mimeType: String?) -> Unit = { _, _ -> },
): OpenUiHostBackend = object : OpenUiHostBackend {
    private val settings = origin.settings

    override suspend fun listTerminalTasks(): Result<JsonElement> =
        api.listTerminalTasks(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun getTerminalTaskOutput(taskId: String, offset: Long, limit: Int): Result<JsonElement> =
        api.getTerminalTaskOutput(taskId, offset, limit, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun queryRuntimeLogs(
        level: String?,
        component: String?,
        q: String?,
        afterSeq: Long,
        limit: Int,
    ): Result<JsonElement> =
        api.queryRuntimeLogs(level, component, q, afterSeq, limit, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun getUsageInsights(window: String?, sessionId: String?, groupBy: String?): Result<JsonElement> =
        api.getUsageInsights(window, sessionId, groupBy, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listWorkspaceFiles(path: String, recursive: Boolean, limit: Int): Result<JsonElement> =
        api.listWorkspaceFiles(path, recursive, limit, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun previewWorkspaceFile(path: String, startLine: Int, maxLines: Int): Result<JsonElement> =
        api.previewWorkspaceFile(path, startLine, maxLines, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listWorkspaceLocks(): Result<JsonElement> =
        api.listWorkspaceLocks(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listDeliverables(): Result<JsonElement> =
        api.listDeliverables(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listToolDownloads(): Result<JsonElement> =
        api.listToolDownloads(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listModels(kind: String?, refresh: Boolean): Result<JsonElement> =
        api.listModels(kind, refresh, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun getConfig(): Result<JsonElement> =
        api.getRuntimeConfig(settings).map { snapshot ->
            buildJsonObject {
                put("config", snapshot.config)
                snapshot.etag?.takeIf { it.isNotBlank() }?.let { put("etag", it) }
            }
        }

    override suspend fun listSkills(): Result<JsonElement> =
        api.listSkills(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listPlugins(): Result<JsonElement> =
        api.listPlugins(settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listGateways(): Result<JsonElement> =
        api.listGateways(settings).map { list ->
            buildJsonObject {
                put("gateways", OpenUiRpcJson.encodeToJsonElement(list))
                put("count", list.size)
            }
        }

    override suspend fun listApprovals(): Result<JsonElement> =
        api.listApprovals(settings).map { list ->
            buildJsonObject {
                put("approvals", OpenUiRpcJson.encodeToJsonElement(list))
                put("count", list.size)
            }
        }

    override suspend fun getMemoryGraph(limit: Int, includeIsolated: Boolean): Result<JsonElement> =
        api.memoryGraph(limit, includeIsolated, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun listSessions(query: String): Result<JsonElement> =
        api.listSessions(query, settings).map { list ->
            buildJsonObject {
                put("sessions", OpenUiRpcJson.encodeToJsonElement(list))
                put("count", list.size)
            }
        }

    override suspend fun switchModel(kind: String, model: String, provider: String?): Result<JsonElement> =
        api.switchModel(kind, model, provider, settings).map {
            if (isTaskCurrent()) onSwitchModelSuccess(kind, model)
            buildJsonObject {
                put("ok", true)
                put("kind", kind)
                put("model", model)
                provider?.takeIf { it.isNotBlank() }?.let { put("provider", it) }
            }
        }

    override suspend fun setModelEffort(effort: String): Result<JsonElement> =
        api.setModelEffort(effort, settings).map { next ->
            if (isTaskCurrent()) onSetModelEffortSuccess(next)
            OpenUiRpcJson.encodeToJsonElement(next)
        }

    override suspend fun patchRuntimeConfig(
        patch: JsonObject,
        clearSecrets: List<String>,
        ifMatch: String?,
        dryRun: Boolean,
    ): Result<JsonElement> {
        val effectiveIfMatch = ifMatch?.takeIf { it.isNotBlank() } ?: origin.runtimeConfigEtag
        return api.patchRuntimeConfig(patch, clearSecrets, effectiveIfMatch, dryRun, settings).map { result ->
            if (!dryRun && !result.dryRun && isTaskCurrent()) {
                onPatchRuntimeConfigSuccess(result)
            }
            OpenUiRpcJson.encodeToJsonElement(result)
        }
    }

    override suspend fun setPluginEnabled(name: String, enabled: Boolean): Result<JsonElement> =
        api.setPluginEnabled(name, enabled, settings).map { changed ->
            if (isTaskCurrent()) onSetPluginEnabledSuccess(name, enabled)
            OpenUiRpcJson.encodeToJsonElement(changed)
        }

    override suspend fun setSkillEnabled(name: String, enabled: Boolean): Result<JsonElement> =
        api.setSkillEnabled(name, enabled, settings).map {
            if (isTaskCurrent()) onSetSkillEnabledSuccess(name, enabled)
            buildJsonObject {
                put("ok", true)
                put("name", name)
                put("enabled", enabled)
            }
        }

    override suspend fun startGateway(platform: String, token: String?): Result<JsonElement> =
        api.startGateway(platform, token, settings).map {
            if (isTaskCurrent()) onStartGatewaySuccess(platform)
            buildJsonObject {
                put("ok", true)
                put("platform", platform)
                put("running", true)
            }
        }

    override suspend fun stopGateway(platform: String): Result<JsonElement> =
        api.stopGateway(platform, settings).map {
            if (isTaskCurrent()) onStopGatewaySuccess(platform)
            buildJsonObject {
                put("ok", true)
                put("platform", platform)
                put("running", false)
            }
        }

    override suspend fun resolveApproval(
        provider: String,
        approvalId: String,
        decision: String,
        input: String,
    ): Result<JsonElement> {
        val choice = OpenUiHostRpcDispatcher.ApprovalChoice(provider, approvalId, decision, input)
        val approval = origin.openUiApproval(choice)
            ?: return Result.failure(IllegalStateException("审批已失效，请在聊天页确认"))
        return submitApproval(approval, decision, input).map {
            buildJsonObject {
                put("ok", true)
                put("provider", approval.provider)
                put("approval_id", approvalId)
                put("decision", decision)
            }
        }
    }

    override suspend fun compactSession(sessionId: String?, forceLocal: Boolean): Result<JsonElement> {
        val targetId = sessionId?.trim()?.takeIf { it.isNotEmpty() } ?: currentSessionIdProvider()
        return api.compactSession(targetId, dryRun = false, forceLocal = forceLocal, origin = settings).map { result ->
            if (isTaskCurrent()) onCompactSessionSuccess(targetId, result)
            OpenUiRpcJson.encodeToJsonElement(result)
        }
    }

    override suspend fun downloadDeliverable(
        deliverable: String,
        fileUrl: String?,
        fileName: String?,
        mimeType: String?,
    ): Result<JsonElement> {
        var matchedEntry: DeliverableEntry? = null
        val resolvedUrl = fileUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: artifactDescriptorFor(deliverable, settings.apiBase)?.fileUrl
            ?: deliverable.trim().takeIf {
                it.startsWith("/api/") || it.startsWith("http://") || it.startsWith("https://")
            }
            ?: api.listDeliverables(settings).getOrNull()?.let { resp ->
                val items = resp.deliverables.ifEmpty { resp.entries }
                matchedEntry = items.firstOrNull { it.id == deliverable }
                    ?: items.firstOrNull {
                        !Regex("[0-9a-f]{16}").matches(deliverable) &&
                            (it.filePath == deliverable || it.fileName == deliverable)
                    }
                matchedEntry?.fileUrl?.takeIf { it.isNotBlank() }
                    ?: matchedEntry?.filePath?.let { artifactDescriptorFor(it, settings.apiBase)?.fileUrl }
            }
        if (resolvedUrl.isNullOrBlank() || deliverableStoredName(resolvedUrl, settings.apiBase) == null) {
            return Result.failure(IllegalArgumentException("未找到可下载的交付物地址"))
        }
        val resolvedFileName = fileName?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchedEntry?.fileName?.trim()?.takeIf { it.isNotEmpty() }
            ?: deliverable.substringAfterLast('/')
        val resolvedMimeType = mimeType?.trim()?.takeIf { it.isNotEmpty() }
            ?: matchedEntry?.mimeType?.trim()?.takeIf { it.isNotEmpty() }
        val descriptor = MediaAttachment(
            fileId = deliverable,
            fileUrl = resolvedUrl,
            filePath = matchedEntry?.filePath?.takeIf { it.isNotBlank() } ?: deliverable,
            fileName = sanitizeFileName(resolvedFileName),
            mimeType = resolvedMimeType,
        )
        return downloadAttachment(descriptor, settings).map { saved ->
            if (isTaskCurrent()) onAttachmentDownloaded(saved, descriptor.mimeType)
            encodeAttachmentDownloadResult(saved.displayName, saved.uri.toString())
        }
    }

    override suspend fun createDeliverableLink(deliverable: String, ttlSeconds: Long?): Result<JsonElement> =
        api.createDeliverableLink(deliverable, ttlSeconds, settings).mapCatching { response ->
            val link = resolveDeliverableShareLink(response, settings.apiBase)
                ?: error("返回的分享链接无效")
            OpenUiRpcJson.encodeToJsonElement(response.copy(url = link.url, token = link.token))
        }

    override suspend fun revokeDeliverableLink(token: String): Result<JsonElement> =
        api.revokeDeliverableLink(token, settings).map {
            buildJsonObject {
                put("ok", true)
                put("token", token)
                put("revoked", true)
            }
        }

    override suspend fun downloadDeliverableBundle(deliverables: List<String>, bundleName: String): Result<JsonElement> =
        downloadDeliverableBundle(deliverables, bundleName, settings).map { saved ->
            if (isTaskCurrent()) onAttachmentDownloaded(saved, "application/zip")
            encodeAttachmentDownloadResult(saved.displayName, saved.uri.toString())
        }

    override suspend fun sendTerminalInput(taskId: String, input: String, eof: Boolean): Result<JsonElement> =
        api.sendTerminalInput(taskId, input, eof, settings).map {
            buildJsonObject {
                put("ok", true)
                put("task_id", taskId)
            }
        }

    override suspend fun killTerminalTask(taskId: String): Result<JsonElement> =
        api.killTerminalTask(taskId, settings).map {
            buildJsonObject {
                put("ok", true)
                put("task_id", taskId)
            }
        }

    override suspend fun lockWorkspacePath(path: String, reason: String): Result<JsonElement> =
        api.addWorkspaceLock(path, reason, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun unlockWorkspacePath(path: String): Result<JsonElement> =
        api.removeWorkspaceLock(path, settings).map {
            buildJsonObject {
                put("ok", true)
                put("path", path)
                put("unlocked", true)
            }
        }

    override suspend fun installToolDownload(name: String): Result<JsonElement> =
        api.installToolDownload(name, settings).map { OpenUiRpcJson.encodeToJsonElement(it) }

    override suspend fun deleteToolDownload(name: String): Result<JsonElement> =
        api.deleteToolDownload(name, settings).map {
            buildJsonObject {
                put("ok", true)
                put("name", name)
                put("deleted", true)
            }
        }
}

internal fun encodeAttachmentDownloadResult(displayName: String, uriString: String): JsonObject =
    buildJsonObject {
        put("ok", true)
        put("display_name", displayName)
        put("uri", uriString)
    }
