@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.luckyagent.android.ui.screens

import android.content.Context
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import com.luckyagent.android.ui.util.HoldTalkGesture
import com.luckyagent.android.ui.util.HoldTalkPhase
import com.luckyagent.android.ui.util.holdTalkLockProgress
import com.luckyagent.android.ui.util.holdTalkPhase
import com.luckyagent.android.ui.util.holdTalkReleaseSends
import com.luckyagent.android.ui.util.holdTalkTapWasAccidental
import com.luckyagent.android.ui.util.nextLockHintCount
import com.luckyagent.android.ui.util.nextPauseHintSeen
import com.luckyagent.android.ui.util.FileBubbleAction
import com.luckyagent.android.ui.util.fileBubbleAction
import com.luckyagent.android.ui.util.fileBubbleSubtitle
import com.luckyagent.android.ui.util.lockDownloadTotal
import com.luckyagent.android.ui.util.middleEllipsisFileName
import com.luckyagent.android.ui.util.sanitizeFileName
import com.luckyagent.android.ui.MinMainContentWidth
import com.luckyagent.android.ui.AppNavRailWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.EnergySavingsLeaf
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverMark
import com.luckyagent.android.ui.components.StartupPhase
import com.luckyagent.android.ui.components.StartupReconcileBar
import com.luckyagent.android.ui.components.StartupWait
import com.luckyagent.android.ui.components.StatusChip
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.debounce
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.luckyagent.android.data.cache.SessionCachePolicy
import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.ui.recapLabel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luckyagent.android.ui.retrySourceForAssistant
import com.luckyagent.android.ui.canCreateSessionInGroup
import com.luckyagent.android.ui.isFixedRoleSession
import com.luckyagent.android.ui.projectForNewSession
import com.luckyagent.android.ui.sessionGroups
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.TaskNode
import com.luckyagent.android.data.api.isTerminalTaskStatus
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.inputPrompt
import com.luckyagent.android.data.api.isSecureCredentialForm
import com.luckyagent.android.data.api.needsTextInput
import com.luckyagent.android.data.api.FunctionalModelKinds
import com.luckyagent.android.data.api.ModelRef
import com.luckyagent.android.data.api.modelKindLabel
import com.luckyagent.android.data.api.modelSheetSections
import com.luckyagent.android.data.api.ContextBucketUsage
import com.luckyagent.android.data.api.ContextInspectResponse
import com.luckyagent.android.data.api.ContextSection
import com.luckyagent.android.data.api.CompactTraceRecord
import com.luckyagent.android.data.api.TokenUsage
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.DeliveryPreview
import com.luckyagent.android.ui.components.DeliveryMedia
import com.luckyagent.android.ui.fileSendPresentation
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ReplacedBubbleList
import com.luckyagent.android.ui.OutboundQueueItem
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.outboundStatusLabel
import com.luckyagent.android.ui.isInFlight
import com.luckyagent.android.ui.util.TokenFormat
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.AttachmentDownloadUi
import com.luckyagent.android.ui.PendingMedia
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.FileDeliveryBundleBar
import com.luckyagent.android.ui.components.CreateShareLink
import com.luckyagent.android.ui.components.FileDeliveryCard
import com.luckyagent.android.ui.components.LoadShareLinks
import com.luckyagent.android.ui.components.RevokeShareLink
import com.luckyagent.android.ui.components.MarkdownText
import com.luckyagent.android.ui.OpenUiHostCall
import com.luckyagent.android.ui.components.OpenUiTree
import com.luckyagent.android.ui.components.bundleDeliverableTargets
import com.luckyagent.android.ui.components.shouldHideRawFileSendToolOutput
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.components.socketStateLive
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.perf.PerfFrameTracker
import com.luckyagent.android.perf.PerfProbe
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.withFrameNanos
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Mic
import androidx.core.content.ContextCompat
import com.luckyagent.android.data.media.CaptureMediaStore
import com.luckyagent.android.data.media.CaptureTarget
import com.luckyagent.android.data.media.VoiceRecorder
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import com.luckyagent.android.ui.util.MessageQuote
import com.luckyagent.android.ui.util.quotePreview
import com.luckyagent.android.ui.util.FileVisualKind
import com.luckyagent.android.ui.util.artifactDownloadUrl
import com.luckyagent.android.ui.util.fileVisualKind
import com.luckyagent.android.ui.util.fileVisualLabel
import com.luckyagent.android.ui.util.canDownloadAttachment
import com.luckyagent.android.ui.util.composerDownloadCaption
import com.luckyagent.android.ui.components.HtmlPreviewDialog
import com.luckyagent.android.ui.components.InAppBrowser
import com.luckyagent.android.ui.components.chatLinkOpener
import com.luckyagent.android.ui.components.isHtmlAttachment
import com.luckyagent.android.ui.util.quoteRoleLabel
import kotlin.math.roundToInt

internal sealed interface ChatTimelineItem {
    val key: String

    data class Message(val bubble: ChatBubble, override val key: String) : ChatTimelineItem

    data class Process(val steps: List<ChatBubble>, override val key: String) : ChatTimelineItem
}

/** What leads the chat top bar. */
internal enum class ChatTopBarLead {
    /** The active model, which is what a connected chat needs. */
    Model,

    /** The connection itself: before it exists, switching models cannot work. */
    Connect,
}

/**
 * The model switch and the context ring both need the runtime. Until the socket
 * is live they are dead controls, so the top bar leads with connecting instead.
 * Standalone chat has no runtime socket, so its model switch stays.
 */
internal fun chatTopBarLead(connectionMode: String, socketState: SocketState): ChatTopBarLead =
    if (connectionMode != "standalone" && !socketStateLive(socketState)) {
        ChatTopBarLead.Connect
    } else {
        ChatTopBarLead.Model
    }

/**
 * The context ring reads GET /api/v1/context from the runtime. Standalone chat
 * and an offline socket have no such reading, so the ring stays hidden.
 * This is separate from [chatTopBarLead]: standalone still shows the model switch.
 */
internal fun showsContextRing(connectionMode: String, socketState: SocketState): Boolean =
    connectionMode != "standalone" && socketStateLive(socketState)

/** How many approvals sit below the first screen of the pinned list. */
internal fun approvalsStillHidden(total: Int, visible: Int): Int =
    (total - visible).coerceAtLeast(0)

/**
 * Lucky talks to the runtime collector. Standalone chat has no such collector,
 * so the composer must not offer commands that would be sent to the model.
 */
internal fun showsLuckyComposer(connectionMode: String, socketState: SocketState): Boolean =
    connectionMode != "standalone" && socketStateLive(socketState)

/**
 * A Lucky button must not replace an unsent draft. The command goes out on its
 * own, and the draft returns to the composer.
 */
internal fun composerAfterLuckyCommand(draft: String): String = draft

/**
 * Drawer groups start collapsed. Only keys the user tapped are expanded.
 * The selected session does not add its group. An empty set means every header is closed.
 */
internal fun expandedSessionGroups(toggled: Set<String>, keys: Collection<String>): Set<String> =
    toggled.intersect(keys.toSet())

/** The collecting state stays visible above the composer instead of a long-press menu. */
internal fun luckyCollectingLabel(segments: Int): String =
    "正在收集 · 已 ${segments.coerceAtLeast(0)} 条"

/**
 * The row above the composer exists only while a collection is open or a
 * fragment is still waiting or failed. Idle 「开始收集」 lives in the + menu.
 */
internal fun showsLuckyComposerRow(luckyActive: Boolean, pendingCount: Int): Boolean =
    luckyActive || pendingCount > 0

/**
 * One Lucky set. Idle is only 开始收集, and it is not drawn above the composer.
 * 查看 / 提交 / 放弃 appear only while collecting.
 */
internal fun luckyComposerActions(active: Boolean): List<Pair<String, String>> =
    if (active) {
        listOf(
            "/lucky status" to "查看",
            "/lucky off" to "提交",
            "/lucky cancel" to "放弃",
        )
    } else {
        listOf("/lucky on" to "开始收集")
    }

/**
 * One line for the latest chat fold.
 * A running turn shows only the newest summary, and only on the fold that
 * belongs to that turn. A finished turn yields to the answer, except cancel
 * and failure, which replace the summary with an end state.
 */
internal fun outerProcessLabel(
    liveSummary: String?,
    processNotice: String?,
    isResponding: Boolean,
    isLatestProcess: Boolean,
    ownsCurrentTurn: Boolean = true,
): String? {
    if (!isLatestProcess || !ownsCurrentTurn) return null
    if (!isResponding) {
        return processNotice?.trim()?.ifBlank { null }?.let { activityStatusLine(it) ?: it }
    }
    val raw = liveSummary?.trim()?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()?.take(160)
    return raw?.let { activityStatusLine(it) ?: it }
}

/** A status box opened for a new turn before any reasoning or tool text arrives. */
internal fun isTurnStatusPlaceholder(bubble: ChatBubble): Boolean =
    bubble.role == "reasoning" && !bubble.reasoningHasContent && bubble.content.isBlank()

/** A placeholder is hidden while the same fold already has a real step. */
internal fun visibleProcessSteps(steps: List<ChatBubble>): List<ChatBubble> =
    if (steps.any { !isTurnStatusPlaceholder(it) }) steps.filterNot(::isTurnStatusPlaceholder) else steps

/**
 * The fold that owns the open turn: it is the last fold, and a user message
 * opened it after the fold before it. A stored fold — even the only one on
 * screen — does not own a new turn, so the previous turn's box cannot show the
 * new turn's status.
 */
internal fun processOwnsTurn(steps: List<ChatBubble>, timeline: List<ChatTimelineItem>): Boolean {
    val index = timeline.indexOfFirst { item ->
        item is ChatTimelineItem.Process && item.steps === steps
    }.takeIf { it >= 0 } ?: timeline.indexOfFirst { item ->
        item is ChatTimelineItem.Process && item.steps.map { it.id } == steps.map { it.id }
    }
    if (index < 0) return false
    val after = timeline.subList(index + 1, timeline.size)
    if (after.any { it is ChatTimelineItem.Process }) return false
    if (after.any { item ->
            item is ChatTimelineItem.Message &&
                item.bubble.role.equals("assistant", ignoreCase = true) &&
                !item.bubble.isIntermediate
        }
    ) return false
    val previous = timeline.subList(0, index).indexOfLast { it is ChatTimelineItem.Process }
    return timeline.subList(previous + 1, index).any { item ->
        item is ChatTimelineItem.Message && item.bubble.role.equals("user", ignoreCase = true)
    }
}

/**
 * Bubbles that exist only in the current turn. History has not stored them yet,
 * so a page refresh must append them instead of dropping the in-progress fold.
 */
internal fun liveTurnBubbles(bubbles: List<ChatBubble>, turnId: String, bufferId: String?): List<ChatBubble> {
    if (turnId.isBlank() && bufferId.isNullOrBlank()) return emptyList()
    val start = liveTurnStart(bubbles, turnId, bufferId)
    if (start < 0) return emptyList()
    return bubbles.drop(start)
}

/**
 * Index of the in-memory turn that history has not stored yet.
 * The user bubble that opened the turn is included, so a refresh can put the
 * whole turn back after the server page.
 */
internal fun liveTurnStart(bubbles: List<ChatBubble>, turnId: String, bufferId: String?): Int {
    if (turnId.isBlank() && bufferId.isNullOrBlank()) return -1
    val marker = bubbles.indexOfLast { bubble ->
        bubble.id == bufferId ||
            bubble.streaming ||
            (turnId.isNotBlank() && (bubble.id.contains(turnId) || bubble.stepId?.contains(turnId) == true))
    }
    if (marker < 0) return -1
    val user = bubbles.subList(0, marker).indexOfLast { bubble ->
        bubble.role.equals("user", ignoreCase = true)
    }
    return if (user >= 0) user else marker
}

/**
 * Session ordinals a live turn will get once the runtime stores it.
 *
 * History stamps every bubble of one server message with that message's index.
 * A live tool bubble holds both the call and its output, while history stores
 * the call on the assistant message and the output as the next tool message.
 * The combined bubble keeps the call's ordinal and reserves the following
 * result ordinal. Commentary before the result stays on the call. The answer
 * uses the ordinal past the result. A status placeholder shares the next
 * ordinal without consuming it, because history never stores that box.
 */
internal fun liveTurnOrdinals(turn: List<ChatBubble>, userOrdinal: Int): List<Int> {
    val ordinals = MutableList(turn.size) { userOrdinal }
    var next = userOrdinal
    var groupOpen = false
    var reservedResult: Int? = null
    turn.forEachIndexed { index, bubble ->
        val role = bubble.role.lowercase()
        when {
            role == "user" -> {
                ordinals[index] = userOrdinal
                next = userOrdinal + 1
                groupOpen = false
                reservedResult = null
            }
            isTurnStatusPlaceholder(bubble) -> ordinals[index] = next
            role == "tool" && bubble.toolArgs != null && bubble.toolOutput != null -> {
                if (!groupOpen) groupOpen = true
                ordinals[index] = next
                reservedResult = next + 1
            }
            role == "tool" && bubble.toolOutput != null && bubble.toolArgs == null -> {
                val result = reservedResult
                if (result != null) {
                    ordinals[index] = result
                    next = result + 1
                    reservedResult = null
                } else {
                    if (groupOpen) next += 1
                    ordinals[index] = next
                    next += 1
                }
                groupOpen = false
            }
            role == "reasoning" || role == "tool" || (role == "assistant" && bubble.isIntermediate) -> {
                if (!groupOpen) groupOpen = true
                ordinals[index] = next
            }
            else -> {
                val result = reservedResult
                next = when {
                    result != null -> result + 1
                    groupOpen -> next + 1
                    else -> next
                }
                ordinals[index] = next
                next += 1
                groupOpen = false
                reservedResult = null
            }
        }
    }
    return ordinals
}

/**
 * Replace live rows the server already stored.
 *
 * Identity is the session-wide oldest-first index, not a page offset and not
 * full-text equality. [turnOrdinal] is the index of the stored user message that
 * opened this turn; without it nothing can be proven, so the whole live turn
 * stays. A row is dropped only when history holds a bubble of the same role at
 * that index, so a grouping mismatch keeps a row instead of deleting content.
 * Rows past the stored tail stay, including a second send with the same text.
 */
internal fun dedupeLiveTurn(
    history: List<ChatBubble>,
    live: List<ChatBubble>,
    turnOrdinal: Int? = null,
): List<ChatBubble> {
    if (live.isEmpty()) return emptyList()
    if (turnOrdinal == null) return live
    val storedThrough = history.mapNotNull { it.serverOrdinal }.maxOrNull() ?: return live
    val storedByOrdinal = history.filter { it.serverOrdinal != null }.groupBy { it.serverOrdinal!! }
    val ordinals = liveTurnOrdinals(live, turnOrdinal)
    return live.filterIndexed { index, bubble ->
        val ordinal = ordinals[index]
        if (ordinal > storedThrough) return@filterIndexed true
        // The status box is the turn's own marker, not a stored row.
        if (isTurnStatusPlaceholder(bubble)) return@filterIndexed true
        val stored = storedByOrdinal[ordinal].orEmpty()
        if (bubble.role.equals("user", ignoreCase = true)) {
            return@filterIndexed stored.none { it.role.equals("user", ignoreCase = true) }
        }
        // A finished live tool spans the call ordinal and the following result.
        if (bubble.role.equals("tool", ignoreCase = true) && bubble.toolArgs != null && bubble.toolOutput != null) {
            val resultStored = storedByOrdinal[ordinal + 1].orEmpty().any { it.role.equals("tool", ignoreCase = true) }
            if (!resultStored) return@filterIndexed true
        }
        stored.none { it.role.equals(bubble.role, ignoreCase = true) }
    }
}

/** Separators, optional errors and the fixed tail all count as drawn rows. */
internal fun followLatestScrollIndex(drawnRowCount: Int): Int =
    (drawnRowCount - 1).coerceAtLeast(0)

/**
 * True once LazyColumn has measured the rows this composition will paint.
 *
 * A timeline change runs the follow effect before the next layout pass, so
 * [measuredCount] can still be the previous list. Scrolling then lands on the
 * old tail and a later measure has no effect key. Wait for the drawn count.
 */
internal fun drawnRowsReady(measuredCount: Int, expectedCount: Int): Boolean =
    expectedCount > 0 && measuredCount >= expectedCount

/** Compact phone pager: navigation, chat (landing), sessions. */
internal const val CompactNavPage = 0
internal const val CompactChatPage = 1

internal fun compactPagerPageCount(hasNavigation: Boolean): Int = if (hasNavigation) 3 else 2

internal fun compactSessionsPage(hasNavigation: Boolean): Int = if (hasNavigation) 2 else 0

/** Follow the newest row when the viewport was already on it, even if only its content changed. */
/**
 * Whether a row that was live should stay live after the list settles.
 *
 * A row absent from [visibleKeys] has been composed by prefetch but is not on
 * screen, so its WebView should come down. An empty set means layout has not
 * run yet; tearing the surface down then would flash a placeholder on open.
 */
internal fun surfaceStaysLive(visibleKeys: List<Any>, key: Any, wasLive: Boolean): Boolean = when {
    visibleKeys.isEmpty() -> wasLive
    key in visibleKeys -> true
    else -> false
}

/**
 * Keeps a heavy surface up while its row is on screen, and takes it down once
 * the row has settled off screen. A fling does not mount or destroy anything:
 * the decision waits for [LazyListState.isScrollInProgress] to clear.
 */
@Composable
internal fun bubbleSurfaceActive(listState: LazyListState, key: Any): Boolean {
    val settledVisibleKeys by remember(listState) {
        derivedStateOf {
            if (listState.isScrollInProgress) null
            else listState.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.mapTo(hashSetOf()) { it.key }
        }
    }
    return bubbleSurfaceActive(settledVisibleKeys, key)
}

@Composable
internal fun bubbleSurfaceActive(settledVisibleKeys: Set<Any>?, key: Any): Boolean {
    com.luckyagent.android.perf.PerfProbe.shared.bumpCounter("scroll.bubble_surface_reads")
    var live by remember(key) { mutableStateOf(false) }
    LaunchedEffect(settledVisibleKeys, key) {
        if (settledVisibleKeys != null) {
            live = key in settledVisibleKeys
        }
    }
    return live
}

private val THINKING_COLLAB_MODES = setOf("parallel", "pipeline", "debate", "auto", "autonomy_queue")

internal fun collabFoldLabel(tasks: List<TaskSummary>, responding: Boolean): String? {
    val collabModes = THINKING_COLLAB_MODES
    val matched = tasks.filter { task ->
        task.mode.lowercase() in collabModes && (task.childCount > 0 || task.mode.lowercase() in setOf("parallel", "pipeline", "debate"))
    }
    val task = matched.firstOrNull { !it.status.isTerminalTaskStatus() } ?: matched.firstOrNull()
    if (task == null) {
        val delegates = tasks.filter { it.mode.equals("single", ignoreCase = true) && it.childCount == 0 }
        if (delegates.isEmpty()) return null
        val completed = delegates.count { it.status.equals("completed", ignoreCase = true) }
        val failed = delegates.count { it.status.lowercase() in setOf("failed", "timeout") }
        val suffix = when {
            failed > 0 -> " · $failed 失败"
            completed == delegates.size -> " · 完成"
            delegates.all { it.status.isTerminalTaskStatus() } -> " · 已结束"
            else -> ""
        }
        return "子代理 · $completed/${delegates.size}$suffix"
    }
    val done = task.status.isTerminalTaskStatus()
    val mode = task.mode.lowercase()
    val total = task.childCount.coerceAtLeast(1)
    val completed = task.completedChildren.coerceIn(0, total)
    val round = (task.progress * total).roundToInt().coerceIn(1, total)
    val body = when (mode) {
        "parallel" -> "并行 · $completed/$total"
        "pipeline" -> if (done) "流水线 · $completed/$total" else "流水线 · 第 ${completed.coerceAtLeast(1)} 步"
        "debate" -> if (done) "辩论 · $completed 轮" else "辩论 · 第 $round 轮"
        "autonomy_queue" -> "黑板 · $total 人"
        else -> "协作 · $completed/$total"
    }
    return if (done) "$body · 完成" else body
}

@Composable
private fun rememberCollabTasks(steps: List<ChatBubble>, tasks: List<TaskSummary>, sessionId: String): List<TaskSummary> {
    var result by remember(steps, tasks, sessionId) { mutableStateOf(emptyList<TaskSummary>()) }
    LaunchedEffect(steps, tasks, sessionId) {
        result = withContext(Dispatchers.Default) { collabTasksForTurn(steps, tasks, sessionId) }
    }
    return result
}

internal fun buildTimeline(bubbles: List<ChatBubble>): List<ChatTimelineItem> {
    val result = mutableListOf<ChatTimelineItem>()
    val steps = mutableListOf<ChatBubble>()
    val usedKeys = mutableSetOf<String>()
    fun uniqueKey(base: String): String {
        // Keep server-supplied IDs separate from the LazyColumn's fixed rows.
        val prefix = "timeline:${base.ifBlank { "item" }}"
        var candidate = prefix
        var suffix = 1
        while (!usedKeys.add(candidate)) {
            candidate = "$prefix-$suffix"
            suffix++
        }
        return candidate
    }
    fun flushSteps() {
        val visible = visibleProcessSteps(steps)
        if (visible.isNotEmpty()) {
            // Reasoning never leaves the fold. The stream keeps the one-line
            // summary on the fold header; the round that is still growing uses
            // the bounded pane inside it.
            result += ChatTimelineItem.Process(visible, uniqueKey(visible.first().id))
            steps.clear()
        }
    }

    bubbles.forEach { bubble ->
        if (bubble.role == "reasoning" || bubble.role == "tool" || bubble.role == "compact" ||
            bubble.toolName != null || (bubble.role == "assistant" && bubble.isIntermediate)) {
            steps += bubble
        } else {
            flushSteps()
            result += ChatTimelineItem.Message(bubble, uniqueKey(bubble.id))
        }
    }
    flushSteps()
    return result
}

/**
 * Reuse the existing timeline while a streaming answer replaces its last
 * bubble. History/tool changes still take the full projection path because
 * they can change process-fold boundaries.
 */
internal class ChatTimelineCache {
    private var bubbles: List<ChatBubble>? = null
    private var timeline: List<ChatTimelineItem> = emptyList()

    /** Keys, days and neighboring rows stay valid through text-only updates. */
    var layoutTimeline: List<ChatTimelineItem> = emptyList()
        private set
    var layoutBubbles: List<ChatBubble> = emptyList()
        private set

    fun update(next: List<ChatBubble>): List<ChatTimelineItem> {
        val previous = bubbles
        if (next === previous) return timeline
        val replacement = next as? ReplacedBubbleList
        val updatedTail = replacement
            ?.takeIf {
                it.source === previous ||
                    (previous is ReplacedBubbleList &&
                        previous.source === it.source &&
                        previous.replacementIndex == it.replacementIndex)
            }
            ?.let { replaceLastBubble(previous, it) }
        if (updatedTail == null) {
            layoutBubbles = next
            layoutTimeline = buildTimeline(next)
            timeline = layoutTimeline
        } else {
            timeline = TimelineWithTail(layoutTimeline, updatedTail)
        }
        bubbles = next
        return timeline
    }

    private fun replaceLastBubble(previous: List<ChatBubble>?, change: ReplacedBubbleList): ChatTimelineItem? {
        if (change.replacementIndex != change.source.lastIndex) return null
        val before = previous?.lastOrNull() ?: return null
        val after = change.replacement
        if (before.id != after.id || before.role != after.role || before.createdAt != after.createdAt ||
            before.isIntermediate != after.isIntermediate ||
            (before.openUi?.nodes?.isNotEmpty() == true) != (after.openUi?.nodes?.isNotEmpty() == true) ||
            (before.toolName == null) != (after.toolName == null) ||
            isTurnStatusPlaceholder(before) != isTurnStatusPlaceholder(after) ||
            before.content.isBlank() != after.content.isBlank()
        ) return null

        return when (val item = timeline.lastOrNull()) {
            is ChatTimelineItem.Message -> item.copy(bubble = after).takeIf { item.bubble.id == before.id }
            is ChatTimelineItem.Process -> {
                if (item.steps.lastOrNull()?.id != before.id) return null
                item.copy(steps = item.steps.dropLast(1) + after)
            }
            null -> null
        }
    }

    private class TimelineWithTail(
        private val base: List<ChatTimelineItem>,
        private val tail: ChatTimelineItem,
    ) : AbstractList<ChatTimelineItem>() {
        override val size: Int get() = base.size

        override fun get(index: Int): ChatTimelineItem = if (index == lastIndex) tail else base[index]

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other is TimelineWithTail && base === other.base) return tail == other.tail
            return super.equals(other)
        }
    }
}

