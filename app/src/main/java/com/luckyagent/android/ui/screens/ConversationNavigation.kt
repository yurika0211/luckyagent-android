package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import com.luckyagent.android.ui.FixedSessionRole
import com.luckyagent.android.ui.fixedSessionRole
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
import com.luckyagent.android.ui.components.FullWindowDialog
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
internal fun TabCountIcon(count: Int) {
    val ink = CloverTheme.colors.text
    Box(Modifier.size(22.dp).semantics { contentDescription = "已打开 $count 个会话" }) {
        Box(Modifier.align(Alignment.TopEnd).size(17.dp).border(1.dp, ink, RoundedCornerShape(5.dp)))
        Box(Modifier.align(Alignment.BottomStart).size(18.dp).background(CloverTheme.colors.surface)
            .border(1.dp, ink, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
            Text(if (count > 99) "99+" else count.toString(), color = ink,
                fontSize = if (count > 99) 8.sp else 10.sp, lineHeight = 11.sp, maxLines = 1)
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
    onNavigation: (() -> Unit)? = null,
    onProjects: (() -> Unit)? = null,
) {
    val c = CloverTheme.colors
    val wallpaper = LocalHasWallpaper.current
    val chrome = effectiveChromeAlpha(wallpaper, state.settings.chromeOpacity / 100f)
    val card = effectiveCardAlpha(wallpaper, state.settings.cardOpacity / 100f)
    val main = state.mainSessionId
    val current = state.settings.sessionId
    val ids = tabs.visible(main, current).filterNot { it in fixedIds }
    val sessions = remember(state.sessions) { state.sessions.associateBy { it.id } }
    val roles = remember(state.sessions) { state.sessions.groupBy { fixedSessionRole(it.agentRole) } }
    var group by remember(state.taskConnection) { mutableStateOf<FixedSessionRole?>(null) }
    val runtime = state.settings.connectionMode != "standalone"
    val destination = LocalSessionTools.current
    val pages = listOf(null to "会话", FixedSessionRole.Delegated to "委托", FixedSessionRole.Worker to "后台")
    FullWindowDialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxSize().background(c.surfaceAlt)) {
            if (wallpaper) ChatBackground(state.settings)
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxWidth().background(c.surface.copy(alpha = chrome))) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onNavigation != null) IconButton(onClick = onNavigation) {
                            Icon(Icons.Outlined.Menu, "打开导航", tint = c.text)
                        }
                        Text("会话", Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.titleMedium, color = c.text)
                        if (runtime) {
                            Row(Modifier.clip(RoundedCornerShape(10.dp)).background(c.text)
                                .clickable(role = Role.Button, onClick = onCreate).heightIn(min = 44.dp)
                                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), c.surface)
                                Text("新建", Modifier.padding(start = 4.dp), color = c.surface, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "返回对话", tint = c.text) }
                    }
                    if (runtime) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp)).background(c.surfaceAlt.copy(alpha = chrome)).padding(3.dp)) {
                        for ((key, label) in pages) {
                            val count = if (key == null) ids.size else roles[key].orEmpty().size
                            val active = key == group
                            Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .then(if (active) Modifier.background(c.text.copy(alpha = .07f)) else Modifier)
                                .semantics { selected = active }.clickable(role = Role.Tab) { group = key }
                                .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center) {
                                if (active) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), c.text)
                                Text("$label $count", style = MaterialTheme.typography.labelLarge, color = c.text)
                            }
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f), state = key(group) { rememberLazyListState() },
                    contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (group == null) {
                        if (runtime) item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                DeckEntry("历史会话", Icons.Outlined.History, card, onHistory)
                                DeckEntry("项目", Icons.Outlined.Folder, card, onProjects ?: {
                                    onDismiss()
                                    destination(SessionTool.Projects())
                                })
                            }
                        }
                        item { browserRows() }
                        itemsIndexed(ids.chunked(2), key = { _, pair -> pair.first() }) { _, pair ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (id in pair) {
                                    val item = sessions[id]?.let { sessionDrawerRowContent(it) }
                                    val label = item?.title ?: if (id == main) "主会话" else id
                                    val active = current == id
                                    val draft = if (active) state.composer.takeIf { it.isNotBlank() } ?: state.draftPreviews[id] else state.draftPreviews[id]
                                    val preview = if (active) state.bubbles.lastOrNull {
                                        it.role == "assistant" && !it.isIntermediate && it.content.isNotBlank()
                                    }?.content?.take(120) else null
                                    val question = if (active) state.bubbles.lastOrNull { it.role == "user" }?.content?.take(60) else null
                                    Column(
                                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(15.dp))
                                            .background(c.surface.copy(alpha = card))
                                            .background(c.text.copy(alpha = if (active) .10f else 0f))
                                            .semantics { selected = active }
                                            .clickable(role = Role.Button) { onOpen(id) }.padding(6.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 44.dp)) {
                                            if (active) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), c.text)
                                            Text(label, Modifier.weight(1f).padding(start = 4.dp), color = c.text,
                                                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            if (id == main) {
                                                Icon(Icons.Outlined.PushPin, "固定主会话", Modifier.padding(10.dp).size(16.dp), c.text)
                                            } else if (ids.size > 1) {
                                                IconButton(onClick = {
                                                    val next = tabs.close(id, main, current, fixedIds)
                                                    if (next != current) onOpen(next)
                                                }, modifier = Modifier.size(44.dp)) {
                                                    Icon(Icons.Outlined.Close, "关闭标签 $label", Modifier.size(17.dp), c.text)
                                                }
                                            }
                                        }
                                        Column(Modifier.fillMaxWidth().heightIn(min = 112.dp)
                                            .background(c.surfaceAlt.copy(alpha = card), RoundedCornerShape(10.dp)).padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (!question.isNullOrBlank()) Text(question,
                                                Modifier.align(Alignment.End).background(c.userBubble, RoundedCornerShape(10.dp)).padding(5.dp),
                                                style = MaterialTheme.typography.labelSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(preview ?: item?.summary?.takeIf { it.isNotBlank() } ?: item?.meta.orEmpty(),
                                                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                                            if (!draft.isNullOrBlank()) Text("草稿 · $draft", color = c.text,
                                                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        val records = roles[group].orEmpty()
                        if (records.isEmpty()) item { Text(if (state.sessionsLoading) "读取中" else "暂无会话",
                            Modifier.padding(16.dp), color = c.textSecondary) }
                        itemsIndexed(records, key = { _, it -> it.id }) { _, row ->
                            DirectoryRow(row, state, onOpen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.DeckEntry(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, opacity: Float, open: () -> Unit) {
    val c = CloverTheme.colors
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.surface.copy(alpha = opacity))
        .border(1.dp, c.border.copy(alpha = opacity), RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClick = open).heightIn(min = 46.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(18.dp), c.text)
        Text(title, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = c.text)
    }
}

internal sealed interface SessionTool {
    data object Models : SessionTool
    data object Details : SessionTool
    data class Projects(val name: String? = null) : SessionTool
}
internal val LocalSessionTools = staticCompositionLocalOf<(SessionTool) -> Unit> { {} }
