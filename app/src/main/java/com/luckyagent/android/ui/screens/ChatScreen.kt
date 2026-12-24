@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.luckyagent.android.ui.screens

import android.content.Context
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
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
import com.luckyagent.android.ui.SessionPaneMode
import com.luckyagent.android.ui.resolveLayoutBreakpoints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.outlined.PictureAsPdf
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.saveable.listSaver
import com.luckyagent.android.ui.components.CloverBreathingMark
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverMark
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.StartupPhase
import com.luckyagent.android.ui.components.StartupReconcileBar
import com.luckyagent.android.ui.components.StartupWait
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.WorkspaceSkeletonList
import com.luckyagent.android.ui.components.WorkspaceSkeletonStyle
import com.luckyagent.android.ui.components.cloverImageOutline
import com.luckyagent.android.ui.components.effectiveChromeAlpha
import com.luckyagent.android.ui.components.rememberBottomBarContentPadding
import com.luckyagent.android.ui.components.rememberCloverHaptics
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.FlowPreview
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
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
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ReplacedBubbleList
import com.luckyagent.android.ui.OutboundQueueItem
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.outboundStatusLabel
import com.luckyagent.android.ui.isInFlight
import com.luckyagent.android.ui.util.TokenFormat
import com.luckyagent.android.ui.util.nextSlashSelectionIndex
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.AttachmentDownloadUi
import com.luckyagent.android.ui.PendingMedia
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.HideSessionCardDialog
import com.luckyagent.android.ui.components.MarkdownText
import com.luckyagent.android.ui.components.OpenUiTree
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.components.rememberAppearanceFile
import com.luckyagent.android.ui.components.socketStateLive
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.SlashCommandPopup
import com.luckyagent.android.ui.components.cloverPressScale
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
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
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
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
import com.luckyagent.android.ui.util.AttachmentCategoryTone
import com.luckyagent.android.ui.util.FileVisualKind
import com.luckyagent.android.ui.util.VoiceCapsuleMode
import com.luckyagent.android.ui.util.artifactDownloadUrl
import com.luckyagent.android.ui.util.attachmentCategoryLabel
import com.luckyagent.android.ui.util.attachmentCategoryTone
import com.luckyagent.android.ui.util.availableComposerCommands
import com.luckyagent.android.ui.util.bubbleExtraTopSpacingDp
import com.luckyagent.android.ui.util.extractSlashCommandQuery
import com.luckyagent.android.ui.util.fileVisualKind
import com.luckyagent.android.ui.util.fileVisualLabel
import com.luckyagent.android.ui.util.filterSlashCommands
import com.luckyagent.android.ui.util.pushWaveformSample
import com.luckyagent.android.ui.util.resolveVoiceCapsuleMode
import com.luckyagent.android.ui.util.selectSlashCommandText
import com.luckyagent.android.ui.util.shouldShowComposerStopButton
import com.luckyagent.android.ui.util.smoothVoiceSample
import com.luckyagent.android.ui.util.voiceBarHeightDp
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
    com.luckyagent.android.perf.PerfProbe.shared.bumpCounter("scroll.bubble_surface_reads")
    // Start cold. LazyColumn composes a prefetch window before it has reported
    // visible keys; mounting a WebView for every prefetched history row was the
    // source of the first-scroll hitch. Once layout settles, only rows that are
    // actually visible become live. The empty-layout case remains cold and will
    // be revisited when LazyListState publishes its first layoutInfo snapshot.
    var live by remember(key) { mutableStateOf(false) }
    val visibleNow by remember(listState, key) {
        derivedStateOf {
            if (listState.isScrollInProgress) null
            else listState.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.let {
                surfaceStaysLive(it.map { item -> item.key }, key, wasLive = false)
            }
        }
    }
    LaunchedEffect(visibleNow) { visibleNow?.let { live = it } }
    return live
}

internal fun collabFoldLabel(tasks: List<TaskSummary>, responding: Boolean): String? {
    val collabModes = setOf("parallel", "pipeline", "debate", "auto", "autonomy_queue")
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

    fun update(next: List<ChatBubble>): List<ChatTimelineItem> {
        val previous = bubbles
        if (next === previous) return timeline
        val replacement = next as? ReplacedBubbleList
        val incremental = replacement
            ?.takeIf {
                it.source === previous ||
                    (previous is ReplacedBubbleList &&
                        previous.source === it.source &&
                        previous.replacementIndex == it.replacementIndex)
            }
            ?.let(::replaceLastBubble)
        timeline = incremental ?: buildTimeline(next)
        bubbles = next
        return timeline
    }

    private fun replaceLastBubble(change: ReplacedBubbleList): List<ChatTimelineItem>? {
        if (change.replacementIndex != change.source.lastIndex) return null
        val previous = change.source.lastOrNull() ?: return null
        val replacement = change.replacement
        if (isProcessBubble(previous) != isProcessBubble(replacement)) return null
        val lastIndex = timeline.lastIndex
        if (lastIndex < 0) return null

        val updated = when (val item = timeline[lastIndex]) {
            is ChatTimelineItem.Message -> {
                if (isProcessBubble(replacement) || item.bubble.id != previous.id) return null
                item.copy(bubble = replacement)
            }
            is ChatTimelineItem.Process -> {
                if (!isProcessBubble(replacement) || item.steps.lastOrNull()?.id != previous.id) return null
                item.copy(steps = item.steps.dropLast(1) + replacement)
            }
        }
        return timeline.toMutableList().also { it[lastIndex] = updated }
    }

    private fun isProcessBubble(bubble: ChatBubble): Boolean =
        bubble.role == "reasoning" || bubble.role == "tool" || bubble.role == "compact" ||
            bubble.toolName != null || (bubble.role == "assistant" && bubble.isIntermediate)
}

