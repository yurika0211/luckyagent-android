package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.effectiveChromeAlpha
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.TimelineRow
import kotlinx.coroutines.delay

/** Only in-memory, owned by one connection. Closing a tab never touches the session store. */
internal class ConversationTabs {
    private val order = mutableStateListOf<String>()
    private val positions = mutableMapOf<String, ScrollAnchor>()
    fun visit(id: String) {
        if (id.isNotBlank() && id !in order) order.add(id)
    }
    fun visible(main: String?, current: String): List<String> = buildList {
        main?.takeIf { it.isNotBlank() }?.let { add(it) }
        addAll(order.filterNot { it == main })
        if (current.isNotBlank() && current !in this) add(current)
    }
    fun close(id: String, main: String?, current: String, excluded: Set<String> = emptySet()): String {
        if (id == main) return current
        val available = visible(main, current).filterNot { it in excluded }
        val index = available.indexOf(id)
        if (index == -1 || available.size == 1) return current
        order.remove(id)
        if (id != current) return current
        return available.getOrNull(index - 1) ?: available[1]
    }
    fun save(id: String, anchor: ScrollAnchor) {
        if (id.isNotBlank() && anchor.messageId.isNotBlank()) positions[id] = anchor
    }
    fun anchor(id: String) = positions[id]
}

/** No host name, token or session body is serialized into the activity saved state. */
internal class TabOwner {
    private var connection = Long.MIN_VALUE
    private var mode = ""
    private var tabs = ConversationTabs()
    fun forConnection(next: Long, nextMode: String): ConversationTabs {
        if (connection != next || mode != nextMode) {
            connection = next
            mode = nextMode
            tabs = ConversationTabs()
        }
        return tabs
    }
}

internal data class TurnAnchor(val id: String, val rowKey: String, val row: Int)

/** A partial page can begin with a result. Only a user row starts a turn. */
internal fun loadedTurns(timeline: List<ChatTimelineItem>, rows: List<TimelineRow>): List<TurnAnchor> {
    val users = buildMap {
        for (item in timeline) {
            if (item !is ChatTimelineItem.Message || !item.bubble.role.equals("user", true)) continue
            val bubble = item.bubble
            val ordinal = bubble.serverOrdinal ?: bubble.historyIndex.takeIf { it >= 0 }
            val id = ordinal?.let { "server:$it" }
                ?: bubble.outboundId?.takeIf { it.isNotBlank() }?.let { "outbox:$it" }
                ?: "bubble:${bubble.id.ifBlank { item.key }}"
            put(item.key, id)
        }
    }
    val seen = HashSet<String>()
    return buildList {
        rows.forEachIndexed { index, row ->
            val id = users[row.key] ?: return@forEachIndexed
            if (seen.add(id)) add(TurnAnchor(id, row.key, index))
        }
    }
}

internal fun List<TurnAnchor>.turnAt(row: Int): Int {
    val found = binarySearchBy(row) { it.row }
    return if (found >= 0) found else (-found - 2).coerceAtLeast(0)
}