@Composable
fun ChatScreen(
    state: AppUiState,
    vm: AppViewModel,
    railOccupied: Boolean = false,
    onOpenSettings: () -> Unit = {},
    navigationContent: (@Composable (onSelect: (AppDestination) -> Unit, onClose: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val trial = remember { ChatTrial(context.applicationContext) }
    var showAttachmentOptions by remember { mutableStateOf(false) }
    val pickerRequests = vm.chatPickerRequests
    var pendingVoiceTarget by remember { mutableStateOf<CaptureTarget?>(null) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var voiceLocked by remember { mutableStateOf(false) }
    var voicePaused by remember { mutableStateOf(false) }
    var voicePausedAtMs by remember { mutableStateOf<Long?>(null) }
    var holdPhase by remember { mutableStateOf(HoldTalkPhase.Idle) }
    var lockProgress by remember { mutableFloatStateOf(0f) }
    var recordingStartedAtMs by remember { mutableStateOf<Long?>(null) }
    var recordingElapsedSec by remember { mutableStateOf(0) }
    var captureHint by remember { mutableStateOf<String?>(null) }
    val voiceRecorder = remember { VoiceRecorder() }
    var recordingId by remember { mutableIntStateOf(0) }
    var voiceOrigin by remember { mutableStateOf<AppUiState?>(null) }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val visualPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        val origin = pickerRequests.visualOrigin
        pickerRequests.visualOrigin = null
        if (origin != null && vm.chatCurrent(origin) && uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            vm.addPickedMedia(context.contentResolver, uris)
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val origin = pickerRequests.fileOrigin
        pickerRequests.fileOrigin = null
        if (origin != null && vm.chatCurrent(origin) && uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            vm.addPickedMedia(context.contentResolver, uris)
        }
    }
    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val target = pickerRequests.cameraTarget
        pickerRequests.cameraTarget = null
        val origin = pickerRequests.cameraOrigin
        pickerRequests.cameraOrigin = null
        if (target == null) return@rememberLauncherForActivityResult
        if (origin == null || !vm.chatCurrent(origin)) {
            target.file.delete()
            return@rememberLauncherForActivityResult
        }
        if (success && target.file.exists() && target.file.length() > 0L) {
            vm.addPickedMedia(context.contentResolver, listOf(target.uri))
            captureHint = null
        } else {
            target.file.delete()
            captureHint = "拍照取消或失败"
        }
    }

    fun launchCameraCapture() {
        if (isRecordingVoice) {
            pickerRequests.cameraOrigin = null
            captureHint = "请先结束录音"
            return
        }
        val target = CaptureMediaStore.newPhotoTarget(context)
        pickerRequests.cameraTarget = target
        runCatching { takePictureLauncher.launch(target.uri) }.onFailure {
            pickerRequests.cameraTarget = null
            pickerRequests.cameraOrigin = null
            target.file.delete()
            captureHint = "无法打开相机"
        }
    }

    fun startVoiceCapture(locked: Boolean) {
        if (isRecordingVoice) return
        val target = CaptureMediaStore.newVoiceTarget(context)
        runCatching {
            voiceRecorder.start(context, target.file)
            pendingVoiceTarget = target
            voiceOrigin = state
            recordingId++
            isRecordingVoice = true
            // A tap or permission dialog has no pending hold-release gesture.
            if (locked) voiceLocked = true
            recordingStartedAtMs = System.currentTimeMillis()
            recordingElapsedSec = 0
            captureHint = null
        }.onFailure {
            target.file.delete()
            pendingVoiceTarget = null
            isRecordingVoice = false
            recordingStartedAtMs = null
            voiceLocked = false
            captureHint = "无法开始录音"
        }
    }

    fun stopVoiceCapture(cancel: Boolean) {
        if (!isRecordingVoice && pendingVoiceTarget == null) return
        val target = pendingVoiceTarget
        val origin = voiceOrigin
        voiceOrigin = null
        pendingVoiceTarget = null
        isRecordingVoice = false
        voiceLocked = false
        voicePaused = false
        voicePausedAtMs = null
        holdPhase = HoldTalkPhase.Idle
        lockProgress = 0f
        recordingStartedAtMs = null
        recordingElapsedSec = 0
        val current = origin != null && vm.chatCurrent(origin)
        if (cancel || !current) {
            voiceRecorder.cancel()
            target?.file?.delete()
            if (current) captureHint = "已取消录音"
            return
        }
        val file = voiceRecorder.stop()
        if (file != null && target != null) {
            vm.sendVoiceMessage(context.contentResolver, target.uri, target.displayName, target.mimeType)
            captureHint = null
        } else {
            target?.file?.delete()
            captureHint = "录音太短或失败"
        }
    }

    fun noteLockHint() {
        val next = nextLockHintCount(state.settings.voiceLockHintShown) ?: return
        vm.updateSettings { it.copy(voiceLockHintShown = next) }
    }

    fun notePauseHint() {
        if (!nextPauseHintSeen(state.settings.voicePauseHintSeen)) return
        vm.updateSettings { it.copy(voicePauseHintSeen = true) }
    }

    fun toggleVoicePause() {
        val now = System.currentTimeMillis()
        if (voicePaused) {
            voiceRecorder.resume()
            // Move the start forward by the paused span so the timer resumes where it stopped.
            voicePausedAtMs?.let { pausedAt -> recordingStartedAtMs = recordingStartedAtMs?.plus(now - pausedAt) }
            voicePausedAtMs = null
            voicePaused = false
        } else {
            voiceRecorder.pause()
            voicePausedAtMs = now
            voicePaused = true
            notePauseHint()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val origin = pickerRequests.cameraOrigin
        if (granted && origin != null && vm.chatCurrent(origin)) {
            launchCameraCapture()
        } else {
            pickerRequests.cameraOrigin = null
            if (origin != null && vm.chatCurrent(origin)) captureHint = "需要相机权限才能拍照"
        }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val origin = pickerRequests.microphoneOrigin
        pickerRequests.microphoneOrigin = null
        if (origin != null && vm.chatCurrent(origin)) {
            if (granted) startVoiceCapture(locked = true) else {
                voiceLocked = false
                captureHint = "需要麦克风权限才能录音"
            }
        }
    }

    fun requestCameraCapture() {
        if (pickerRequests.cameraOrigin != null || isRecordingVoice) return
        pickerRequests.cameraOrigin = state
        if (hasPermission(Manifest.permission.CAMERA)) launchCameraCapture()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun requestVoiceCapture(locked: Boolean = true) {
        if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
            startVoiceCapture(locked)
        } else if (pickerRequests.microphoneOrigin == null) {
            pickerRequests.microphoneOrigin = state
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun requestVisualPick() {
        if (pickerRequests.visualOrigin != null) return
        pickerRequests.visualOrigin = state
        runCatching {
            visualPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }.onFailure {
            pickerRequests.visualOrigin = null
            captureHint = "无法打开相册"
        }
    }

    fun requestFilePick() {
        if (pickerRequests.fileOrigin != null) return
        pickerRequests.fileOrigin = state
        runCatching { filePicker.launch(arrayOf("*/*")) }.onFailure {
            pickerRequests.fileOrigin = null
            captureHint = "无法打开文件选择器"
        }
    }

    LaunchedEffect(state.taskConnection, state.settings.sessionId, state.settings.wsUrl,
        state.settings.standaloneApiBase, state.settings.standaloneApiKey) {
        if (voiceOrigin?.let { !vm.chatCurrent(it) } == true) stopVoiceCapture(cancel = true)
    }

    var sessionPaneExpanded by rememberSaveable { mutableStateOf(true) }
    // Phones have navigation on the left, chat in the center, and sessions on
    // the right. Layouts with a navigation rail retain the two-page session/chat surface.
    val hasNavigation = navigationContent != null
    val sessionsPage = compactSessionsPage(hasNavigation)
    val compactPagerState = rememberPagerState(
        initialPage = CompactChatPage,
        pageCount = { compactPagerPageCount(hasNavigation) },
    )
    val compactPagerScope = rememberCoroutineScope()
    val sessionListState = rememberLazyListState()
    val compactPagerDiagnosticsEnabled = LocalConfiguration.current.screenWidthDp < 700
    LaunchedEffect(state.performanceDiagnosticsActive, compactPagerState) {
        if (!state.performanceDiagnosticsActive || !compactPagerDiagnosticsEnabled) return@LaunchedEffect
        launch {
            snapshotFlow { compactPagerState.currentPage to compactPagerState.isScrollInProgress }
                .distinctUntilChanged()
                .collect { (_, scrolling) ->
                    if (scrolling) {
                        PerfProbe.shared.bumpCounter("scroll.compact_pager_page_changes")
                    }
                }
        }
        snapshotFlow { compactPagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) return@collect
                val tracker = PerfFrameTracker(
                    section = "scroll.compact_pager",
                    extraAttributes = mapOf("pager" to "chat"),
                    counterName = "scroll.compact_pager_page_changes",
                )
                tracker.begin()
                while (compactPagerState.isScrollInProgress) {
                    withFrameNanos { frameNanos -> tracker.frame(frameNanos) }
                }
                tracker.end()
            }
    }
    val sessionPaneWidth = 304.dp
    var renameTarget by remember { mutableStateOf<RuntimeSession?>(null) }
    var renameText by remember { mutableStateOf("") }
    var createSessionOpen by remember { mutableStateOf(false) }
    var createSessionTitle by remember { mutableStateOf("") }
    var createSessionProject by remember { mutableStateOf<String?>(null) }
    fun requestCreateSession(project: String? = null) {
        createSessionProject = project
        createSessionTitle = ""
        createSessionOpen = true
    }
    var projectTarget by remember { mutableStateOf<RuntimeSession?>(null) }
    var projectText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<RuntimeSession?>(null) }
    var actionSession by remember { mutableStateOf<RuntimeSession?>(null) }

    LaunchedEffect(isRecordingVoice, recordingStartedAtMs, voicePaused) {
        val started = recordingStartedAtMs ?: return@LaunchedEffect
        if (!isRecordingVoice || voicePaused) return@LaunchedEffect
        while (true) {
            recordingElapsedSec = ((System.currentTimeMillis() - started) / 1000L).toInt().coerceAtLeast(0)
            kotlinx.coroutines.delay(250)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (voiceRecorder.isRecording) {
                voiceRecorder.cancel()
            }
        }
    }

    LaunchedEffect(captureHint) {
        val hint = captureHint ?: return@LaunchedEffect
        kotlinx.coroutines.delay(2500)
        if (captureHint == hint) captureHint = null
    }
    LaunchedEffect(state.settings.sessionId, state.taskConnection, state.settings.mainReturnMode) {
        vm.visitConversation()
    }
    LaunchedEffect(state.settings.sessionId) {
        if (state.contextInspect == null && !state.contextInspectLoading && state.contextInspectError == null) {
            vm.refreshContextInspect()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drawerBackground = CloverTheme.colors.surfaceAlt.copy(
            alpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f,
        )
        // Fixed session pane only when the remaining chat area stays usable.
        val usePermanentSessionPane =
            maxWidth >= 900.dp &&
                (maxWidth - sessionPaneWidth - (if (railOccupied) AppNavRailWidth else 0.dp)) >= MinMainContentWidth

        val sessionDrawer: @Composable (Boolean) -> Unit = { showClose ->
            val drawerOpen = usePermanentSessionPane && sessionPaneExpanded ||
                !usePermanentSessionPane && compactPagerState.currentPage == sessionsPage
            SessionDrawer(
                trial = trial,
                isCurrent = { vm.chatCurrent(state) },
                liveSessions = { vm.ui.value.sessions },
                onEdit = { edit ->
                    when (edit) {
                        is DrawerEdit.Create -> {
                            vm.createSession(edit.title, edit.project)
                            if (!usePermanentSessionPane) {
                                compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
                            }
                        }
                        is DrawerEdit.Rename -> vm.renameSession(edit.id, edit.title)
                        is DrawerEdit.Project -> vm.setSessionProject(edit.id, edit.project)
                        is DrawerEdit.Pin -> vm.setSessionPinned(edit.id, edit.pinned)
                        is DrawerEdit.Delete -> vm.deleteSession(edit.id)
                    }
                },
                state = state,
                drawerOpen = drawerOpen,
                listState = sessionListState,
                onClose = {
                    if (usePermanentSessionPane) sessionPaneExpanded = false
                    else compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
                },
                onSelect = { id ->
                    vm.selectSession(id)
                    if (!usePermanentSessionPane) {
                        compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
                    }
                },
                onCreate = { requestCreateSession() },
                onCreateInGroup = { name -> requestCreateSession(projectForNewSession(name)) },
                onQueryChange = vm::updateSessionQuery,
                onRename = { session ->
                    renameTarget = session
                    renameText = session.title?.takeIf { it.isNotBlank() } ?: session.id
                },
                onProject = { session ->
                    projectTarget = session
                    projectText = session.project.orEmpty()
                },
                onPin = { session -> vm.setSessionPinned(session.id, !session.pinned) },
                onLongPress = { session -> actionSession = session },
                onRefresh = vm::refreshSessions,
                onDelete = { session -> deleteTarget = session },
                showClose = showClose,
            )
        }

        if (usePermanentSessionPane) {
            Row(Modifier.fillMaxSize()) {
                if (sessionPaneExpanded) {
                    Column(
                        Modifier
                            .width(sessionPaneWidth)
                            .widthIn(max = sessionPaneWidth)
                            .fillMaxHeight()
                            .background(drawerBackground)
                            .windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        sessionDrawer(true)
                    }
                }
                ChatConversation(
                    state = state,
                    vm = vm,
                    trial = trial,
                    visible = true,
                    showSessionMenu = !sessionPaneExpanded,
                    onOpenSessions = { sessionPaneExpanded = true },
                    onNewSession = { requestCreateSession() },
                    onOpenSettings = onOpenSettings,
                    showAttachmentOptions = showAttachmentOptions,
                    onToggleAttachment = { showAttachmentOptions = !showAttachmentOptions },
                    onCameraCapture = {
                        showAttachmentOptions = false
                        requestCameraCapture()
                    },
                    onVoiceCapture = {
                        showAttachmentOptions = false
                        requestVoiceCapture()
                    },
                    onVisualPick = {
                        showAttachmentOptions = false
                        requestVisualPick()
                    },
                    onFilePick = {
                        showAttachmentOptions = false
                        requestFilePick()
                    },
                    onExpandDraft = {
                        showAttachmentOptions = false
                        vm.expandComposer()
                    },
                    isRecordingVoice = isRecordingVoice,
                    voiceLocked = voiceLocked,
                    voicePaused = voicePaused,
                    holdPhase = holdPhase,
                    lockProgress = lockProgress,
                    recordingElapsedSec = recordingElapsedSec,
                    recordingId = recordingId,
                    captureHint = captureHint,
                    onHoldTalk = { phase, progress, pastSlop ->
                        holdPhase = phase
                        lockProgress = progress
                        if (phase == HoldTalkPhase.Locking && progress >= 1f && !voiceLocked) {
                            voiceLocked = true
                            noteLockHint()
                        }
                        if (pastSlop && !isRecordingVoice) requestVoiceCapture(locked = false)
                    },
                    micGranted = hasPermission(Manifest.permission.RECORD_AUDIO),
                    onHoldRelease = { phase, pastSlop ->
                        if (voiceLocked) return@ChatConversation
                        if (holdTalkTapWasAccidental(phase, pastSlop)) {
                            holdPhase = HoldTalkPhase.Idle
                            return@ChatConversation
                        }
                        stopVoiceCapture(cancel = !holdTalkReleaseSends(phase))
                    },
                    onPauseVoice = ::toggleVoicePause,
                    voiceLevel = voiceRecorder::level,
                    onStopVoice = { stopVoiceCapture(cancel = false) },
                    onCancelVoice = { stopVoiceCapture(cancel = true) },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            val focusManager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(compactPagerState.settledPage) {
                focusManager.clearFocus()
                keyboard?.hide()
            }
            BackHandler(enabled = compactPagerState.currentPage != CompactChatPage) {
                compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
            }
            val inheritedOpenNavigation = LocalOpenNavigationDrawer.current
            val openNavigation: (() -> Unit)? = if (navigationContent != null) {
                { compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactNavPage) }; Unit }
            } else inheritedOpenNavigation
            CompositionLocalProvider(LocalOpenNavigationDrawer provides openNavigation) {
                HorizontalPager(
                    state = compactPagerState,
                    modifier = Modifier.fillMaxSize(),
                    // Chat sits between navigation and the session list, so a
                    // prefetch of 1 keeps all three pages composed. The chat page
                    // owns the timeline and the streaming bubble, and both kept
                    // running while the reader was on another page.
                    beyondViewportPageCount = 0,
                    pageSpacing = 0.dp,
                ) { page ->
                    if (page == CompactNavPage && navigationContent != null) {
                        navigationContent(
                            { destination ->
                                compactPagerScope.launch {
                                    // Reset before leaving chat so returning never reopens navigation.
                                    compactPagerState.scrollToPage(CompactChatPage)
                                    vm.navigate(destination)
                                }
                            },
                            { compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) } },
                        )
                    } else if (page == sessionsPage) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(drawerBackground)
                                .windowInsetsPadding(WindowInsets.safeDrawing),
                        ) {
                            sessionDrawer(true)
                        }
                    } else {
                        ChatConversation(
                            state = state,
                            vm = vm,
                            trial = trial,
                            visible = compactPagerState.currentPage == CompactChatPage,
                            showSessionMenu = true,
                            onOpenSessions = {
                                compactPagerScope.launch { compactPagerState.animateScrollToPage(sessionsPage) }
                            },
                            onNewSession = { requestCreateSession() },
                            onOpenSettings = onOpenSettings,
                            showAttachmentOptions = showAttachmentOptions,
                            onToggleAttachment = { showAttachmentOptions = !showAttachmentOptions },
                            onCameraCapture = {
                                showAttachmentOptions = false
                                requestCameraCapture()
                            },
                            onVoiceCapture = {
                                showAttachmentOptions = false
                                requestVoiceCapture()
                            },
                            onVisualPick = {
                                showAttachmentOptions = false
                                requestVisualPick()
                            },
                            onFilePick = {
                                showAttachmentOptions = false
                                requestFilePick()
                            },
                            onExpandDraft = {
                                showAttachmentOptions = false
                                vm.expandComposer()
                            },
                            isRecordingVoice = isRecordingVoice,
                            voiceLocked = voiceLocked,
                            voicePaused = voicePaused,
                            holdPhase = holdPhase,
                            lockProgress = lockProgress,
                            recordingElapsedSec = recordingElapsedSec,
                            recordingId = recordingId,
                            captureHint = captureHint,
                            onHoldTalk = { phase, progress, pastSlop ->
                                holdPhase = phase
                                lockProgress = progress
                                if (phase == HoldTalkPhase.Locking && progress >= 1f && !voiceLocked) {
                                    voiceLocked = true
                                    noteLockHint()
                                }
                                if (pastSlop && !isRecordingVoice) requestVoiceCapture(locked = false)
                            },
                            micGranted = hasPermission(Manifest.permission.RECORD_AUDIO),
                            onHoldRelease = { phase, pastSlop ->
                                if (voiceLocked) return@ChatConversation
                                if (holdTalkTapWasAccidental(phase, pastSlop)) {
                                    holdPhase = HoldTalkPhase.Idle
                                    return@ChatConversation
                                }
                                stopVoiceCapture(cancel = !holdTalkReleaseSends(phase))
                            },
                            onPauseVoice = ::toggleVoicePause,
                            voiceLevel = voiceRecorder::level,
                            onStopVoice = { stopVoiceCapture(cancel = false) },
                            onCancelVoice = { stopVoiceCapture(cancel = true) },
                        )
                    }
                }
            }
        }

        if (createSessionOpen) {
            val projectLabel = createSessionProject?.takeIf { it.isNotBlank() }
            AlertDialog(
                onDismissRequest = { createSessionOpen = false },
                title = { Text(if (projectLabel == null) "新建会话" else "在「$projectLabel」新建") },
                text = {
                    OutlinedTextField(
                        value = createSessionTitle,
                        onValueChange = { createSessionTitle = it },
                        singleLine = true,
                        label = { Text("会话标题") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = createSessionTitle.trim().isNotEmpty(),
                        onClick = {
                            val title = createSessionTitle.trim()
                            if (title.isEmpty()) return@TextButton
                            vm.createSession(title, createSessionProject)
                            createSessionOpen = false
                            if (!usePermanentSessionPane) {
                                compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
                            }
                        },
                    ) { Text("创建") }
                },
                dismissButton = {
                    TextButton(onClick = { createSessionOpen = false }) { Text("取消") }
                },
            )
        }
    }

    renameTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名会话") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.renameSession(session.id, renameText)
                        renameTarget = null
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }

    projectTarget?.let { session ->
        val knownProjects = state.sessions.mapNotNull { it.project?.trim()?.takeIf { name -> name.isNotEmpty() } }.distinct()
        AlertDialog(
            onDismissRequest = { projectTarget = null },
            title = { Text("项目分类") },
            text = {
                Column {
                    OutlinedTextField(
                        value = projectText,
                        onValueChange = { projectText = it },
                        singleLine = true,
                        label = { Text("项目名") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (knownProjects.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        knownProjects.take(8).forEach { name ->
                            TextButton(onClick = { projectText = name }) { Text(name) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.setSessionProject(session.id, projectText)
                        projectTarget = null
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        vm.setSessionProject(session.id, "")
                        projectTarget = null
                    },
                ) { Text("清除") }
            },
        )
    }

    deleteTarget?.let { session ->
        val title = session.title?.takeIf { it.isNotBlank() } ?: session.id
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除会话") },
            text = { Text("删除「$title」后，服务端记录和本地缓存都会去掉。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteSession(session.id)
                        deleteTarget = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }

    actionSession?.let { session ->
        val title = session.title?.takeIf { it.isNotBlank() } ?: session.id
        AlertDialog(
            onDismissRequest = { actionSession = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        vm.setSessionPinned(session.id, !session.pinned)
                        actionSession = null
                    }) { Text(if (session.pinned) "取消置顶" else "置顶") }
                    if (!isFixedRoleSession(session)) {
                        TextButton(onClick = {
                            projectTarget = session
                            projectText = session.project.orEmpty()
                            actionSession = null
                        }) { Text("项目分类") }
                    }
                    TextButton(onClick = {
                        renameTarget = session
                        renameText = session.title?.takeIf { it.isNotBlank() } ?: session.id
                        actionSession = null
                    }) { Text("修改名称") }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = session
                        actionSession = null
                    },
                ) { Text("删除会话") }
            },
            dismissButton = {
                TextButton(onClick = { actionSession = null }) { Text("取消") }
            },
        )
    }

}

@Composable
private fun ChatConversation(
    trial: ChatTrial,
    visible: Boolean,
    state: AppUiState,
    vm: AppViewModel,
    showSessionMenu: Boolean,
    onOpenSessions: () -> Unit,
    onNewSession: () -> Unit,
    onOpenSettings: () -> Unit,
    showAttachmentOptions: Boolean,
    onToggleAttachment: () -> Unit,
    onCameraCapture: () -> Unit,
    onVoiceCapture: () -> Unit,
    onVisualPick: () -> Unit,
    onFilePick: () -> Unit,
    onExpandDraft: () -> Unit,
    isRecordingVoice: Boolean,
    voiceLocked: Boolean,
    voicePaused: Boolean,
    holdPhase: HoldTalkPhase,
    lockProgress: Float,
    recordingElapsedSec: Int,
    recordingId: Int,
    captureHint: String?,
    onHoldTalk: (HoldTalkPhase, Float, Boolean) -> Unit,
    onHoldRelease: (HoldTalkPhase, Boolean) -> Unit,
    micGranted: Boolean,
    onPauseVoice: () -> Unit,
    voiceLevel: () -> Float,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CloverTheme.colors
    val context = LocalContext.current
    var browserUrl by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        chatLinkOpener = { browserUrl = it }
        onDispose { chatLinkOpener = null }
    }
    browserUrl?.let { InAppBrowser(it) { browserUrl = null } }
    val messageSpeaker = remember { MessageSpeaker(context) }
    DisposableEffect(messageSpeaker) {
        onDispose { messageSpeaker.release() }
    }
    val recap = state.sessionRecap?.takeIf {
        it.sessionId == state.settings.sessionId && it.endpoint == state.settings.apiBase
    }?.text?.takeIf { it.isNotBlank() }
    var recapCollapsed by rememberSaveable(state.settings.apiBase, state.settings.sessionId) { mutableStateOf(true) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.settings.apiBase, state.settings.sessionId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshSessions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        // Also refresh when reopening this page while the Activity stays resumed.
        vm.refreshSessions()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    val tabs = remember(vm, state.taskConnection, state.settings.connectionMode) {
        vm.tabOwner.forConnection(state.taskConnection, state.settings.connectionMode)
    }
    var deckOpen by remember(tabs, visible) { mutableStateOf(false) }
    var scaleOpen by remember(tabs, state.settings.sessionId) { mutableStateOf(false) }
    val sessionKey = state.settings.sessionId
    val fixedIds = remember(state.sessions) {
        state.sessions.filter(::isFixedRoleSession).mapTo(mutableSetOf()) { it.id }
    }
    LaunchedEffect(tabs, sessionKey, fixedIds) {
        if (sessionKey !in fixedIds) tabs.visit(sessionKey)
    }
    var showThinkingSheet by rememberSaveable(state.settings.sessionId) { mutableStateOf(false) }
    var selectedThinkingSteps by remember(state.settings.sessionId) { mutableStateOf<List<ChatBubble>>(emptyList()) }
    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.consumeSnackbar()
    }
    LaunchedEffect(state.attachmentNotice?.text, state.attachmentNotice?.openUri) {
        val notice = state.attachmentNotice ?: return@LaunchedEffect
        if (!notice.isComplete && !notice.isError) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = notice.text,
            actionLabel = notice.openUri?.let { "打开" },
        )
        if (result == SnackbarResult.ActionPerformed && notice.openUri != null) {
            vm.openDownloadedAttachment(context, notice.openUri, notice.mimeType)
        }
    }
    val imageHeaders = remember(state.settings.apiKey, state.settings.useBearer) {
        if (state.settings.apiKey.isBlank()) emptyMap()
        else if (state.settings.useBearer) mapOf("Authorization" to "Bearer ${state.settings.apiKey}")
        else mapOf("X-API-Key" to state.settings.apiKey)
    }
    LaunchedEffect(showModelSheet) {
        if (showModelSheet) {
            vm.loadModels()
            vm.loadModelEffort()
        }
    }
    val searchIdentity = remember(state.settings.apiBase, state.settings.apiKey, state.settings.useBearer,
        state.settings.sessionId, state.settings.connectionMode) {
        listOf(state.settings.apiBase, state.settings.apiKey, state.settings.useBearer,
            state.settings.sessionId, state.settings.connectionMode)
    }
    val sessionSearch = vm.sessionSearch
    remember(searchIdentity) { sessionSearch.bind(searchIdentity) }
    var sessionSearchOpen by sessionSearch::open
    var sessionSearchQuery by sessionSearch::query
    var sessionSearchTab by sessionSearch::tab
    var selectedSearchRowKey by sessionSearch::selectedRowKey
    var searchHistoryRetry by remember(searchIdentity, sessionSearchQuery.trim()) { mutableStateOf(0) }
    val timelineCache = remember { ChatTimelineCache() }
    val timeline = remember(state.bubbles) { timelineCache.update(state.bubbles) }
    val layoutTimeline = timelineCache.layoutTimeline
    val layoutBubbles = timelineCache.layoutBubbles
    val days = remember(layoutTimeline) {
        layoutTimeline.map { item ->
            val created = (item as? ChatTimelineItem.Message)?.bubble?.createdAt
            com.luckyagent.android.ui.util.messageDay(created)
        }
    }
    val displayRows = remember(layoutTimeline, days, state.readCursorMessageId) {
        com.luckyagent.android.ui.util.paintedChatRows(layoutTimeline.map { it.key }, days, state.readCursorMessageId)
    }
    val searchMatches = rememberTimelineSearchMatches(
        searchIdentity, timeline, sessionSearchQuery, sessionSearchTab, sessionSearchOpen,
    )
    val searchHits = searchMatches.orEmpty()
    val activeSearchHit = searchHits.firstOrNull { it.rowKey == selectedSearchRowKey } ?: searchHits.firstOrNull()
    val activeHitId = activeSearchHit?.rowKey
    LaunchedEffect(activeHitId) {
        if (activeHitId != null) selectedSearchRowKey = activeHitId
    }
    val searchHistoryStatus = rememberSearchHistoryStatus(
        searchIdentity, sessionSearchQuery, sessionSearchOpen, searchHistoryRetry,
    ) {
        if (state.settings.connectionMode == "standalone") Result.success(false)
        else vm.loadMoreHistoryForSearch(state.settings.sessionId, state.settings.apiBase, state.settings.apiKey)
    }
    var searchReturnIndex by sessionSearch::returnIndex
    var searchReturnOffset by sessionSearch::returnOffset
    var searchReturnRowKey by sessionSearch::returnRowKey
    var searchReturnFollowLatest by sessionSearch::returnFollowLatest
    fun searchReturnPosition(rows: List<com.luckyagent.android.ui.util.TimelineRow>): Pair<Int, Int> =
        com.luckyagent.android.ui.util.restoreScrollIndex(
            rows.map { it.key },
            com.luckyagent.android.ui.util.ScrollAnchor(
                messageId = searchReturnRowKey.orEmpty(),
                index = searchReturnIndex,
                offset = searchReturnOffset,
                followLatest = searchReturnFollowLatest,
            ),
            rows.lastIndex,
        )
    var followLatest by remember(tabs, sessionKey) {
        mutableStateOf(false)
    }
    val listState = remember(tabs, sessionKey) { LazyListState() }
    LaunchedEffect(state.performanceDiagnosticsActive, listState) {
        if (!state.performanceDiagnosticsActive) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) return@collect
                val tracker = PerfFrameTracker(
                    section = "scroll.chat",
                    counterName = "scroll.bubble_surface_reads",
                )
                tracker.begin()
                while (listState.isScrollInProgress) {
                    withFrameNanos { frameNanos -> tracker.frame(frameNanos) }
                }
                tracker.end()
            }
    }
    // Keep each departing session's rows available to its own disposal save.
    val latestDisplayRows by key(listState) { rememberUpdatedState(displayRows) }
    UserChatScrollEffect(listState) { followLatest = it && !sessionSearchOpen }
    val scrollScope = rememberCoroutineScope()
    val openSessionSearch: () -> Unit = {
        if (!sessionSearchOpen) {
            scaleOpen = false
            searchReturnIndex = listState.firstVisibleItemIndex
            searchReturnOffset = listState.firstVisibleItemScrollOffset
            searchReturnRowKey = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String
            searchReturnFollowLatest = followLatest
            followLatest = false
            sessionSearchOpen = true
        }
    }
    val closeSessionSearch: () -> Unit = {
        sessionSearchOpen = false
        followLatest = searchReturnFollowLatest
        if (!trial.enabled && !followLatest) scrollScope.launch {
            val (index, offset) = searchReturnPosition(latestDisplayRows)
            listState.scrollToItem(index, offset)
        }
    }
    val stepSessionSearch: (Int) -> Unit = { delta ->
        if (searchHits.isNotEmpty()) {
            val current = searchHits.indexOfFirst { it.rowKey == activeHitId }.coerceAtLeast(0)
            selectedSearchRowKey = searchHits[Math.floorMod(current + delta, searchHits.size)].rowKey
        }
    }
    val openNavigation = LocalOpenNavigationDrawer.current
    var flutterHoldActive by remember(searchIdentity) { mutableStateOf(false) }
    LaunchedEffect(visible, trial.enabled, voiceLocked) {
        if (flutterHoldActive && (!visible || !trial.enabled || voiceLocked)) {
            flutterHoldActive = false
            if (!voiceLocked) onCancelVoice()
        }
    }
    // System back closes in-session search first instead of leaving the app.
    BackHandler(enabled = sessionSearchOpen, onBack = closeSessionSearch)
    Box(Modifier.fillMaxSize()) {
    Column(
        modifier.fillMaxSize(),
    ) {
        if (trial.enabled) {
            val search = if (sessionSearchOpen) buildMap<String, Any> {
                put("query", sessionSearchQuery)
                put("tab", sessionSearchTab.name)
                put("label", activeSearchHit?.label.orEmpty())
                activeHitId?.let { put("key", it) }
                put("count", searchHits.size)
                put("position", searchHits.indexOfFirst { it.rowKey == activeHitId } + 1)
                put("retry", searchHistoryStatus == SearchHistoryStatus.Incomplete)
                put("status", when {
                    sessionSearchQuery.isBlank() -> "输入关键词"
                    searchHistoryStatus == SearchHistoryStatus.Incomplete -> "${searchHits.size} 条，历史搜索未完成"
                    searchMatches == null -> "搜索中…"
                    searchHistoryStatus == SearchHistoryStatus.Loading -> "${searchHits.size} 条，继续搜索历史…"
                    searchHits.isEmpty() -> "没有结果（已搜完）"
                    else -> "${searchHits.size} 条（已搜完）"
                })
            } else emptyMap()
            FlutterChat(
                state, vm, trial, visible,
                recording = if (isRecordingVoice) FlutterChatRecording(recordingId, recordingElapsedSec, voicePaused) else null,
                captureHint = captureHint,
                voiceLocked = voiceLocked,
                voicePhase = holdPhase.name,
                voiceLockProgress = lockProgress,
                timeline = timeline,
                chrome = FlutterChatChrome(showSessionMenu, openNavigation != null, search) { name, value ->
                    when (name) {
                        "topSessions" -> if (showSessionMenu) onOpenSessions()
                        "topNavigation" -> openNavigation?.invoke()
                        "topNew" -> onNewSession()
                        "topSettings" -> onOpenSettings()
                        "topCanvas" -> vm.navigate(AppDestination.Background)
                        "topConnect" -> if (state.settings.apiBase.isBlank() && value != "force") onOpenSettings()
                            else vm.connectSocket(force = true)
                        "topBrowser" -> {
                            val url = com.luckyagent.android.ui.components.typedBrowserUrl(value)
                            if (url == null || !com.luckyagent.android.ui.components.openSystemBrowser(context, url)) {
                                scrollScope.launch { snackbarHostState.showSnackbar(
                                    if (url == null) "这不是一个网页地址" else "没有可以打开网页的浏览器",
                                ) }
                            }
                        }
                        "searchOpen" -> openSessionSearch()
                        "searchClose" -> if (sessionSearchOpen) closeSessionSearch()
                        "searchQuery" -> if (sessionSearchOpen) {
                            sessionSearchQuery = value.take(1024)
                            selectedSearchRowKey = null
                        }
                        "searchTab" -> if (sessionSearchOpen) {
                            com.luckyagent.android.ui.util.SessionSearchTab.entries.firstOrNull { it.name == value }?.let {
                                sessionSearchTab = it
                                selectedSearchRowKey = null
                            }
                        }
                        "searchStep" -> if (sessionSearchOpen) {
                            value.toIntOrNull()?.takeIf { it == -1 || it == 1 }?.let(stepSessionSearch)
                        }
                        "searchRetry" -> if (sessionSearchOpen && searchHistoryStatus == SearchHistoryStatus.Incomplete) {
                            searchHistoryRetry++
                        }
                    }
                },
                onCapture = { action ->
                    when (action) {
                        "camera" -> onCameraCapture()
                        "photos" -> onVisualPick()
                        "files" -> onFilePick()
                        "voice" -> onVoiceCapture()
                        "voicePause" -> onPauseVoice()
                        "voiceSend" -> onStopVoice()
                        "voiceCancel" -> onCancelVoice()
                    }
                },
                onGesture = { action, value ->
                    when (action) {
                        "voiceHold" -> if (!voiceLocked) {
                            FlutterVoiceGesture.from(value)?.let { gesture ->
                                if (!micGranted) onVoiceCapture()
                                else {
                                    flutterHoldActive = true
                                    onHoldTalk(gesture.phase, gesture.progress, true)
                                }
                            }
                        }
                        "voiceRelease" -> if (flutterHoldActive) {
                            flutterHoldActive = false
                            if (!voiceLocked) FlutterVoiceGesture.from(value)?.let { gesture ->
                                onHoldRelease(gesture.phase, true)
                            } ?: onCancelVoice()
                        }
                        "voiceHoldCancel" -> if (flutterHoldActive) {
                            flutterHoldActive = false
                            if (!voiceLocked) onCancelVoice()
                        }
                    }
                },
                onSpeak = { messageSpeaker.speak(it) },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            return@Column
        }
        // Never restore a call or a pending permission grant into another chat.
        var callOpen by remember(
            visible, state.destination, state.taskConnection, searchIdentity, state.settings.wsUrl,
            state.settings.activeRuntimeEndpointId, isRecordingVoice,
        ) { mutableStateOf(false) }
        if (callOpen) VoiceCallDialog(state, vm, onDismiss = { callOpen = false })
        ChatTopBar(
            trial = trial,
            state = state,
            onMenu = onOpenSessions,
            showMenu = showSessionMenu,
            onNewSession = onNewSession,
            deckCount = tabs.visible(state.mainSessionId, sessionKey).count { it !in fixedIds },
            onDeck = { deckOpen = true },
            showScale = scaleOpen,
            onScale = if (remember(layoutTimeline) {
                layoutTimeline.any { it is ChatTimelineItem.Message && it.bubble.role.equals("user", true) }
            }) {
                { scaleOpen = !scaleOpen }
            } else null,
            onOpenSettings = onOpenSettings,
            onOpenModel = { showModelSheet = true },
            onOpenCanvas = { vm.navigate(AppDestination.Background) },
            onConnect = { vm.connectSocket(force = true) },
            onReconnect = { vm.connectSocket(force = true) },
            onVoiceCall = {
                if (isRecordingVoice || vm.chatPickerRequests.microphoneOrigin != null) {
                    vm.showSnackbar("请先结束语音消息录音")
                } else if (visible && vm.chatCurrent(state)) {
                    messageSpeaker.release()
                    callOpen = true
                }
            },
            searching = sessionSearchOpen,
            searchQuery = sessionSearchQuery,
            onSearchQuery = {
                sessionSearchQuery = it
                selectedSearchRowKey = null
            },
            onOpenSearch = openSessionSearch,
            onCloseSearch = closeSessionSearch,
            searchTab = sessionSearchTab,
            onSearchTab = {
                sessionSearchTab = it
                selectedSearchRowKey = null
            },
            onSearchStep = stepSessionSearch,
        )
        if (deckOpen) {
            SessionDeck(
                state, tabs, fixedIds,
                onOpen = { target ->
                    if (vm.chatCurrent(state) && target != sessionKey) vm.selectSession(target)
                    deckOpen = false
                },
                onHistory = { deckOpen = false; onOpenSessions() },
                onCreate = { deckOpen = false; onNewSession() },
                onDismiss = { deckOpen = false },
            )
        }
        ConversationDeliveryCards(state, vm)
        val proactiveBanner = state.proactiveBanners.firstOrNull()
        if (proactiveBanner != null) {
            ProactiveBannerCard(
                banner = proactiveBanner,
                onOpen = { vm.openProactiveBanner(proactiveBanner) },
                onDismiss = { vm.dismissProactiveBanner(proactiveBanner) },
            )
        }
        val workCard = remember(
            state.focusedWorkCardId,
            state.focusedWorkCardBackground,
            state.tasks,
            state.backgroundTasks,
            state.settings.sessionId,
            state.dismissedWorkCardIds,
        ) {
            visibleWorkCard(
                focusedId = state.focusedWorkCardId,
                focusedBackground = state.focusedWorkCardBackground,
                tasks = state.tasks,
                background = state.backgroundTasks,
                sessionId = state.settings.sessionId,
                dismissedIds = state.dismissedWorkCardIds,
            )
        }
        if (workCard != null) {
            WorkReturnCard(
                card = workCard,
                onClose = { vm.dismissWorkCard(workCard.id) },
                onCancel = { vm.cancelWorkCard(workCard.id) },
                onOpenResult = {
                    val session = workCard.sessionId
                    if (!session.isNullOrBlank()) vm.openSession(session)
                    if (workCard.terminal) vm.dismissWorkCard(workCard.id)
                },
                onOpenDetail = {
                    if (workCard.kind == WorkCardKind.Background) {
                        vm.selectBackgroundTask(workCard.id)
                        vm.navigate(AppDestination.Background)
                    } else {
                        vm.selectTask(workCard.id)
                        vm.navigate(AppDestination.Tasks)
                    }
                },
            )
        }
        // Keep the full session actions in a sheet. A quiet session needs no status panel.
        if (state.settings.showSessionCard &&
            !hiddenSessionCard(state.hiddenSessionCards, sessionKey, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)
        ) {
            val activeTask = remember(state.tasks, sessionKey) { sessionNavigationTask(tasksForSession(state.tasks, sessionKey)) }
            val activeJob = remember(state.backgroundTasks, sessionKey) { sessionNavigationBackground(backgroundForSession(state.backgroundTasks, sessionKey)) }
            val label = when {
                state.tasksError != null || state.backgroundError != null -> "任务状态读取失败"
                activeTask?.status?.taskIsActive() == true || activeTask?.status?.taskNeedsAttention() == true ||
                    activeJob?.state?.taskIsActive() == true || activeJob?.state?.taskNeedsAttention() == true ->
                    sessionProgressLabel(activeTask, activeJob)
                else -> null
            }
            if (label != null) {
                val open = LocalSessionTools.current
                TextButton(onClick = { open(SessionTool.Details) }, modifier = Modifier.fillMaxWidth()) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val scrollScope = rememberCoroutineScope()
        val refreshState = rememberPullToRefreshState()
        val latestAssistantId = remember(layoutBubbles) {
            layoutBubbles
                .lastOrNull { it.role.equals("assistant", ignoreCase = true) && !it.isIntermediate && it.content.isNotBlank() }
                ?.id
        }
        val retryableAssistantIds = remember(layoutBubbles) {
            var sawUser = false
            buildSet {
                for (bubble in layoutBubbles) {
                    if (bubble.role.equals("user", ignoreCase = true) && bubble.content.isNotBlank()) {
                        sawUser = true
                    } else if (sawUser && bubble.role.equals("assistant", ignoreCase = true)) {
                        add(bubble.id)
                    }
                }
            }
        }
        val atBottom by remember(listState) {
            derivedStateOf {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                lastVisible == null ||
                    (lastVisible.index >= listState.layoutInfo.totalItemsCount - 1 &&
                        lastVisible.offset + lastVisible.size <= listState.layoutInfo.viewportEndOffset + 48)
            }
        }
        val latestHistoryState by rememberUpdatedState(state.historyHasMore to state.historyLoadingMore)
        val latestTimeline by rememberUpdatedState(timeline)
        val approvalError = state.approvalsError?.takeIf { state.pendingApprovals.isEmpty() }
        val expectedItemCount = displayRows.size + 1 + if (approvalError != null) 1 else 0
        var restoredSession by remember(listState) { mutableStateOf("") }
        LaunchedEffect(listState) {
            var wasNearTop = false
            snapshotFlow {
                val historyMode = restoredSession == state.settings.sessionId && !followLatest && !sessionSearchOpen
                Triple(listState.firstVisibleItemIndex <= 2, historyMode, latestHistoryState)
            }.collect { (nearTop, historyMode, history) ->
                if (!historyMode) {
                    wasNearTop = false
                    return@collect
                }
                val (hasMore, loadingMore) = history
                if (nearTop && !wasNearTop && hasMore && !loadingMore) {
                    vm.loadMoreHistory()
                    wasNearTop = true
                } else if (!nearTop) {
                    wasNearTop = false
                }
            }
        }
        LaunchedEffect(listState) {
            @OptIn(FlowPreview::class)
            snapshotFlow { listState.isScrollInProgress to followLatest }
                .debounce(400)
                .collect { (scrolling, _) ->
                    // Writing the anchor on every pixel used to wake the VM during
                    // a fling. One write after the finger stops is enough to restore.
                    if (!scrolling && restoredSession == state.settings.sessionId) {
                        val searchPosition = if (sessionSearchOpen) searchReturnPosition(latestDisplayRows) else null
                        vm.saveScrollAnchor(
                            state.settings.sessionId,
                            searchPosition?.first ?: listState.firstVisibleItemIndex,
                            searchPosition?.second ?: listState.firstVisibleItemScrollOffset,
                            messageId = if (sessionSearchOpen) searchReturnRowKey.orEmpty() else
                                listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String ?: "",
                            followLatest = if (sessionSearchOpen) searchReturnFollowLatest else followLatest,
                        )
                        if (!listState.canScrollForward && !sessionSearchOpen) {
                            val tail = latestTimeline.lastOrNull()?.key
                            if (!tail.isNullOrBlank()) vm.saveReadCursor(state.settings.sessionId, tail)
                        }
                    }
                }
        }
        DisposableEffect(listState) {
            val sessionId = state.settings.sessionId
            onDispose {
                if (restoredSession == sessionId) {
                    val searchPosition = if (sessionSearchOpen) searchReturnPosition(latestDisplayRows) else null
                    tabs.save(sessionId, com.luckyagent.android.ui.util.ScrollAnchor(
                        messageId = if (sessionSearchOpen) searchReturnRowKey.orEmpty() else
                            listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String ?: "",
                        index = searchPosition?.first ?: listState.firstVisibleItemIndex,
                        offset = searchPosition?.second ?: listState.firstVisibleItemScrollOffset,
                        followLatest = if (sessionSearchOpen) searchReturnFollowLatest else followLatest,
                    ))
                    vm.saveScrollAnchor(
                        sessionId,
                        searchPosition?.first ?: listState.firstVisibleItemIndex,
                        searchPosition?.second ?: listState.firstVisibleItemScrollOffset,
                        messageId = if (sessionSearchOpen) searchReturnRowKey.orEmpty() else
                            listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String ?: "",
                        followLatest = if (sessionSearchOpen) searchReturnFollowLatest else followLatest,
                    )
                }
            }
        }
        // The row under the reader, by key. A prepended page keeps every key but
        // moves every index, so the old index no longer points at the same row.
        val visibleAnchor = remember(state.settings.sessionId) { mutableStateOf<Pair<String, Int>?>(null) }
        LaunchedEffect(listState) {
            snapshotFlow {
                listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String
            }
                .distinctUntilChanged()
                .collect { key ->
                    // Keyed on the row, not the pixel: a fling must not write state
                    // on every frame. The offset is read once, when the row changes.
                    if (key != null) visibleAnchor.value = key to listState.firstVisibleItemScrollOffset
                }
        }
        var appliedPrefixPush by remember(state.settings.sessionId) {
            mutableStateOf(state.historyPrefixPushes)
        }
        LaunchedEffect(state.settings.sessionId, state.historyPrefixPushes, timeline) {
            if (state.historyPrefixPushes == appliedPrefixPush) return@LaunchedEffect
            appliedPrefixPush = state.historyPrefixPushes
            val (anchorKey, anchorOffset) = visibleAnchor.value ?: return@LaunchedEffect
            if (followLatest || sessionSearchOpen) return@LaunchedEffect
            val index = displayRows.indexOfFirst { it.key == anchorKey }
            if (index < 0) return@LaunchedEffect
            // Same row, new index. Jump without animation so the rows above the
            // viewport appear above it instead of pushing it down.
            listState.requestScrollToItem(index, anchorOffset)
        }
        RestoreChatScrollEffect(
            listState = listState,
            sessionId = state.settings.sessionId,
            rows = displayRows,
            expectedItemCount = expectedItemCount,
            historyLoading = state.historyLoading,
            historyReady = vm.historyReadyFor(state.settings.sessionId, state.settings.apiBase, state.settings.apiKey),
            hasMessages = timeline.isNotEmpty(),
            anchor = tabs.anchor(sessionKey),
            followLatest = followLatest,
            restored = restoredSession == state.settings.sessionId,
            onRestored = { restoredSession = state.settings.sessionId },
        )
        FollowLatestEffect(
            listState, state.settings.sessionId, expectedItemCount,
            followLatest && restoredSession == state.settings.sessionId && !sessionSearchOpen,
        )

        var jumpSawUnread by remember(state.settings.sessionId) { mutableStateOf(false) }
        if (sessionSearchOpen) {
            val hits = searchHits
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                listOf(
                    com.luckyagent.android.ui.util.SessionSearchTab.Messages to "消息",
                    com.luckyagent.android.ui.util.SessionSearchTab.Media to "图片和文件",
                    com.luckyagent.android.ui.util.SessionSearchTab.Links to "链接",
                ).forEach { (tab, label) ->
                    TextButton(onClick = {
                        sessionSearchTab = tab
                        selectedSearchRowKey = null
                    }) { Text(label) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val searchStatusLabel = when {
                    sessionSearchQuery.isBlank() -> "输入关键词"
                    searchHistoryStatus == SearchHistoryStatus.Incomplete -> "${hits.size} 条，历史搜索未完成"
                    searchMatches == null -> "搜索中…"
                    searchHistoryStatus == SearchHistoryStatus.Loading -> "${hits.size} 条，继续搜索历史…"
                    hits.isEmpty() -> "没有结果（已搜完）"
                    else -> "${hits.size} 条（已搜完）"
                }
                Text(searchStatusLabel, color = palette.textTertiary, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
                if (searchHistoryStatus == SearchHistoryStatus.Incomplete) {
                    TextButton(onClick = { searchHistoryRetry += 1 }) { Text("重试") }
                }
            }
            activeSearchHit?.let { hit ->
                Text(
                    hit.label,
                    color = palette.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
        }
        val roleByKey = remember(layoutTimeline) {
            buildMap {
                for (item in layoutTimeline) {
                    if (item is ChatTimelineItem.Message) put(item.key, item.bubble.role)
                }
            }
        }
        val neighborEdges = remember(displayRows, roleByKey) {
            com.luckyagent.android.ui.util.bubbleNeighborEdges(displayRows, roleByKey)
        }
        val dayByMessageId = remember(layoutTimeline, days) {
            layoutTimeline.mapIndexedNotNull { index, item ->
                (item as? ChatTimelineItem.Message)?.let { item.key to days[index] }
            }.toMap()
        }
        SearchHitNavigationEffect(listState, displayRows, activeHitId, sessionSearchOpen, expectedItemCount)
        val turns = remember(scaleOpen, displayRows, layoutTimeline) {
            if (scaleOpen) loadedTurns(layoutTimeline, displayRows) else emptyList()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PullToRefreshBox(
                state = refreshState,
                isRefreshing = state.historyLoading || state.historyRefreshing,
                onRefresh = { vm.loadHistory(reset = true) },
                modifier = Modifier.fillMaxSize().padding(end = if (turns.isEmpty()) 0.dp else 48.dp),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = refreshState,
                        isRefreshing = state.historyLoading || state.historyRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                },
            ) {
                val indexByKey = remember(layoutTimeline) {
                    buildMap(layoutTimeline.size) {
                        layoutTimeline.forEachIndexed { index, item -> put(item.key, index) }
                    }
                }
                val lastProcess = remember(layoutTimeline) {
                    layoutTimeline.lastOrNull { it is ChatTimelineItem.Process } as? ChatTimelineItem.Process
                }
                val lastProcessKey = lastProcess?.key
                val ownerProcessKey = remember(layoutTimeline) {
                    lastProcess?.key?.takeIf { processOwnsTurn(lastProcess.steps, layoutTimeline) }
                }
                val settledVisibleKeys by remember(listState) {
                    derivedStateOf {
                        if (listState.isScrollInProgress) null
                        else listState.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.mapTo(hashSetOf()) { it.key }
                    }
                }
                val onDownloadAction = remember(vm, context) { { media: ChatMedia -> vm.downloadAttachment(context, media) } }
                val onCancelDownloadAction = remember(vm) { { media: ChatMedia -> vm.cancelAttachmentDownload(media) } }
                val onOpenFileAction = remember(vm, context) { { media: ChatMedia -> openSavedFile(context, vm, media) } }
                val downloadForAction = remember(vm) { { media: ChatMedia -> vm.downloadUiFor(media) } }
                val onQuoteAction = remember(vm) { { bubble: ChatBubble -> vm.quoteMessage(bubble) } }
                val onCopyAction = remember(vm, context) {
                    { bubble: ChatBubble ->
                        val copied = vm.copyBubbleText(bubble)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("luckyagent-message", copied))
                        vm.notifyCopied()
                    }
                }
                val historicalOpenUiIds = remember(layoutBubbles) { historicalOpenUiBubbleIds(layoutBubbles) }
                val sessionId = state.settings.sessionId
                val wsConnected = state.socketState == SocketState.Connected || state.socketState == SocketState.Running
                val canDeliver = wsConnected && !state.showingOfflineCache && state.settings.connectionMode != "standalone"
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = displayRows,
                        key = { it.key },
                        contentType = { row ->
                            when (row) {
                                is com.luckyagent.android.ui.util.UnreadSeparatorRow -> "unread"
                                is com.luckyagent.android.ui.util.DateSeparatorRow -> "date"
                                else -> when (indexByKey[row.key]?.let(layoutTimeline::get)) {
                                    is ChatTimelineItem.Process -> "process"
                                    is ChatTimelineItem.Message -> "message"
                                    null -> "empty"
                                }
                            }
                        },
                    ) { row ->
                        if (row is com.luckyagent.android.ui.util.UnreadSeparatorRow || row is com.luckyagent.android.ui.util.DateSeparatorRow) {
                            val label = when (row) {
                                is com.luckyagent.android.ui.util.UnreadSeparatorRow -> "${row.count} 条未读"
                                is com.luckyagent.android.ui.util.DateSeparatorRow -> row.label
                                else -> ""
                            }
                            Text(
                                label,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                color = palette.accent,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            return@items
                        }
                        val index = indexByKey[row.key] ?: return@items
                        val item = timeline[index]
                        when (item) {
                            is ChatTimelineItem.Message -> {
                            val edges = neighborEdges[item.key]
                            BubbleRow(
                                bundleMedia = item.bubble.attachments,
                                deliveryConnection = state.taskConnection,
                                deliverySession = sessionId.ifBlank { "android-main" },
                                bubble = item.bubble.fileSendPresentation(
                                    state.settings.apiBase,
                                    canDeliver && item.bubble.id !in historicalOpenUiIds,
                                ),
                                avatarFile = state.settings.avatarFile,
                                bubbleOpacity = state.settings.bubbleOpacity,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = state.settings.apiBase,
                                surfaceActive = bubbleSurfaceActive(settledVisibleKeys, item.key),
                                onDownload = onDownloadAction,
                                onCancelDownload = onCancelDownloadAction,
                                onOpenFile = onOpenFileAction,
                                downloadFor = downloadForAction,
                                onQuote = onQuoteAction,
                                onCopy = onCopyAction,
                                showActions = item.bubble.id == latestAssistantId,
                                onDelete = vm::deleteBubble,
                                onRetry = { vm.retryAssistantResponse(item.bubble.id) },
                                onRetryFromPartial = { vm.retryAssistantResponseFromPartial(item.bubble.id) },
                                canRetry = item.bubble.id in retryableAssistantIds,
                                onRetryOutbound = vm::retryOutboundMessage,
                                onSpeak = { bubble -> messageSpeaker.speak(bubble.content) },
                                onExpand = vm::expandTruncatedMessage,
                                expanding = state.expandingHistoryIndex >= 0 &&
                                    state.expandingHistoryIndex == item.bubble.historyIndex,
                                onOpenUiAction = vm::sendOpenUiAction,
                                onOpenUiNotice = vm::showSnackbar,
                                onOpenUiChartApply = vm::sendOpenUiChartApply,
                                openUiSelection = state.openUiSelection,
                                openUiInFlightTreeIds = state.openUiInFlightTreeIds,
                                openUiChartErrors = state.openUiChartErrors,
                                wsConnected = wsConnected,
                                isHistoricalTurn = item.bubble.id in historicalOpenUiIds,
                                onReadOpenUiWidgetState = { treeId, widgetId ->
                                    vm.readOpenUiWidgetState(treeId, widgetId, sessionId)
                                },
                                onWriteOpenUiWidgetState = { treeId, widgetId, stateJson ->
                                    vm.writeOpenUiWidgetState(treeId, widgetId, stateJson, sessionId)
                                },
                                onOpenUiStructuredAction = vm::sendOpenUiStructuredAction,
                                onOpenUiInvoke = { call -> vm.invokeOpenUiRpc(state, item.bubble, call) },
                                onLoadShareLinks = vm::loadDeliverableShareLinks,
                                onCreateShareLink = vm::createDeliverableShareLink,
                                onRevokeShareLink = vm::revokeDeliverableShareLink,
                                onBundleDownload = { targets, onDone ->
                                    vm.downloadDeliverablesZip(context, targets) { onDone() }
                                },
                                onCopiedNotice = vm::notifyCopied,
                                chartServerError = state.openUiChartError,
                                highlighted = item.key == activeHitId,
                                growing = item.bubble.streaming,
                                dragging = item.bubble.streaming && !followLatest && listState.isScrollInProgress,
                                flatTop = edges?.flatTop == true,
                                flatBottom = edges?.flatBottom == true,
                                showAvatar = edges?.showAvatar != false,
                            )
                            }
                            is ChatTimelineItem.Process -> {
                                val ownsTurn = item.key == ownerProcessKey
                                val turnTasks = rememberCollabTasks(item.steps, state.tasks, state.settings.sessionId)
                                val collabLabel = remember(turnTasks, state.isResponding) {
                                    collabFoldLabel(turnTasks, state.isResponding)
                                }
                                ProcessTimeline(
                                    steps = item.steps,
                                    highlighted = item.key == activeHitId,
                                    isResponding = state.isResponding && ownsTurn,
                                    showCurrentRound = state.isResponding && ownsTurn,
                                    liveSummary = outerProcessLabel(
                                        liveSummary = state.liveSummary,
                                        processNotice = state.processNotice,
                                        isResponding = state.isResponding,
                                        isLatestProcess = item.key == lastProcessKey,
                                        ownsCurrentTurn = ownsTurn,
                                    ),
                                    imageHeaders = imageHeaders,
                                    imageBaseUrl = state.settings.apiBase,
                                    onDownload = onDownloadAction,
                                    onCancelDownload = onCancelDownloadAction,
                                    onOpenFile = onOpenFileAction,
                                    downloadFor = downloadForAction,
                                    onQuote = onQuoteAction,
                                    onCopy = onCopyAction,
                                    onExpand = vm::expandTruncatedMessage,
                                    expandingHistoryIndex = state.expandingHistoryIndex,
                                    onOpenThinking = {
                                        selectedThinkingSteps = item.steps.filterNot(::isTurnStatusPlaceholder)
                                        showThinkingSheet = true
                                    },
                                    collabLabel = collabLabel,
                                )
                            }
                        }
                    }
                    approvalError?.let { error ->
                        item(key = "approvals-error") {
                            Text(error, color = palette.danger, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item(key = "chat-tail") { Spacer(Modifier.height(1.dp)) }
                }
            }
            if (turns.isNotEmpty()) {
                TurnScale(turns, listState, onJump = { turn ->
                    followLatest = false
                    val index = latestDisplayRows.indexOfFirst { it.key == turn.rowKey }
                    if (index >= 0) listState.requestScrollToItem(index)
                }, modifier = Modifier.matchParentSize())
            }
            ChatFloatingDate(
                listState, displayRows, dayByMessageId,
                Modifier.align(Alignment.TopCenter),
            )
            if ((state.showingOfflineCache || state.activityLine == SessionCachePolicy.REFRESH_FAILED_LABEL) && state.bubbles.isNotEmpty()) {
                Text(
                    state.activityLine ?: SessionCachePolicy.OFFLINE_LABEL,
                    color = palette.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 36.dp)
                        .clip(RoundedCornerShape(CloverRadii.Pill))
                        .background(palette.surface.copy(alpha = .94f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (state.historyLoading && timeline.isEmpty()) {
                StartupWait(
                    phase = StartupPhase.History,
                    next = StartupPhase.HistoryNext,
                    modifier = Modifier.align(Alignment.Center),
                    onTimedOut = {
                        TextButton(onClick = { vm.loadHistory(forceSync = true) }) { Text("重试") }
                    },
                )
            } else if (state.historyLoading || state.historyRefreshing || state.historyLoadingMore) {
                // Older pages keep the bar until they arrive; the ViewModel clears the flag on success, failure and stop.
                StartupReconcileBar(
                    phase = when {
                        state.historyLoadingMore -> "正在读取更早的对话"
                        state.historyRefreshing -> "正在刷新"
                        else -> StartupPhase.History
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
            if (!atBottom && timeline.size > 1) {
                // Only show the return-to-bottom affordance after the user leaves the tail.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(CloverRadii.Pill))
                        .background(palette.surface.copy(alpha = .96f))
                        .border(0.5.dp, palette.border.copy(alpha = .45f), RoundedCornerShape(CloverRadii.Pill)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 14.dp)
                            .clickable {
                                scrollScope.launch {
                                    val target = com.luckyagent.android.ui.util.jumpTargetIndex(displayRows, jumpSawUnread)
                                    val unreadTarget = displayRows.getOrNull(target) is com.luckyagent.android.ui.util.UnreadSeparatorRow
                                    if (unreadTarget) jumpSawUnread = true
                                    followLatest = false
                                    listState.animateScrollToItem(
                                        if (unreadTarget) target else followLatestScrollIndex(expectedItemCount),
                                    )
                                    // Jumping to the tail is an explicit request to follow, even if a streaming
                                    // reply grew while the scroll animated. Jumping to the unread line is not.
                                    followLatest = !sessionSearchOpen && (!unreadTarget || !listState.canScrollForward)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.ExpandMore,
                            contentDescription = "回到底部",
                            modifier = Modifier.size(16.dp),
                            tint = palette.textTertiary,
                        )
                        val unreadCount = remember(displayRows) {
                            displayRows.filterIsInstance<com.luckyagent.android.ui.util.UnreadSeparatorRow>().firstOrNull()?.count ?: 0
                        }
                        if (unreadCount > 0) {
                            Text(
                                unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                modifier = Modifier.padding(start = 18.dp),
                            )
                        }
                    }
                }
            }
        }

        if (recap != null && !state.isResponding) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(CloverRadii.Chip),
                color = palette.surface.copy(alpha = state.settings.recapOpacity.coerceIn(0, 100) / 100f),
                border = BorderStroke(1.dp, palette.border),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { recapCollapsed = !recapCollapsed }
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(recapLabel(recap), style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary, modifier = Modifier.weight(1f))
                        Icon(if (recapCollapsed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                            contentDescription = recapLabel(recap), tint = palette.textTertiary)
                    }
                    if (!recapCollapsed) {
                        Text(recap, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                }
            }
        }

        if (state.pendingApprovals.isNotEmpty()) {
            // Pinned just above the composer. The recap card may sit above it,
            // but a pending decision must never scroll away with the history.
            ApprovalCards(
                approvals = state.pendingApprovals,
                onDecision = vm::resolveApproval,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        ComposerBar(
            state = state,
            vm = vm,
            onChange = vm::updateComposer,
            onDraftChanged = vm::persistComposerDraft,
            onSend = vm::sendComposer,
            showAttachmentOptions = showAttachmentOptions,
            onToggleAttachment = onToggleAttachment,
            onCameraCapture = onCameraCapture,
            onVoiceCapture = onVoiceCapture,
            onVisualPick = onVisualPick,
            onFilePick = onFilePick,
            onPickModel = { onToggleAttachment(); showModelSheet = true },
            onExpandDraft = onExpandDraft,
            expandingDraft = state.composerExpanding,
            expandError = state.composerExpandError,
            onRemoveMedia = vm::removePendingMedia,
            onRetryMedia = { id -> vm.retryPendingMedia(context.contentResolver, id) },
            onRestoreOutbound = vm::restoreQueuedOutboundMessage,
            onRemoveOutbound = vm::removeQueuedOutboundMessage,
            onClearQuote = vm::clearQuote,
            isRecordingVoice = isRecordingVoice,
            voiceLocked = voiceLocked,
            voicePaused = voicePaused,
            holdPhase = holdPhase,
            lockProgress = lockProgress,
            recordingElapsedSec = recordingElapsedSec,
            captureHint = captureHint,
            onHoldTalk = onHoldTalk,
            onHoldRelease = onHoldRelease,
            micGranted = micGranted,
            onPauseVoice = onPauseVoice,
            voiceLevel = voiceLevel,
            onStopVoice = onStopVoice,
            onCancelVoice = onCancelVoice,
        )
        if (showModelSheet) {
            ModelSwitchSheet(
                state = state,
                onDismiss = { showModelSheet = false },
                onRetry = { vm.loadModels(force = true) },
                onRetryEffort = { vm.loadModelEffort(force = true) },
                onSetEffort = vm::setModelEffort,
                onSelect = {
                    vm.switchModel(it)
                    showModelSheet = false
                },
            )
        }
        if (showThinkingSheet) {
            // Resolve the selected fold by its stable first step so a live sheet
            // also receives newly created subagents while the turn is running.
            val thinkingSteps = thinkingSheetSteps(timeline, selectedThinkingSteps, state.settings.apiBase)
            val turnTasks = rememberCollabTasks(thinkingSteps, state.tasks, state.settings.sessionId)
            ThinkingSheet(
                steps = thinkingSteps,
                collabLabel = collabFoldLabel(
                    turnTasks,
                    state.isResponding,
                ),
                collabTasks = turnTasks,
                onOpenTask = {
                    vm.focusWorkCard(it, background = false)
                    vm.selectTask(it)
                    vm.navigate(AppDestination.Tasks)
                },
                imageHeaders = imageHeaders,
                imageBaseUrl = state.settings.apiBase,
                onDismiss = { showThinkingSheet = false },
                onDownload = { media -> vm.downloadAttachment(context, media) },
                onCancelDownload = { media -> vm.cancelAttachmentDownload(media) },
                onOpenFile = { media -> openSavedFile(context, vm, media) },
                downloadFor = { media -> vm.downloadUiFor(media) },
                onQuote = { vm.quoteMessage(it) },
                onCopy = { bubble ->
                    val copied = vm.copyBubbleText(bubble)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("luckyagent-message", copied))
                    vm.notifyCopied()
                },
                onExpand = vm::expandTruncatedMessage,
                expandingHistoryIndex = state.expandingHistoryIndex,
                onLoadShareLinks = vm::loadDeliverableShareLinks,
                onCreateShareLink = vm::createDeliverableShareLink,
                onRevokeShareLink = vm::revokeDeliverableShareLink,
                onBundleDownload = { targets, onDone ->
                    vm.downloadDeliverablesZip(context, targets) { onDone() }
                },
                onCopiedNotice = vm::notifyCopied,
            )
        }
    }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 88.dp),
        )
        state.fileOpenError?.let { message ->
            AlertDialog(
                onDismissRequest = vm::dismissFileOpenError,
                title = { Text("无法打开") },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = vm::dismissFileOpenError) { Text("知道了") }
                },
            )
        }
    }
}

@Composable
private fun WorkReturnCard(
    card: WorkCard,
    onClose: () -> Unit,
    onCancel: () -> Unit,
    onOpenResult: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val palette = CloverTheme.colors
    CloverCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    card.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.loading) {
                    Text(
                        "列表还没回来。可以打开详情，或先关掉这张卡。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                }
            }
            if (!card.loading) StatusChip(card.status, workCardStatusLabel(card.status))
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭卡片", tint = palette.textTertiary)
            }
        }
        if (card.terminal && card.sessionId.isNullOrBlank()) {
            Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!card.loading && workCardCanCancel(card)) {
                OutlinedButton(onClick = onCancel) { Text("取消") }
            }
            if (!card.loading && card.terminal && !card.sessionId.isNullOrBlank()) {
                Button(onClick = onOpenResult) { Text("打开结果") }
            }
            TextButton(onClick = onOpenDetail) { Text("打开详情") }
        }
    }
}

@Composable
internal fun SessionToolSheet(tool: SessionTool, vm: AppViewModel, close: () -> Unit) {
    val state by vm.ui.collectAsState()
    if (tool == SessionTool.Models) {
        LaunchedEffect(state.taskConnection) {
            vm.loadModels()
            vm.loadModelEffort()
        }
        ModelSwitchSheet(
            state = state, onDismiss = close,
            onRetry = { vm.loadModels(force = true) },
            onRetryEffort = { vm.loadModelEffort(force = true) },
            onSetEffort = vm::setModelEffort,
            onSelect = { vm.switchModel(it); close() },
        )
    } else {
        ModalBottomSheet(onDismissRequest = close, containerColor = CloverTheme.colors.surface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                SessionNavigationCard(
                    sessionId = state.settings.sessionId,
                    tasks = state.tasks,
                    background = state.backgroundTasks,
                    hiddenCards = state.hiddenSessionCards,
                    tasksError = state.tasksError,
                    backgroundError = state.backgroundError,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    onHideCard = { kind, id -> vm.hideSessionCard(state.settings.sessionId, kind, id) },
                    onHidePanel = {
                        vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)
                        close()
                    },
                    onOpenTask = { taskId ->
                        if (taskId != null) vm.selectTask(taskId)
                        close(); vm.navigate(AppDestination.Tasks)
                    },
                    onOpenBackground = { taskId ->
                        if (taskId != null) vm.selectBackgroundTask(taskId)
                        close(); vm.navigate(AppDestination.Background)
                    },
                    onOpenTrace = { close(); vm.navigate(AppDestination.Trajectory) },
                    onOpenMemory = { close(); vm.navigate(AppDestination.Memory) },
                )
            }
        }
    }
}

@Composable
private fun SessionNavigationCard(
    sessionId: String,
    tasks: List<TaskSummary>,
    background: List<AutonomyTaskSummary>,
    hiddenCards: Set<String> = emptySet(),
    tasksError: String? = null,
    backgroundError: String? = null,
    modifier: Modifier = Modifier,
    onHideCard: (SessionCardKind, String) -> Unit = { _, _ -> },
    onHidePanel: () -> Unit = {},
    onOpenTask: (String?) -> Unit,
    onOpenBackground: (String?) -> Unit,
    onOpenTrace: () -> Unit,
    onOpenMemory: () -> Unit,
) {
    val palette = CloverTheme.colors
    val mine = remember(tasks, sessionId) { tasksForSession(tasks, sessionId) }
    val board = remember(background, sessionId) { backgroundForSession(background, sessionId) }
    val featured = remember(mine) { sessionNavigationTask(mine) }
    val featuredBoard = remember(board) { sessionNavigationBackground(board) }
    val quiet = featured == null && featuredBoard == null
    // The task and background entries are gone from the drawer, so this card must
    // open them unconditionally. Otherwise a session with no task of its own has
    // no way to reach the global task list or the board.
    val failure = when {
        tasksError != null && backgroundError != null -> "任务和后台列表读取失败"
        tasksError != null -> "任务列表读取失败"
        backgroundError != null -> "后台列表读取失败"
        else -> null
    }
    var confirmHidePanel by remember { mutableStateOf(false) }
    if (confirmHidePanel) {
        SessionCardHideDialog(
            name = "这张卡片",
            onDismiss = { confirmHidePanel = false },
            onConfirm = {
                confirmHidePanel = false
                onHidePanel()
            },
        )
    }
    CloverCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "当前会话",
style = MaterialTheme.typography.labelMedium,
                color = palette.textTertiary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { confirmHidePanel = true }, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "删除当前会话卡片",
                    modifier = Modifier.size(16.dp),
                    tint = palette.textTertiary,
                )
            }
        }
        when {
            featured != null -> Text(
                featured.description.ifBlank { "正在处理的任务" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            featuredBoard != null -> Text(
                featuredBoard.title.ifBlank { featuredBoard.description.ifBlank { "后台还在处理" } },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            else -> Text("这轮还没有单独的任务。轨迹和记忆从这里进入。", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        if (failure != null) {
            Text(failure, color = palette.warning, style = MaterialTheme.typography.labelMedium)
        }
        if (!quiet) {
            val tone = when {
                featured?.status?.taskNeedsAttention() == true || featuredBoard?.state?.taskNeedsAttention() == true -> palette.warning
                else -> palette.success
            }
            Text(
                sessionProgressLabel(featured, featuredBoard),
                color = tone,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        var pendingHide by remember { mutableStateOf<Pair<SessionCardKind, String>?>(null) }
        pendingHide?.let { (kind, id) ->
            SessionCardHideDialog(
                kind = kind,
                onDismiss = { pendingHide = null },
                onConfirm = {
                    pendingHide = null
                    onHideCard(kind, id)
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SessionCardLink(
                label = "任务",
                icon = Icons.AutoMirrored.Outlined.Assignment,
                hidden = featured?.id?.let { hiddenSessionCard(hiddenCards, sessionId, SessionCardKind.Task, it) } == true,
                onOpen = { onOpenTask(featured?.id) },
                onHide = featured?.id?.let { id -> { pendingHide = SessionCardKind.Task to id } },
            )
            SessionCardLink(
                label = "后台",
                icon = Icons.Outlined.Autorenew,
                hidden = featuredBoard?.id?.let { hiddenSessionCard(hiddenCards, sessionId, SessionCardKind.Background, it) } == true,
                onOpen = { onOpenBackground(featuredBoard?.id) },
                onHide = featuredBoard?.id?.let { id -> { pendingHide = SessionCardKind.Background to id } },
            )
            SessionCardLink(
                label = "轨迹",
                icon = Icons.Outlined.Timeline,
                hidden = hiddenSessionCard(hiddenCards, sessionId, SessionCardKind.Trace, "page"),
                onOpen = onOpenTrace,
                onHide = { pendingHide = SessionCardKind.Trace to "page" },
            )
            SessionCardLink(
                label = "记忆",
                icon = Icons.Outlined.AccountTree,
                hidden = hiddenSessionCard(hiddenCards, sessionId, SessionCardKind.Memory, "page"),
                onOpen = onOpenMemory,
                onHide = { pendingHide = SessionCardKind.Memory to "page" },
            )
        }
    }
}

@Composable
private fun SessionCardLink(
    label: String,
    icon: ImageVector,
    hidden: Boolean,
    onOpen: () -> Unit,
    onHide: (() -> Unit)?,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = onOpen,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label)
        }
        if (!hidden && onHide != null) {
            IconButton(onClick = onHide, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "删除$label",
                    modifier = Modifier.size(15.dp),
                    tint = CloverTheme.colors.textTertiary,
                )
            }
        }
    }
}

@Composable
private fun SessionCardHideDialog(
    kind: SessionCardKind,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val name = when (kind) {
        SessionCardKind.Task -> "任务"
        SessionCardKind.Background -> "后台"
        SessionCardKind.Trace -> "轨迹"
        SessionCardKind.Memory -> "记忆"
        SessionCardKind.Panel -> "这张卡片"
    }
    SessionCardHideDialog(name = name, onDismiss = onDismiss, onConfirm = onConfirm)
}

@Composable
private fun SessionCardHideDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从当前会话拿掉$name") },
        text = { Text("只从这台手机的当前会话拿掉。电脑上的记录还在。") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("删除") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun sessionProgressLabel(task: TaskSummary?, background: AutonomyTaskSummary?): String {
    val taskLabel = task?.let { friendlyTaskStatus(it.status) }
    val boardLabel = background?.let { friendlyTaskStatus(it.state) }
    return listOfNotNull(
        taskLabel?.let { "任务 · $it" },
        boardLabel?.let { "后台 · $it" },
    ).joinToString(" · ")
}

@Composable
internal fun ChatTopBar(
    trial: ChatTrial? = null,
    state: AppUiState,
    onMenu: () -> Unit,
    showMenu: Boolean,
    deckCount: Int = 0,
    onDeck: (() -> Unit)? = null,
    showScale: Boolean = false,
    onScale: (() -> Unit)? = null,
    onNewSession: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenCanvas: () -> Unit,
    onConnect: () -> Unit,
    onReconnect: () -> Unit = {},
    onVoiceCall: (() -> Unit)? = null,
    searching: Boolean = false,
    searchQuery: String = "",
    onSearchQuery: (String) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    searchTab: com.luckyagent.android.ui.util.SessionSearchTab = com.luckyagent.android.ui.util.SessionSearchTab.Messages,
    onSearchTab: (com.luckyagent.android.ui.util.SessionSearchTab) -> Unit = {},
    onSearchStep: (Int) -> Unit = {},
) {
    val palette = CloverTheme.colors
    var moreExpanded by rememberSaveable { mutableStateOf(false) }
    var browserOpen by rememberSaveable { mutableStateOf(false) }
    var browserDraft by rememberSaveable { mutableStateOf("") }
    var browserError by remember { mutableStateOf<String?>(null) }
    val browserContext = LocalContext.current
    fun submitBrowser() {
        val page = com.luckyagent.android.ui.components.typedBrowserUrl(browserDraft)
        if (page == null) {
            browserError = "这不是一个网页地址"
        } else if (com.luckyagent.android.ui.components.openSystemBrowser(browserContext, page)) {
            browserOpen = false
        } else {
            browserError = "没有可以打开网页的浏览器"
        }
    }
    val openNavigation = LocalOpenNavigationDrawer.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!searching && (openNavigation != null || showMenu)) {
                IconButton(onClick = openNavigation ?: onMenu) {
                    Icon(Icons.Outlined.Menu, contentDescription = if (openNavigation != null) "打开导航" else "打开会话",
                        tint = palette.text)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (searching) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) Text("搜索此会话", color = palette.textTertiary)
                            inner()
                        },
                    )
                }
            }
            if (searching) {
                TextButton(onClick = { onSearchStep(-1) }) { Text("上一条") }
                TextButton(onClick = { onSearchStep(1) }) { Text("下一条") }
                IconButton(onClick = onCloseSearch) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭搜索", tint = palette.textSecondary)
                }
            }
            Box {
                IconButton(onClick = { moreExpanded = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多", tint = palette.textSecondary)
                }
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false },
                    shape = RoundedCornerShape(CloverRadii.Media),
                    containerColor = palette.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, palette.border.copy(alpha = .65f)),
                ) {
                    if (onDeck != null) {
                        ChatMenuItem("会话总览 · $deckCount", Icons.Outlined.GridOn) {
                            moreExpanded = false
                            onDeck()
                        }
                    }
                    if (onScale != null && !searching) {
                        ChatMenuItem(if (showScale) "隐藏轮次刻度" else "轮次刻度", Icons.Outlined.Timeline) {
                            moreExpanded = false
                            onScale()
                        }
                    }
                    if (com.luckyagent.android.BuildConfig.FLUTTER_TASK_DETAIL && trial != null) {
                        ChatMenuItem(if (trial.enabled) "切回原版聊天" else "试用 Flutter 聊天", Icons.Outlined.Apps) {
                            moreExpanded = false
                            trial.switch(!trial.enabled)
                        }
                    }
                    if (state.settings.connectionMode == "runtime" && onVoiceCall != null) {
                        ChatMenuItem("语音通话", Icons.Outlined.Call) {
                            moreExpanded = false
                            onVoiceCall()
                        }
                    }
                    ChatMenuItem("搜索此会话", Icons.Outlined.Search) {
                        moreExpanded = false
                        onOpenSearch()
                    }
                    ChatMenuItem("打开网页", Icons.Outlined.Language) {
                        moreExpanded = false
                        browserDraft = ""
                        browserError = null
                        browserOpen = true
                    }
                    ChatMenuItem("新建会话", Icons.Outlined.Add) {
                        moreExpanded = false
                        onNewSession()
                    }
                    if (chatTopBarLead(state.settings.connectionMode, state.socketState) == ChatTopBarLead.Connect) {
                        ConnectLead(state, onConnect, onOpenSettings)
                    }
                    MenuDivider()
                    openNavigation?.takeIf { onDeck == null }?.let { onOpen ->
                        ChatMenuItem("这台电脑", Icons.Outlined.Apps) {
                            moreExpanded = false
                            onOpen()
                        }
                    }
                    ChatMenuItem("设置", Icons.Outlined.Settings) {
                        moreExpanded = false
                        onOpenSettings()
                    }
                    ChatMenuItem("重新连接", Icons.Outlined.Refresh) {
                        moreExpanded = false
                        onReconnect()
                    }
                    ChatMenuItem("多 agent 画布", Icons.Outlined.AccountTree) {
                        moreExpanded = false
                        onOpenCanvas()
                    }
                }
            }
        }
        if (!hasWallpaper) HorizontalDivider(color = palette.border.copy(alpha = .55f))
    }
    if (browserOpen) {
        AlertDialog(
            onDismissRequest = { browserOpen = false },
            title = { Text("打开网页") },
            text = {
                Column {
                    OutlinedTextField(
                        value = browserDraft,
                        onValueChange = {
                            browserDraft = it
                            browserError = null
                        },
                        singleLine = true,
                        label = { Text("网址") },
                        isError = browserError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { submitBrowser() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    browserError?.let {
                        Text(it, color = palette.danger, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { submitBrowser() }) { Text("打开") }
            },
            dismissButton = {
                TextButton(onClick = { browserOpen = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ChatMenuItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = CloverTheme.colors.textSecondary) },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
    )
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        color = CloverTheme.colors.border.copy(alpha = .7f),
    )
}

@Composable
private fun ChatBackground(settings: com.luckyagent.android.data.settings.ClientSettings) {
    val model = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(settings.chatBackgroundFile)
    if (model == null) {
        Box(Modifier.fillMaxSize().background(CloverTheme.colors.bg))
        return
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    Box(Modifier.fillMaxSize().background(CloverTheme.colors.surface.copy(alpha = settings.chatBackgroundDim.coerceIn(0, 70) / 100f)))
}

@Composable
private fun ProfileAvatar(fileName: String, onClick: (() -> Unit)? = null, size: androidx.compose.ui.unit.Dp = 32.dp) {
    val model = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(fileName)
    val shape = Modifier
        .size(size)
        .clip(CircleShape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    if (model == null) {
        Icon(
            Icons.Outlined.AccountCircle,
            contentDescription = null,
            tint = CloverTheme.colors.textSecondary,
            modifier = shape,
        )
        return
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = shape,
    )
}


@Composable
private fun FullTextButton(
    bubble: ChatBubble,
    expanding: Boolean,
    onExpand: (ChatBubble) -> Unit,
) {
    TextButton(
        onClick = { onExpand(bubble) },
        enabled = !expanding,
    ) {
        Text(
            if (expanding) "加载中" else "查看全文",
            color = CloverTheme.colors.textTertiary,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
internal fun BubbleRow(
    bubble: ChatBubble,
    avatarFile: String,
    bubbleOpacity: Int,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    surfaceActive: Boolean = true,
    onDownload: (ChatMedia) -> Unit,
    onCancelDownload: (ChatMedia) -> Unit = {},
    onOpenFile: (ChatMedia) -> Unit = {},
    downloadFor: (ChatMedia) -> AttachmentDownloadUi? = { null },
    onQuote: (ChatBubble) -> Unit,
    onCopy: (ChatBubble) -> Unit,
    showActions: Boolean = false,
    onDelete: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    onRetryFromPartial: () -> Unit = onRetry,
    canRetry: Boolean = false,
    onRetryOutbound: (String) -> Unit = {},
    onSpeak: (ChatBubble) -> Unit = {},
    onExpand: (ChatBubble) -> Unit = {},
    expanding: Boolean = false,
    onOpenUiAction: (treeId: String, nodeId: String, widgetId: String, label: String) -> Unit = { _, _, _, _ -> },
    onOpenUiNotice: (String) -> Unit = {},
    onOpenUiChartApply: (treeId: String, widgetId: String, values: Map<String, String>, chart: OpenUiAction?) -> Boolean = { _, _, _, _ -> false },
    openUiSelection: Map<String, String> = emptyMap(),
    openUiInFlightTreeIds: Set<String> = emptySet(),
    openUiChartErrors: Map<String, String> = emptyMap(),
    wsConnected: Boolean = true,
    isHistoricalTurn: Boolean = false,
    onReadOpenUiWidgetState: (treeId: String, widgetId: String) -> String? = { _, _ -> null },
    onWriteOpenUiWidgetState: (treeId: String, widgetId: String, stateJson: String) -> Boolean = { _, _, _ -> true },
    onOpenUiStructuredAction: (OpenUiAction) -> Boolean = { false },
    bundleMedia: List<ChatMedia> = bubble.attachments,
    deliveryConnection: Long = 0L,
    deliverySession: String = "",
    onOpenUiInvoke: ((OpenUiHostCall) -> Unit)? = null,
    onLoadShareLinks: LoadShareLinks? = null,
    onCreateShareLink: CreateShareLink? = null,
    onRevokeShareLink: RevokeShareLink? = null,
    onBundleDownload: ((deliverables: List<String>, onDone: () -> Unit) -> Unit)? = null,
    onCopiedNotice: () -> Unit = {},
    chartServerError: String? = null,
    highlighted: Boolean = false,
    growing: Boolean = false,
    dragging: Boolean = false,
    flatTop: Boolean = false,
    flatBottom: Boolean = false,
    showAvatar: Boolean = true,
) {
    val palette = CloverTheme.colors
    var menuExpanded by remember(bubble.id) { mutableStateOf(false) }
    var infoExpanded by remember(bubble.id) { mutableStateOf(false) }
    var deleteConfirm by remember(bubble.id) { mutableStateOf(false) }
    var interruptedRetry by remember(bubble.id) { mutableStateOf(false) }
    var selectingText by remember(bubble.id) { mutableStateOf(false) }
    val isUser = bubble.role.equals("user", ignoreCase = true)
    val isSystem = bubble.role.equals("system", ignoreCase = true)
    Row(
        Modifier.fillMaxWidth().semantics { selected = highlighted }
            .then(if (highlighted) Modifier.background(palette.accent.copy(alpha = .16f), RoundedCornerShape(CloverRadii.Nested)) else Modifier),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        when {
            bubble.role.equals("search", ignoreCase = true) -> {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("搜索结果", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                    MarkdownText(
                        markdown = bubble.content,
                        imageHeaders = imageHeaders,
                        imageBaseUrl = imageBaseUrl,
                        active = surfaceActive,
                    )
                }
            }
            isSystem -> {
                Text(
                    bubble.content,
                    color = palette.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            else -> {
                Column(
                    Modifier
                        .widthIn(max = 520.dp)
                        .padding(vertical = 2.dp),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    if (showAvatar && !isUser && !bubble.role.equals("assistant", ignoreCase = true)) {
                        Text(
                            bubble.role.ifBlank { "assistant" },
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textTertiary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Column {
                        bubble.quote?.let { quote ->
                            QuoteCard(quote = quote, compact = true)
                            Spacer(Modifier.height(8.dp))
                        }
                        if (bubble.content.isNotBlank()) {
                            val shape = RoundedCornerShape(
                                topStart = if (flatTop && !isUser) 4.dp else 18.dp,
                                topEnd = if (flatTop && isUser) 4.dp else 18.dp,
                                bottomStart = if (flatBottom && !isUser) 4.dp else 18.dp,
                                bottomEnd = if (flatBottom && isUser) 4.dp else 18.dp,
                            )
                            Box(
                                Modifier
                                    .clip(shape)
                                    .then(
                                        if (growing && !dragging) {
                                            // Measure natural content once; do not feed an
                                            // animated height back into the next target.
                                            Modifier.animateContentSize(animationSpec = tween(180))
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (isUser) {
                                            Modifier.background(
                                                palette.userBubble.copy(alpha = bubbleOpacity.coerceIn(0, 100) / 100f),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .pointerInput(bubble.id, selectingText) {
                                        detectTapGestures(onLongPress = {
                                            if (!selectingText) menuExpanded = true
                                        })
                                    },
                            ) {
                                Column(
                                    Modifier
                                        .then(
                                            if (isUser) {
                                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            } else {
                                                Modifier.padding(vertical = if (flatTop || flatBottom) 1.dp else 2.dp)
                                            },
                                        ),
                                ) {
                                    // Markdown owns block boundaries; blank lines may
                                    // belong to a code fence, diagram, or HTML body.
                                    val messageBody = @Composable {
                                        MarkdownText(
                                            markdown = bubble.content,
                                            imageHeaders = imageHeaders,
                                            imageBaseUrl = imageBaseUrl,
                                            streaming = bubble.streaming,
                                            active = surfaceActive,
                                        )
                                    }
                                    if (selectingText) {
                                        SelectionContainer { messageBody() }
                                    } else {
                                        messageBody()
                                    }
                                }
                            }
                            if (bubble.contentTruncated) {
                                FullTextButton(bubble, expanding, onExpand)
                            }
                        }
                        bubble.openUi?.takeIf { it.nodes.isNotEmpty() }?.let { tree ->
                            Spacer(Modifier.height(8.dp))
                            val preview = remember(tree, bundleMedia, imageBaseUrl, deliverySession, bubble.streaming, bubble.interrupted) {
                                if (deliverySession.isBlank()) return@remember null
                                DeliveryPreview.bind(bubble.copy(attachments = bundleMedia), imageBaseUrl)
                            }
                            if (preview != null) {
                                androidx.compose.runtime.key(deliveryConnection, deliverySession, imageBaseUrl, imageHeaders, preview.id, preview.mime, preview.size) {
                                    DeliveryMedia(preview, imageHeaders, surfaceActive)
                                }
                            }
                            OpenUiTree(
                                tree = tree,
                                interactive = !bubble.streaming && tree.state != "streaming",
                                selectedWidgetIds = openUiSelection,
                                onNodeAction = { nodeId, widgetId, label ->
                                    onOpenUiAction(tree.treeId, nodeId, widgetId, label)
                                },
                                onNotice = onOpenUiNotice,
                                onChartApply = { id, values, chart ->
                                    onOpenUiChartApply(tree.treeId, id, values, chart?.copy(treeId = tree.treeId, widgetId = id))
                                },
                                chartServerError = chartServerError,
                                chartServerErrors = openUiChartErrors,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBaseUrl,
                                active = surfaceActive,
                                isHistoricalTurn = isHistoricalTurn,
                                inFlightAction = tree.treeId in openUiInFlightTreeIds,
                                wsConnected = wsConnected,
                                streaming = bubble.streaming,
                                readWidgetState = { widgetId -> onReadOpenUiWidgetState(tree.treeId, widgetId) },
                                writeWidgetState = { widgetId, stateJson -> onWriteOpenUiWidgetState(tree.treeId, widgetId, stateJson) },
                                onStructuredAction = onOpenUiStructuredAction,
                                onOpenUiInvoke = onOpenUiInvoke,
                            )
                        }
                        if (bubble.attachments.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            val images = bubble.attachments.filter { attachmentKind(it.descriptor) == "image" }
                            val otherMedia = bubble.attachments.filter { attachmentKind(it.descriptor) != "image" }
                            if (images.size > 1) {
                                ImageAttachmentGrid(images, imageHeaders, imageBaseUrl, onDownload, downloadFor)
                            } else {
                                images.forEach { media ->
                                    ChatMediaPreview(
                                        media = media,
                                        imageHeaders = imageHeaders,
                                        imageBaseUrl = imageBaseUrl,
                                        onDownload = onDownload,
                                        download = downloadFor(media),
                                        onCancelDownload = onCancelDownload,
                                        onOpenFile = onOpenFile,
                                    )
                                }
                            }
                            otherMedia.forEach { media ->
                                ChatMediaPreview(
                                    media = media,
                                    imageHeaders = imageHeaders,
                                    imageBaseUrl = imageBaseUrl,
                                    onDownload = onDownload,
                                    download = downloadFor(media),
                                    onCancelDownload = onCancelDownload,
                                    onOpenFile = onOpenFile,
                                    onLoadShareLinks = onLoadShareLinks,
                                    onCreateShareLink = onCreateShareLink,
                                    onRevokeShareLink = onRevokeShareLink,
                                    onCopiedNotice = onCopiedNotice,
                                )
                            }
                            val bundleTargets = bundleDeliverableTargets(bundleMedia, imageBaseUrl)
                            if (bundleTargets.size >= 2 && onBundleDownload != null) {
                                Spacer(Modifier.height(6.dp))
                                FileDeliveryBundleBar(
                                    fileCount = bundleTargets.size,
                                    onBundleZip = { onDone -> onBundleDownload(bundleTargets, onDone) },
                                    bundleKey = bundleTargets.joinToString("\n"),
                                )
                            }
                        }
                        if (bubble.interrupted) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(top = 5.dp),
                            ) {
                                Text("回复中断", style = MaterialTheme.typography.labelSmall, color = palette.danger)
                                TextButton(onClick = { interruptedRetry = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                                    Text("重试")
                                }
                            }
                        }
                        bubble.outboundStatus?.let { status ->
                            val label = outboundStatusLabel(status)
                            if (label.isEmpty()) return@let
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 5.dp),
                            ) {
                                Text(
                                    bubble.outboundError?.let { "$label · $it" } ?: label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.danger,
                                )
                                if (status == OutboundQueueStatus.Failed && bubble.outboundId != null) {
                                    TextButton(
                                        onClick = { onRetryOutbound(bubble.outboundId) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    ) {
                                        Text("重试")
                                    }
                                }
                            }
                        }
                        if (showActions && !isUser && bubble.content.isNotBlank()) {
                            MessageActionRow(
                                onCopy = { onCopy(bubble) },
                                onSpeak = { onSpeak(bubble) },
                                onRetry = onRetry,
                                showRetry = canRetry,
                                onQuote = { onQuote(bubble) },
                                onInfo = { infoExpanded = true },
                                onDelete = { deleteConfirm = true },
                            )
                        }
                        if (bubble.createdAt != null || bubble.usage != null) {
                            MessageMetadata(bubble)
                        }
                    }
                    if (!showActions) {
                        MessageActionMenu(
                            expanded = menuExpanded,
                            onDismiss = { menuExpanded = false },
                            onQuote = { onQuote(bubble) },
                            onCopy = { onCopy(bubble) },
                            onSelectText = { selectingText = true },
                            onInfo = { infoExpanded = true },
                            onDelete = { deleteConfirm = true },
                        )
                    }
                }
            }
        }
    }
    MessageDialogs(bubble, infoExpanded, deleteConfirm, onDelete) {
        infoExpanded = false
        deleteConfirm = false
    }
    if (interruptedRetry) {
        AlertDialog(
            onDismissRequest = { interruptedRetry = false },
            title = { Text("重试这条回复") },
            text = { Text("可以整轮重发，也可以把已显示的半截作为上下文继续。") },
            confirmButton = {
                TextButton(onClick = { interruptedRetry = false; onRetry() }) { Text("整轮重发") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { interruptedRetry = false; onRetryFromPartial() }) { Text("从半截继续") }
                    TextButton(onClick = { interruptedRetry = false }) { Text("取消") }
                }
            },
        )
    }
}

@Composable
private fun MessageActionRow(
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onRetry: () -> Unit,
    showRetry: Boolean,
    onQuote: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = CloverTheme.colors
    Row(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = "复制", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onSpeak, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.VolumeUp, contentDescription = "朗读", tint = palette.textSecondary, modifier = Modifier.size(19.dp))
        }
        if (showRetry) {
            IconButton(onClick = onRetry, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Replay, contentDescription = "重试", tint = palette.textSecondary, modifier = Modifier.size(19.dp))
            }
        }
        IconButton(onClick = onQuote, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = "引用", tint = palette.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onInfo, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = "信息", tint = palette.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", tint = palette.danger, modifier = Modifier.size(19.dp))
        }
    }
}


@Composable
private fun MessageActionMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onQuote: () -> Unit,
    onCopy: () -> Unit,
    onSelectText: (() -> Unit)? = null,
    onInfo: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val itemPad = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.small,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
    ) {
        MessageMenuItem("引用", Icons.AutoMirrored.Outlined.Reply, colors.onSurface, itemPad) {
            onQuote()
            onDismiss()
        }
        MessageMenuItem("复制", Icons.Outlined.ContentCopy, colors.onSurface, itemPad) {
            onCopy()
            onDismiss()
        }
        if (onSelectText != null) {
            MessageMenuItem("选择文字", Icons.Outlined.TextFields, colors.onSurface, itemPad) {
                onSelectText()
                onDismiss()
            }
        }
        MessageMenuItem("信息", Icons.Outlined.Info, colors.onSurface, itemPad) {
            onInfo()
            onDismiss()
        }
        MessageMenuItem("删除", Icons.Outlined.DeleteOutline, colors.error, itemPad) {
            onDelete()
            onDismiss()
        }
    }
}

@Composable
private fun MessageMenuItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    padding: PaddingValues,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, color = tint, style = MaterialTheme.typography.bodyMedium) },
        onClick = onClick,
        contentPadding = padding,
        modifier = Modifier.heightIn(min = 40.dp, max = 40.dp),
        leadingIcon = {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        },
    )
}

@Composable
private fun QuoteCard(quote: MessageQuote, compact: Boolean = false, onClear: (() -> Unit)? = null) {
    val palette = CloverTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CloverRadii.Chip))
            .background(palette.surfaceAlt)
            .border(0.5.dp, palette.border.copy(alpha = .28f), RoundedCornerShape(CloverRadii.Chip))
            .padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(2.dp)
                .height(if (compact) 22.dp else 26.dp)
                .clip(RoundedCornerShape(CloverRadii.Pill))
                .background(palette.accent.copy(alpha = .72f)),
        )
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "回复 ${quoteRoleLabel(quote.role)}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                quotePreview(quote.content, max = if (compact) 90 else 120),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = if (compact) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClear != null) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "取消引用",
                    tint = palette.textTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ImageAttachmentGrid(
    media: List<ChatMedia>,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    downloadFor: (ChatMedia) -> AttachmentDownloadUi? = { null },
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        media.chunked(3).forEach { rowMedia ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowMedia.forEach { item ->
                    Box(Modifier.weight(1f)) {
                        ChatMediaPreview(
                            media = item,
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBaseUrl,
                            onDownload = onDownload,
                            download = downloadFor(item),
                            compact = true,
                        )
                    }
                }
                repeat(3 - rowMedia.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MessageMetadata(bubble: ChatBubble) {
    val palette = CloverTheme.colors
    var expanded by remember(bubble.id) { mutableStateOf(false) }
    val usage = bubble.usage
    val summary = messageRunSummary(bubble)
    if (summary.isBlank()) return

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Row(
            Modifier.heightIn(min = if (usage != null) 44.dp else 28.dp)
                .clickable(enabled = usage != null) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("运行详情 · $summary", style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary, modifier = Modifier.weight(1f, fill = false))
            if (usage != null) Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                if (expanded) "收起运行详情" else "展开运行详情", Modifier.size(17.dp), tint = palette.textSecondary)
        }
        if (expanded && usage != null) {
            Column(Modifier.widthIn(max = 260.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RunStat("输入", formatTokenCount(usage.inputTokens))
                if (usage.cachedInputTokens > 0) RunStat("缓存", formatTokenCount(usage.cachedInputTokens))
                RunStat("输出", formatTokenCount(usage.outputTokens))
                RunStat("总计", formatTokenCount(usage.totalTokens))
                usage.model?.takeIf(String::isNotBlank)?.let { RunStat("模型", it) }
            }
        }
    }
}

@Composable
private fun RunStat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Text(value, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            color = CloverTheme.colors.text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun MessageDialogs(
    bubble: ChatBubble,
    infoExpanded: Boolean,
    deleteConfirm: Boolean,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (infoExpanded) {
        AlertDialog(
            onDismissRequest = { onDismiss() },
            title = { Text("消息信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("角色：${bubble.role}", style = MaterialTheme.typography.bodyMedium)
                    bubble.createdAt?.let { Text("时间：${formatMessageTime(it)}", style = MaterialTheme.typography.bodyMedium) }
                    bubble.usage?.let { usage ->
                        Text("输入：${formatTokenCount(usage.inputTokens)}", style = MaterialTheme.typography.bodyMedium)
                        Text("输出：${formatTokenCount(usage.outputTokens)}", style = MaterialTheme.typography.bodyMedium)
                        Text("总计：${formatTokenCount(usage.totalTokens)}", style = MaterialTheme.typography.bodyMedium)
                        usage.model?.takeIf { it.isNotBlank() }?.let { Text("模型：$it", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onDismiss() }) { Text("关闭") } },
        )
    }
    if (deleteConfirm) {
        AlertDialog(
            onDismissRequest = { onDismiss() },
            title = { Text("删除消息？") },
            text = { Text("这条消息会从这台手机的聊天里隐藏，刷新后也不会再出现。电脑上的记录还在。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismiss()
                        onDelete(bubble.id)
                    },
                ) { Text("删除", color = CloverTheme.colors.danger) }
            },
            dismissButton = { TextButton(onClick = { onDismiss() }) { Text("取消") } },
        )
    }
}

internal fun messageRunSummary(bubble: ChatBubble) = listOfNotNull(
    bubble.createdAt?.let(::formatMessageTime),
    bubble.usage?.let(::formatUsageSummary),
).joinToString(" · ")

private fun formatMessageTime(raw: String): String {
    return runCatching {
        val zone = ZoneId.systemDefault()
        val local = Instant.parse(raw).atZone(zone)
        val today = LocalDate.now(zone)
        if (local.toLocalDate() == today) {
            local.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
        } else {
            local.format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault()))
        }
    }.getOrElse { raw.take(16).replace('T', ' ') }
}

/**
 * One speaker for the chat page. [release] stops speech and shuts the engine
 * down when the page leaves, so a new engine is not created per tap.
 */
private class MessageSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private var speaker: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(text: String) {
        val spoken = text.trim()
        if (spoken.isBlank()) return
        val current = speaker
        if (current != null && ready) {
            current.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "luckyagent-message")
            return
        }
        pending = spoken
        if (current != null) return
        speaker = TextToSpeech(appContext) { status ->
            val engine = speaker ?: return@TextToSpeech
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            ready = true
            engine.language = Locale.getDefault()
            val next = pending ?: return@TextToSpeech
            pending = null
            engine.speak(next, TextToSpeech.QUEUE_FLUSH, null, "luckyagent-message")
        }
    }

    fun release() {
        pending = null
        ready = false
        speaker?.stop()
        speaker?.shutdown()
        speaker = null
    }
}

private fun formatUsageSummary(usage: TokenUsage): String? = TokenFormat.usageSummary(usage)

private fun formatTokenCount(tokens: Int): String = TokenFormat.full(tokens)

private fun compactTokenCount(tokens: Int): String = TokenFormat.compact(tokens)

@Composable
internal fun ApprovalCards(
    approvals: List<PendingApproval>,
    onDecision: (PendingApproval, String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        val hidden = approvalsStillHidden(approvals.size, APPROVALS_VISIBLE_WITHOUT_SCROLL)
        if (hidden > 0) {
            Text(
                "共 ${approvals.size} 条待审批，还有 $hidden 条在下面",
                color = CloverTheme.colors.accent,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                // Pinned above the composer, so several approvals must scroll here
                // instead of pushing the input off screen.
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            approvals.forEach { approval ->
                ApprovalCard(approval = approval, onDecision = onDecision)
            }
        }
    }
}

/** Cards that fit in the 240 dp pin before the rest must be scrolled to. */
private const val APPROVALS_VISIBLE_WITHOUT_SCROLL = 2

@Composable
private fun ApprovalCard(
    approval: PendingApproval,
    onDecision: (PendingApproval, String, String) -> Unit,
) {
    val palette = CloverTheme.colors
    val needsInput = approval.needsTextInput()
    val secure = approval.isSecureCredentialForm()
    var draft by remember(approval.id) { mutableStateOf("") }
    val scoped = !needsInput && approval.options.any { it.id == "allow_session" }
    var expanded by rememberSaveable(approval.id) { mutableStateOf(needsInput) }
    val headline = when {
        secure -> "填写凭据"
        needsInput -> "需要补充"
        else -> approval.method?.takeIf { it.isNotBlank() } ?: "需要审批"
    }
    val summary = if (needsInput) {
        approval.inputPrompt()
    } else {
        approval.summary?.ifBlank { null } ?: approval.reason?.ifBlank { null } ?: "外部工具请求权限"
    }
    val allow = approval.options.firstOrNull { option ->
        val kind = option.kind.orEmpty().lowercase()
        !kind.contains("reject") && !kind.contains("deny") && !kind.contains("cancel")
    }
    val deny = approval.options.firstOrNull { option ->
        val kind = option.kind.orEmpty().lowercase()
        kind.contains("reject") || kind.contains("deny") || kind.contains("cancel")
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CloverRadii.Nested),
        color = palette.surface.copy(alpha = .9f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = .35f)),
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { expanded = !expanded }) {
                    Text(headline, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!needsInput || !expanded) {
                        Text(summary, style = MaterialTheme.typography.labelSmall, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = palette.textTertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (!needsInput && !scoped && allow != null) {
                    TextButton(
                        onClick = { onDecision(approval, allow.id, "") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(allow.label, style = MaterialTheme.typography.labelMedium) }
                }
                if (!needsInput && !scoped && deny != null) {
                    TextButton(
                        onClick = { onDecision(approval, deny.id, "") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(deny.label, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary) }
                }
            }
            if (scoped) {
                Text(summary, style = MaterialTheme.typography.bodySmall)
                Text("仅匹配相同主体、凭据、操作与参数。会话授权最多一小时。", style = MaterialTheme.typography.labelSmall)
                approval.options.forEach { option ->
                    TextButton(onClick = { onDecision(approval, option.id, "") }, modifier = Modifier.fillMaxWidth()) {
                        Text(option.label)
                    }
                }
            }
            if (expanded && !needsInput) {
                approval.reason?.takeIf { it.isNotBlank() && it != summary }?.let { reason ->
                    Text(reason, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                }
                approval.params?.let { params ->
                    Text(
                        params.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textTertiary,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (expanded && needsInput) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth().then(if (secure) Modifier else Modifier.heightIn(min = 88.dp)),
                    label = { Text(if (secure) "凭据" else "填写内容") },
                    placeholder = { Text(if (secure) "输入后只保存在本机加密库" else "输入后点提交") },
                    visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (secure) KeyboardType.Password else KeyboardType.Text,
                        imeAction = if (secure) ImeAction.Done else ImeAction.Default,
                    ),
                    singleLine = secure,
                    minLines = if (secure) 1 else 3,
                )
                if (secure) {
                    Text(
                        "明文不会发给模型，也不会出现在聊天记录里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                }
            }
            if (expanded && needsInput) {
                if (approval.options.isEmpty()) {
                    Text("没有可用的审批选项", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        approval.options.forEach { option ->
                            val negative = option.kind.orEmpty().lowercase().let { kind ->
                                kind.contains("reject") || kind.contains("deny") || kind.contains("cancel")
                            }
                            val submit = option.kind.equals("submit", ignoreCase = true) || option.id.equals("submit", ignoreCase = true)
                            val enabled = !submit || draft.isNotBlank()
                            if (negative) {
                                OutlinedButton(onClick = { onDecision(approval, option.id, "") }) { Text(option.label) }
                            } else {
                                Button(
                                    onClick = { onDecision(approval, option.id, draft) },
                                    enabled = enabled,
                                ) { Text(option.label) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProcessTimeline(
    steps: List<ChatBubble>,
    isResponding: Boolean,
    showCurrentRound: Boolean = false,
    liveSummary: String? = null,
    collabLabel: String? = null,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    onCancelDownload: (ChatMedia) -> Unit = {},
    onOpenFile: (ChatMedia) -> Unit = {},
    downloadFor: (ChatMedia) -> AttachmentDownloadUi? = { null },
    onQuote: (ChatBubble) -> Unit,
    onCopy: (ChatBubble) -> Unit,
    onExpand: (ChatBubble) -> Unit = {},
    expandingHistoryIndex: Int = -1,
    onOpenThinking: (List<ChatBubble>) -> Unit,
    highlighted: Boolean = false,
) {
    val palette = CloverTheme.colors
    Column(Modifier.fillMaxWidth().semantics { selected = highlighted }
        .then(if (highlighted) Modifier.background(palette.accent.copy(alpha = .16f), RoundedCornerShape(CloverRadii.Nested)) else Modifier)
        .padding(start = 14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onOpenThinking(steps) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CloverPulseIndicator(
                modifier = Modifier.size(12.dp),
                tint = if (isResponding) palette.success else palette.textTertiary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    liveSummary != null -> liveSummary
                    collabLabel != null -> collabLabel
                    steps.all { it.role == "compact" } && steps.any { it.streaming } -> "压缩中"
                    steps.all { it.role == "compact" } -> "上下文压缩"
                    steps.all(::isTurnStatusPlaceholder) -> "正在思考"
                    isResponding && steps.any { !it.toolDone && it.role == "tool" } -> "执行中"
                    else -> "思考了 ${steps.count { !isTurnStatusPlaceholder(it) }} 步"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textTertiary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "查看思考过程",
                tint = palette.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        currentRoundReasoning(steps, showCurrentRound)?.let { body ->
            CurrentRoundPane(body, imageHeaders, imageBaseUrl)
        }
    }
}

/** The reasoning round still growing, inside a fixed-height quiet pane. */
internal fun currentRoundReasoning(steps: List<ChatBubble>, live: Boolean): ChatBubble? {
    if (!live) return null
    return steps.lastOrNull { bubble ->
        bubble.role == "reasoning" && bubble.reasoningHasContent && bubble.content.isNotBlank()
    }
}

/** Fixed-height pane for the round that is still growing. A quiet track is the only chrome. */
@Composable
private fun CurrentRoundPane(
    bubble: ChatBubble,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
) {
    val palette = CloverTheme.colors
    val scroll = rememberScrollState()
    var viewportHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(bubble.content) {
        scroll.scrollTo(scroll.maxValue)
    }
    val shape = RoundedCornerShape(CloverRadii.Nested)
    val surface = MaterialTheme.colorScheme.surfaceVariant
    Box(
        Modifier
            .fillMaxWidth()
            .padding(end = 8.dp)
            .heightIn(max = 160.dp)
            .clip(shape)
            .background(surface)
            .onSizeChanged { viewportHeight = it.height }
            .testTag("current-round-pane"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            MarkdownText(
                markdown = bubble.content,
                color = palette.textSecondary,
                imageHeaders = imageHeaders,
                imageBaseUrl = imageBaseUrl,
                streaming = bubble.streaming,
            )
        }
        if (scroll.maxValue > 0 && viewportHeight > 0) {
            val travel = (viewportHeight - 28).coerceAtLeast(1)
            val thumb = ((viewportHeight.toFloat() / (viewportHeight + scroll.maxValue)) * travel)
                .coerceIn(18f, travel.toFloat())
            val span = (travel - thumb).coerceAtLeast(1f)
            val top = scroll.value / scroll.maxValue.toFloat() * span
            Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 5.dp).width(2.dp).fillMaxHeight()) {
                drawLine(
                    color = palette.textTertiary.copy(alpha = 0.35f),
                    start = Offset(size.width / 2f, top),
                    end = Offset(size.width / 2f, top + thumb),
                    strokeWidth = size.width,
                    cap = StrokeCap.Round,
                )
            }
        }
        if (scroll.value > 0) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(12.dp)
                    .background(Brush.verticalGradient(listOf(surface, Color.Transparent))),
            )
        }
    }
}

@Composable
private fun ThinkingSheet(
    steps: List<ChatBubble>,
    collabLabel: String? = null,
    collabTasks: List<TaskSummary> = emptyList(),
    onOpenTask: (String) -> Unit = {},
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    onDismiss: () -> Unit,
    onDownload: (ChatMedia) -> Unit,
    onCancelDownload: (ChatMedia) -> Unit = {},
    onOpenFile: (ChatMedia) -> Unit = {},
    downloadFor: (ChatMedia) -> AttachmentDownloadUi? = { null },
    onQuote: (ChatBubble) -> Unit,
    onCopy: (ChatBubble) -> Unit,
    onExpand: (ChatBubble) -> Unit = {},
    expandingHistoryIndex: Int = -1,
    onLoadShareLinks: LoadShareLinks? = null,
    onCreateShareLink: CreateShareLink? = null,
    onRevokeShareLink: RevokeShareLink? = null,
    onBundleDownload: ((deliverables: List<String>, onDone: () -> Unit) -> Unit)? = null,
    onCopiedNotice: () -> Unit = {},
) {
    val palette = CloverTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.bg) {
        val delegates = remember(collabTasks) {
            collabTasks.filter { it.mode.equals("single", ignoreCase = true) && it.childCount == 0 }
        }
        val groupTasks = remember(collabTasks) {
            collabTasks.filter { it.childCount > 0 || it.mode.lowercase() in THINKING_COLLAB_MODES }
        }
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 20.dp, vertical = 4.dp),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "thinking-header") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Psychology, contentDescription = null, tint = palette.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        collabLabel ?: "思考了 ${steps.size} 步",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
            }
            if (delegates.isNotEmpty()) {
                item(key = "subagent-flow", contentType = "subagent-flow") {
                    TaskFlowStrip(
                        children = delegates.map { TaskNode(it) },
                        mode = "single",
                        title = collabFoldLabel(delegates, false),
                        onOpenTask = { onOpenTask(it.id) },
                    )
                }
            }
            items(groupTasks, key = { it.id }, contentType = { "collab-task" }) { task ->
                Surface(
                    onClick = { onOpenTask(task.id) },
                    color = palette.surfaceAlt,
                    shape = RoundedCornerShape(CloverRadii.Nested),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(task.description.ifBlank { task.id }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${task.mode} · ${task.completedChildren}/${task.childCount.coerceAtLeast(0)} · ${task.status}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textTertiary,
                        )
                    }
                }
            }
            items(steps, key = { it.id }, contentType = { step ->
                when {
                    step.role == "compact" -> "compact"
                    step.role == "reasoning" || step.isIntermediate -> "reasoning"
                    else -> "tool"
                }
            }) { step ->
                when {
                    step.role == "compact" -> CompactProgressRow(step.content)
                    step.role == "reasoning" || step.isIntermediate -> ReasoningPart(step, imageHeaders, imageBaseUrl)
                    else -> ToolPart(
                        step,
                        imageHeaders,
                        imageBaseUrl,
                        onDownload,
                        onCancelDownload,
                        onOpenFile,
                        downloadFor,
                        onQuote,
                        onCopy,
                        onExpand,
                        expanding = expandingHistoryIndex >= 0 && expandingHistoryIndex == step.historyIndex,
                        onLoadShareLinks = onLoadShareLinks,
                        onCreateShareLink = onCreateShareLink,
                        onRevokeShareLink = onRevokeShareLink,
                        onBundleDownload = onBundleDownload,
                        onCopiedNotice = onCopiedNotice,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactProgressRow(label: String) {
    val palette = CloverTheme.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        LinearProgressIndicator(
            progress = { if (label.startsWith("正在压缩")) 0.45f else 1f },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(CloverRadii.Pill)),
            color = palette.accent,
            trackColor = palette.border,
        )
    }
}

@Composable
private fun ReasoningPart(
    bubble: ChatBubble,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
) {
    if (bubble.content.isBlank()) return
    Column(Modifier.fillMaxWidth()) {
        bubble.reasoningRound?.takeIf { it > 1 }?.let { round ->
            Text("第 $round 轮", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
        }
        MarkdownText(markdown = bubble.content, imageHeaders = imageHeaders, imageBaseUrl = imageBaseUrl)
    }
}

@Composable
private fun ToolPart(
    bubble: ChatBubble,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    onCancelDownload: (ChatMedia) -> Unit = {},
    onOpenFile: (ChatMedia) -> Unit = {},
    downloadFor: (ChatMedia) -> AttachmentDownloadUi? = { null },
    onQuote: (ChatBubble) -> Unit,
    onCopy: (ChatBubble) -> Unit,
    onExpand: (ChatBubble) -> Unit = {},
    expanding: Boolean = false,
    onLoadShareLinks: LoadShareLinks? = null,
    onCreateShareLink: CreateShareLink? = null,
    onRevokeShareLink: RevokeShareLink? = null,
    onBundleDownload: ((deliverables: List<String>, onDone: () -> Unit) -> Unit)? = null,
    onCopiedNotice: () -> Unit = {},
) {
    val palette = CloverTheme.colors
    var expanded by remember(bubble.id) { mutableStateOf(false) }
    var menuExpanded by remember(bubble.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { expanded = !expanded },
                    onLongClick = { menuExpanded = true },
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!bubble.toolDone && bubble.toolSuccess != false) {
                CloverPulseIndicator(Modifier.size(10.dp), palette.accent)
            } else {
                Box(
                    Modifier.size(7.dp).clip(CircleShape).background(
                        if (bubble.toolSuccess == false) palette.danger else palette.success,
                    ),
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                bubble.toolName ?: "工具调用",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !bubble.toolDone -> "运行中"
                    bubble.toolSuccess == false -> "失败"
                    bubble.toolName == "terminal" && bubble.toolOutput?.contains("\nbackground terminal started") == true -> "已启动"
                    else -> "完成"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (bubble.toolSuccess == false) palette.danger else palette.textTertiary,
            )
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起工具详情" else "展开工具详情",
                tint = palette.textTertiary,
                modifier = Modifier.padding(start = 2.dp).size(18.dp),
            )
        }
        MessageActionMenu(
            expanded = menuExpanded,
            onDismiss = { menuExpanded = false },
            onQuote = { onQuote(bubble) },
            onCopy = { onCopy(bubble) },
        )
    }
    AnimatedVisibility(visible = expanded) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 4.dp)) {
            bubble.toolArgs?.takeIf { it.isNotBlank() }?.let {
                Text("输入", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                MonoBlock(it)
            }
            val hideRawFileSend = shouldHideRawFileSendToolOutput(
                toolName = bubble.toolName,
                toolSuccess = bubble.toolSuccess,
                toolOutput = bubble.toolOutput,
                attachments = bubble.attachments,
            )
            if (!hideRawFileSend) {
                bubble.toolOutput?.takeIf { it.isNotBlank() }?.let {
                    Text(if (bubble.toolSuccess == false) "错误" else "结果", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                    MarkdownText(
                        markdown = it,
                        color = palette.textSecondary,
                        imageHeaders = imageHeaders,
                        imageBaseUrl = imageBaseUrl,
                    )
                    if (bubble.contentTruncated) {
                        FullTextButton(bubble, expanding, onExpand)
                    }
                }
            }
            bubble.attachments.forEach { media ->
                ChatMediaPreview(
                    media, imageHeaders, imageBaseUrl, onDownload, downloadFor(media),
                    onCancelDownload = onCancelDownload,
                    onOpenFile = onOpenFile,
                    onLoadShareLinks = onLoadShareLinks,
                    onCreateShareLink = onCreateShareLink,
                    onRevokeShareLink = onRevokeShareLink,
                    onCopiedNotice = onCopiedNotice,
                )
            }
            val bundleTargets = bundleDeliverableTargets(bubble.attachments, imageBaseUrl)
            if (bundleTargets.size >= 2 && onBundleDownload != null) {
                Spacer(Modifier.height(6.dp))
                FileDeliveryBundleBar(
                    fileCount = bundleTargets.size,
                    onBundleZip = { onDone -> onBundleDownload(bundleTargets, onDone) },
                    bundleKey = bundleTargets.joinToString("\n"),
                )
            }
        }
    }
}

@Composable
private fun MonoBlock(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 4.dp),
    )
}

@Composable
private fun ComposerBar(
    state: AppUiState,
    vm: AppViewModel,
    onChange: (String) -> Unit,
    onDraftChanged: () -> Unit = {},
    onSend: () -> Unit,
    onPickModel: () -> Unit,
    showAttachmentOptions: Boolean,
    onToggleAttachment: () -> Unit,
    onCameraCapture: () -> Unit,
    onVoiceCapture: () -> Unit,
    onVisualPick: () -> Unit,
    onFilePick: () -> Unit,
    onExpandDraft: () -> Unit,
    expandingDraft: Boolean,
    expandError: String?,
    onRemoveMedia: (String) -> Unit,
    onRetryMedia: (String) -> Unit,
    onRestoreOutbound: (String) -> Unit,
    onRemoveOutbound: (String) -> Unit,
    onClearQuote: () -> Unit,
    isRecordingVoice: Boolean,
    voiceLocked: Boolean,
    voicePaused: Boolean,
    holdPhase: HoldTalkPhase,
    lockProgress: Float,
    recordingElapsedSec: Int,
    captureHint: String?,
    onHoldTalk: (HoldTalkPhase, Float, Boolean) -> Unit,
    onHoldRelease: (HoldTalkPhase, Boolean) -> Unit,
    micGranted: Boolean,
    onPauseVoice: () -> Unit,
    voiceLevel: () -> Float,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
) {
    val palette = CloverTheme.colors
    val context = LocalContext.current
    var showContextSheet by rememberSaveable { mutableStateOf(false) }
    var outboundMenuItem by remember { mutableStateOf<OutboundQueueItem?>(null) }
    LaunchedEffect(state.composer, state.pendingQuote, state.pendingMedia) {
        kotlinx.coroutines.delay(400)
        onDraftChanged()
    }
    val hasStreamingBubble = remember(state.bubbles) { state.bubbles.asReversed().any { it.streaming } }
    val chatWorking = state.isResponding || hasStreamingBubble
    val activityLabel = composerActivityLabel(
        agentWorking = state.isResponding,
        commandExecuting = state.commandExecuting,
        streaming = hasStreamingBubble,
    )
    val activityWorking = activityLabel != ComposerActivityLabel.Hidden
    val hasInput = state.composer.isNotBlank() || state.pendingMedia.isNotEmpty() || state.pendingQuote != null
    val isStopCommand = state.composer.trim().equals("/stop", ignoreCase = true)
    val shownActivity = activityStatusLine(state.activityLine)
    LaunchedEffect(showContextSheet) {
        if (showContextSheet) vm.refreshContextInspect()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        state.pendingQuote?.let { quote ->
            QuoteCard(
                quote = quote,
                compact = false,
                onClear = onClearQuote,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (!isRecordingVoice && !activityWorking && !shownActivity.isNullOrBlank()) {
            Text(
                shownActivity,
                color = if (activityStatusFailed(state.activityLine, shownActivity)) palette.danger else palette.textTertiary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 4.dp, bottom = 7.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.attachmentDownload.phase == AttachmentDownloadPhase.Running) {
            val caption = composerDownloadCaption(state.attachmentDownload)
            Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp)) {
                val total = state.attachmentDownload.bytesTotal
                if (total != null && total > 0L) {
                    LinearProgressIndicator(
                        progress = { (state.attachmentDownload.percent ?: 0) / 100f },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
                }
                if (!caption.isNullOrBlank()) {
                    Text(
                        caption,
                        color = palette.textTertiary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        state.attachmentNotice?.takeIf { it.isComplete || it.isError }?.let { notice ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                when {
                    notice.isError -> Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(15.dp))
                    notice.isComplete -> Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.success, modifier = Modifier.size(15.dp))
                    else -> CloverPulseIndicator(Modifier.size(14.dp), palette.accent)
                }
                Text(
                    notice.text,
                    color = when {
                        notice.isError -> palette.danger
                        notice.isComplete -> palette.accent
                        else -> palette.textTertiary
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedVisibility(visible = showAttachmentOptions && !isRecordingVoice) {
            Column {
                AttachmentActionRow(
                    showSessionCard = state.settings.showSessionCard,
                    onToggleSessionCard = { shown ->
                        vm.updateSettings { it.copy(showSessionCard = shown) }
                    },
                    onCameraCapture = onCameraCapture,
                    onVoiceCapture = onVoiceCapture,
                    onVisualPick = onVisualPick,
                    onFilePick = onFilePick,
                    onExpandDraft = onExpandDraft,
                    expandingDraft = expandingDraft,
                    expandEnabled = state.settings.connectionMode != "standalone" &&
                        state.composer.isNotBlank() && !expandingDraft,
                    showLuckyStart = showsLuckyComposer(state.settings.connectionMode, state.socketState) &&
                        !state.luckyActive,
                    onLuckyStart = {
                        vm.runLuckyCommand("/lucky on")
                        onToggleAttachment()
                    },
                )
                if (chatTopBarLead(state.settings.connectionMode, state.socketState) == ChatTopBarLead.Model) {
                    ModelSwitchButton(state = state, onClick = onPickModel)
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (isRecordingVoice) {
            val slideLabel = when {
                voiceLocked -> if (voicePaused) "已暂停" else "已锁定"
                holdPhase == HoldTalkPhase.CancelArmed -> "松手取消"
                else -> "左滑取消"
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp)) {
                if (!voiceLocked && state.settings.voiceLockHintShown < 3) {
                    Text("上滑可锁定", color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
                }
                if (voiceLocked && voicePaused && !state.settings.voicePauseHintSeen) {
                    Text("暂停后可继续", color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
                }
                if (voiceLocked) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        TextButton(
                            onClick = onCancelVoice,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = null,
                                tint = palette.danger,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "取消",
                                color = palette.danger,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CloverPulseIndicator(tint = palette.danger, animate = !voicePaused)
                    Icon(
                        if (voiceLocked) Icons.Outlined.Lock else Icons.Outlined.Mic,
                        contentDescription = null,
                        tint = palette.danger,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                translationY = if (voiceLocked) 0f else -lockProgress * 18.dp.toPx()
                            },
                    )
                    Text(
                        text = "$slideLabel ${formatElapsed(recordingElapsedSec)}",
                        color = palette.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                    VoiceWaveform(paused = voicePaused, level = voiceLevel, modifier = Modifier.weight(1f))
                    if (voiceLocked) {
                        TextButton(
                            onClick = onPauseVoice,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(if (voicePaused) "继续" else "暂停", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = onStopVoice,
                            shape = RoundedCornerShape(CloverRadii.Pill),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.danger,
                                contentColor = palette.onDanger,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 34.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("结束", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        } else if (!expandError.isNullOrBlank()) {
            Text(
                text = expandError,
                color = palette.danger,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        } else if (!captureHint.isNullOrBlank()) {
            Text(
                text = captureHint,
                color = palette.danger,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        }
        if (state.pendingMedia.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("附件 ${state.pendingMedia.size}", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                if (state.pendingMedia.any { com.luckyagent.android.data.media.ChatImageCompress.isCompressibleMime(it.mimeType, it.fileName) }) {
                    val sendOriginal = state.pendingMedia.any { it.sendOriginal }
                    FilterChip(
                        selected = sendOriginal,
                        onClick = { vm.setSendOriginalImage(context.contentResolver, !sendOriginal) },
                        label = { Text("原图") },
                    )
                }
                val failed = state.pendingMedia.count { it.error != null }
                val uploading = state.pendingMedia.count { it.descriptor == null && it.error == null }
                Text(
                    when {
                        failed > 0 -> "$failed 个失败"
                        uploading > 0 -> "$uploading 个上传中"
                        else -> "已就绪"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (failed > 0) palette.danger else palette.textTertiary,
                )
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.pendingMedia.forEach { media ->
                    PendingMediaChip(media, onRemove = { onRemoveMedia(media.id) }, onRetry = { onRetryMedia(media.id) })
                }
            }
        }
        val visibleOutbound = state.outboundQueue.filter { it.status == OutboundQueueStatus.Failed }
        if (visibleOutbound.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                visibleOutbound.forEach { item ->
                    OutboundQueueChip(
                        item = item,
                        onRetry = { vm.retryOutboundMessage(item.id) },
                        onLongPress = { outboundMenuItem = item },
                    )
                }
            }
        }
        if (state.settings.connectionMode == "standalone") {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "独立聊天 · 约 ${state.standaloneTokens} token",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                )
                TextButton(onClick = vm::compactStandalone) { Text("压缩") }
            }
            state.standaloneNotice?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        if (activityWorking) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                CloverPulseIndicator()
                StreamingDots()
                Text(
                    if (activityLabel == ComposerActivityLabel.Executing) "执行中" else "生成中",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                )
            }
        }
        if (showsLuckyComposer(state.settings.connectionMode, state.socketState) &&
            showsLuckyComposerRow(state.luckyActive, state.luckyPending.size)
        ) {
            LuckyComposerControl(
                state = state,
                onCommand = { command -> vm.runLuckyCommand(command) },
                onRetry = vm::retryLuckySegment,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth().imePadding(),
            color = palette.surface.copy(alpha = state.settings.composerOpacity.coerceIn(0, 100) / 100f),
            shape = RoundedCornerShape(CloverRadii.ComposerPill),
            border = BorderStroke(1.dp, palette.border.copy(alpha = .4f)),
            shadowElevation = 0.dp,
        ) {
        Row(
            Modifier
                .padding(start = 2.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleAttachment,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    if (showAttachmentOptions) Icons.Outlined.Close else Icons.Outlined.Add,
                    contentDescription = if (showAttachmentOptions) "关闭附件选项" else "添加附件",
                    tint = palette.textSecondary,
                )
            }
            BasicTextField(
                value = state.composer,
                onValueChange = onChange,
                cursorBrush = SolidColor(palette.accent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp, max = 140.dp)
                    .padding(horizontal = 2.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (state.composer.isEmpty()) {
                        Text(
                            when {
                                state.luckyActive -> "继续添加，提交时一起发给电脑"
                                state.settings.connectionMode == "standalone" -> "直接问模型，/search 搜索"
                                else -> "问 LuckyAgent"
                            },
                            color = palette.textTertiary,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                },
            )
            if (showsContextRing(state.settings.connectionMode, state.socketState)) {
                ContextUsageButton(
                    state = state,
                    onClick = { showContextSheet = true },
                )
            }
            if (voiceCaptureAction(isRecordingVoice && voiceLocked) == VoiceCaptureAction.Stop) {
                IconButton(
                    onClick = onStopVoice,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.danger.copy(alpha = 0.14f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Stop,
                        contentDescription = voiceCaptureButtonContentDescription(isRecordingVoice = true),
                        tint = palette.danger,
                    )
                }
            } else {
                HoldTalkButton(
                    recording = isRecordingVoice,
                    locked = voiceLocked,
                    cancelArmed = holdPhase == HoldTalkPhase.CancelArmed,
                    micGranted = micGranted,
                    onGesture = onHoldTalk,
                    onRelease = onHoldRelease,
                    onNeedPermission = onVoiceCapture,
                )
            }
            // Same source of truth as the label above; recomputing the condition
            // here is how the text and the spinner drift apart.
            if (activityLabel == ComposerActivityLabel.Executing) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(palette.surfaceAlt),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            } else {
                SendButton(
                    enabled = hasInput || chatWorking && isStopCommand,
                    contentDescription = if (isStopCommand) "发送 /stop" else "发送",
                    onClick = onSend,
                    onLongClick = {},
                )
            }
        }
        }
        if (showContextSheet) {
            ContextInspectSheet(
                state = state,
                onDismiss = { showContextSheet = false },
                onRetry = vm::refreshContextInspect,
            )
        }
    }
    outboundMenuItem?.let { item ->
        val canRestore = !item.status.isInFlight()
        AlertDialog(
            onDismissRequest = { outboundMenuItem = null },
            title = { Text(if (canRestore) "处理排队消息" else "清理滞留状态") },
            text = { Text(item.preview) },
            confirmButton = {
                if (canRestore) {
                    TextButton(onClick = {
                        outboundMenuItem = null
                        onRestoreOutbound(item.id)
                    }) { Text("放回输入框") }
                } else {
                    TextButton(onClick = {
                        outboundMenuItem = null
                        onRemoveOutbound(item.id)
                    }) { Text("移除状态", color = palette.danger) }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canRestore) {
                        TextButton(onClick = {
                            outboundMenuItem = null
                            onRemoveOutbound(item.id)
                        }) { Text("删除", color = palette.danger) }
                    }
                    TextButton(onClick = { outboundMenuItem = null }) { Text("取消") }
                }
            },
        )
    }
}

/**
 * Collecting row above the composer. Idle start is not drawn here.
 * While collecting, the slot is 「正在收集」 plus 查看 / 提交 / 放弃.
 */
@Composable
private fun LuckyComposerControl(
    state: AppUiState,
    onCommand: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    val failed = state.luckyPending.filter { it.error != null }
    val waiting = state.luckyPending.count { it.error == null }
    val collecting = state.luckyActive
    val tint = if (failed.isNotEmpty()) CloverTheme.colors.danger else CloverTheme.colors.accent
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp)) {
        if (collecting || failed.isNotEmpty() || waiting > 0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        failed.isNotEmpty() -> "${failed.size} 段没送进"
                        waiting > 0 -> "${luckyCollectingLabel(state.luckySegments)} · $waiting 段发送中"
                        else -> luckyCollectingLabel(state.luckySegments)
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                failed.firstOrNull()?.let { segment ->
                    TextButton(
                        onClick = { onRetry(segment.id) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text("重试", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        if (collecting) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                luckyComposerActions(active = true).forEach { (command, label) ->
                    TextButton(
                        onClick = { onCommand(command) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldTalkButton(
    recording: Boolean,
    locked: Boolean,
    cancelArmed: Boolean,
    micGranted: Boolean,
    onGesture: (HoldTalkPhase, Float, Boolean) -> Unit,
    onRelease: (HoldTalkPhase, Boolean) -> Unit,
    onNeedPermission: () -> Unit,
) {
    val palette = CloverTheme.colors
    val viewConfiguration = LocalViewConfiguration.current
    Box(
        Modifier
            .size(42.dp)
            .pointerInput(locked, micGranted) {
                val slop = viewConfiguration.touchSlop
                val cancelPx = 72.dp.toPx()
                val lockPx = 96.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!micGranted) {
                        onNeedPermission()
                        return@awaitEachGesture
                    }
                    var dx = 0f
                    var dy = 0f
                    var pastSlop = false
                    // Holding still past the long-press timeout is as deliberate as moving past slop.
                    var heldLong = false
                    val holdDeadline = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
                    var lastUptime = down.uptimeMillis
                    var phase = HoldTalkPhase.Idle
                    while (true) {
                        val event = if (pastSlop || heldLong) {
                            awaitPointerEvent(PointerEventPass.Main)
                        } else {
                            withTimeoutOrNull((holdDeadline - lastUptime).coerceAtLeast(1L)) {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                        }
                        if (event == null) {
                            heldLong = true
                            if (phase == HoldTalkPhase.Idle) phase = HoldTalkPhase.Holding
                            onGesture(phase, holdTalkLockProgress(dy, lockPx), true)
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        lastUptime = change.uptimeMillis
                        val delta = change.positionChange()
                        dx += delta.x
                        dy += delta.y
                        if (kotlin.math.hypot(dx.toDouble(), dy.toDouble()) >= slop) pastSlop = true
                        phase = holdTalkPhase(
                            HoldTalkGesture(dx, dy, slop, cancelPx, lockPx),
                            locked = locked,
                        )
                        onGesture(phase, holdTalkLockProgress(dy, lockPx), pastSlop || heldLong)
                        change.consume()
                    }
                    onRelease(phase, pastSlop || heldLong)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Mic,
            contentDescription = "按住说话",
            tint = when {
                cancelArmed -> palette.danger
                recording -> palette.accent
                else -> palette.textSecondary
            },
        )
    }
}

@Composable
private fun SendButton(
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Box(
        Modifier
                .size(44.dp)
            .clip(CircleShape)
            .background(if (enabled) CloverTheme.colors.accent else CloverTheme.colors.surfaceAlt)
            .combinedClickable(
                enabled = true,
                onClick = { if (enabled) onClick() },
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.Send,
            contentDescription = contentDescription,
            tint = if (enabled) MaterialTheme.colorScheme.onPrimary else CloverTheme.colors.textTertiary,
        )
    }
}

@Composable
private fun OutboundQueueChip(
    item: OutboundQueueItem,
    onRetry: () -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val palette = CloverTheme.colors
    val label = outboundStatusLabel(item.status).ifBlank {
        when (item.status) {
            OutboundQueueStatus.Persisting -> "保存中"
            OutboundQueueStatus.Queued -> "排队中"
            OutboundQueueStatus.Sending -> "发送中"
            OutboundQueueStatus.Accepted -> "已接收"
            OutboundQueueStatus.ServerQueued -> "等待中"
            OutboundQueueStatus.Running -> "处理中"
            OutboundQueueStatus.Failed -> "未送达"
        }
    }
    Surface(
        shape = RoundedCornerShape(CloverRadii.Pill),
        color = if (item.status == OutboundQueueStatus.Failed) palette.surfaceAlt else palette.surface,
        border = BorderStroke(1.dp, (if (item.status == OutboundQueueStatus.Failed) palette.danger else palette.border).copy(alpha = .4f)),
        modifier = if (onLongPress != null) Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress) else Modifier,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = if (item.status == OutboundQueueStatus.Failed) palette.danger else palette.textTertiary)
            Text(
                item.preview,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
            if (item.status == OutboundQueueStatus.Failed) {
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}

private val ContextBucketOrder = listOf(
    "system" to "系统",
    "history" to "历史",
    "memory" to "记忆",
    "rag" to "检索",
    "tool_result" to "工具",
    "user" to "用户",
)

private val ContextBucketColors = listOf(
    Color(0xFF356F42),
    Color(0xFF3D6B8C),
    Color(0xFF8A6A2F),
    Color(0xFF6E5A8A),
    Color(0xFF8C4E3A),
    Color(0xFF4E7A55),
)

@Composable
private fun ContextUsageButton(
    state: AppUiState,
    onClick: () -> Unit,
) {
    val palette = CloverTheme.colors
    val usage = state.contextInspect?.usage
    val ratio = ((usage?.ratio ?: 0.0).toFloat()).coerceIn(0f, 1.5f)
    val tint = when {
        state.contextInspectError != null -> palette.danger
        ratio >= 0.9f -> palette.danger
        ratio >= 0.75f -> palette.warning
        else -> palette.accent
    }
    val label = when {
        usage == null -> "—"
        else -> TokenFormat.compact(usage.totalTokens)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(CloverRadii.Pill))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (state.contextInspectLoading && usage == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = palette.accent,
                )
            } else {
                ContextUsageRing(ratio = ratio.coerceAtMost(1f), color = tint)
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun ContextUsageRing(
    ratio: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(18.dp)) {
        val stroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        val inset = stroke.width / 2f
        val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = color.copy(alpha = 0.22f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke,
        )
        if (ratio > 0f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * ratio,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke,
            )
        }
    }
}

@Composable
internal fun ContextInspectSheet(
    state: AppUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
    val palette = CloverTheme.colors
    val inspect = state.contextInspect
    val usage = inspect?.usage
    var expandedSectionIndex by remember(inspect?.sections) { mutableStateOf<Int?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.bg,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("当前上下文", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("本地估算，不是供应商账单", style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
                }
                IconButton(onClick = onRetry, enabled = !state.contextInspectLoading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新上下文", tint = palette.textSecondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = palette.textSecondary)
                }
            }
            if (state.contextInspectLoading) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = palette.accent,
                )
            }
            state.contextInspectError?.let { error ->
                Text(error, color = palette.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
            }
            inspect?.let { response ->
                ContextWindowConfig(response)
                response.compactTrace?.let { trace ->
                    ContextCompactTrace(trace)
                }
            }
            if (usage != null) {
                val ratioPct = (usage.ratio * 100).toInt().coerceAtLeast(0)
                Text(
                    "${TokenFormat.full(usage.totalTokens)} / ${TokenFormat.full(usage.availableTokens)} · $ratioPct%",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    "剩余 ${TokenFormat.full(usage.headroomTokens)} · ${usage.messageCount} 条消息",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                )
                Spacer(Modifier.height(12.dp))
                ContextBucketOrder.forEachIndexed { index, (key, label) ->
                    ContextBucketRow(
                        label = label,
                        bucket = usage.buckets[key] ?: ContextBucketUsage(),
                        color = ContextBucketColors[index],
                        total = usage.totalTokens.coerceAtLeast(1),
                    )
                }
            }
            inspect?.sections?.takeIf { it.isNotEmpty() }?.let { sections ->
                Spacer(Modifier.height(16.dp))
                Text("组成", style = MaterialTheme.typography.titleSmall, color = palette.text)
                Spacer(Modifier.height(8.dp))
                sections.forEach { section ->
                    val expanded = expandedSectionIndex == section.index
                    ContextSectionRow(
                        section = section,
                        expanded = expanded,
                        showCompactionRetention = section.bucket == "history" && inspect.compactTrace != null,
                        onToggle = {
                            expandedSectionIndex = if (expanded) null else section.index
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ContextWindowConfig(response: ContextInspectResponse) {
    val palette = CloverTheme.colors
    val rows = buildList {
        response.strategy?.takeIf { it.isNotBlank() }?.let { add("策略" to contextStrategyLabel(it)) }
        response.slidingWindowSize?.let { add("滑动窗口" to it.toString()) }
        response.maxConversationTurns?.let { add("最大回合" to it.toString()) }
        response.memoryBudget?.let { add("记忆预算" to TokenFormat.full(it)) }
        response.summarizeThreshold?.let { add("压缩阈值" to "${(it * 100).toInt()}%") }
    }
    if (rows.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    Text("窗口配置", style = MaterialTheme.typography.titleSmall, color = palette.text)
    Spacer(Modifier.height(4.dp))
    rows.forEach { (label, value) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
            Text(value, style = MaterialTheme.typography.bodySmall, color = palette.text)
        }
    }
}

@Composable
private fun ContextCompactTrace(trace: CompactTraceRecord) {
    val palette = CloverTheme.colors
    Spacer(Modifier.height(14.dp))
    Text("上次压缩", style = MaterialTheme.typography.titleSmall, color = palette.text)
    Spacer(Modifier.height(4.dp))
    val rows = buildList {
        trace.trigger?.takeIf { it.isNotBlank() }?.let { add("触发" to contextCompactTriggerLabel(it)) }
        trace.createdAt?.takeIf { it.isNotBlank() }?.let { add("时间" to it) }
        trace.preTokenEstimate?.let { pre ->
            val post = trace.postTokenEstimate
            add("压缩前后" to if (post == null) TokenFormat.full(pre) else "${TokenFormat.full(pre)} → ${TokenFormat.full(post)}")
        }
        trace.summaryTokens?.let { add("摘要" to TokenFormat.full(it)) }
        trace.droppedMessages?.let { add("丢掉" to "$it 条") }
        trace.retainedMessages?.let { add("留下" to "$it 条") }
        trace.summarySource?.takeIf { it.isNotBlank() }?.let { add("来源" to it) }
    }
    rows.forEach { (label, value) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
            Text(value, style = MaterialTheme.typography.bodySmall, color = palette.text)
        }
    }
}

private fun contextStrategyLabel(strategy: String): String = when (strategy) {
    "oldest_first" -> "最早优先"
    "low_priority_first" -> "低优先级优先"
    "sliding_window" -> "滑动窗口"
    "summarize" -> "摘要"
    else -> strategy
}

private fun contextCompactTriggerLabel(trigger: String): String = when (trigger) {
    "manual" -> "手动"
    "auto" -> "自动"
    "threshold" -> "达到阈值"
    else -> trigger
}

@Composable
private fun ContextBucketRow(
    label: String,
    bucket: ContextBucketUsage,
    color: Color,
    total: Int,
) {
    val palette = CloverTheme.colors
    val fraction = (bucket.tokens.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = palette.text)
            Text(
                "${TokenFormat.full(bucket.tokens)} · ${bucket.messages}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(CloverRadii.Pill))
                .background(palette.border),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .background(color),
            )
        }
    }
}

@Composable
private fun ContextSectionRow(
    section: ContextSection,
    expanded: Boolean,
    showCompactionRetention: Boolean,
    onToggle: () -> Unit,
) {
    val palette = CloverTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${section.index + 1}. ${contextSectionLabel(section.label)}",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                TokenFormat.compact(section.tokens),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起段落" else "展开段落",
                tint = palette.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showCompactionRetention) {
            Text(
                "压缩后保留",
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        val body = if (expanded) section.content.ifBlank { section.preview } else section.preview
        if (body.isNotBlank()) {
            Text(
                body,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
            )
        }
    }
}

private fun contextSectionLabel(label: String): String = when (label) {
    "system_prompt" -> "系统提示"
    "tool_catalog" -> "工具目录"
    "history" -> "历史"
    "compact_summary" -> "压缩摘要"
    "core_memory" -> "核心记忆"
    "working_memory" -> "工作记忆"
    "session_history_memory" -> "会话记忆"
    "recent_context" -> "近期上下文"
    "rag" -> "检索"
    "skill_route" -> "技能路由"
    "attachment" -> "附件"
    "tool_result" -> "工具结果"
    "user" -> "用户"
    else -> label.ifBlank { "其他" }
}

/**
 * The top bar's primary action while the runtime is not reachable.
 * Without an address there is nothing to retry, so it opens Settings instead.
 */
@Composable
private fun ConnectLead(
    state: AppUiState,
    onConnect: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = CloverTheme.colors
    val needsSetup = state.settings.apiBase.isBlank()
    val connecting = state.socketState == SocketState.Connecting ||
        state.socketState == SocketState.Reconnecting
    val failed = state.socketState == SocketState.Error
    Row(
        modifier = Modifier
            .widthIn(max = 210.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(CloverRadii.Pill))
            .clickable(role = Role.Button) {
                if (needsSetup) onOpenSettings() else onConnect()
            }
            .semantics { contentDescription = if (needsSetup) "设置电脑连接" else "连接电脑" }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            connecting -> CircularProgressIndicator(
                modifier = Modifier.size(15.dp),
                strokeWidth = 1.6.dp,
                color = palette.warning,
            )
            failed -> Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = palette.danger,
                modifier = Modifier.size(17.dp),
            )
            else -> Icon(
                Icons.Outlined.Refresh,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                if (needsSetup) "设置电脑" else "连接电脑",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                socketStateLabel(state.socketState),
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) palette.danger else palette.textTertiary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ModelSwitchButton(
    state: AppUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CloverTheme.colors
    val activeChat = state.activeModels["chat"]
        ?: state.models.firstOrNull { it.kind.equals("chat", ignoreCase = true) && it.current }
    val label = activeChat?.displayName?.takeIf { it.isNotBlank() } ?: activeChat?.id ?: "模型"
    val switching = state.modelSwitchingKey?.startsWith("chat|") == true
    Row(
        modifier = modifier
            .widthIn(max = 180.dp)
            .heightIn(min = 48.dp)
            .clickable(enabled = !switching, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "切换模型" }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (switching) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.5.dp,
                color = palette.accent,
            )
        }
        Text(
            label,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = palette.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun ModelSwitchSheet(
    state: AppUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onRetryEffort: () -> Unit,
    onSetEffort: (String) -> Unit,
    onSelect: (ModelRef) -> Unit,
) {
    val palette = CloverTheme.colors
    val sections = remember(state.models) { modelSheetSections(state.models) }
    val chatSections = remember(sections) { sections.filter { it.first == "chat" } }
    val functionSections = remember(sections) { sections.filter { it.first != "chat" } }
    var showFunctionModels by rememberSaveable { mutableStateOf(false) }
    var showEffortOptions by rememberSaveable { mutableStateOf(false) }
    val effort = state.modelEffort
    val effortSupported = effort?.supported == true
    val effortOptions = effort?.options.orEmpty().filter { it.isNotBlank() }
    val effortLabel = when {
        state.modelEffortLoading && effort == null -> "加载中…"
        effort == null -> "不可用"
        effort != null && !effortSupported -> "暂不支持"
        effort?.effort.isNullOrBlank() || effort?.effort.equals("auto", ignoreCase = true) -> "自动"
        else -> effort?.effort.orEmpty()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.bg,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(48.dp))
                Text(
                    "选择功能模型",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = palette.textSecondary)
                }
            }
            if (state.modelsLoading) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    color = palette.accent,
                )
            }
            state.modelsError?.let { error ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                    Text(
                        error,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.danger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = onRetry) { Text("重试") }
                }
            }
            if (state.modelsLoaded && !state.modelsLoading && state.models.isEmpty() && state.modelsError == null) {
                Text(
                    "服务器未返回可用模型",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            chatSections.forEach { (kind, models) ->
                val active = state.activeModels[kind] ?: models.firstOrNull { it.current }
                Text(
                    modelKindLabel(kind),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CloverRadii.Card),
                    color = palette.surface.copy(alpha = .72f),
                    border = BorderStroke(1.dp, palette.border.copy(alpha = .7f)),
                ) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        models.forEach { model ->
                            ModelPickerCardRow(
                                model = model,
                                selected = active?.id == model.id || (active == null && model.current),
                                switching = state.modelSwitchingKey == "$kind|${model.id}",
                                enabled = state.modelSwitchingKey == null,
                                onClick = { onSelect(model) },
                            )
                        }
                    }
                }
            }
            if (functionSections.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                ModelPickerLink(
                    icon = Icons.Outlined.MoreHoriz,
                    title = "其他功能模型",
                    subtitle = "已配置 ${functionSections.size} 类",
                    onClick = { showFunctionModels = !showFunctionModels },
                )
            }
            if (showFunctionModels) {
                functionSections.forEach { (kind, models) ->
                    val active = state.activeModels[kind] ?: models.firstOrNull { it.current }
                    Text(
                        modelKindLabel(kind),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CloverRadii.Card),
                        color = palette.surface.copy(alpha = .72f),
                        border = BorderStroke(1.dp, palette.border.copy(alpha = .7f)),
                    ) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            models.forEach { model ->
                                ModelPickerCardRow(
                                    model = model,
                                    selected = active?.id == model.id || (active == null && model.current),
                                    switching = state.modelSwitchingKey == "$kind|${model.id}",
                                    enabled = state.modelSwitchingKey == null,
                                    onClick = { onSelect(model) },
                                )
                            }
                        }
                    }
                }
            }
            if (state.modelsLoaded && !state.modelsLoading && functionSections.isEmpty() && state.modelsError == null) {
                Text(
                    "暂无可用模型",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            ModelPickerLink(
                icon = Icons.Outlined.Schedule,
                title = "推理强度",
                subtitle = effortLabel,
                enabled = effortSupported && effortOptions.isNotEmpty() && !state.modelEffortSaving,
                onClick = {
                    if (effortSupported && effortOptions.isNotEmpty() && !state.modelEffortSaving) {
                        showEffortOptions = !showEffortOptions
                    }
                },
            )
            if (state.modelEffortLoading && effort != null) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = palette.accent,
                )
            }
            state.modelEffortError?.let { error ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                    Text(error, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = palette.danger, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = onRetryEffort) { Text("重试") }
                }
            }
            if (showEffortOptions && effortSupported && effortOptions.isNotEmpty()) {
                Surface(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    shape = RoundedCornerShape(CloverRadii.Media),
                    color = palette.surface.copy(alpha = .72f),
                    border = BorderStroke(1.dp, palette.border.copy(alpha = .7f)),
                ) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        effortOptions.forEach { option ->
                            val selected = option.equals(effort?.effort, ignoreCase = true)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.modelEffortSaving && !selected) {
                                        onSetEffort(option)
                                        showEffortOptions = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(option, style = MaterialTheme.typography.bodyMedium, color = palette.text)
                                    if (selected) Text("当前选择", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                                }
                                if (selected) Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                if (state.modelEffortSaving && selected) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ModelPickerCardRow(
    model: ModelRef,
    selected: Boolean,
    switching: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = CloverTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled && !selected, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(CloverRadii.Nested))
                .background(palette.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (model.provider ?: model.id).trim().firstOrNull()?.uppercase() ?: "M",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.textSecondary,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                model.displayName?.takeIf { it.isNotBlank() } ?: model.id,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ModelCapabilityChip("GF")
                if (model.capabilities?.toString()?.contains("vision", ignoreCase = true) == true ||
                    model.capabilities?.toString()?.contains("image", ignoreCase = true) == true ||
                    model.capabilities?.toString()?.contains("multimodal", ignoreCase = true) == true
                ) {
                    ModelCapabilityChip("多模态")
                }
            }
        }
        when {
            switching -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.accent)
            selected -> Icon(Icons.Outlined.Check, contentDescription = "当前模型", tint = palette.text, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun ModelCapabilityChip(label: String) {
    val palette = CloverTheme.colors
    Surface(
        shape = RoundedCornerShape(CloverRadii.Pill),
        color = palette.surfaceAlt,
        border = BorderStroke(1.dp, palette.border.copy(alpha = .7f)),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
    }
}

@Composable
private fun ModelPickerLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = CloverTheme.colors
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface.copy(alpha = .72f),
        border = BorderStroke(1.dp, palette.border.copy(alpha = .7f)),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = palette.text, modifier = Modifier.size(25.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary) }
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = palette.textSecondary)
        }
    }
}

@Composable
private fun ModelKindSection(
    kind: String,
    models: List<ModelRef>,
    active: ModelRef?,
    switchingKey: String?,
    onSelect: (ModelRef) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelKindLabel(kind), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text(
                active?.id ?: "未配置",
                style = MaterialTheme.typography.labelSmall,
                color = if (active == null) CloverTheme.colors.textTertiary else CloverTheme.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (models.isEmpty()) {
            Text(
                "暂无可用模型",
                style = MaterialTheme.typography.bodySmall,
                color = CloverTheme.colors.textTertiary,
                modifier = Modifier.padding(top = 5.dp, bottom = 2.dp),
            )
        } else {
            models.forEach { model ->
                val isCurrent = active?.id == model.id || (active == null && model.current)
                ModelOptionRow(
                    model = model,
                    isCurrent = isCurrent,
                    enabled = switchingKey == null && !isCurrent,
                    switching = switchingKey == "${kind.lowercase()}|${model.id}",
                    onClick = { onSelect(model) },
                )
            }
        }
    }
}

@Composable
private fun ModelOptionRow(
    model: ModelRef,
    isCurrent: Boolean,
    enabled: Boolean,
    switching: Boolean,
    onClick: () -> Unit,
) {
    val palette = CloverTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CloverRadii.Nested))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        when {
            switching -> CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = palette.accent)
            isCurrent -> Icon(Icons.Outlined.Check, contentDescription = "当前", tint = palette.accent, modifier = Modifier.size(17.dp))
            else -> Spacer(Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                model.displayName?.takeIf { it.isNotBlank() } ?: model.id,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled || isCurrent) palette.text else palette.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val provider = model.provider?.takeIf { it.isNotBlank() }
            if (provider != null && provider != model.id) {
                Text(provider, style = MaterialTheme.typography.labelSmall, color = palette.textTertiary, maxLines = 1)
            }
        }
        if (isCurrent) Text("当前", style = MaterialTheme.typography.labelSmall, color = palette.accent)
    }
}

@Composable
private fun AttachmentActionRow(
    showSessionCard: Boolean,
    onToggleSessionCard: (Boolean) -> Unit,
    onCameraCapture: () -> Unit,
    onVoiceCapture: () -> Unit,
    onVisualPick: () -> Unit,
    onFilePick: () -> Unit,
    onExpandDraft: () -> Unit,
    expandingDraft: Boolean,
    expandEnabled: Boolean,
    showLuckyStart: Boolean = false,
    onLuckyStart: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AttachmentAction(Icons.Outlined.CameraAlt, "拍照", onCameraCapture)
            AttachmentAction(Icons.Outlined.Mic, "录音", onVoiceCapture)
            AttachmentAction(Icons.Outlined.PhotoLibrary, "相册", onVisualPick)
            AttachmentAction(Icons.Outlined.AttachFile, "文件", onFilePick)
            AttachmentAction(
                icon = Icons.Outlined.AutoAwesome,
                label = "扩写",
                onClick = onExpandDraft,
                enabled = expandEnabled,
                busy = expandingDraft,
            )
            if (showLuckyStart) {
                AttachmentAction(
                    icon = Icons.Outlined.EnergySavingsLeaf,
                    label = "开始收集",
                    onClick = onLuckyStart,
                )
            }
        }
        SessionCardToggle(showSessionCard, onToggleSessionCard)
    }
}

@Composable
private fun SessionCardToggle(
    shown: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("当前会话卡", style = MaterialTheme.typography.bodyMedium)
            Text(
                if (shown) "显示在聊天顶部" else "已隐藏",
                style = MaterialTheme.typography.labelSmall,
                color = CloverTheme.colors.textTertiary,
            )
        }
        Switch(
            checked = shown,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = "显示当前会话卡" },
        )
    }
}

@Composable
private fun AttachmentAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val palette = CloverTheme.colors
    Column(
        Modifier
            .width(76.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.accent)
        } else {
            Icon(icon, contentDescription = label, tint = if (enabled) palette.textSecondary else palette.textTertiary, modifier = Modifier.size(20.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (enabled) palette.textTertiary else palette.textTertiary.copy(alpha = .45f))
    }
}

@Composable
private fun CloverPulseIndicator(
    modifier: Modifier = Modifier,
    tint: Color = CloverTheme.colors.success,
    animate: Boolean = true,
) {
    // A paused recording holds a dim, still mark instead of pulsing.
    val pulse = if (!animate) .65f else rememberInfiniteTransition(label = "clover-pulse").animateFloat(
        initialValue = .65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "clover-alpha",
    ).value
    Canvas(modifier.size(14.dp)) {
        val radius = size.minDimension * .27f
        val x1 = size.width * .31f
        val x2 = size.width * .69f
        val y1 = size.height * .31f
        val y2 = size.height * .69f
        drawCircle(tint.copy(alpha = pulse), radius, androidx.compose.ui.geometry.Offset(x1, y1))
        drawCircle(tint.copy(alpha = pulse), radius, androidx.compose.ui.geometry.Offset(x2, y1))
        drawCircle(tint.copy(alpha = pulse), radius, androidx.compose.ui.geometry.Offset(x1, y2))
        drawCircle(tint.copy(alpha = pulse), radius, androidx.compose.ui.geometry.Offset(x2, y2))
    }
}

@Composable
private fun StreamingDots() {
    val transition = rememberInfiniteTransition(label = "streaming-dots")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { index ->
            val alpha = transition.animateFloat(
                initialValue = .22f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    keyframes {
                        durationMillis = 1200
                        .22f at 0
                        .22f at (index * 150)
                        1f at (index * 150 + 180)
                        .22f at (index * 150 + 430)
                        .22f at 1200
                    },
                    RepeatMode.Restart,
                ),
                label = "dot-$index",
            ).value
            Box(Modifier.size(4.dp).clip(CircleShape).background(CloverTheme.colors.success.copy(alpha = alpha)))
        }
    }
}

/**
 * Live input level: the newest sample enters on the right and older ones scroll left,
 * so silence stays flat and speech shows as it happens.
 */
@Composable
private fun VoiceWaveform(paused: Boolean, level: () -> Float, modifier: Modifier = Modifier) {
    val palette = CloverTheme.colors
    val bars = 10
    val levels = remember { mutableStateListOf<Float>().apply { repeat(bars) { add(0f) } } }
    val currentLevel by androidx.compose.runtime.rememberUpdatedState(level)
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        currentLevel() // getMaxAmplitude reports the peak since the last call; drop the pause gap.
        while (true) {
            kotlinx.coroutines.delay(90)
            levels.removeAt(0)
            levels.add(currentLevel())
        }
    }
    Canvas(modifier.width(47.dp).height(18.dp)) {
        val barWidth = 2.dp.toPx()
        val gap = 3.dp.toPx()
        val minHeight = 5.dp.toPx()
        val maxExtra = 13.dp.toPx()
        val radius = CornerRadius(barWidth / 2f)
        levels.forEachIndexed { index, sample ->
            // Reading samples during drawing leaves the recording controls at their fixed size.
            val h = minHeight + maxExtra * sample
            val x = index * (barWidth + gap)
            val top = (size.height - h) / 2f
            drawRoundRect(
                color = palette.success,
                topLeft = Offset(x, top),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
internal fun ChatMediaPreview(
    media: ChatMedia,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
    compact: Boolean = false,
    onCancelDownload: (ChatMedia) -> Unit = {},
    onOpenFile: (ChatMedia) -> Unit = {},
    onLoadShareLinks: LoadShareLinks? = null,
    onCreateShareLink: CreateShareLink? = null,
    onRevokeShareLink: RevokeShareLink? = null,
    onCopiedNotice: () -> Unit = {},
) {
    val descriptor = media.descriptor
    val context = LocalContext.current
    val remoteUrl = descriptor.fileUrl
        ?.takeIf { it.isNotBlank() }
        ?.let { resolveMediaUrl(it, imageBaseUrl) }
        ?: descriptor.filePath?.let { artifactDownloadUrl(it, imageBaseUrl) }
    val sourceUri = media.localUri?.let(Uri::parse) ?: remoteUrl?.let(Uri::parse)
    val kind = attachmentKind(descriptor)
    val imageModel = remoteUrl?.let { url ->
        remember(url, imageHeaders, imageBaseUrl) {
            ImageRequest.Builder(context)
                .data(url)
                .apply {
                    if (sameMediaOrigin(url, imageBaseUrl)) {
                        imageHeaders.forEach { (name, value) -> addHeader(name, value) }
                    }
                }
                .build()
        }
    }
    var showImageViewer by remember(sourceUri?.toString(), kind) { mutableStateOf(false) }
    var showHtmlViewer by remember(sourceUri?.toString(), kind) { mutableStateOf(false) }
    var playbackError by remember(sourceUri?.toString(), descriptor.mimeType, kind) { mutableStateOf(false) }
    var playerRequested by remember(sourceUri?.toString(), descriptor.mimeType, kind) { mutableStateOf(false) }
    var isPlaying by remember(sourceUri?.toString(), kind) { mutableStateOf(false) }
    var positionMs by remember(sourceUri?.toString(), kind) { mutableStateOf(0L) }
    var durationMs by remember(sourceUri?.toString(), kind) { mutableStateOf(0L) }
    val player = rememberAttachmentPlayer(
        context = context,
        sourceUri = sourceUri,
        mimeType = descriptor.mimeType,
        headers = if (remoteUrl != null && sameMediaOrigin(remoteUrl, imageBaseUrl)) imageHeaders else emptyMap(),
        enabled = playerRequested && (kind == "audio" || kind == "video") && sourceUri != null && !playbackError,
    )
    DisposableEffect(player) {
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    durationMs = player.duration.takeIf { it > 0 } ?: durationMs
                }

                override fun onPlaybackStateChanged(state: Int) {
                    durationMs = player.duration.takeIf { it > 0 } ?: 0L
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackError = true
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
    }

    LaunchedEffect(player, sourceUri, descriptor.mimeType) {
        if (player == null || sourceUri == null) return@LaunchedEffect
        val item = MediaItem.Builder()
            .setUri(sourceUri)
            .apply {
                descriptor.mimeType
                    ?.takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
                    ?.let(::setMimeType)
            }
            .build()
        player.setMediaItem(item)
        player.playWhenReady = true
        player.prepare()
    }

    LaunchedEffect(player, isPlaying) {
        if (player == null || !isPlaying) return@LaunchedEffect
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.takeIf { it > 0 } ?: durationMs
            kotlinx.coroutines.delay(250)
        }
    }

    when {
        kind == "image" && sourceUri != null && imageModel != null -> {
            ImageAttachmentCard(media, imageModel, compact, imageBaseUrl, { showImageViewer = true }, onDownload, download)
        }
        kind == "image" && sourceUri != null && media.localUri != null -> {
            ImageAttachmentCard(media, sourceUri, compact, imageBaseUrl, { showImageViewer = true }, onDownload, download)
        }
        kind == "audio" && sourceUri != null && !playbackError -> {
            AudioAttachmentCard(
                media = media,
                imageBaseUrl = imageBaseUrl,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                onTogglePlay = {
                    val active = player
                    if (active == null) {
                        playerRequested = true
                    } else if (active.isPlaying) {
                        active.pause()
                    } else {
                        active.play()
                    }
                },
                onDownload = onDownload,
                download = download,
            )
        }
        kind == "video" && sourceUri != null && !playbackError -> {
            VideoAttachmentCard(
                media = media,
                imageBaseUrl = imageBaseUrl,
                player = player,
                onRequestPlay = { playerRequested = true },
                onDownload = onDownload,
                download = download,
            )
        }
        kind == "html" -> FileDeliveryCard(
            media = media,
            imageBaseUrl = imageBaseUrl,
            onDownload = onDownload,
            onCancel = onCancelDownload,
            onOpen = onOpenFile,
            download = download,
            onPreview = if (sourceUri != null) {
                { showHtmlViewer = true }
            } else {
                null
            },
            onLoadShareLinks = onLoadShareLinks,
            onCreateShareLink = onCreateShareLink,
            onRevokeShareLink = onRevokeShareLink,
            onCopiedNotice = onCopiedNotice,
        )
        else -> FileDeliveryCard(
            media = media,
            imageBaseUrl = imageBaseUrl,
            onDownload = onDownload,
            onCancel = onCancelDownload,
            onOpen = onOpenFile,
            download = download,
            onPreview = if (download?.phase == AttachmentDownloadPhase.Done) {
                { onOpenFile(media) }
            } else {
                null
            },
            onLoadShareLinks = onLoadShareLinks,
            onCreateShareLink = onCreateShareLink,
            onRevokeShareLink = onRevokeShareLink,
            onCopiedNotice = onCopiedNotice,
        )
    }

    if (showImageViewer && sourceUri != null) {
        FullscreenImagePreview(
            model = imageModel ?: sourceUri,
            name = descriptor.fileName ?: "图片附件",
            onDismiss = { showImageViewer = false },
            onDownload = if (canDownload(media, imageBaseUrl)) {
                {
                    onDownload(media)
                    showImageViewer = false
                }
            } else {
                null
            },
        )
    }
    if (showHtmlViewer && sourceUri != null) {
        HtmlPreviewDialog(
            uri = sourceUri.toString(),
            title = descriptor.fileName ?: "HTML 预览",
            baseUrl = imageBaseUrl,
            headers = imageHeaders,
            onDownload = if (canDownload(media, imageBaseUrl)) {
                { onDownload(media) }
            } else {
                null
            },
            onDismiss = { showHtmlViewer = false },
        )
    }
}

@Composable
private fun ImageAttachmentCard(
    media: ChatMedia,
    model: Any,
    compact: Boolean,
    imageBaseUrl: String,
    onOpen: () -> Unit,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val palette = CloverTheme.colors
    val descriptor = media.descriptor
    // Loading and failure must not look like a black photo; failure offers a retry.
    var retryCount by remember(model) { mutableStateOf(0) }
    var loadState by remember(model, retryCount) { mutableStateOf<AsyncImagePainter.State?>(null) }
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier.aspectRatio(1f) else Modifier.heightIn(min = 180.dp, max = 300.dp))
                .clip(RoundedCornerShape(CloverRadii.Media))
                .background(palette.surfaceAlt)
                .clickable(onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            key(retryCount) {
                AsyncImage(
                    model = model,
                    contentDescription = descriptor.fileName ?: "图片附件",
                    contentScale = ContentScale.Crop,
                    onState = { loadState = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            when (loadState) {
                is AsyncImagePainter.State.Success -> Unit
                is AsyncImagePainter.State.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = palette.textTertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text("图片加载失败", color = palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { retryCount++ }) { Text("重试") }
                }
                else -> CircularProgressIndicator(
                    modifier = Modifier.size(24.dp).semantics { contentDescription = "正在加载图片" },
                    strokeWidth = 2.dp,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    descriptor.fileName ?: "图片附件",
                    color = palette.textTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                descriptor.fileSize?.takeIf { it > 0 }?.let {
                    Text(formatMediaSize(it), color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
                }
            }
            AttachmentDownloadButton(media, imageBaseUrl, onDownload, download, tint = palette.textSecondary)
        }
        AttachmentDownloadStatus(download)
    }
}

@Composable
private fun AudioAttachmentCard(
    media: ChatMedia,
    imageBaseUrl: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val palette = CloverTheme.colors
    val descriptor = media.descriptor
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(CloverRadii.Media))
            .background(palette.surfaceAlt)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(CloverRadii.Nested))
                    .background(palette.accent),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "暂停音频" else "播放音频",
                        tint = palette.onAccent,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    descriptor.fileName ?: "音频附件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                )
            }
            AttachmentDownloadButton(media, imageBaseUrl, onDownload, download)
        }
        AttachmentDownloadStatus(download)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
            color = palette.accent,
            trackColor = palette.border,
        )
    }
}

@Composable
private fun VideoAttachmentCard(
    media: ChatMedia,
    imageBaseUrl: String,
    player: ExoPlayer?,
    onRequestPlay: () -> Unit,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val palette = CloverTheme.colors
    val descriptor = media.descriptor
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(CloverRadii.Media))
            .background(palette.surfaceAlt),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 190.dp, max = 260.dp)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (player != null) {
                AndroidView(
                    factory = { PlayerView(it) },
                    update = { view ->
                        view.player = player
                        view.useController = true
                        view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                IconButton(
                    onClick = onRequestPlay,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.9f)),
                ) {
                    Icon(
                        Icons.Outlined.PlayArrow,
                        contentDescription = "播放视频",
                        tint = palette.onAccent,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = .38f))
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    descriptor.fileName ?: "视频附件",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AttachmentDownloadButton(media, imageBaseUrl, onDownload, download, tint = Color.White)
            }
        }
        AttachmentDownloadStatus(download, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        Text(
            text = "视频 · ${descriptor.fileName ?: "附件"}",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun rememberAttachmentPlayer(
    context: Context,
    sourceUri: Uri?,
    mimeType: String?,
    headers: Map<String, String>,
    enabled: Boolean,
): ExoPlayer? {
    if (!enabled || sourceUri == null) return null
    val player = remember(sourceUri.toString(), mimeType, headers) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                playWhenReady = false
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    return player
}

@Composable
internal fun FullscreenImagePreview(
    model: Any,
    name: String,
    onDismiss: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AsyncImage(
                model = model,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onDismiss),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭预览", tint = Color.White)
            }
            if (onDownload != null) {
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = "下载附件", tint = Color.White)
                }
            }
        }
    }
}

/** Hide the control unless enqueue would accept this attachment. No disabled icon. */
internal fun canDownload(media: ChatMedia, apiBase: String): Boolean =
    canDownloadAttachment(media.descriptor.fileUrl, media.descriptor.filePath, apiBase)

internal fun openSavedFile(context: Context, vm: AppViewModel, media: ChatMedia) {
    val saved = vm.downloadUiFor(media)?.savedUri ?: return
    vm.openDownloadedAttachment(context, saved, media.descriptor.mimeType)
}

@Composable
private fun AttachmentDownloadButton(
    media: ChatMedia,
    apiBase: String,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
    tint: Color = CloverTheme.colors.textSecondary,
) {
    if (!canDownload(media, apiBase)) return
    val running = download?.phase == AttachmentDownloadPhase.Running
    IconButton(
        onClick = { if (!running) onDownload(media) },
        enabled = !running,
        modifier = Modifier.size(36.dp),
    ) {
        if (running) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = tint)
        } else {
            Icon(Icons.Outlined.Download, contentDescription = "下载附件", tint = tint)
        }
    }
}

@Composable
private fun AttachmentDownloadStatus(
    download: AttachmentDownloadUi?,
    modifier: Modifier = Modifier,
) {
    val palette = CloverTheme.colors
    if (download == null || download.phase == AttachmentDownloadPhase.Idle) return
    val fraction = download.percent?.let { it / 100f }
    val tint = if (download.phase == AttachmentDownloadPhase.Failed) palette.danger else palette.textTertiary
    val caption = when (download.phase) {
        AttachmentDownloadPhase.Failed -> download.error ?: "下载失败"
        AttachmentDownloadPhase.Done -> "已下载 · ${download.label}"
        else -> download.label
    }
    Column(modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (fraction == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
                color = palette.accent,
                trackColor = palette.border,
            )
        } else {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
                color = palette.accent,
                trackColor = palette.border,
            )
        }
        Text(caption, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatElapsed(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val min = safe / 60
    val sec = safe % 60
    return "%d:%02d".format(min, sec)
}

private fun formatMediaSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

private fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}

internal fun attachmentKind(descriptor: com.luckyagent.android.data.api.MediaAttachment): String {
    val type = descriptor.type.lowercase()
    val mimeType = descriptor.mimeType.orEmpty().lowercase()
    return when {
        isHtmlAttachment(descriptor.mimeType, descriptor.fileName ?: descriptor.fileUrl ?: descriptor.filePath) -> "html"
        type == "image" || type.startsWith("image/") || mimeType.startsWith("image/") -> "image"
        type == "audio" || type.startsWith("audio/") || mimeType.startsWith("audio/") -> "audio"
        type == "video" || type.startsWith("video/") || mimeType.startsWith("video/") -> "video"
        else -> "document"
    }
}

private fun resolveMediaUrl(url: String, baseUrl: String): String {
    if (url.startsWith("http://") || url.startsWith("https://")) return url
    if (baseUrl.isBlank()) return url
    return baseUrl.trimEnd('/') + "/" + url.trimStart('/')
}

private fun sameMediaOrigin(url: String, baseUrl: String): Boolean {
    val target = Uri.parse(url)
    val base = Uri.parse(baseUrl)
    val targetPort = target.port.takeIf { it >= 0 } ?: if (target.scheme.equals("https", true)) 443 else 80
    val basePort = base.port.takeIf { it >= 0 } ?: if (base.scheme.equals("https", true)) 443 else 80
    return target.scheme == base.scheme && target.host.equals(base.host, true) && targetPort == basePort
}

@Composable
private fun PendingMediaChip(media: PendingMedia, onRemove: () -> Unit, onRetry: () -> Unit) {
    val palette = CloverTheme.colors
    Row(
        Modifier
            .widthIn(max = 230.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (media.mimeType.startsWith("image/")) {
            AsyncImage(
                model = Uri.parse(media.uri),
                contentDescription = media.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(CloverRadii.Chip)),
            )
            Spacer(Modifier.width(7.dp))
        } else {
            Icon(
                pendingFileIcon(media.mimeType, media.fileName),
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(7.dp))
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(media.fileName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                media.error ?: if (media.descriptor == null) "上传中…" else "已就绪",
                style = MaterialTheme.typography.labelSmall,
                color = if (media.error != null) palette.danger else palette.textTertiary,
                maxLines = 1,
            )
        }
        when {
            media.error != null -> IconButton(onClick = onRetry, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "重试上传", tint = palette.danger, modifier = Modifier.size(17.dp))
            }
            media.descriptor == null -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = palette.accent)
            else -> Icon(Icons.Outlined.Check, contentDescription = "上传完成", tint = palette.success, modifier = Modifier.size(17.dp))
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "移除附件", modifier = Modifier.size(16.dp), tint = palette.textTertiary)
        }
    }
}

private fun mediaTypeLabel(
    type: String,
    descriptor: com.luckyagent.android.data.api.MediaAttachment? = null,
): String = when (type.lowercase()) {
    "image" -> "图片"
    "video" -> "视频"
    "audio" -> "音频"
    "html" -> "HTML"
    else -> fileVisualLabel(descriptor?.fileName, descriptor?.mimeType)
}

private fun fileVisualIcon(kind: FileVisualKind) = when (kind) {
    FileVisualKind.Pdf -> Icons.Outlined.PictureAsPdf
    FileVisualKind.Archive -> Icons.Outlined.FolderZip
    FileVisualKind.Code -> Icons.Outlined.Code
    FileVisualKind.Spreadsheet -> Icons.Outlined.GridOn
    FileVisualKind.Document -> Icons.Outlined.Description
    FileVisualKind.Unknown -> Icons.Outlined.InsertDriveFile
}

private fun pendingFileIcon(mimeType: String, fileName: String) = when {
    mimeType.startsWith("audio/") -> Icons.Outlined.AudioFile
    mimeType.startsWith("video/") -> Icons.Outlined.VideoFile
    else -> fileVisualIcon(fileVisualKind(fileName, mimeType))
}

@Composable
private fun SessionWorkingBadge() {
    val colors = CloverTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(CloverRadii.Pill))
            .background(colors.accent.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
        Text(
            "进行中",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun SessionDrawer(
    liveSessions: () -> List<RuntimeSession>,
    onEdit: (DrawerEdit) -> Unit,
    trial: ChatTrial,
    isCurrent: () -> Boolean,
    state: AppUiState,
    drawerOpen: Boolean = true,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onCreateInGroup: (String) -> Unit = {},
    onQueryChange: (String) -> Unit,
    onRename: (RuntimeSession) -> Unit,
    onProject: (RuntimeSession) -> Unit = {},
    onPin: (RuntimeSession) -> Unit = {},
    onDelete: (RuntimeSession) -> Unit = {},
    onLongPress: (RuntimeSession) -> Unit = {},
    onRefresh: () -> Unit,
    showClose: Boolean,
) {
    val openNavigation = LocalOpenNavigationDrawer.current
    val colors = CloverTheme.colors
    val query = state.sessionQuery.trim()
    val sessions = state.sessions
    var expandedGroups by remember(drawerOpen) { mutableStateOf(setOf<String>()) }
    val showInitialLoading = state.sessionsLoading && sessions.isEmpty() && state.sessionsError == null
    val showEmpty = !state.sessionsLoading && state.sessionsError == null && sessions.isEmpty()

    Column(Modifier.fillMaxHeight()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "会话",
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            openNavigation?.let { onOpen ->
                IconButton(onClick = onOpen) {
                    Icon(Icons.Outlined.Apps, contentDescription = "这台电脑", tint = colors.textSecondary)
                }
            }
            if (!trial.enabled || !drawerOpen) IconButton(onClick = onCreate) {
                Icon(Icons.Outlined.Add, contentDescription = "新建会话", tint = colors.text)
            }
            if (showClose) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = colors.text)
                }
            }
        }
        HorizontalDivider(color = colors.border)
        state.mainSessionId?.let { mainId ->
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onSelect(mainId) },
            ) { Text("打开主会话") }
        }
        if (trial.enabled && drawerOpen) {
            key(state.taskConnection, state.settings.sessionId, state.settings.wsUrl,
                state.settings.standaloneApiBase, state.settings.standaloneApiKey) {
                FlutterSessions(
                    state, onSelect, liveSessions, onEdit, onQueryChange, onRefresh,
                    trial::fallback, Modifier.weight(1f).fillMaxWidth(), isCurrent,
                )
            }
            return@Column
        }
        BasicTextField(
            value = state.sessionQuery,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(CloverRadii.Nested))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(CloverRadii.Nested))
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "搜索会话" },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
            cursorBrush = SolidColor(colors.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onRefresh() }),
            decorationBox = { innerTextField ->
                Row(
                    Modifier.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (state.sessionQuery.isEmpty()) {
                            Text("搜索会话", style = MaterialTheme.typography.bodyMedium, color = colors.textTertiary)
                        }
                        innerTextField()
                    }
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (state.sessionsLoading && sessions.isNotEmpty()) {
                            CloverMark(size = 18.dp, contentDescription = StartupPhase.Sessions)
                        } else {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "刷新会话列表", tint = colors.text)
                            }
                        }
                    }
                }
            },
        )

        if (state.showingOfflineCache) {
            Text(
                "离线，显示上次内容",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (state.sessionsError != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    state.sessionsError ?: "加载会话失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onRefresh) {
                    Text("重试")
                }
            }
        }

        when {
            showInitialLoading -> {
                SessionDrawerSkeleton()
            }

            showEmpty -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (query.isNotEmpty()) {
                                "没有匹配的会话"
                            } else {
                                "还没有会话"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (query.isNotEmpty()) {
                                "换个词，或清空搜索。"
                            } else {
                                "新建一个会话后再开始聊天。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary,
                        )
                        Spacer(Modifier.height(16.dp))
                        if (query.isNotEmpty()) {
                            TextButton(onClick = {
                                onQueryChange("")
                                onRefresh()
                            }) {
                                Text("清空搜索")
                            }
                        } else {
                            TextButton(onClick = onCreate) {
                                Text("新建会话")
                            }
                        }
                    }
                }
            }

            else -> {
                val groups = remember(sessions) { sessionGroups(sessions) }
                val openKeys = remember(expandedGroups, groups) {
                    expandedSessionGroups(expandedGroups, groups.map { it.key })
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (state.sessionsLoading) {
                        item(key = "sessions-loading-bar") {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                color = colors.accent,
                            )
                        }
                    }
                    groups.forEach { group ->
                        val expanded = group.key in openKeys
                        item(key = "group-${group.key}", contentType = "session-group") {
                            SessionGroupHeader(
                                name = group.name,
                                count = group.sessions.size,
                                expanded = expanded,
                                onToggle = {
                                    expandedGroups = if (expanded) expandedGroups - group.key else expandedGroups + group.key
                                },
                                onCreate = if (canCreateSessionInGroup(group.name)) {
                                    { onCreateInGroup(group.name) }
                                } else {
                                    null
                                },
                            )
                        }
                        if (expanded) {
                            items(group.sessions, key = { it.id }, contentType = { "session-row" }) { session ->
                                val preview = state.draftPreviews[session.id]
                                val prepared = remember(
                                    session.id, session.title, session.recap, session.pinned,
                                    session.messageCount, session.updatedAt, session.createdAt,
                                    preview, state.readSessionIds, state.settings.sessionId,
                                ) {
                                    sessionDrawerRowContent(
                                        session,
                                        draftSummary = preview,
                                        unread = session.id != state.settings.sessionId &&
                                            (session.messageCount ?: 0) > 0 &&
                                            session.id !in state.readSessionIds,
                                    )
                                }
                                SessionDrawerRow(
                                    content = prepared,
                                    selected = session.id == state.settings.sessionId,
                                    working = session.id in state.workingSessionIds,
                                    nested = true,
                                    onSelect = { onSelect(session.id) },
                                    onRename = { onRename(session) },
                                    onProject = { onProject(session) },
                                    onPin = { onPin(session) },
                                    onDelete = { onDelete(session) },
                                    onLongPress = { onLongPress(session) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionGroupHeader(
    name: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCreate: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(CloverRadii.Nested))
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Icon(
            if (expanded) Icons.Outlined.ExpandMore else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = if (expanded) "收起分组" else "展开分组",
            tint = colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
        )
        }
        if (onCreate != null) {
            IconButton(
                onClick = onCreate,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = "在「$name」新建会话",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SessionDrawerSkeleton() {
    val colors = CloverTheme.colors
    val highlight = if (CloverTheme.isDark) colors.text.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f)
    val transition = rememberInfiniteTransition(label = "session-skeleton")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1100), RepeatMode.Restart),
        label = "session-skeleton-shift",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rows = (maxHeight / 56.dp).toInt().coerceIn(4, 12)
        Column(Modifier.fillMaxSize()) {
            repeat(rows) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.border),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.62f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.border),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(0.38f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.border),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxHeight()
                .width(200.dp)
                .graphicsLayer { translationX = (maxWidth.toPx() + 200.dp.toPx()) * shift - 200.dp.toPx() }
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.4f to Color.White.copy(alpha = 0.0f),
                        0.6f to highlight,
                        1f to Color.Transparent,
                    ),
                ),
        )
    }
}