@Composable
fun ChatScreen(
    state: AppUiState,
    vm: AppViewModel,
    railOccupied: Boolean = false,
    sessionPaneMode: SessionPaneMode? = null,
    onOpenSettings: () -> Unit = {},
    navigationContent: (@Composable (onSelect: (AppDestination) -> Unit, onClose: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = rememberCloverHaptics()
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

    var pendingVoiceAutoLock by remember { mutableStateOf(false) }
    var pendingVoiceStartOnGrant by remember { mutableStateOf(false) }

    fun startVoiceCapture(autoLock: Boolean = true) {
        if (isRecordingVoice) return
        val target = CaptureMediaStore.newVoiceTarget(context)
        runCatching {
            voiceRecorder.start(context, target.file)
            pendingVoiceTarget = target
            voiceOrigin = state
            recordingId++
            isRecordingVoice = true
            voiceLocked = autoLock
            holdPhase = if (autoLock) HoldTalkPhase.Locked else HoldTalkPhase.Holding
            lockProgress = if (autoLock) 1f else 0f
            recordingStartedAtMs = System.currentTimeMillis()
            recordingElapsedSec = 0
            captureHint = null
        }.onFailure {
            target.file.delete()
            pendingVoiceTarget = null
            isRecordingVoice = false
            voiceLocked = false
            holdPhase = HoldTalkPhase.Idle
            lockProgress = 0f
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
            if (cancel) haptics.reject()
            voiceRecorder.cancel()
            target?.file?.delete()
            if (current) captureHint = "已取消录音"
            return
        }
        val file = voiceRecorder.stop()
        if (file != null && target != null) {
            haptics.confirm()
            vm.sendVoiceMessage(context.contentResolver, target.uri, target.displayName, target.mimeType)
            captureHint = null
        } else {
            haptics.reject()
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
        val autoLock = pendingVoiceAutoLock
        val startOnGrant = pendingVoiceStartOnGrant
        pendingVoiceAutoLock = false
        pendingVoiceStartOnGrant = false
        if (origin != null && vm.chatCurrent(origin)) {
            when {
                !granted -> {
                    voiceLocked = false
                    captureHint = "需要麦克风权限才能录音"
                }
                startOnGrant -> startVoiceCapture(autoLock = autoLock)
                else -> captureHint = "已获得麦克风权限，请再次按住说话"
            }
        }
    }

    fun requestCameraCapture() {
        if (pickerRequests.cameraOrigin != null || isRecordingVoice) return
        pickerRequests.cameraOrigin = state
        if (hasPermission(Manifest.permission.CAMERA)) launchCameraCapture()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun requestVoiceCapture(
        autoLock: Boolean = true,
        startOnPermissionGrant: Boolean = autoLock,
    ) {
        if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
            pendingVoiceAutoLock = false
            pendingVoiceStartOnGrant = false
            startVoiceCapture(autoLock = autoLock)
        } else if (pickerRequests.microphoneOrigin == null) {
            pickerRequests.microphoneOrigin = state
            pendingVoiceAutoLock = autoLock
            pendingVoiceStartOnGrant = startOnPermissionGrant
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

    LaunchedEffect(
        state.taskConnection,
        state.settings.sessionId,
        state.settings.wsUrl,
        state.settings.standaloneApiBase,
        state.settings.standaloneApiKey,
    ) {
        if (voiceOrigin?.let { !vm.chatCurrent(it) } == true) stopVoiceCapture(cancel = true)
    }

    var sessionPaneExpanded by rememberSaveable { mutableStateOf(true) }
    var overlayDrawerOpen by rememberSaveable { mutableStateOf(false) }
    var expandedGroups by rememberSaveable(
        state.settings.apiBase,
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet()) }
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
    LaunchedEffect(state.settings.sessionId) {
        if (state.contextInspect == null && !state.contextInspectLoading && state.contextInspectError == null) {
            vm.refreshContextInspect()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val resolvedMode = sessionPaneMode ?: resolveLayoutBreakpoints(
            windowWidthDp = maxWidth.value + (if (railOccupied) AppNavRailWidth.value else 0f),
            sessionPaneWidthDp = sessionPaneWidth.value,
            railWidthDp = AppNavRailWidth.value,
            minMainWidthDp = MinMainContentWidth.value,
        ).sessionPaneMode
        val usePermanentSessionPane = resolvedMode == SessionPaneMode.Permanent
        LaunchedEffect(resolvedMode) {
            if (resolvedMode != SessionPaneMode.OverlayDrawer) overlayDrawerOpen = false
        }

        val sessionDrawer: @Composable (Boolean) -> Unit = { showClose ->
            val drawerOpen = when (resolvedMode) {
                SessionPaneMode.Permanent -> sessionPaneExpanded
                SessionPaneMode.OverlayDrawer -> overlayDrawerOpen
                SessionPaneMode.CompactPager -> compactPagerState.currentPage == sessionsPage
            }
            SessionDrawer(
                trial = trial,
                isCurrent = { vm.chatCurrent(state) },
                liveSessions = { vm.ui.value.sessions },
                onEdit = { edit ->
                    when (edit) {
                        is DrawerEdit.Create -> {
                            vm.createSession(edit.title, edit.project)
                            when (resolvedMode) {
                                SessionPaneMode.Permanent -> Unit
                                SessionPaneMode.OverlayDrawer -> overlayDrawerOpen = false
                                SessionPaneMode.CompactPager -> compactPagerScope.launch {
                                    compactPagerState.animateScrollToPage(CompactChatPage)
                                }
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
                expandedGroups = expandedGroups,
                onToggleGroup = { key ->
                    expandedGroups = if (key in expandedGroups) expandedGroups - key else expandedGroups + key
                },
                listState = sessionListState,
                applyHorizontalInsets = resolvedMode == SessionPaneMode.CompactPager,
                onClose = {
                    when (resolvedMode) {
                        SessionPaneMode.Permanent -> sessionPaneExpanded = false
                        SessionPaneMode.OverlayDrawer -> overlayDrawerOpen = false
                        SessionPaneMode.CompactPager -> compactPagerScope.launch {
                            compactPagerState.animateScrollToPage(CompactChatPage)
                        }
                    }
                },
                onSelect = { id ->
                    vm.selectSession(id)
                    when (resolvedMode) {
                        SessionPaneMode.Permanent -> Unit
                        SessionPaneMode.OverlayDrawer -> overlayDrawerOpen = false
                        SessionPaneMode.CompactPager -> compactPagerScope.launch {
                            compactPagerState.animateScrollToPage(CompactChatPage)
                        }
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

        val handleHoldTalk: (HoldTalkPhase, Float, Boolean) -> Unit = { phase, progress, pastSlop ->
            if (phase == HoldTalkPhase.CancelArmed && holdPhase != HoldTalkPhase.CancelArmed) {
                haptics.tick()
            }
            holdPhase = phase
            lockProgress = progress
            if (isRecordingVoice && phase == HoldTalkPhase.Locking && progress >= 1f && !voiceLocked) {
                voiceLocked = true
                haptics.confirm()
                noteLockHint()
            }
            if (pastSlop && !isRecordingVoice && hasPermission(Manifest.permission.RECORD_AUDIO)) {
                requestVoiceCapture(autoLock = false, startOnPermissionGrant = false)
            }
        }

        @Composable
        fun ChatMainPane(
            showSessionMenu: Boolean,
            onOpenSessions: () -> Unit,
            visible: Boolean = true,
            allowSearchBackHandler: Boolean = true,
            paneModifier: Modifier = Modifier,
        ) {
            ChatConversation(
                trial = trial,
                visible = visible,
                state = state,
                vm = vm,
                showSessionMenu = showSessionMenu,
                onOpenSessions = onOpenSessions,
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
                    requestVoiceCapture(autoLock = true, startOnPermissionGrant = true)
                },
                onHoldVoicePermission = { requestVoiceCapture(autoLock = false, startOnPermissionGrant = false) },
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
                onHoldTalk = handleHoldTalk,
                micGranted = hasPermission(Manifest.permission.RECORD_AUDIO),
                onHoldRelease = { phase, pastSlop ->
                    if (voiceLocked) return@ChatConversation
                    if (!isRecordingVoice || holdTalkTapWasAccidental(phase, pastSlop)) {
                        holdPhase = HoldTalkPhase.Idle
                        lockProgress = 0f
                        return@ChatConversation
                    }
                    stopVoiceCapture(cancel = !holdTalkReleaseSends(phase))
                },
                onPauseVoice = ::toggleVoicePause,
                voiceLevel = voiceRecorder::level,
                onStopVoice = { stopVoiceCapture(cancel = false) },
                onCancelVoice = { stopVoiceCapture(cancel = true) },
                allowSearchBackHandler = allowSearchBackHandler,
                modifier = paneModifier,
            )
        }

        when (resolvedMode) {
            SessionPaneMode.Permanent -> {
                Row(Modifier.fillMaxSize()) {
                    if (sessionPaneExpanded) {
                        Column(
                            Modifier
                                .width(sessionPaneWidth)
                                .widthIn(max = sessionPaneWidth)
                                .fillMaxHeight()
                                .background(CloverTheme.colors.surfaceMuted.copy(alpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f)),
                        ) {
                            sessionDrawer(true)
                        }
                    }
                    ChatMainPane(
                        showSessionMenu = !sessionPaneExpanded,
                        onOpenSessions = { sessionPaneExpanded = true },
                        visible = true,
                        paneModifier = Modifier.weight(1f),
                    )
                }
            }
            SessionPaneMode.OverlayDrawer -> {
                var overlayBackProgress by remember { mutableFloatStateOf(0f) }
                LaunchedEffect(overlayDrawerOpen) {
                    if (!overlayDrawerOpen) overlayBackProgress = 0f
                }
                Box(Modifier.fillMaxSize()) {
                    ChatMainPane(
                        showSessionMenu = true,
                        onOpenSessions = { overlayDrawerOpen = true },
                        visible = !overlayDrawerOpen,
                        allowSearchBackHandler = !overlayDrawerOpen,
                        paneModifier = Modifier.fillMaxSize(),
                    )
                    AnimatedVisibility(
                        visible = overlayDrawerOpen,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(150)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.36f * (1f - overlayBackProgress)))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { overlayDrawerOpen = false },
                        )
                    }
                    AnimatedVisibility(
                        visible = overlayDrawerOpen,
                        enter = slideInHorizontally(tween(220)) { -it } + fadeIn(tween(160)),
                        exit = slideOutHorizontally(tween(180)) { -it } + fadeOut(tween(120)),
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(sessionPaneWidth)
                                .widthIn(max = sessionPaneWidth)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    if (overlayBackProgress > 0f) {
                                        translationX = -overlayBackProgress * 36.dp.toPx()
                                    }
                                },
                            color = CloverTheme.colors.surfaceMuted.copy(alpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f),
                            shadowElevation = 8.dp,
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    sessionDrawer(true)
                                }
                                VerticalDivider(color = CloverTheme.colors.border.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
                PredictiveBackHandler(enabled = overlayDrawerOpen) { progress ->
                    try {
                        progress.collect { event ->
                            overlayBackProgress = event.progress
                        }
                        overlayDrawerOpen = false
                    } finally {
                        overlayBackProgress = 0f
                    }
                }
            }
            SessionPaneMode.CompactPager -> {
                val focusManager = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                LaunchedEffect(compactPagerState.settledPage) {
                    focusManager.clearFocus()
                    keyboard?.hide()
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
                                    .background(CloverTheme.colors.surfaceMuted.copy(alpha = state.settings.drawerOpacity.coerceIn(0, 100) / 100f)),
                            ) {
                                sessionDrawer(true)
                            }
                        } else {
                            ChatMainPane(
                                showSessionMenu = true,
                                onOpenSessions = {
                                    compactPagerScope.launch { compactPagerState.animateScrollToPage(sessionsPage) }
                                },
                                visible = compactPagerState.currentPage == CompactChatPage,
                                allowSearchBackHandler = compactPagerState.currentPage == CompactChatPage,
                                paneModifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                BackHandler(enabled = compactPagerState.currentPage != CompactChatPage) {
                    compactPagerScope.launch { compactPagerState.animateScrollToPage(CompactChatPage) }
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
                            when (resolvedMode) {
                                SessionPaneMode.Permanent -> Unit
                                SessionPaneMode.OverlayDrawer -> overlayDrawerOpen = false
                                SessionPaneMode.CompactPager -> compactPagerScope.launch {
                                    compactPagerState.animateScrollToPage(CompactChatPage)
                                }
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
    onHoldVoicePermission: () -> Unit = onVoiceCapture,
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
    allowSearchBackHandler: Boolean = true,
    modifier: Modifier = Modifier,
) {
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
    var showThinkingSheet by rememberSaveable(state.settings.sessionId) { mutableStateOf(false) }
    var selectedThinkingSteps by remember(state.settings.sessionId) { mutableStateOf<List<ChatBubble>>(emptyList()) }
    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(msg)
        } finally {
            vm.consumeSnackbar()
        }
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
    val days = remember(timeline) {
        timeline.map { item ->
            val created = (item as? ChatTimelineItem.Message)?.bubble?.createdAt
            com.luckyagent.android.ui.util.messageDay(created)
        }
    }
    val displayRows = remember(timeline, days, state.readCursorMessageId) {
        com.luckyagent.android.ui.util.paintedChatRows(timeline.map { it.key }, days, state.readCursorMessageId)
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
    var followLatest by remember(state.settings.apiBase, state.settings.sessionId) {
        // A reopened session always starts at the current tail and stays fixed
        // until the user explicitly taps “回到最新”.
        mutableStateOf(false)
    }
    val listState = remember(state.settings.apiBase, state.settings.sessionId) { LazyListState() }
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
    BackHandler(enabled = sessionSearchOpen && allowSearchBackHandler, onBack = closeSessionSearch)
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
        ChatTopBar(
            trial = trial,
            state = state,
            onMenu = onOpenSessions,
            showMenu = showSessionMenu,
            onNewSession = onNewSession,
            onOpenSettings = onOpenSettings,
            onOpenModel = { showModelSheet = true },
            onOpenCanvas = { vm.navigate(AppDestination.Background) },
            onConnect = { vm.connectSocket(force = true) },
            onReconnect = { vm.connectSocket(force = true) },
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
        var lastWorkCard by remember(state.settings.apiBase, state.settings.sessionId) { mutableStateOf<WorkCard?>(null) }
        if (workCard != null) lastWorkCard = workCard
        AnimatedVisibility(
            visible = workCard != null,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            lastWorkCard?.let { card ->
                WorkReturnCard(
                    card = card,
                    onClose = { vm.dismissWorkCard(card.id) },
                    onCancel = { vm.cancelWorkCard(card.id) },
                    onOpenResult = {
                        val session = card.sessionId
                        if (!session.isNullOrBlank()) vm.openSession(session)
                        if (card.terminal) vm.dismissWorkCard(card.id)
                    },
                    onOpenDetail = {
                        if (card.kind == WorkCardKind.Background) {
                            vm.selectBackgroundTask(card.id)
                            vm.navigate(AppDestination.Background)
                        } else {
                            vm.selectTask(card.id)
                            vm.navigate(AppDestination.Tasks)
                        }
                    },
                )
            }
        }
        // The composer plus menu decides whether the card exists at all; the
        // delete key still removes it for this session only.
        if (
            state.settings.showSessionCard &&
            !hiddenSessionCard(state.hiddenSessionCards, state.settings.sessionId, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)
        ) {
            SessionNavigationCard(
                sessionId = state.settings.sessionId,
                tasks = state.tasks,
                background = state.backgroundTasks,
                hiddenCards = state.hiddenSessionCards,
                tasksError = state.tasksError,
                backgroundError = state.backgroundError,
                modifier = Modifier
                    .windowInsetsPadding(LocalContentHorizontalInsets.current)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                onHideCard = { kind, id -> vm.hideSessionCard(state.settings.sessionId, kind, id) },
                onHidePanel = {
                    vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Panel, SESSION_PANEL_CARD_ID)
                },
                onOpenTask = { taskId ->
                    if (taskId != null) vm.selectTask(taskId)
                    vm.navigate(AppDestination.Tasks)
                },
                onOpenBackground = { taskId ->
                    if (taskId != null) vm.selectBackgroundTask(taskId)
                    vm.navigate(AppDestination.Background)
                },
                onOpenTrace = { vm.navigate(AppDestination.Trajectory) },
                onOpenMemory = { vm.navigate(AppDestination.Memory) },
            )
        }

        val scrollScope = rememberCoroutineScope()
        val refreshState = rememberPullToRefreshState()
        val latestAssistantId = remember(state.bubbles) {
            state.bubbles
                .lastOrNull { it.role.equals("assistant", ignoreCase = true) && !it.isIntermediate && it.content.isNotBlank() }
                ?.id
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
            anchor = null,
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(LocalContentHorizontalInsets.current)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    com.luckyagent.android.ui.util.SessionSearchTab.Messages to "消息",
                    com.luckyagent.android.ui.util.SessionSearchTab.Media to "图片和文件",
                    com.luckyagent.android.ui.util.SessionSearchTab.Links to "链接",
                ).forEach { (tab, label) ->
                    val tabSelected = sessionSearchTab == tab
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (tabSelected) CloverTheme.colors.accentSoft else Color.Transparent)
                            .selectable(
                                selected = tabSelected,
                                role = Role.Tab,
                                onClick = {
                                    sessionSearchTab = tab
                                    selectedSearchRowKey = null
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (tabSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (tabSelected) CloverTheme.colors.accent else CloverTheme.colors.textSecondary,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(LocalContentHorizontalInsets.current)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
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
                Text(searchStatusLabel, color = CloverTheme.colors.textTertiary, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
                if (searchHistoryStatus == SearchHistoryStatus.Incomplete) {
                    TextButton(onClick = { searchHistoryRetry += 1 }) { Text("重试") }
                }
            }
            activeSearchHit?.let { hit ->
                Text(
                    hit.label,
                    color = CloverTheme.colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .windowInsetsPadding(LocalContentHorizontalInsets.current)
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
        }
        val roleByKey = remember(timeline) {
            buildMap {
                for (item in timeline) {
                    if (item is ChatTimelineItem.Message) put(item.key, item.bubble.role)
                }
            }
        }
        val neighborEdges = remember(displayRows, roleByKey) {
            com.luckyagent.android.ui.util.bubbleNeighborEdges(displayRows, roleByKey)
        }
        val dayByMessageId = remember(timeline, days) {
            timeline.mapIndexedNotNull { index, item ->
                (item as? ChatTimelineItem.Message)?.let { item.key to days[index] }
            }.toMap()
        }
        SearchHitNavigationEffect(listState, displayRows, activeHitId, sessionSearchOpen, expectedItemCount)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PullToRefreshBox(
                state = refreshState,
                isRefreshing = state.historyLoading || state.historyRefreshing,
                onRefresh = { vm.loadHistory(reset = true) },
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = refreshState,
                        isRefreshing = state.historyLoading || state.historyRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                },
            ) {
                val timelineByKey = remember(timeline) { timeline.associateBy { it.key } }
                val layoutDirection = LocalLayoutDirection.current
                val horizontalInsets = LocalContentHorizontalInsets.current.asPaddingValues()
                val hasWallpaper = LocalHasWallpaper.current
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imeNestedScroll(),
                    contentPadding = PaddingValues(
                        start = 12.dp + horizontalInsets.calculateStartPadding(layoutDirection),
                        end = 12.dp + horizontalInsets.calculateEndPadding(layoutDirection),
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = displayRows,
                        key = { _, row -> row.key },
                        contentType = { _, row ->
                            if (row is com.luckyagent.android.ui.util.UnreadSeparatorRow) "unread" else "message"
                        },
                    ) { rowIndex, row ->
                        if (row is com.luckyagent.android.ui.util.UnreadSeparatorRow || row is com.luckyagent.android.ui.util.DateSeparatorRow) {
                            val label = when (row) {
                                is com.luckyagent.android.ui.util.UnreadSeparatorRow -> "${row.count} 条未读"
                                is com.luckyagent.android.ui.util.DateSeparatorRow -> row.label
                                else -> ""
                            }
                            Text(
                                label,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                color = CloverTheme.colors.accent,
                                style = MaterialTheme.typography.labelMedium.tabularDigits(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            return@itemsIndexed
                        }
                        val item = timelineByKey[row.key] ?: return@itemsIndexed
                        when (item) {
                            is ChatTimelineItem.Message -> {
                            val edges = neighborEdges[item.key]
                            BubbleRow(
                                bubble = item.bubble,
                                avatarFile = state.settings.avatarFile,
                                bubbleOpacity = state.settings.bubbleOpacity,
                                hasWallpaper = hasWallpaper,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = state.settings.apiBase,
                                surfaceActive = bubbleSurfaceActive(listState, item.key),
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
                                showActions = item.bubble.id == latestAssistantId,
                                onDelete = vm::deleteBubble,
                                onRetry = { vm.retryAssistantResponse(item.bubble.id) },
                                onRetryFromPartial = { vm.retryAssistantResponseFromPartial(item.bubble.id) },
                                canRetry = retrySourceForAssistant(state.bubbles, item.bubble.id) != null,
                                onRetryOutbound = vm::retryOutboundMessage,
                                onSpeak = { bubble -> messageSpeaker.speak(bubble.content) },
                                onExpand = vm::expandTruncatedMessage,
                                expanding = state.expandingHistoryIndex >= 0 &&
                                    state.expandingHistoryIndex == item.bubble.historyIndex,
                                onOpenUiAction = vm::sendOpenUiAction,
                                onOpenUiNotice = vm::showSnackbar,
                                onOpenUiChartApply = vm::sendOpenUiChartApply,
                                openUiSelection = state.openUiSelection,
                                chartServerError = state.openUiChartError,
                                highlighted = item.key == activeHitId,
                                growing = item.bubble.streaming,
                                dragging = listState.isScrollInProgress && !followLatest,
                                flatTop = edges?.flatTop == true,
                                flatBottom = edges?.flatBottom == true,
                                showAvatar = edges?.showAvatar != false,
                                extraTopSpacingDp = bubbleExtraTopSpacingDp(
                                    flatTop = edges?.flatTop == true,
                                    isFirstRow = rowIndex == 0,
                                ),
                            )
                            }
                            is ChatTimelineItem.Process -> ProcessTimeline(
                                steps = item.steps,
                                sessionKey = "${state.settings.apiBase}|${state.settings.sessionId}",
                                highlighted = item.key == activeHitId,
                                isResponding = state.isResponding && processOwnsTurn(item.steps, timeline),
                                showCurrentRound = state.isResponding && processOwnsTurn(item.steps, timeline),
                                liveSummary = outerProcessLabel(
                                    liveSummary = state.liveSummary,
                                    processNotice = state.processNotice,
                                    isResponding = state.isResponding,
                                    isLatestProcess = item.key == timeline.lastOrNull { it is ChatTimelineItem.Process }?.key,
                                    ownsCurrentTurn = processOwnsTurn(item.steps, timeline),
                                ),
                                imageHeaders = imageHeaders,
                                imageBaseUrl = state.settings.apiBase,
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
                                onOpenThinking = {
                                    selectedThinkingSteps = item.steps.filterNot(::isTurnStatusPlaceholder)
                                    showThinkingSheet = true
                                },
                                collabLabel = collabFoldLabel(
                                    collabTasksForTurn(item.steps, state.tasks, state.settings.sessionId),
                                    state.isResponding,
                                ),
                            )
                        }
                    }
                    approvalError?.let { error ->
                        item(key = "approvals-error") {
                            Text(error, color = CloverTheme.colors.danger, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item(key = "chat-tail") { Spacer(Modifier.height(1.dp)) }
                }
            }
            ChatFloatingDate(
                listState, displayRows, dayByMessageId,
                Modifier.align(Alignment.TopCenter),
            )
            if ((state.showingOfflineCache || state.activityLine == SessionCachePolicy.REFRESH_FAILED_LABEL) && state.bubbles.isNotEmpty()) {
                Text(
                    state.activityLine ?: SessionCachePolicy.OFFLINE_LABEL,
                    color = CloverTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CloverTheme.colors.surface.copy(alpha = .94f))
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
                        .windowInsetsPadding(LocalContentHorizontalInsets.current)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(CloverTheme.colors.surface.copy(alpha = .96f))
                        .border(0.5.dp, CloverTheme.colors.border.copy(alpha = .45f), RoundedCornerShape(999.dp)),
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
                            tint = CloverTheme.colors.textTertiary,
                        )
                        val unreadCount = displayRows.filterIsInstance<com.luckyagent.android.ui.util.UnreadSeparatorRow>().firstOrNull()?.count ?: 0
                        if (unreadCount > 0) {
                            Text(
                                unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall.tabularDigits(),
                                color = CloverTheme.colors.accent,
                                modifier = Modifier.padding(start = 18.dp),
                            )
                        }
                    }
                }
            }
        }

        var lastRecap by remember(state.settings.apiBase, state.settings.sessionId) { mutableStateOf<String?>(null) }
        if (recap != null) lastRecap = recap
        AnimatedVisibility(
            visible = recap != null && !state.isResponding,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            lastRecap?.let { visibleRecap ->
                val chevronRotation by animateFloatAsState(
                    targetValue = if (recapCollapsed) 0f else 180f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "recap-chevron",
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(LocalContentHorizontalInsets.current)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(CloverRadii.Nested),
                    color = CloverTheme.colors.surface.copy(alpha = state.settings.recapOpacity.coerceIn(0, 100) / 100f),
                    border = BorderStroke(1.dp, CloverTheme.colors.border),
                ) {
                    Column(
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { recapCollapsed = !recapCollapsed }
                                .heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "◇  ${recapLabel(visibleRecap)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CloverTheme.colors.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.Outlined.ExpandMore,
                                contentDescription = recapLabel(visibleRecap),
                                tint = CloverTheme.colors.textTertiary,
                                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                            )
                        }
                        AnimatedVisibility(
                            visible = !recapCollapsed,
                            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                        ) {
                            Text(
                                visibleRecap,
                                style = MaterialTheme.typography.bodySmall,
                                color = CloverTheme.colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.pendingApprovals.isNotEmpty(),
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            // Pinned just above the composer. The recap card may sit above it,
            // but a pending decision must never scroll away with the history.
            ApprovalCards(
                approvals = state.pendingApprovals,
                onDecision = vm::resolveApproval,
                modifier = Modifier
                    .windowInsetsPadding(LocalContentHorizontalInsets.current)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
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
            onHoldVoicePermission = onHoldVoicePermission,
            onVisualPick = onVisualPick,
            onFilePick = onFilePick,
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
            val thinkingSteps = timeline.filterIsInstance<ChatTimelineItem.Process>()
                .firstOrNull { it.steps.firstOrNull()?.id == selectedThinkingSteps.firstOrNull()?.id }
                ?.steps ?: selectedThinkingSteps
            val turnTasks = remember(thinkingSteps, state.tasks, state.settings.sessionId) {
                collabTasksForTurn(thinkingSteps, state.tasks, state.settings.sessionId)
            }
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
            )
        }
    }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.ime)
                        .only(WindowInsetsSides.Bottom)
                        .union(LocalContentHorizontalInsets.current),
                )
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
    CloverCard(
        Modifier
            .windowInsetsPadding(LocalContentHorizontalInsets.current)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)),
    ) {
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
                        color = CloverTheme.colors.textSecondary,
                    )
                }
            }
            if (!card.loading) StatusChip(card.status, workCardStatusLabel(card.status))
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭卡片", tint = CloverTheme.colors.textTertiary)
            }
        }
        if (card.terminal && card.sessionId.isNullOrBlank()) {
            Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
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
    var pendingHide by remember { mutableStateOf<Pair<SessionCardKind, String>?>(null) }
    if (confirmHidePanel) {
        HideSessionCardDialog(
            name = "这张卡片",
            onDismiss = { confirmHidePanel = false },
            onConfirm = {
                confirmHidePanel = false
                onHidePanel()
            },
        )
    }
    pendingHide?.let { (kind, id) ->
        val label = when (kind) {
            SessionCardKind.Task -> "任务"
            SessionCardKind.Background -> "后台"
            SessionCardKind.Trace -> "轨迹"
            SessionCardKind.Memory -> "记忆"
            SessionCardKind.Panel -> "这张卡片"
        }
        HideSessionCardDialog(
            name = label,
            onDismiss = { pendingHide = null },
            onConfirm = {
                pendingHide = null
                onHideCard(kind, id)
            },
        )
    }
    CloverCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "当前会话",
                style = MaterialTheme.typography.labelMedium,
                color = CloverTheme.colors.textTertiary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { confirmHidePanel = true }) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "删除当前会话卡片",
                    modifier = Modifier.size(18.dp),
                    tint = CloverTheme.colors.textTertiary,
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
            else -> Text("这轮还没有单独的任务。轨迹和记忆从这里进入。", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        if (failure != null) {
            Text(failure, color = CloverTheme.colors.warning, style = MaterialTheme.typography.labelMedium)
        }
        if (!quiet) {
            val tone = when {
                featured?.status?.taskNeedsAttention() == true || featuredBoard?.state?.taskNeedsAttention() == true -> CloverTheme.colors.warning
                else -> CloverTheme.colors.success
            }
            Text(
                sessionProgressLabel(featured, featuredBoard),
                color = tone,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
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
    hidden: Boolean = false,
    onOpen: () -> Unit,
    onHide: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = onOpen,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.heightIn(min = 44.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label)
        }
        if (!hidden && onHide != null) {
            IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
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
    onNewSession: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModel: () -> Unit,
    onOpenCanvas: () -> Unit,
    onConnect: () -> Unit,
    onReconnect: () -> Unit = {},
    searching: Boolean = false,
    searchQuery: String = "",
    onSearchQuery: (String) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    searchTab: com.luckyagent.android.ui.util.SessionSearchTab = com.luckyagent.android.ui.util.SessionSearchTab.Messages,
    onSearchTab: (com.luckyagent.android.ui.util.SessionSearchTab) -> Unit = {},
    onSearchStep: (Int) -> Unit = {},
) {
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
    val hasWallpaper = LocalHasWallpaper.current
    val chromeAlpha = effectiveChromeAlpha(hasWallpaper, LocalSurfaceOpacity.current.chrome)
    Column(
        Modifier
            .fillMaxWidth()
            .background(CloverTheme.colors.bg.copy(alpha = chromeAlpha))
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top).union(LocalContentHorizontalInsets.current),
            ),
    ) {
        if (!hasWallpaper) HorizontalDivider(color = CloverTheme.colors.border.copy(alpha = .55f))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showMenu) {
                IconButton(onClick = onMenu) {
                    Icon(Icons.Outlined.Menu, contentDescription = "打开会话", tint = CloverTheme.colors.textSecondary)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (searching) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQuery,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = CloverTheme.colors.text),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) Text("输入关键词搜索此会话", color = CloverTheme.colors.textTertiary)
                            inner()
                        },
                    )
                } else when (chatTopBarLead(state.settings.connectionMode, state.socketState)) {
                    ChatTopBarLead.Connect -> ConnectLead(
                        state = state,
                        onConnect = onConnect,
                        onOpenSettings = onOpenSettings,
                    )
                    ChatTopBarLead.Model -> ModelSwitchButton(
                        state = state,
                        onClick = onOpenModel,
                    )
                }
            }
            if (searching) {
                TextButton(onClick = { onSearchStep(-1) }) { Text("上一条") }
                TextButton(onClick = { onSearchStep(1) }) { Text("下一条") }
                IconButton(onClick = onCloseSearch) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭搜索", tint = CloverTheme.colors.textSecondary)
                }
            }
            Box {
                IconButton(onClick = { moreExpanded = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多", tint = CloverTheme.colors.textSecondary)
                }
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = CloverTheme.colors.surface,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .65f)),
                ) {
                    if (com.luckyagent.android.BuildConfig.FLUTTER_TASK_DETAIL && trial != null) {
                        ChatMenuItem(if (trial.enabled) "切回原版聊天" else "试用 Flutter 聊天", Icons.Outlined.Apps) {
                            moreExpanded = false
                            trial.switch(!trial.enabled)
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
                    MenuDivider()
                    openNavigation?.let { onOpen ->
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
                    ChatMenuItem(appDestinationTitle(AppDestination.Background), Icons.Outlined.AccountTree) {
                        moreExpanded = false
                        onOpenCanvas()
                    }
                }
            }
        }
        if (!hasWallpaper) HorizontalDivider(color = CloverTheme.colors.border.copy(alpha = .55f))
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
                        Text(it, color = CloverTheme.colors.danger, style = MaterialTheme.typography.labelSmall)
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
private fun ProfileAvatar(
    fileName: String,
    avatarVersion: Long = 0L,
    onClick: (() -> Unit)? = null,
    size: androidx.compose.ui.unit.Dp = 32.dp,
) {
    val context = LocalContext.current
    val file = rememberAppearanceFile(fileName, avatarVersion, AppearanceStore::resolveAvatarFile)
    val shape = Modifier
        .size(size)
        .clip(CircleShape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    if (file == null) {
        Icon(
            Icons.Outlined.AccountCircle,
            contentDescription = null,
            tint = CloverTheme.colors.textSecondary,
            modifier = shape,
        )
        return
    }
    AsyncImage(
        model = AppearanceStore.imageRequest(context, file, avatarVersion),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = shape.cloverImageOutline(CircleShape),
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
    hasWallpaper: Boolean = false,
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
    onOpenUiAction: (treeId: String, widgetId: String, label: String) -> Unit = { _, _, _ -> },
    onOpenUiNotice: (String) -> Unit = {},
    onOpenUiChartApply: (treeId: String, widgetId: String, values: Map<String, String>, chart: OpenUiAction?) -> Boolean = { _, _, _, _ -> false },
    openUiSelection: Map<String, String> = emptyMap(),
    chartServerError: String? = null,
    highlighted: Boolean = false,
    growing: Boolean = false,
    dragging: Boolean = false,
    flatTop: Boolean = false,
    flatBottom: Boolean = false,
    showAvatar: Boolean = true,
    extraTopSpacingDp: Int = 0,
) {
    var menuExpanded by remember(bubble.id) { mutableStateOf(false) }
    var infoExpanded by remember(bubble.id) { mutableStateOf(false) }
    var deleteConfirm by remember(bubble.id) { mutableStateOf(false) }
    var interruptedRetry by remember(bubble.id) { mutableStateOf(false) }
    var selectingText by remember(bubble.id) { mutableStateOf(false) }
    val isUser = bubble.role.equals("user", ignoreCase = true)
    val isSystem = bubble.role.equals("system", ignoreCase = true)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (extraTopSpacingDp > 0) Modifier.padding(top = extraTopSpacingDp.dp) else Modifier)
            .semantics { selected = highlighted }
            .then(if (highlighted) Modifier.background(CloverTheme.colors.accent.copy(alpha = .16f), RoundedCornerShape(12.dp)) else Modifier),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        when {
            bubble.role.equals("search", ignoreCase = true) -> {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("搜索结果", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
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
                    color = CloverTheme.colors.textTertiary,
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
                            if (bubble.role.isBlank()) "助手" else quoteRoleLabel(bubble.role),
                            style = MaterialTheme.typography.labelSmall,
                            color = CloverTheme.colors.textTertiary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Column {
                        if (!isUser) {
                            bubble.quote?.let { quote ->
                                QuoteCard(quote = quote, compact = true)
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                        if (bubble.content.isNotBlank() || (isUser && bubble.quote != null)) {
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
                                            Modifier.animateContentSize(
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        when {
                                            isUser -> Modifier.background(
                                                CloverTheme.colors.userBubble.copy(alpha = bubbleOpacity.coerceIn(0, 100) / 100f),
                                            )
                                            hasWallpaper -> Modifier.background(
                                                CloverTheme.colors.assistantBubble.copy(
                                                    alpha = (bubbleOpacity.coerceIn(0, 100) / 100f).coerceAtLeast(0.78f),
                                                ),
                                            )
                                            else -> Modifier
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
                                            if (isUser || hasWallpaper) {
                                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            } else {
                                                Modifier.padding(vertical = if (flatTop || flatBottom) 1.dp else 2.dp)
                                            },
                                        ),
                                ) {
                                    if (isUser) {
                                        bubble.quote?.let { quote ->
                                            QuoteCard(quote = quote, compact = true, nestedInUserBubble = true)
                                            if (bubble.content.isNotBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                            }
                                        }
                                    }
                                    if (bubble.content.isNotBlank()) {
                                        // Markdown owns block boundaries; blank lines may
                                        // belong to a code fence, diagram, or HTML body.
                                        val messageBody = @Composable {
                                            MarkdownText(
                                                markdown = bubble.content,
                                                color = if (isUser) CloverTheme.colors.onUserBubble else CloverTheme.colors.text,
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
                            }
                            if (bubble.contentTruncated) {
                                FullTextButton(bubble, expanding, onExpand)
                            }
                        }
                        bubble.openUi?.takeIf { it.nodes.isNotEmpty() }?.let { tree ->
                            Spacer(Modifier.height(8.dp))
                            OpenUiTree(
                                tree = tree,
                                interactive = !bubble.streaming && tree.state != "streaming",
                                selectedWidgetId = openUiSelection[tree.treeId],
                                onAction = { id, label -> onOpenUiAction(tree.treeId, id, label) },
                                onNotice = onOpenUiNotice,
                                onChartApply = { id, values, chart ->
                                    onOpenUiChartApply(tree.treeId, id, values, chart?.copy(treeId = tree.treeId, widgetId = id))
                                },
                                chartServerError = chartServerError,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBaseUrl,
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
                                )
                            }
                        }
                        if (bubble.interrupted) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(top = 5.dp),
                            ) {
                                Text("回复中断", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.danger)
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
                                    color = CloverTheme.colors.danger,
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
    FlowRow(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onCopy, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = "复制", tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onSpeak, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.Outlined.VolumeUp, contentDescription = "朗读", tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(19.dp))
        }
        if (showRetry) {
            IconButton(onClick = onRetry, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
                Icon(Icons.Outlined.Replay, contentDescription = "重试", tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(19.dp))
            }
        }
        IconButton(onClick = onQuote, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = "引用", tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onInfo, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = "信息", tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", tint = CloverTheme.colors.danger, modifier = Modifier.size(19.dp))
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
private fun QuoteCard(
    quote: MessageQuote,
    compact: Boolean = false,
    nestedInUserBubble: Boolean = false,
    onClear: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(if (nestedInUserBubble) 10.dp else CloverRadii.Nested)
    val bg = if (nestedInUserBubble) {
        CloverTheme.colors.onUserBubble.copy(alpha = 0.08f)
    } else {
        CloverTheme.colors.surfaceAlt
    }
    val borderColor = if (nestedInUserBubble) {
        CloverTheme.colors.borderStrong.copy(alpha = 0.28f)
    } else {
        CloverTheme.colors.border.copy(alpha = 0.28f)
    }
    Row(
        Modifier
            .then(if (nestedInUserBubble) Modifier else Modifier.fillMaxWidth())
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(bg)
            .border(0.5.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(CloverTheme.colors.accent.copy(alpha = .72f)),
        )
        Spacer(Modifier.width(7.dp))
        Column(if (nestedInUserBubble) Modifier.weight(1f, fill = false) else Modifier.weight(1f)) {
            Text(
                "回复 ${quoteRoleLabel(quote.role)}",
                style = MaterialTheme.typography.labelSmall,
                color = CloverTheme.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                quotePreview(quote.content, max = if (compact) 90 else 120),
                style = MaterialTheme.typography.bodySmall,
                color = CloverTheme.colors.textSecondary,
                maxLines = if (compact) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClear != null) {
            IconButton(onClick = onClear, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "取消引用",
                    tint = CloverTheme.colors.textTertiary,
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
    var expanded by remember(bubble.id) { mutableStateOf(false) }
    val usage = bubble.usage
    val summary = messageRunSummary(bubble)
    if (summary.isBlank()) return

    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = usage != null) { expanded = !expanded },
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                "运行详情 · $summary",
                style = MaterialTheme.typography.labelSmall.tabularDigits(),
                color = CloverTheme.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (expanded && usage != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text("输入 ${formatTokenCount(usage.inputTokens)}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = CloverTheme.colors.textTertiary)
                if (usage.cachedInputTokens > 0) {
                    Text(
                        "缓存 ${formatTokenCount(usage.cachedInputTokens)}",
                        style = MaterialTheme.typography.labelSmall.tabularDigits(),
                        color = CloverTheme.colors.textTertiary,
                    )
                }
                Text("输出 ${formatTokenCount(usage.outputTokens)}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = CloverTheme.colors.textTertiary)
                Text("总计 ${formatTokenCount(usage.totalTokens)}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = CloverTheme.colors.textTertiary)
                usage.model?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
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
                    Text("角色：${quoteRoleLabel(bubble.role)}", style = MaterialTheme.typography.bodyMedium)
                    bubble.createdAt?.let { Text("时间：${formatMessageTime(it)}", style = MaterialTheme.typography.bodyMedium.tabularDigits()) }
                    bubble.usage?.let { usage ->
                        Text("输入：${formatTokenCount(usage.inputTokens)}", style = MaterialTheme.typography.bodyMedium.tabularDigits())
                        Text("输出：${formatTokenCount(usage.outputTokens)}", style = MaterialTheme.typography.bodyMedium.tabularDigits())
                        Text("总计：${formatTokenCount(usage.totalTokens)}", style = MaterialTheme.typography.bodyMedium.tabularDigits())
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
    val haptics = rememberCloverHaptics()
    val needsInput = approval.needsTextInput()
    val secure = approval.isSecureCredentialForm()
    var draft by rememberSaveable(approval.id) { mutableStateOf("") }
    var expanded by rememberSaveable(approval.id) { mutableStateOf(needsInput) }
    val headline = when {
        secure -> "填写凭据"
        needsInput -> "需要补充"
        else -> when (approval.method?.trim()?.lowercase()) {
            null, "", "permission", "confirm", "approval", "approve" -> "需要确认"
            else -> approval.method.trim()
        }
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
    val approvalChevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "approval-chevron",
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CloverTheme.colors.surface.copy(alpha = .9f),
        border = BorderStroke(1.dp, CloverTheme.colors.accent.copy(alpha = .35f)),
    ) {
        Column(
            Modifier
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { expanded = !expanded }) {
                    Text(headline, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!needsInput || !expanded) {
                        Text(summary, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
                    Icon(
                        Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = CloverTheme.colors.textTertiary,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = approvalChevronRotation },
                    )
                }
                if (!needsInput && allow != null) {
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            onDecision(approval, allow.id, "")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(allow.label, style = MaterialTheme.typography.labelMedium) }
                }
                if (!needsInput && deny != null) {
                    TextButton(
                        onClick = {
                            haptics.reject()
                            onDecision(approval, deny.id, "")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(deny.label, style = MaterialTheme.typography.labelMedium, color = CloverTheme.colors.textSecondary) }
                }
            }
            AnimatedVisibility(
                visible = expanded && !needsInput,
                enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    approval.reason?.takeIf { it.isNotBlank() && it != summary }?.let { reason ->
                        Text(reason, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary)
                    }
                    approval.params?.let { params ->
                        Text(
                            params.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = CloverTheme.colors.textTertiary,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded && needsInput,
                enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CloverTheme.colors.text,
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
                            color = CloverTheme.colors.textSecondary,
                        )
                    }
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
                                OutlinedButton(onClick = {
                                    haptics.reject()
                                    onDecision(approval, option.id, "")
                                }) { Text(option.label) }
                            } else {
                                Button(
                                    onClick = {
                                        haptics.confirm()
                                        onDecision(approval, option.id, draft)
                                    },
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
}

@Composable
internal fun ProcessTimeline(
    steps: List<ChatBubble>,
    sessionKey: String = "",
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
    Column(Modifier.fillMaxWidth().semantics { selected = highlighted }
        .then(if (highlighted) Modifier.background(CloverTheme.colors.accent.copy(alpha = .16f), RoundedCornerShape(12.dp)) else Modifier)
        .padding(start = 14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onOpenThinking(steps) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CloverBreathingMark(
                size = 12.dp,
                animate = isResponding,
                monochromeTint = if (isResponding) null else CloverTheme.colors.textTertiary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    liveSummary != null -> activityStatusLine(liveSummary) ?: liveSummary
                    collabLabel != null -> collabLabel
                    steps.all { it.role == "compact" } && steps.any { it.streaming } -> "压缩中"
                    steps.all { it.role == "compact" } -> "上下文压缩"
                    steps.all(::isTurnStatusPlaceholder) -> "正在思考"
                    isResponding && steps.any { !it.toolDone && it.role == "tool" } -> "执行中"
                    else -> "思考了 ${steps.count { !isTurnStatusPlaceholder(it) }} 步"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium.tabularDigits(),
                color = CloverTheme.colors.textTertiary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "查看思考过程",
                tint = CloverTheme.colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        val currentReasoning = currentRoundReasoning(steps, showCurrentRound)
        var lastReasoning by remember(sessionKey, steps.firstOrNull()?.id) { mutableStateOf<ChatBubble?>(null) }
        if (currentReasoning != null) lastReasoning = currentReasoning
        AnimatedVisibility(
            visible = currentReasoning != null,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            lastReasoning?.let { body ->
                CurrentRoundPane(body, imageHeaders, imageBaseUrl)
            }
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
    val scroll = rememberScrollState()
    var viewportHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(bubble.content) {
        scroll.scrollTo(scroll.maxValue)
    }
    val shape = RoundedCornerShape(12.dp)
    val surface = MaterialTheme.colorScheme.surfaceVariant
    Box(
        Modifier
            .fillMaxWidth()
            .padding(end = 8.dp)
            .heightIn(max = 160.dp)
            .clip(shape)
            .background(surface)
            .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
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
                color = CloverTheme.colors.textSecondary,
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
            val scrollThumbColor = CloverTheme.colors.textTertiary.copy(alpha = 0.35f)
            Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 5.dp).width(2.dp).fillMaxHeight()) {
                drawLine(
                    color = scrollThumbColor,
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
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CloverTheme.colors.bg) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 20.dp, vertical = 4.dp),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "thinking-header") {
                val activeThinking = steps.any { (!it.toolDone && it.role == "tool") || it.streaming } ||
                    collabLabel?.contains("中") == true
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CloverBreathingMark(
                        size = 20.dp,
                        animate = activeThinking,
                        monochromeTint = if (activeThinking) null else CloverTheme.colors.accent,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        collabLabel ?: "思考了 ${steps.size} 步",
                        style = MaterialTheme.typography.titleLarge.tabularDigits(),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
            }
            val delegates = collabTasks.filter { it.mode.equals("single", ignoreCase = true) && it.childCount == 0 }
            if (delegates.isNotEmpty()) {
                item(key = "subagent-flow") {
                    TaskFlowStrip(
                        children = delegates.map { TaskNode(it) },
                        mode = "single",
                        title = collabFoldLabel(delegates, false),
                        onOpenTask = { onOpenTask(it.id) },
                    )
                }
            }
            items(collabTasks.filter { it.childCount > 0 || it.mode.lowercase() in setOf("parallel", "pipeline", "debate", "auto", "autonomy_queue") }) { task ->
                Surface(
                    onClick = { onOpenTask(task.id) },
                    color = CloverTheme.colors.surfaceAlt,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(task.description.ifBlank { task.id }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${localizedTaskMode(task.mode)} · ${task.completedChildren}/${task.childCount.coerceAtLeast(0)} · ${friendlyTaskStatus(task.status)}",
                            style = MaterialTheme.typography.labelMedium.tabularDigits(),
                            color = CloverTheme.colors.textTertiary,
                        )
                    }
                }
            }
            itemsIndexed(
                items = steps,
                key = { index, step -> "${step.id}-$index" },
            ) { index, step ->
                val colors = CloverTheme.colors
                val isToolStep = step.role != "compact" && step.role != "reasoning" && !step.isIntermediate
                val nodeColor = when {
                    step.role == "compact" -> colors.info
                    step.role == "reasoning" || step.isIntermediate -> colors.accent
                    step.toolSuccess == false -> colors.danger
                    !step.toolDone -> colors.accent
                    else -> colors.leaf
                }
                ThinkingTimelineRow(
                    statusColor = nodeColor,
                    dotOffsetDp = if (isToolStep) 22.dp else 12.dp,
                    showTopSpine = index > 0,
                    showBottomSpine = index < steps.lastIndex,
                ) {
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
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingTimelineRow(
    statusColor: Color,
    dotOffsetDp: androidx.compose.ui.unit.Dp,
    showTopSpine: Boolean,
    showBottomSpine: Boolean,
    content: @Composable () -> Unit,
) {
    val spineColor = CloverTheme.colors.border
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val spineX = 7.dp.toPx()
                val dotY = dotOffsetDp.toPx().coerceAtMost(size.height / 2f)
                val dotRadius = 4.dp.toPx()
                val gap = 3.dp.toPx()
                val strokePx = 1.5.dp.toPx()
                if (showTopSpine && dotY - dotRadius - gap > 0f) {
                    drawLine(
                        color = spineColor,
                        start = Offset(spineX, 0f),
                        end = Offset(spineX, dotY - dotRadius - gap),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
                if (showBottomSpine && dotY + dotRadius + gap < size.height) {
                    drawLine(
                        color = spineColor,
                        start = Offset(spineX, dotY + dotRadius + gap),
                        end = Offset(spineX, size.height),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = statusColor,
                    radius = dotRadius,
                    center = Offset(spineX, dotY),
                )
            }
            .padding(start = 22.dp),
    ) {
        content()
    }
}

@Composable
private fun CompactProgressRow(label: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        LinearProgressIndicator(
            progress = { if (label.startsWith("正在压缩")) 0.45f else 1f },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
            color = CloverTheme.colors.accent,
            trackColor = CloverTheme.colors.border,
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
    val displayContent = remember(bubble.content, bubble.reasoningHasContent) {
        if (!bubble.reasoningHasContent) {
            activityStatusLine(bubble.content) ?: bubble.content
        } else {
            when (bubble.content.trim()) {
                "Preparing response",
                "Thinking through the request",
                "Working on your request",
                "Reviewing tool results",
                "Analyzing the request",
                -> activityStatusLine(bubble.content) ?: bubble.content
                else -> bubble.content
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        bubble.reasoningRound?.takeIf { it > 1 }?.let { round ->
            Text("第 $round 轮", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
        }
        MarkdownText(markdown = displayContent, imageHeaders = imageHeaders, imageBaseUrl = imageBaseUrl)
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
) {
    var expanded by remember(bubble.id) { mutableStateOf(false) }
    var menuExpanded by remember(bubble.id) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tool-part-chevron",
    )
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .combinedClickable(
                        onClick = { expanded = !expanded },
                        onLongClick = { menuExpanded = true },
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!bubble.toolDone && bubble.toolSuccess != false) {
                    CloverBreathingMark(
                        size = 12.dp,
                        animate = true,
                        monochromeTint = CloverTheme.colors.accent,
                    )
                    Spacer(Modifier.width(9.dp))
                }
                Text(
                    bubble.toolName ?: "工具调用",
                    style = MaterialTheme.typography.bodySmall,
                    color = CloverTheme.colors.textSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        !bubble.toolDone -> "运行中"
                        bubble.toolSuccess == false -> "失败"
                        else -> "完成"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bubble.toolSuccess == false) CloverTheme.colors.danger else CloverTheme.colors.textTertiary,
                )
                Icon(
                    Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起工具详情" else "展开工具详情",
                    tint = CloverTheme.colors.textTertiary,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
            MessageActionMenu(
                expanded = menuExpanded,
                onDismiss = { menuExpanded = false },
                onQuote = { onQuote(bubble) },
                onCopy = { onCopy(bubble) },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp)) {
                bubble.toolArgs?.takeIf { it.isNotBlank() }?.let {
                    Text("输入", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
                    MonoBlock(it)
                }
                bubble.toolOutput?.takeIf { it.isNotBlank() }?.let {
                    Text(if (bubble.toolSuccess == false) "错误" else "结果", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
                    MarkdownText(
                        markdown = it,
                        color = CloverTheme.colors.textSecondary,
                        imageHeaders = imageHeaders,
                        imageBaseUrl = imageBaseUrl,
                    )
                    if (bubble.contentTruncated) {
                        FullTextButton(bubble, expanding, onExpand)
                    }
                }
                bubble.attachments.forEach { media ->
                    ChatMediaPreview(
                        media, imageHeaders, imageBaseUrl, onDownload, downloadFor(media),
                        onCancelDownload = onCancelDownload,
                        onOpenFile = onOpenFile,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoBlock(text: String) {
    val shape = RoundedCornerShape(CloverRadii.Nested)
    SelectionContainer {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(shape)
                .background(CloverTheme.colors.surfaceAlt)
                .border(1.dp, CloverTheme.colors.border, shape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = CloverTheme.colors.text,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ComposerBar(
    state: AppUiState,
    vm: AppViewModel,
    onChange: (String) -> Unit,
    onDraftChanged: () -> Unit = {},
    onSend: () -> Unit,
    showAttachmentOptions: Boolean,
    onToggleAttachment: () -> Unit,
    onCameraCapture: () -> Unit,
    onVoiceCapture: () -> Unit,
    onHoldVoicePermission: () -> Unit = onVoiceCapture,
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
    val context = LocalContext.current
    val haptics = rememberCloverHaptics()
    var showContextSheet by rememberSaveable { mutableStateOf(false) }
    var outboundMenuItem by remember { mutableStateOf<OutboundQueueItem?>(null) }
    LaunchedEffect(state.composer, state.pendingQuote, state.pendingMedia) {
        kotlinx.coroutines.delay(400)
        onDraftChanged()
    }
    val chatWorking = state.isResponding || state.bubbles.any { it.streaming }
    val activityLabel = composerActivityLabel(
        agentWorking = state.isResponding,
        commandExecuting = state.commandExecuting,
        streaming = state.bubbles.any { it.streaming },
    )
    val activityWorking = activityLabel != ComposerActivityLabel.Hidden
    val hasInput = state.composer.isNotBlank() || state.pendingMedia.isNotEmpty() || state.pendingQuote != null
    val isStopCommand = state.composer.trim().equals("/stop", ignoreCase = true)
    val shownActivity = activityStatusLine(state.activityLine)
    val slashQuery = extractSlashCommandQuery(state.composer)
    val luckySupported = showsLuckyComposer(state.settings.connectionMode, state.socketState)
    val availableCommands = remember(state.commands, state.settings.connectionMode, luckySupported) {
        availableComposerCommands(state.commands, state.settings.connectionMode, luckySupported)
    }
    val filteredCommands = remember(availableCommands, slashQuery) {
        slashQuery?.let { filterSlashCommands(availableCommands, it) }.orEmpty()
    }
    var composerFieldValue by remember {
        mutableStateOf(TextFieldValue(state.composer, TextRange(state.composer.length)))
    }
    LaunchedEffect(state.composer) {
        if (composerFieldValue.text != state.composer) {
            composerFieldValue = TextFieldValue(
                text = state.composer,
                selection = TextRange(state.composer.length),
            )
        }
    }
    fun selectSlashCommand(cmd: com.luckyagent.android.data.api.RuntimeCommand) {
        val next = selectSlashCommandText(cmd)
        composerFieldValue = TextFieldValue(
            text = next,
            selection = TextRange(next.length),
        )
        onChange(next)
    }
    var slashDismissed by remember(state.composer) { mutableStateOf(false) }
    val showSlashPopup = slashQuery != null &&
        !isRecordingVoice &&
        !slashDismissed &&
        (filteredCommands.isNotEmpty() || state.commandsLoading || state.commandsError != null)
    var selectedSlashIndex by remember(slashQuery, filteredCommands) { mutableIntStateOf(0) }
    LaunchedEffect(slashQuery, state.settings.connectionMode, state.commandsLoaded) {
        if (slashQuery != null && state.settings.connectionMode != "standalone" && !state.commandsLoaded) {
            vm.loadCommands()
        }
    }
    LaunchedEffect(showContextSheet) {
        if (showContextSheet) vm.refreshContextInspect()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.ime)
                    .only(WindowInsetsSides.Bottom)
                    .union(LocalContentHorizontalInsets.current),
            )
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
                color = if (activityStatusFailed(state.activityLine, shownActivity)) CloverTheme.colors.danger else CloverTheme.colors.textTertiary,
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
                        color = CloverTheme.colors.textTertiary,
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
                    notice.isError -> Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = CloverTheme.colors.danger, modifier = Modifier.size(15.dp))
                    notice.isComplete -> Icon(Icons.Outlined.Check, contentDescription = null, tint = CloverTheme.colors.success, modifier = Modifier.size(15.dp))
                    else -> CloverBreathingMark(
                        size = 14.dp,
                        animate = true,
                        monochromeTint = CloverTheme.colors.accent,
                    )
                }
                Text(
                    notice.text,
                    color = when {
                        notice.isError -> CloverTheme.colors.danger
                        notice.isComplete -> CloverTheme.colors.accent
                        else -> CloverTheme.colors.textTertiary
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
                Spacer(Modifier.height(6.dp))
            }
        }
        if (!isRecordingVoice && !expandError.isNullOrBlank()) {
            Text(
                text = expandError,
                color = CloverTheme.colors.danger,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        } else if (!isRecordingVoice && !captureHint.isNullOrBlank()) {
            Text(
                text = captureHint,
                color = CloverTheme.colors.danger,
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
                Text(
                    "附件 ${state.pendingMedia.size}",
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = CloverTheme.colors.textTertiary,
                )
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
                    color = if (failed > 0) CloverTheme.colors.danger else CloverTheme.colors.textTertiary,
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
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = CloverTheme.colors.textTertiary,
                )
                TextButton(onClick = vm::compactStandalone) { Text("压缩") }
            }
            state.standaloneNotice?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textSecondary, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        if (activityWorking) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                CloverBreathingMark(size = 16.dp, animate = true)
                Text(
                    if (activityLabel == ComposerActivityLabel.Executing) "执行中" else "生成中",
                    style = MaterialTheme.typography.labelSmall,
                    color = CloverTheme.colors.textTertiary,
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
        AnimatedVisibility(
            visible = showSlashPopup,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            SlashCommandPopup(
                commands = filteredCommands,
                selectedIndex = selectedSlashIndex.coerceIn(0, (filteredCommands.size - 1).coerceAtLeast(0)),
                onSelect = ::selectSlashCommand,
                loading = state.commandsLoading,
                error = state.commandsError,
                onRetry = { vm.loadCommands(force = true) },
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        val voiceMode = resolveVoiceCapsuleMode(holdPhase, voiceLocked, voicePaused)
        val pillColor = when {
            isRecordingVoice && voiceMode == VoiceCapsuleMode.CancelArmed -> CloverTheme.colors.dangerSoft
            isRecordingVoice -> CloverTheme.colors.surfaceElevated
            else -> CloverTheme.colors.surface.copy(alpha = state.settings.composerOpacity.coerceIn(0, 100) / 100f)
        }
        val pillBorder = when {
            isRecordingVoice && voiceMode == VoiceCapsuleMode.CancelArmed -> BorderStroke(1.dp, CloverTheme.colors.danger)
            isRecordingVoice -> BorderStroke(1.dp, CloverTheme.colors.accent.copy(alpha = 0.55f))
            else -> BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .4f))
        }
        val showStop = shouldShowComposerStopButton(
            isResponding = chatWorking,
            inputText = state.composer,
            hasPendingMedia = state.pendingMedia.isNotEmpty() || state.pendingQuote != null,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = pillColor,
            shape = RoundedCornerShape(CloverRadii.ComposerPill),
            border = pillBorder,
            shadowElevation = 0.dp,
        ) {
            Row(
                Modifier
                    .padding(start = 2.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = isRecordingVoice,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(120))
                    },
                    label = "composer-capsule-left-center",
                ) { recording ->
                    if (recording) {
                        VoiceRecorderCapsuleLeftCenter(
                            mode = voiceMode,
                            voiceLocked = voiceLocked,
                            voicePaused = voicePaused,
                            recordingElapsedSec = recordingElapsedSec,
                            voiceLevel = voiceLevel,
                            onCancelVoice = onCancelVoice,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onToggleAttachment,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    if (showAttachmentOptions) Icons.Outlined.Close else Icons.Outlined.Add,
                                    contentDescription = if (showAttachmentOptions) "关闭附件选项" else "添加附件",
                                    tint = CloverTheme.colors.textSecondary,
                                )
                            }
                            BasicTextField(
                                value = composerFieldValue,
                                onValueChange = { next ->
                                    composerFieldValue = next
                                    if (next.text != state.composer) {
                                        onChange(next.text)
                                    }
                                },
                                cursorBrush = SolidColor(CloverTheme.colors.accent),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp, max = 140.dp)
                                    .padding(horizontal = 2.dp, vertical = 12.dp)
                                    .onPreviewKeyEvent { event ->
                                        if (!showSlashPopup || event.type != KeyEventType.KeyDown) {
                                            return@onPreviewKeyEvent false
                                        }
                                        when (event.key) {
                                            Key.DirectionDown -> {
                                                if (filteredCommands.isEmpty()) return@onPreviewKeyEvent false
                                                selectedSlashIndex = nextSlashSelectionIndex(selectedSlashIndex, 1, filteredCommands.size) ?: 0
                                                true
                                            }
                                            Key.DirectionUp -> {
                                                if (filteredCommands.isEmpty()) return@onPreviewKeyEvent false
                                                selectedSlashIndex = nextSlashSelectionIndex(selectedSlashIndex, -1, filteredCommands.size) ?: 0
                                                true
                                            }
                                            Key.Escape -> {
                                                slashDismissed = true
                                                true
                                            }
                                            Key.Tab, Key.Enter, Key.NumPadEnter -> {
                                                val chosen = filteredCommands.getOrNull(selectedSlashIndex) ?: return@onPreviewKeyEvent false
                                                haptics.tick()
                                                selectSlashCommand(chosen)
                                                true
                                            }
                                            else -> false
                                        }
                                    },
                                decorationBox = { inner ->
                                    if (state.composer.isEmpty()) {
                                        Text(
                                            when {
                                                state.luckyActive -> "继续添加，提交时一起发给电脑"
                                                state.settings.connectionMode == "standalone" -> "直接问模型，/search 搜索"
                                                else -> "问 LuckyAgent"
                                            },
                                            color = CloverTheme.colors.textTertiary,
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
                        }
                    }
                }
                if (!voiceLocked) {
                    key("hold-talk-gesture-anchor") {
                        HoldTalkButton(
                            recording = isRecordingVoice,
                            locked = voiceLocked,
                            cancelArmed = holdPhase == HoldTalkPhase.CancelArmed,
                            lockProgress = lockProgress,
                            micGranted = micGranted,
                            onGesture = onHoldTalk,
                            onRelease = onHoldRelease,
                            onNeedPermission = onHoldVoicePermission,
                        )
                    }
                }
                if (!isRecordingVoice) {
                    // Same source of truth as the label above; recomputing the condition
                    // here is how the text and the spinner drift apart.
                    if (activityLabel == ComposerActivityLabel.Executing) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(CloverTheme.colors.surfaceAlt),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        AnimatedContent(
                            targetState = showStop,
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = tween(150))) togetherWith
                                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.88f, animationSpec = tween(120)))
                            },
                            label = "composer-send-stop",
                        ) { stopVisible ->
                            if (stopVisible) {
                                val stopInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .cloverPressScale(interactionSource = stopInteraction)
                                        .clip(CircleShape)
                                        .background(CloverTheme.colors.danger)
                                        .clickable(
                                            interactionSource = stopInteraction,
                                            indication = null,
                                        ) {
                                            haptics.reject()
                                            vm.stopResponse()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Stop,
                                        contentDescription = "停止生成",
                                        tint = CloverTheme.colors.onDanger,
                                    )
                                }
                            } else {
                                SendButton(
                                    enabled = hasInput || chatWorking && isStopCommand,
                                    contentDescription = if (isStopCommand) "发送 /stop" else "发送",
                                    onClick = {
                                        haptics.confirm()
                                        onSend()
                                    },
                                    onLongClick = {},
                                )
                            }
                        }
                    }
                } else if (!voiceLocked) {
                    // Preserve the trailing 44.dp slot so HoldTalkButton never shifts horizontally mid-drag.
                    Spacer(Modifier.size(44.dp))
                } else if (voiceLocked) {
                    IconButton(
                        onClick = onPauseVoice,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = if (voicePaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            contentDescription = if (voicePaused) "继续录音" else "暂停录音",
                            tint = CloverTheme.colors.textSecondary,
                        )
                    }
                    val voiceSendInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .cloverPressScale(interactionSource = voiceSendInteraction)
                            .clip(CircleShape)
                            .background(CloverTheme.colors.accent)
                            .clickable(
                                interactionSource = voiceSendInteraction,
                                indication = null,
                                onClick = onStopVoice,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = voiceCaptureButtonContentDescription(isRecordingVoice = true, voiceLocked = true),
                            tint = CloverTheme.colors.onAccent,
                        )
                    }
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
                    }) { Text("移除状态", color = CloverTheme.colors.danger) }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canRestore) {
                        TextButton(onClick = {
                            outboundMenuItem = null
                            onRemoveOutbound(item.id)
                        }) { Text("删除", color = CloverTheme.colors.danger) }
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
private fun VoiceRecorderCapsuleLeftCenter(
    mode: VoiceCapsuleMode,
    voiceLocked: Boolean,
    voicePaused: Boolean,
    recordingElapsedSec: Int,
    voiceLevel: () -> Float,
    onCancelVoice: () -> Unit,
) {
    val colors = CloverTheme.colors
    val cancelArmed = mode == VoiceCapsuleMode.CancelArmed
    val primaryTint = if (cancelArmed) colors.danger else colors.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (voiceLocked) 0.dp else 10.dp, end = 4.dp)
            .semantics {
                stateDescription = if (voicePaused) "录音已暂停" else "正在录音"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (voiceLocked) 4.dp else 6.dp),
    ) {
        if (voiceLocked) {
            IconButton(
                onClick = onCancelVoice,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "取消录音",
                    tint = colors.danger,
                )
            }
        }
        CloverBreathingMark(
            size = 14.dp,
            animate = !voicePaused,
            monochromeTint = colors.danger,
        )
        Text(
            text = formatElapsed(recordingElapsedSec),
            color = if (cancelArmed) colors.danger else colors.text,
            style = MaterialTheme.typography.bodyMedium.tabularDigits(),
            maxLines = 1,
            softWrap = false,
        )
        VoiceWaveform(
            paused = voicePaused,
            level = voiceLevel,
            tint = primaryTint,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 32.dp),
        )
        if (!voiceLocked) {
            Text(
                text = when (mode) {
                    VoiceCapsuleMode.CancelArmed -> "松手取消"
                    VoiceCapsuleMode.Locking -> "上滑锁定"
                    else -> "左滑取消"
                },
                modifier = Modifier.weight(0.9f, fill = false),
                color = if (cancelArmed) colors.danger else colors.textTertiary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HoldTalkButton(
    recording: Boolean,
    locked: Boolean,
    cancelArmed: Boolean,
    lockProgress: Float,
    micGranted: Boolean,
    onGesture: (HoldTalkPhase, Float, Boolean) -> Unit,
    onRelease: (HoldTalkPhase, Boolean) -> Unit,
    onNeedPermission: () -> Unit,
) {
    val viewConfiguration = LocalViewConfiguration.current
    Box(
        Modifier
            .size(44.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "按住说话，上滑锁定，左滑取消"
            }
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
        val colors = CloverTheme.colors
        val progress = if (recording && !locked) lockProgress.coerceIn(0f, 1f) else 0f
        if (recording && !locked) {
            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                drawArc(
                    color = colors.border.copy(alpha = 0.45f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
                if (progress > 0f) {
                    drawArc(
                        color = if (cancelArmed) colors.danger else colors.accent,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }
        Icon(
            if (recording && !locked && progress >= 0.75f) Icons.Outlined.Lock else Icons.Outlined.Mic,
            contentDescription = null,
            tint = when {
                cancelArmed -> colors.danger
                recording -> colors.accent
                else -> colors.textSecondary
            },
            modifier = Modifier.graphicsLayer {
                translationY = if (recording && !locked) -progress * 8.dp.toPx() else 0f
                val s = if (recording && !locked) 1f + progress * 0.12f else 1f
                scaleX = s
                scaleY = s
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
            .semantics { if (!enabled) disabled() }
            .then(
                if (enabled) {
                    Modifier.combinedClickable(
                        enabled = true,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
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
    val label = outboundStatusLabel(item.status).ifBlank {
        when (item.status) {
            OutboundQueueStatus.Queued -> "排队中"
            OutboundQueueStatus.Sending -> "发送中"
            OutboundQueueStatus.Accepted -> "已接收"
            OutboundQueueStatus.ServerQueued -> "等待中"
            OutboundQueueStatus.Running -> "处理中"
            OutboundQueueStatus.Failed -> "未送达"
        }
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (item.status == OutboundQueueStatus.Failed) CloverTheme.colors.surfaceAlt else CloverTheme.colors.surface,
        border = BorderStroke(1.dp, (if (item.status == OutboundQueueStatus.Failed) CloverTheme.colors.danger else CloverTheme.colors.border).copy(alpha = .4f)),
        modifier = if (onLongPress != null) Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress) else Modifier,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = if (item.status == OutboundQueueStatus.Failed) CloverTheme.colors.danger else CloverTheme.colors.textTertiary)
            Text(
                item.preview,
                style = MaterialTheme.typography.labelSmall,
                color = CloverTheme.colors.textSecondary,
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

private fun contextBucketColors(isDark: Boolean): List<Color> = if (isDark) {
    listOf(
        Color(0xFF7DCA83),
        Color(0xFF75B8E6),
        Color(0xFFE8AE63),
        Color(0xFFB39DDB),
        Color(0xFFED7D7B),
        Color(0xFF9FCE53),
    )
} else {
    listOf(
        Color(0xFF356F42),
        Color(0xFF3D6B8C),
        Color(0xFF8A6A2F),
        Color(0xFF6E5A8A),
        Color(0xFF8C4E3A),
        Color(0xFF4E7A55),
    )
}

@Composable
private fun ContextUsageButton(
    state: AppUiState,
    onClick: () -> Unit,
) {
    val usage = state.contextInspect?.usage
    val ratio = ((usage?.ratio ?: 0.0).toFloat()).coerceIn(0f, 1.5f)
    val tint = when {
        state.contextInspectError != null -> CloverTheme.colors.danger
        ratio >= 0.9f -> CloverTheme.colors.danger
        ratio >= 0.75f -> CloverTheme.colors.warning
        else -> CloverTheme.colors.accent
    }
    val label = when {
        usage == null -> "—"
        else -> TokenFormat.compact(usage.totalTokens)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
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
                    color = CloverTheme.colors.accent,
                )
            } else {
                ContextUsageRing(ratio = ratio.coerceAtMost(1f), color = tint)
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.tabularDigits(),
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
    val inspect = state.contextInspect
    val usage = inspect?.usage
    var expandedSectionIndex by remember(inspect?.sections) { mutableStateOf<Int?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CloverTheme.colors.bg,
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
                    Text("本地估算，不是供应商账单", style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textTertiary)
                }
                IconButton(onClick = onRetry, enabled = !state.contextInspectLoading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新上下文", tint = CloverTheme.colors.textSecondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = CloverTheme.colors.textSecondary)
                }
            }
            if (state.contextInspectLoading) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = CloverTheme.colors.accent,
                )
            }
            state.contextInspectError?.let { error ->
                Text(error, color = CloverTheme.colors.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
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
                    style = MaterialTheme.typography.titleMedium.tabularDigits(),
                    color = CloverTheme.colors.text,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    "剩余 ${TokenFormat.full(usage.headroomTokens)} · ${usage.messageCount} 条消息",
                    style = MaterialTheme.typography.bodySmall.tabularDigits(),
                    color = CloverTheme.colors.textTertiary,
                )
                Spacer(Modifier.height(12.dp))
                val bucketColors = contextBucketColors(CloverTheme.isDark)
                ContextBucketOrder.forEachIndexed { index, (key, label) ->
                    ContextBucketRow(
                        label = label,
                        bucket = usage.buckets[key] ?: ContextBucketUsage(),
                        color = bucketColors[index],
                        total = usage.totalTokens.coerceAtLeast(1),
                    )
                }
            }
            inspect?.sections?.takeIf { it.isNotEmpty() }?.let { sections ->
                Spacer(Modifier.height(16.dp))
                Text("组成", style = MaterialTheme.typography.titleSmall, color = CloverTheme.colors.text)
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
    val rows = buildList {
        response.strategy?.takeIf { it.isNotBlank() }?.let { add("策略" to contextStrategyLabel(it)) }
        response.slidingWindowSize?.let { add("滑动窗口" to it.toString()) }
        response.maxConversationTurns?.let { add("最大回合" to it.toString()) }
        response.memoryBudget?.let { add("记忆预算" to TokenFormat.full(it)) }
        response.summarizeThreshold?.let { add("压缩阈值" to "${(it * 100).toInt()}%") }
    }
    if (rows.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    Text("窗口配置", style = MaterialTheme.typography.titleSmall, color = CloverTheme.colors.text)
    Spacer(Modifier.height(4.dp))
    rows.forEach { (label, value) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textTertiary)
            Text(value, style = MaterialTheme.typography.bodySmall.tabularDigits(), color = CloverTheme.colors.text)
        }
    }
}

@Composable
private fun ContextCompactTrace(trace: CompactTraceRecord) {
    Spacer(Modifier.height(14.dp))
    Text("上次压缩", style = MaterialTheme.typography.titleSmall, color = CloverTheme.colors.text)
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
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textTertiary)
            Text(value, style = MaterialTheme.typography.bodySmall.tabularDigits(), color = CloverTheme.colors.text)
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
    val fraction = (bucket.tokens.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = CloverTheme.colors.text)
            Text(
                "${TokenFormat.full(bucket.tokens)} · ${bucket.messages}",
                style = MaterialTheme.typography.labelSmall.tabularDigits(),
                color = CloverTheme.colors.textTertiary,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(CloverTheme.colors.border),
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
                color = CloverTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                TokenFormat.compact(section.tokens),
                style = MaterialTheme.typography.labelSmall.tabularDigits(),
                color = CloverTheme.colors.textTertiary,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起段落" else "展开段落",
                tint = CloverTheme.colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showCompactionRetention) {
            Text(
                "压缩后保留",
                style = MaterialTheme.typography.labelSmall,
                color = CloverTheme.colors.accent,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        val body = if (expanded) section.content.ifBlank { section.preview } else section.preview
        if (body.isNotBlank()) {
            Text(
                body,
                style = MaterialTheme.typography.labelSmall,
                color = CloverTheme.colors.textTertiary,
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
    val needsSetup = state.settings.apiBase.isBlank()
    val connecting = state.socketState == SocketState.Connecting ||
        state.socketState == SocketState.Reconnecting
    val failed = state.socketState == SocketState.Error
    Row(
        modifier = Modifier
            .widthIn(max = 210.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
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
                color = CloverTheme.colors.warning,
            )
            failed -> Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = CloverTheme.colors.danger,
                modifier = Modifier.size(17.dp),
            )
            else -> Icon(
                Icons.Outlined.Refresh,
                contentDescription = null,
                tint = CloverTheme.colors.accent,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                if (needsSetup) "设置电脑" else "连接电脑",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = CloverTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                socketStateLabel(state.socketState),
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) CloverTheme.colors.danger else CloverTheme.colors.textTertiary,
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
                color = CloverTheme.colors.accent,
            )
        }
        Text(
            label,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = CloverTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = CloverTheme.colors.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ModelSwitchSheet(
    state: AppUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onRetryEffort: () -> Unit,
    onSetEffort: (String) -> Unit,
    onSelect: (ModelRef) -> Unit,
) {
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
        effort != null && !effortSupported -> "不支持"
        effort?.effort.isNullOrBlank() || effort?.effort.equals("auto", ignoreCase = true) -> "自动"
        else -> localizedEffortLabel(effort?.effort.orEmpty())
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CloverTheme.colors.bg,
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
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = CloverTheme.colors.textSecondary)
                }
            }
            if (state.modelsLoading) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    color = CloverTheme.colors.accent,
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
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = CloverTheme.colors.danger, modifier = Modifier.size(18.dp))
                    Text(
                        error,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = CloverTheme.colors.danger,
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
                    color = CloverTheme.colors.textTertiary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            chatSections.forEach { (kind, models) ->
                val active = state.activeModels[kind] ?: models.firstOrNull { it.current }
                Text(
                    modelKindLabel(kind),
                    style = MaterialTheme.typography.labelLarge,
                    color = CloverTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CloverRadii.Card),
                    color = CloverTheme.colors.surface.copy(alpha = .72f),
                    border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .7f)),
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
                        color = CloverTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CloverRadii.Card),
                        color = CloverTheme.colors.surface.copy(alpha = .72f),
                        border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .7f)),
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
            if (state.modelsLoaded && !state.modelsLoading && state.models.isNotEmpty() && chatSections.isEmpty() && functionSections.isEmpty() && state.modelsError == null) {
                Text(
                    "暂无可用模型",
                    style = MaterialTheme.typography.bodySmall,
                    color = CloverTheme.colors.textTertiary,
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
                    color = CloverTheme.colors.accent,
                )
            }
            state.modelEffortError?.let { error ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = CloverTheme.colors.danger, modifier = Modifier.size(16.dp))
                    Text(error, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.danger, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = onRetryEffort) { Text("重试") }
                }
            }
            if (showEffortOptions && effortSupported && effortOptions.isNotEmpty()) {
                Surface(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = CloverTheme.colors.surface.copy(alpha = .72f),
                    border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .7f)),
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
                                    Text(localizedEffortLabel(option), style = MaterialTheme.typography.bodyMedium, color = CloverTheme.colors.text)
                                    if (selected) Text("当前选择", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.accent)
                                }
                                if (selected) Icon(Icons.Outlined.Check, contentDescription = null, tint = CloverTheme.colors.accent, modifier = Modifier.size(18.dp))
                                if (state.modelEffortSaving && selected) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = CloverTheme.colors.accent)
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
                .clip(RoundedCornerShape(10.dp))
                .background(CloverTheme.colors.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (model.provider ?: model.id).trim().firstOrNull()?.uppercase() ?: "M",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CloverTheme.colors.textSecondary,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                model.displayName?.takeIf { it.isNotBlank() } ?: model.id,
                style = MaterialTheme.typography.bodyLarge,
                color = CloverTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                ModelCapabilityChip("通用")
                if (model.capabilities?.toString()?.contains("vision", ignoreCase = true) == true ||
                    model.capabilities?.toString()?.contains("image", ignoreCase = true) == true ||
                    model.capabilities?.toString()?.contains("multimodal", ignoreCase = true) == true
                ) {
                    ModelCapabilityChip("多模态")
                }
            }
        }
        when {
            switching -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CloverTheme.colors.accent)
            selected -> Icon(Icons.Outlined.Check, contentDescription = "当前模型", tint = CloverTheme.colors.text, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun ModelCapabilityChip(label: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = CloverTheme.colors.surfaceAlt,
        border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .7f)),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
    }
}

private fun localizedEffortLabel(raw: String): String = when (raw.trim().lowercase()) {
    "auto" -> "自动"
    "none", "off" -> "关闭"
    "minimal" -> "极简"
    "low" -> "低"
    "medium" -> "中"
    "high" -> "高"
    "xhigh", "max" -> "极高"
    else -> raw.trim().ifBlank { "自动" }
}

@Composable
private fun ModelPickerLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CloverTheme.colors.surface.copy(alpha = .72f),
        border = BorderStroke(1.dp, CloverTheme.colors.border.copy(alpha = .7f)),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = CloverTheme.colors.text, modifier = Modifier.size(25.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary) }
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = CloverTheme.colors.textSecondary)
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
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        when {
            switching -> CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = CloverTheme.colors.accent)
            isCurrent -> Icon(Icons.Outlined.Check, contentDescription = "当前", tint = CloverTheme.colors.accent, modifier = Modifier.size(17.dp))
            else -> Spacer(Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                model.displayName?.takeIf { it.isNotBlank() } ?: model.id,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled || isCurrent) CloverTheme.colors.text else CloverTheme.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val provider = model.provider?.takeIf { it.isNotBlank() }
            if (provider != null && provider != model.id) {
                Text(provider, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary, maxLines = 1)
            }
        }
        if (isCurrent) Text("当前", style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.accent)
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
    val haptics = rememberCloverHaptics()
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
            onCheckedChange = {
                haptics.toggle(it)
                onToggle(it)
            },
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
    Column(
        Modifier
            .width(76.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CloverTheme.colors.accent)
        } else {
            Icon(icon, contentDescription = label, tint = if (enabled) CloverTheme.colors.textSecondary else CloverTheme.colors.textTertiary, modifier = Modifier.size(20.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (enabled) CloverTheme.colors.textTertiary else CloverTheme.colors.textTertiary.copy(alpha = .45f))
    }
}

/**
 * Live input level: the newest sample enters on the right and older ones scroll left,
 * so silence stays flat and speech shows as it happens.
 */
@Composable
private fun VoiceWaveform(
    paused: Boolean,
    level: () -> Float,
    tint: Color = CloverTheme.colors.accent,
    modifier: Modifier = Modifier,
) {
    var history by remember { mutableStateOf(List(24) { 0f }) }
    var smoothed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        level() // getMaxAmplitude reports the peak since the last call; drop the pause gap.
        while (true) {
            kotlinx.coroutines.delay(70)
            val next = smoothVoiceSample(smoothed, level())
            smoothed = next
            history = pushWaveformSample(history, next, capacity = 24)
        }
    }
    Canvas(modifier = modifier.height(24.dp).clipToBounds()) {
        val count = history.size.coerceAtLeast(1)
        val barWidthPx = 2.5.dp.toPx()
        val totalGap = (size.width - barWidthPx * count).coerceAtLeast(0f)
        val gapPx = if (count > 1) totalGap / (count - 1) else 0f
        val stepPx = barWidthPx + gapPx
        val centerY = size.height / 2f
        val corner = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)
        history.forEachIndexed { index, sample ->
            val barHeightPx = voiceBarHeightDp(sample).dp.toPx().coerceAtMost(size.height)
            val left = index * stepPx
            val alpha = 0.42f + 0.58f * sample.coerceIn(0f, 1f)
            drawRoundRect(
                color = tint.copy(alpha = alpha),
                topLeft = Offset(left, centerY - barHeightPx / 2f),
                size = Size(barWidthPx, barHeightPx),
                cornerRadius = corner,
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
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    val player = rememberAttachmentPlayer(
        context = context,
        sourceUri = sourceUri,
        mimeType = descriptor.mimeType,
        headers = if (remoteUrl != null && sameMediaOrigin(remoteUrl, imageBaseUrl)) imageHeaders else emptyMap(),
        enabled = (kind == "audio" || kind == "video") && sourceUri != null && !playbackError,
    )
    DisposableEffect(player) {
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(state: Int) {
                    durationMs = player.duration.takeIf { it > 0 } ?: 0L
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
        player.prepare()
    }

    LaunchedEffect(player) {
        while (true) {
            if (player != null) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.takeIf { it > 0 } ?: durationMs
                isPlaying = player.isPlaying
            }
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
        kind == "audio" && player != null -> {
            AudioAttachmentCard(media, imageBaseUrl, player, isPlaying, positionMs, durationMs, onDownload, download)
        }
        kind == "video" && player != null -> {
            VideoAttachmentCard(media, imageBaseUrl, player, onDownload, download)
        }
        kind == "html" -> Column {
            AttachmentFileCard(media, kind, imageBaseUrl, onDownload, onCancelDownload, onOpenFile, download)
            TextButton(enabled = sourceUri != null, onClick = { showHtmlViewer = true }) { Text("预览 HTML") }
        }
        else -> AttachmentFileCard(media, kind, imageBaseUrl, onDownload, onCancelDownload, onOpenFile, download)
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
    val descriptor = media.descriptor
    // Loading and failure must not look like a black photo; failure offers a retry.
    var retryCount by remember(model) { mutableStateOf(0) }
    var loadState by remember(model, retryCount) { mutableStateOf<AsyncImagePainter.State?>(null) }
    val mediaShape = RoundedCornerShape(CloverRadii.Media)
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier.aspectRatio(1f) else Modifier.heightIn(min = 180.dp, max = 300.dp))
                .clip(mediaShape)
                .background(CloverTheme.colors.surfaceAlt)
                .cloverImageOutline(mediaShape)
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
                        tint = CloverTheme.colors.textTertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text("图片加载失败", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.labelMedium)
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
                    color = CloverTheme.colors.textTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                descriptor.fileSize?.takeIf { it > 0 }?.let {
                    Text(formatMediaSize(it), color = CloverTheme.colors.textTertiary, style = MaterialTheme.typography.labelSmall.tabularDigits())
                }
            }
            AttachmentDownloadButton(media, imageBaseUrl, onDownload, download, tint = CloverTheme.colors.textSecondary)
        }
        AttachmentDownloadStatus(download)
    }
}

@Composable
private fun AudioAttachmentCard(
    media: ChatMedia,
    imageBaseUrl: String,
    player: ExoPlayer,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val descriptor = media.descriptor
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CloverTheme.colors.surfaceAlt)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CloverTheme.colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(
                        if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "暂停音频" else "播放音频",
                        tint = CloverTheme.colors.onAccent,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    descriptor.fileName ?: "音频附件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CloverTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = CloverTheme.colors.textTertiary,
                )
            }
            AttachmentDownloadButton(media, imageBaseUrl, onDownload, download)
        }
        AttachmentDownloadStatus(download)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
            color = CloverTheme.colors.accent,
            trackColor = CloverTheme.colors.border,
        )
    }
}

@Composable
private fun VideoAttachmentCard(
    media: ChatMedia,
    imageBaseUrl: String,
    player: ExoPlayer,
    onDownload: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val descriptor = media.descriptor
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CloverTheme.colors.surfaceAlt),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 190.dp, max = 260.dp)
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { PlayerView(it) },
                update = { view ->
                    view.player = player
                    view.useController = true
                    view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                modifier = Modifier.fillMaxSize(),
            )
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
            color = CloverTheme.colors.textSecondary,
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
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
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
                    .safeDrawingPadding()
                    .padding(12.dp),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭预览", tint = Color.White)
            }
            if (onDownload != null) {
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .safeDrawingPadding()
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
        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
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
    if (download == null || download.phase == AttachmentDownloadPhase.Idle) return
    val fraction = download.percent?.let { it / 100f }
    val tint = if (download.phase == AttachmentDownloadPhase.Failed) CloverTheme.colors.danger else CloverTheme.colors.textTertiary
    val caption = when (download.phase) {
        AttachmentDownloadPhase.Failed -> download.error ?: "下载失败"
        AttachmentDownloadPhase.Done -> "已下载 · ${download.label}"
        else -> download.label
    }
    Column(modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (fraction == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
                color = CloverTheme.colors.accent,
                trackColor = CloverTheme.colors.border,
            )
        } else {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)),
                color = CloverTheme.colors.accent,
                trackColor = CloverTheme.colors.border,
            )
        }
        Text(caption, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AttachmentFileCard(
    media: ChatMedia,
    kind: String,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    onCancel: (ChatMedia) -> Unit,
    onOpen: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
) {
    val descriptor = media.descriptor
    val safeName = sanitizeFileName(descriptor.fileName)
    val shownName = middleEllipsisFileName(safeName, 36)
    val action = fileBubbleAction(download)
    var lockedTotal by remember(media.descriptor.fileUrl, media.descriptor.filePath, safeName) { mutableStateOf<Long?>(null) }
    val reportedTotal = download?.bytesTotal
    if (reportedTotal != null && reportedTotal > 0L && lockedTotal == null) {
        lockedTotal = lockDownloadTotal(lockedTotal, reportedTotal)
    }
    val subtitle = fileBubbleSubtitle(descriptor.fileSize, descriptor.mimeType, safeName, download, lockedTotal)
    val openReady = action == FileBubbleAction.Open
    val fraction = download?.percent?.let { it / 100f }
    val colors = CloverTheme.colors
    val isHtml = kind.equals("html", ignoreCase = true) || isHtmlAttachment(descriptor.mimeType, safeName)
    val visualKind = fileVisualKind(safeName, descriptor.mimeType)
    val tone = attachmentCategoryTone(visualKind, isHtml)
    val categoryTag = attachmentCategoryLabel(visualKind, isHtml)
    val (badgeFg, badgeBg) = when (tone) {
        AttachmentCategoryTone.Pdf -> colors.danger to colors.dangerSoft
        AttachmentCategoryTone.Code -> colors.info to colors.infoSoft
        AttachmentCategoryTone.Spreadsheet -> colors.success to colors.successSoft
        AttachmentCategoryTone.Archive -> colors.warning to colors.warningSoft
        AttachmentCategoryTone.Document -> colors.accent to colors.accentSoft
        AttachmentCategoryTone.Image -> colors.accent to colors.accentSoft
        AttachmentCategoryTone.Audio -> colors.info to colors.infoSoft
        AttachmentCategoryTone.Video -> colors.accent to colors.accentSoft
        AttachmentCategoryTone.Html -> colors.info to colors.infoSoft
        AttachmentCategoryTone.Generic -> colors.textSecondary to colors.surface
    }
    val categoryIcon = if (isHtml) Icons.Outlined.Code else fileVisualIcon(visualKind)
    val cardShape = RoundedCornerShape(CloverRadii.Nested)
    Column(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clip(cardShape)
            .background(colors.surfaceAlt)
            .border(1.dp, colors.border, cardShape)
            .clickable(enabled = openReady) { onOpen(media) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(CloverRadii.Chip))
                    .background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon,
                    contentDescription = categoryTag,
                    tint = badgeFg,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = shownName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = categoryTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CloverRadii.Chip))
                            .background(badgeBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.tabularDigits(),
                        color = if (action == FileBubbleAction.Retry) colors.danger else colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            FileBubbleButton(
                action = action,
                progress = if (action == FileBubbleAction.Cancel) fraction else null,
                enabled = canDownload(media, imageBaseUrl) || openReady,
                onClick = {
                    when (action) {
                        FileBubbleAction.Download, FileBubbleAction.Retry -> onDownload(media)
                        FileBubbleAction.Cancel -> onCancel(media)
                        FileBubbleAction.Open -> onOpen(media)
                    }
                },
            )
        }
    }
}

@Composable
private fun FileBubbleButton(
    action: FileBubbleAction,
    progress: Float?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = when (action) {
        FileBubbleAction.Download -> "下载"
        FileBubbleAction.Cancel -> "取消下载"
        FileBubbleAction.Open -> "打开文件"
        FileBubbleAction.Retry -> "重试下载"
    }
    Box(
        Modifier
            .size(48.dp)
            .alpha(if (enabled || action == FileBubbleAction.Cancel) 1f else 0.38f)
            .clip(CircleShape)
            .background(CloverTheme.colors.surface)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        when (action) {
            FileBubbleAction.Cancel -> {
                if (progress == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = CloverTheme.colors.accent,
                        trackColor = CloverTheme.colors.border,
                    )
                } else {
                    val trackColor = CloverTheme.colors.border
                    val accentColor = CloverTheme.colors.accent
                    Canvas(Modifier.size(28.dp)) {
                        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke,
                        )
                        val sweep = progress.coerceIn(0f, 1f) * 360f
                        if (sweep > 0f) {
                            drawArc(
                                color = accentColor,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = stroke,
                            )
                        }
                    }
                }
                Icon(Icons.Outlined.Close, contentDescription = null, tint = CloverTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
            }
            FileBubbleAction.Retry -> {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    tint = CloverTheme.colors.danger,
                    modifier = Modifier.size(20.dp),
                )
            }
            FileBubbleAction.Open -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                    contentDescription = null,
                    tint = CloverTheme.colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            FileBubbleAction.Download -> {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = CloverTheme.colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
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
    Row(
        Modifier
            .widthIn(max = 230.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (media.mimeType.startsWith("image/")) {
            val chipShape = RoundedCornerShape(CloverRadii.Chip)
            AsyncImage(
                model = Uri.parse(media.uri),
                contentDescription = media.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(chipShape)
                    .cloverImageOutline(chipShape),
            )
            Spacer(Modifier.width(7.dp))
        } else {
            Icon(
                pendingFileIcon(media.mimeType, media.fileName),
                contentDescription = null,
                tint = CloverTheme.colors.textSecondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(7.dp))
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(media.fileName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                media.error ?: if (media.descriptor == null) "上传中…" else "已就绪",
                style = MaterialTheme.typography.labelSmall,
                color = if (media.error != null) CloverTheme.colors.danger else CloverTheme.colors.textTertiary,
                maxLines = 1,
            )
        }
        when {
            media.error != null -> IconButton(onClick = onRetry, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "重试上传", tint = CloverTheme.colors.danger, modifier = Modifier.size(17.dp))
            }
            media.descriptor == null -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp, color = CloverTheme.colors.accent)
            else -> Icon(Icons.Outlined.Check, contentDescription = "上传完成", tint = CloverTheme.colors.success, modifier = Modifier.size(17.dp))
        }
        IconButton(onClick = onRemove, modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "移除附件", modifier = Modifier.size(16.dp), tint = CloverTheme.colors.textTertiary)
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
    FileVisualKind.Image -> Icons.Outlined.PhotoLibrary
    FileVisualKind.Audio -> Icons.Outlined.AudioFile
    FileVisualKind.Video -> Icons.Outlined.VideoFile
    FileVisualKind.Unknown -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private fun pendingFileIcon(mimeType: String, fileName: String) = when {
    mimeType.startsWith("audio/") -> Icons.Outlined.AudioFile
    mimeType.startsWith("video/") -> Icons.Outlined.VideoFile
    else -> fileVisualIcon(fileVisualKind(fileName, mimeType))
}

@Composable
private fun SessionWorkingBadge() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(CloverTheme.colors.accent.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(CloverTheme.colors.accent),
        )
        Text(
            "运行中",
            style = MaterialTheme.typography.labelSmall,
            color = CloverTheme.colors.accent,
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
    expandedGroups: Set<String> = emptySet(),
    onToggleGroup: (String) -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    applyHorizontalInsets: Boolean = true,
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
    val horizontalInsets = if (applyHorizontalInsets) LocalContentHorizontalInsets.current else WindowInsets(0, 0, 0, 0)
    val horizontalPadding = horizontalInsets.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val query = state.sessionQuery.trim()
    val sessions = state.sessions
    val showInitialLoading = state.sessionsLoading && sessions.isEmpty() && state.sessionsError == null
    val showEmpty = !state.sessionsLoading && state.sessionsError == null && sessions.isEmpty()

    Column(Modifier.fillMaxHeight()) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top).union(horizontalInsets))
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "会话",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            openNavigation?.let { onOpen ->
                IconButton(onClick = onOpen) {
                    Icon(Icons.Outlined.Apps, contentDescription = "这台电脑", tint = CloverTheme.colors.textSecondary)
                }
            }
            if (!trial.enabled || !drawerOpen) IconButton(onClick = onCreate) {
                Icon(Icons.Outlined.Add, contentDescription = "新建会话")
            }
            if (showClose) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭")
                }
            }
        }
        HorizontalDivider(color = CloverTheme.colors.border)
        if (trial.enabled && drawerOpen) {
            key(
                state.taskConnection,
                state.settings.sessionId,
                state.settings.wsUrl,
                state.settings.standaloneApiBase,
                state.settings.standaloneApiKey,
            ) {
                FlutterSessions(
                    state,
                    onSelect,
                    liveSessions,
                    onEdit,
                    onQueryChange,
                    onRefresh,
                    trial::fallback,
                    Modifier.weight(1f).fillMaxWidth(),
                    isCurrent,
                )
            }
            return@Column
        }
        CloverSearchField(
            query = state.sessionQuery,
            onQueryChange = onQueryChange,
            placeholder = "搜索会话",
            imeAction = ImeAction.Search,
            onSearch = onRefresh,
            inputDescription = "搜索会话",
            modifier = Modifier
                .windowInsetsPadding(horizontalInsets)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            trailingContent = {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    if (state.sessionsLoading && sessions.isNotEmpty()) {
                        CloverMark(size = 18.dp, contentDescription = StartupPhase.Sessions)
                    } else {
                        IconButton(onClick = onRefresh) {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = "刷新会话",
                                tint = CloverTheme.colors.textSecondary,
                            )
                        }
                    }
                }
            },
        )

        if (state.showingOfflineCache) {
            Text(
                "离线，显示上次内容",
                style = MaterialTheme.typography.bodySmall,
                color = CloverTheme.colors.textTertiary,
                modifier = Modifier
                    .windowInsetsPadding(horizontalInsets)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (state.sessionsError != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalInsets)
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
                    state.sessionsError ?: "没能读取会话列表",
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
                WorkspaceSkeletonList(
                    style = WorkspaceSkeletonStyle.SessionRow,
                    rows = 6,
                    contentPadding = PaddingValues(
                        start = 8.dp + horizontalPadding.calculateStartPadding(layoutDirection),
                        end = 8.dp + horizontalPadding.calculateEndPadding(layoutDirection),
                        top = 6.dp,
                        bottom = rememberBottomBarContentPadding(6.dp),
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            showEmpty -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(horizontalInsets)
                        .navigationBarsPadding()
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
                            color = CloverTheme.colors.textSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (query.isNotEmpty()) {
                                "换个词，或清空搜索。"
                            } else {
                                "新建一个会话后再开始聊天。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = CloverTheme.colors.textTertiary,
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
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 8.dp + horizontalPadding.calculateStartPadding(layoutDirection),
                        end = 8.dp + horizontalPadding.calculateEndPadding(layoutDirection),
                        top = 4.dp,
                        bottom = rememberBottomBarContentPadding(4.dp),
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (state.sessionsLoading) {
                        item(key = "sessions-loading-bar") {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                color = CloverTheme.colors.accent,
                            )
                        }
                    }
                    val groups = sessionGroups(sessions)
                    val openKeys = expandedSessionGroups(expandedGroups, groups.map { it.key })
                    groups.forEach { group ->
                        val expanded = group.key in openKeys
                        item(key = "group-${group.key}") {
                            SessionGroupHeader(
                                name = group.name,
                                count = group.sessions.size,
                                expanded = expanded,
                                onToggle = { onToggleGroup(group.key) },
                                onCreate = if (canCreateSessionInGroup(group.name)) {
                                    { onCreateInGroup(group.name) }
                                } else {
                                    null
                                },
                            )
                        }
                        if (expanded) {
                            val scrolling = listState.isScrollInProgress
                            items(group.sessions, key = { it.id }) { session ->
                                val preview = state.draftPreviews[session.id]
                                val hasDraft = session.id in state.draftSessionIds || !preview.isNullOrBlank()
                                val prepared = remember(
                                    session.id, session.title, session.recap, session.pinned,
                                    session.messageCount, session.updatedAt, session.createdAt,
                                    preview, hasDraft, state.readSessionIds, state.settings.sessionId,
                                ) {
                                    sessionDrawerRowContent(
                                        session,
                                        draftSummary = preview,
                                        unread = session.id != state.settings.sessionId &&
                                            (session.messageCount ?: 0) > 0 &&
                                            session.id !in state.readSessionIds,
                                        hasDraft = hasDraft,
                                    )
                                }
                                SessionDrawerRow(
                                    content = prepared,
                                    selected = session.id == state.settings.sessionId,
                                    working = session.id in state.workingSessionIds,
                                    scrolling = scrolling,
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
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Icon(
            if (expanded) Icons.Outlined.ExpandMore else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = if (expanded) "收起分组" else "展开分组",
            tint = CloverTheme.colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = CloverTheme.colors.accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelLarge,
            color = CloverTheme.colors.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelSmall.tabularDigits(),
            color = CloverTheme.colors.textTertiary,
        )
        }
        if (onCreate != null) {
            IconButton(
                onClick = onCreate,
                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = "在「$name」新建会话",
                    tint = CloverTheme.colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SessionDrawerRow(
    content: SessionDrawerRowContent,
    selected: Boolean,
    working: Boolean,
    scrolling: Boolean,
    nested: Boolean = false,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onProject: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    onLongPress: () -> Unit,
) {
    val sessionPinned = content.pinned
    val rowShape = RoundedCornerShape(CloverRadii.Nested)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (nested) 10.dp else 0.dp)
            .clip(rowShape)
            .background(if (selected) CloverTheme.colors.userBubble else CloverTheme.colors.surface)
            .border(
                1.dp,
                if (selected) CloverTheme.colors.accent else if (working) CloverTheme.colors.accent.copy(alpha = 0.45f) else CloverTheme.colors.border,
                rowShape,
            )
            .combinedClickable(onClick = onSelect, onLongClick = onLongPress)
            .heightIn(min = 56.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (sessionPinned) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = "已置顶",
                        tint = CloverTheme.colors.accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    content.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected || content.unread || content.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (content.hasDraft) {
                    Surface(
                        color = CloverTheme.colors.warningSoft,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "草稿",
                            color = CloverTheme.colors.warning,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (content.unread || content.unreadCount > 0) {
                    val unreadLabel = if (content.unreadCount > 0) {
                        if (content.unreadCount > 99) "99+" else content.unreadCount.toString()
                    } else {
                        "未读"
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            .clip(CircleShape)
                            .background(CloverTheme.colors.accent)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = unreadLabel,
                            color = CloverTheme.colors.onAccent,
                            style = MaterialTheme.typography.labelSmall.tabularDigits(),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (working) {
                    SessionWorkingBadge()
                }
            }
            if (content.summary.isNotEmpty()) {
                Text(content.summary, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Clip)
            }
            if (content.meta.isNotEmpty()) {
                Text(
                    content.meta,
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = CloverTheme.colors.textTertiary,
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
    Surface(
        color = CloverTheme.colors.surfaceAlt,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(LocalContentHorizontalInsets.current)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
        ) {
            Text(
                text = banner.safeTitle.ifBlank { "主动研究推荐" },
                style = MaterialTheme.typography.titleSmall,
                color = CloverTheme.colors.text,
                fontWeight = FontWeight.SemiBold,
            )
            if (banner.safeSummary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = banner.safeSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = CloverTheme.colors.textSecondary,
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

internal fun voiceCaptureButtonContentDescription(
    isRecordingVoice: Boolean,
    voiceLocked: Boolean = false,
): String = when {
    voiceLocked -> "发送语音"
    isRecordingVoice -> "停止录音"
    else -> "录音"
}