@Composable
internal fun TurnScale(
    turns: List<TurnAnchor>,
    messages: LazyListState,
    onJump: (TurnAnchor) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (turns.isEmpty()) return
    val scale = rememberLazyListState()
    val index by remember(messages, turns) { derivedStateOf { turns.turnAt(messages.firstVisibleItemIndex) } }
    var picked by remember(messages) { mutableStateOf<String?>(null) }
    var tip by remember(messages) { mutableStateOf<String?>(null) }
    val current = picked?.let { key -> turns.indexOfFirst { it.id == key }.takeIf { it >= 0 } } ?: index
    LaunchedEffect(messages) {
        messages.interactionSource.interactions.collect {
            if (it is androidx.compose.foundation.interaction.DragInteraction.Start) picked = null
        }
    }
    LaunchedEffect(tip) { if (tip != null) { delay(900); tip = null } }
    LaunchedEffect(current, turns.size) {
        if (scale.layoutInfo.visibleItemsInfo.none { it.index == current }) scale.scrollToItem(current)
    }
    fun choose(position: Int): Boolean {
        val target = turns.getOrNull(position) ?: return false
        picked = target.id
        tip = "第 ${position + 1} 轮"
        onJump(target)
        return true
    }
    Box(modifier) {
        LazyColumn(
            state = scale,
            modifier = Modifier.align(Alignment.CenterEnd).width(48.dp).fillMaxHeight()
                .semantics {
                    contentDescription = "已加载的对话轮次"
                    stateDescription = "第 ${current + 1} 轮，共 ${turns.size} 轮"
                    customActions = listOfNotNull(
                        if (current > 0) CustomAccessibilityAction("上一轮") { choose(current - 1) } else null,
                        if (current < turns.lastIndex) CustomAccessibilityAction("下一轮") { choose(current + 1) } else null,
                    )
                },
            verticalArrangement = Arrangement.Center,
        ) {
            itemsIndexed(turns, key = { _, turn -> turn.id }) { i, _ ->
                val active = i == current
                Box(
                    Modifier.size(48.dp).semantics {
                        contentDescription = "第 ${i + 1} 轮"
                        selected = active
                    }.clickable(role = Role.Button) { choose(i) }.padding(end = 14.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(Modifier.size(if (active) 16.dp else 7.dp, if (active) 2.dp else 1.dp)
                        .background(if (active) CloverTheme.colors.text else CloverTheme.colors.textTertiary.copy(alpha = .58f), RoundedCornerShape(2.dp)))
                }
            }
        }
        tip?.let {
            Text(it, Modifier.align(Alignment.TopEnd).padding(end = 48.dp)
                .background(CloverTheme.colors.surface, RoundedCornerShape(6.dp)).padding(6.dp, 3.dp),
                color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun SessionDeck(
    state: AppUiState,
    tabs: ConversationTabs,
    fixedIds: Set<String>,
    onOpen: (String) -> Unit,
    onHistory: () -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
    browserRows: @Composable () -> Unit = {},
) {
    val colors = CloverTheme.colors
    val wallpaper = LocalHasWallpaper.current
    val chromeAlpha = effectiveChromeAlpha(wallpaper, state.settings.chromeOpacity / 100f)
    val cardAlpha = effectiveCardAlpha(wallpaper, state.settings.cardOpacity / 100f)
    val main = state.mainSessionId
    val current = state.settings.sessionId
    val ids = tabs.visible(main, current).filterNot { it in fixedIds }
    val sessions = remember(state.sessions) { state.sessions.associateBy { it.id } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(colors.bg)) {
            if (wallpaper) ChatBackground(state.settings)
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
                Row(Modifier.fillMaxWidth().background(colors.surface.copy(alpha = chromeAlpha), RoundedCornerShape(14.dp))
                    .padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("会话总览", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.text)
                    if (state.settings.connectionMode != "standalone") {
                        TextButton(onClick = onCreate) { Icon(Icons.Outlined.Add, null); Text("新建") }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "返回对话") }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        TextButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.History, null)
                            Text("历史会话与项目", Modifier.padding(start = 8.dp))
                        }
                    }
                    item { browserRows() }
                    itemsIndexed(ids.chunked(2), key = { _, group -> group.first() }) { _, group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
                            for (id in group) {
                                val selected = id == current
                                val draft = state.draftPreviews[id]
                                val item = sessions[id]?.let { sessionDrawerRowContent(it, draft) }
                                val label = item?.title ?: if (id == main) "主会话" else id
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                                        .background((if (wallpaper) colors.surface else colors.surfaceAlt).copy(alpha = cardAlpha))
                                        .background(colors.text.copy(alpha = if (selected) .09f else 0f))
                                        .semantics { this.selected = selected }
                                        .clickable(role = Role.Button) { onOpen(id) }.padding(start = 10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text(label, Modifier.weight(1f), color = colors.text, fontWeight = FontWeight.Medium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (id == main) {
                                            Icon(Icons.Outlined.PushPin, "固定主会话", Modifier.padding(12.dp).size(17.dp))
                                        } else if (ids.size > 1) {
                                            IconButton(onClick = {
                                                val next = tabs.close(id, main, current, fixedIds)
                                                if (next != current) onOpen(next)
                                            }) { Icon(Icons.Outlined.Close, "关闭标签 $label", Modifier.size(18.dp)) }
                                        }
                                    }
                                    Text(
                                        when {
                                            !draft.isNullOrBlank() -> "草稿 · $draft"
                                            !item?.summary.isNullOrBlank() -> item?.summary.orEmpty()
                                            else -> item?.meta.orEmpty()
                                        },
                                        Modifier.padding(end = 10.dp).heightIn(min = 56.dp),
                                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    )
                                    if (selected) Text("当前会话", Modifier.padding(bottom = 8.dp),
                                        color = colors.text, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (group.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

internal enum class SessionTool { Models, Details }
internal val LocalSessionTools = staticCompositionLocalOf<(SessionTool) -> Unit> { {} }