@Composable
private fun SessionDrawerRow(
    content: SessionDrawerRowContent,
    selected: Boolean,
    working: Boolean,
    nested: Boolean = false,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onProject: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    onLongPress: () -> Unit,
) {
    val sessionPinned = content.pinned
    val colors = CloverTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (nested) 10.dp else 0.dp)
            .clip(RoundedCornerShape(CloverRadii.Chip))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else colors.surface)
            .border(
                1.dp,
                if (selected) colors.accent else if (working) colors.accent.copy(alpha = 0.45f) else colors.border,
                RoundedCornerShape(CloverRadii.Chip),
            )
            .combinedClickable(onClick = onSelect, onLongClick = onLongPress)
            .heightIn(min = 56.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sessionPinned) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = "已置顶",
                        tint = colors.accent,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(14.dp),
                    )
                }
                Text(
                    content.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    fontWeight = if (selected || content.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (content.unread) {
                    Text("未读", color = colors.accent, style = MaterialTheme.typography.labelSmall)
                }
                if (working) {
                    Spacer(Modifier.width(6.dp))
                    SessionWorkingBadge()
                }
            }
            if (content.summary.isNotEmpty()) {
                Text(content.summary, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Clip)
            }
            if (content.meta.isNotEmpty()) {
                Text(
                    content.meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) colors.textSecondary else colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProactiveBannerCard(
    banner: com.luckyagent.android.ui.ClaimedRecommendationBanner,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = CloverTheme.colors
    Surface(
        color = palette.surfaceAlt,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(CloverRadii.Nested),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
        ) {
            Text(
                text = banner.safeTitle.ifBlank { "主动研究推荐" },
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
                fontWeight = FontWeight.SemiBold,
            )
            if (banner.safeSummary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = banner.safeSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.Button(onClick = onOpen) {
                    Text("打开会话")
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text("关闭")
                }
            }
        }
    }
}

internal enum class VoiceCaptureAction {
    Start,
    Stop,
}

internal fun voiceCaptureAction(isRecordingVoice: Boolean): VoiceCaptureAction =
    if (isRecordingVoice) VoiceCaptureAction.Stop else VoiceCaptureAction.Start

internal fun voiceCaptureButtonContentDescription(isRecordingVoice: Boolean): String =
    if (isRecordingVoice) "停止录音" else "录音"
