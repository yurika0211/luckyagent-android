package com.luckyagent.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.MemoryEntry
import com.luckyagent.android.data.api.MemoryGraphNode
import com.luckyagent.android.data.api.MemoryTraceNode
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.CloverSegmentedRow
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.HideSessionCardDialog
import com.luckyagent.android.ui.components.MemoryGraphPanel
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import kotlinx.coroutines.delay

private val isolatedSummaryRegex = Regex("isolated=(\\d+)")
private val unresolvedSummaryRegex = Regex("unresolved=(\\d+)")

@Composable
fun MemoryScreen(state: AppUiState, vm: AppViewModel) {
    var showGraph by rememberSaveable(state.settings.sessionId) { mutableStateOf(false) }
    var recordKey by remember(state.settings.sessionId) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var graphSearch by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var liveDialog by remember { mutableStateOf(false) }
    var seenLiveAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var playhead by remember(state.memoryTrace) { mutableIntStateOf(0) }
    var playing by remember(state.memoryTrace) { mutableStateOf(state.memoryTrace != null) }
    var speed by remember { mutableIntStateOf(950) }
    val trace = state.memoryTrace
    val maxDepth = trace?.hops?.maxOfOrNull { it.depth } ?: trace?.graphDepth ?: 0
    LaunchedEffect(trace, showGraph, playing, playhead, speed) {
        if (showGraph && trace != null && playing && playhead < maxDepth) {
            delay(speed.toLong())
            playhead += 1
        } else if (playhead >= maxDepth) playing = false
    }
    val traceInfo = remember(trace) {
        buildMap<String, MemoryTraceNode> {
            trace?.seeds.orEmpty().forEach { put(it.id, it) }
            trace?.results.orEmpty().forEach { put(it.id, it) }
            trace?.hops.orEmpty().forEach { hop ->
                if (hop.fromId !in this) put(hop.fromId, MemoryTraceNode(hop.fromId, hop.fromRef))
                if (hop.toId !in this) put(hop.toId, MemoryTraceNode(hop.toId, hop.toRef))
            }
        }
    }
    val graphNodeIds = remember(state.memoryGraphNodes) { state.memoryGraphNodes.mapTo(hashSetOf()) { it.id } }
    val offGraphTraceNodes = remember(traceInfo, graphNodeIds) { traceInfo.values.filter { it.id !in graphNodeIds }.distinctBy { it.id } }
    val revealedDepth = remember(trace, playhead) {
        buildMap<String, Int> {
            trace?.seeds.orEmpty().forEach { put(it.id, 0) }
            trace?.hops.orEmpty().filter { it.depth <= playhead }.forEach { hop -> putIfAbsent(hop.toId, hop.depth) }
            trace?.results.orEmpty().forEach { result -> if (result.id !in this && playhead >= maxDepth) put(result.id, maxDepth) }
        }
    }
    val revealedEdges = remember(trace, playhead) {
        trace?.hops.orEmpty().filter { it.depth <= playhead }.associate { "${it.fromId}|${it.toId}" to it.depth }
    }

    val nodes = state.memoryGraphNodes
    val selectedNode = remember(nodes, selectedId) { nodes.firstOrNull { it.id == selectedId } }
    val neighbors = remember(selectedNode, state.memoryGraphEdges, nodes) {
        if (selectedNode == null) emptyList() else state.memoryGraphEdges.mapNotNull { edge ->
            when (selectedNode.id) { edge.source -> edge.target; edge.target -> edge.source; else -> null }
        }.distinct().mapNotNull { id -> nodes.firstOrNull { it.id == id } }.sortedByDescending { it.degree ?: 0 }
    }

    val key = recordKey
    val entry = remember(state.memoryEntries, key) {
        if (key == null) null else state.memoryEntries.withIndex()
            .firstOrNull { memoryCardKey(it.value, it.index) == key }?.value
    }
    fun back() {
        when {
            showGraph -> showGraph = false
            key != null -> recordKey = null
            else -> vm.navigate(com.luckyagent.android.ui.AppDestination.Chat)
        }
    }
    BackHandler(enabled = showGraph || key != null) { back() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            eyebrow = "知识库",
            title = when {
                showGraph -> "记忆图谱"
                entry != null -> "记忆详情"
                else -> appDestinationTitle(com.luckyagent.android.ui.AppDestination.Memory)
            },
            onBack = { back() },
            actions = {
                if (!showGraph && entry == null) {
                    TextButton(onClick = { showGraph = true }) { Text("图谱", color = CloverTheme.colors.text) }
                }
                IconButton(onClick = vm::refreshMemory) { Icon(Icons.Outlined.Refresh, "刷新") }
            },
        )
        if (!showGraph) {
            if (entry != null && key != null) {
                val nodeId = entry.id?.takeIf { it.isNotBlank() && it in graphNodeIds }
                MemoryRecord(
                    entry = entry,
                    onGraph = nodeId?.let { id ->
                        { selectedId = id; graphSearch = ""; showGraph = true }
                    },
                    onHide = {
                        vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Memory, key)
                        recordKey = null
                    },
                )
            } else {
                MemoryList(state, vm, listState) { recordKey = it }
            }
            return@Column
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = rememberScreenContentPadding(horizontal = 0.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        item(key = "stats") {
            val isolatedCount = remember(state.memoryGraphSummary) {
                state.memoryGraphSummary?.let { isolatedSummaryRegex.find(it)?.groupValues?.get(1) } ?: "—"
            }
            val unresolvedCount = remember(state.memoryGraphSummary) {
                state.memoryGraphSummary?.let { unresolvedSummaryRegex.find(it)?.groupValues?.get(1) } ?: "—"
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("展示节点", nodes.size.toString())
                StatPill("关联边", state.memoryGraphEdges.size.toString())
                StatPill("孤立节点", isolatedCount)
                StatPill("未解析", unresolvedCount)
                StatPill("记忆总量", state.memoryStats?.total?.toString() ?: "—")
            }
        }
        item(key = "trace-search") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CloverSearchField(
                        query = state.memoryTraceQuery,
                        onQueryChange = vm::updateMemoryTraceQuery,
                        placeholder = "输入要召回的内容",
                        imeAction = ImeAction.Search,
                        onSearch = { vm.runMemoryTrace() },
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { vm.runMemoryTrace() }, enabled = !state.memoryTraceLoading && state.memoryTraceQuery.isNotBlank()) {
                        Text(if (state.memoryTraceLoading) "召回中…" else "召回")
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..3).forEach { depth -> FilterChip(selected = state.memoryTraceDepth == depth, onClick = { vm.setMemoryTraceDepth(depth) }, label = { Text("${depth} 跳") }) }
                    OutlinedButton(onClick = { seenLiveAt = System.currentTimeMillis(); liveDialog = true }) {
                        val unseen = remember(state.memoryLiveTraces, seenLiveAt) {
                            state.memoryLiveTraces.count { it.receivedAt > seenLiveAt }
                        }
                        Text("实时轨迹 ${state.memoryLiveTraces.size}" + if (unseen > 0) " · 新增 $unseen" else "")
                    }
                    if (trace != null) TextButton(onClick = { vm.selectMemoryTrace(null); selectedId = null }) { Text("清除") }
                }
            }
        }
        state.memoryTraceError?.let { error -> item(key = "trace-error") { ErrorLine(error) } }
        if (trace != null) {
            item(key = "trace-controls") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { playhead = 0; playing = false }) {
                        Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("重置")
                    }
                    TextButton(onClick = { playhead = (playhead - 1).coerceAtLeast(0); playing = false }, enabled = playhead > 0) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("上一步")
                    }
                    Button(onClick = { if (playhead >= maxDepth) playhead = 0; playing = !playing }) {
                        Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (playing) "暂停" else "播放")
                    }
                    TextButton(onClick = { playhead = (playhead + 1).coerceAtMost(maxDepth); playing = false }, enabled = playhead < maxDepth) {
                        Text("下一步")
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    TextButton(onClick = { playhead = maxDepth; playing = false }) { Text("展开全部") }
                    CloverSegmentedRow(
                        options = listOf(1700 to "慢速", 950 to "常速", 480 to "快速"),
                        selected = speed,
                        onSelect = { speed = it },
                        horizontalScroll = true,
                    )
                    Text(
                        "${if (playhead == 0) "起点" else "第 $playhead 跳"} / 共 $maxDepth 跳 · 已触达 ${revealedDepth.size}",
                        color = CloverTheme.colors.textTertiary,
                        style = MaterialTheme.typography.labelMedium.tabularDigits(),
                    )
                }
            }
            item(key = "trace-layers") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TraceLayerRow("种子节点", trace.seeds.joinToString(" · ") { it.ref ?: it.id }, playhead == 0) { playhead = 0; playing = false }
                    (1..maxDepth).forEach { depth ->
                        val hops = trace.hops.filter { it.depth == depth }
                        TraceLayerRow("第 $depth 跳", hops.joinToString(" · ") { "${it.fromRef ?: it.fromId} → ${it.toRef ?: it.toId}" }.ifBlank { "(此深度暂无新增节点)" }, playhead == depth) { playhead = depth; playing = false }
                    }
                }
            }
            if (offGraphTraceNodes.isNotEmpty()) item(key = "off-graph") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("图外节点", color = CloverTheme.colors.textTertiary, style = MaterialTheme.typography.labelSmall)
                    offGraphTraceNodes.forEach { node -> AssistChip(onClick = { selectedId = node.id }, label = { Text(node.ref ?: node.id, maxLines = 1) }) }
                }
            }
        }
        item(key = "graph-search") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CloverSearchField(
                    query = graphSearch,
                    onQueryChange = { graphSearch = it },
                    placeholder = "搜索标题、分类或标签",
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(state.memoryGraphIsolated, vm::setMemoryGraphIsolated)
                    Text("孤立节点", style = MaterialTheme.typography.labelMedium, color = CloverTheme.colors.text)
                }
            }
        }
        state.memoryError?.let { error -> item(key = "memory-error") { ErrorLine(error) } }
        item(key = "graph") {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 720.dp) {
                    Row(Modifier.fillMaxWidth().height(500.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MemoryGraphPanel(nodes, state.memoryGraphEdges, graphSearch, revealedDepth, revealedEdges, selectedId, onSelect = { selectedId = it }, modifier = Modifier.weight(1.7f).fillMaxHeight(), loading = state.memoryLoading, includeIsolated = state.memoryGraphIsolated, truncated = state.memoryGraphSummary?.contains("truncated") == true)
                        DetailPanel(selectedNode, traceInfo[selectedId], neighbors, onSelect = { selectedId = it }, modifier = Modifier.weight(1f).fillMaxHeight(), bounded = true)
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MemoryGraphPanel(nodes, state.memoryGraphEdges, graphSearch, revealedDepth, revealedEdges, selectedId, onSelect = { selectedId = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(400.dp), loading = state.memoryLoading, includeIsolated = state.memoryGraphIsolated, truncated = state.memoryGraphSummary?.contains("truncated") == true)
                        DetailPanel(selectedNode, traceInfo[selectedId], neighbors, onSelect = { selectedId = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    }
                }
            }
        }
        }
    }
    if (liveDialog) AlertDialog(
        onDismissRequest = { liveDialog = false },
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text("实时召回轨迹") },
        text = {
            if (state.memoryLiveTraces.isEmpty()) Text("暂未观测到实时召回记录。在对话中提出涉及记忆的问题后会显示在这里。")
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(state.memoryLiveTraces) { item ->
                    TextButton(onClick = { vm.selectMemoryTrace(item.trace); selectedId = null; liveDialog = false }) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                            Text(item.trace.query.ifBlank { "(空查询)" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("命中 ${item.trace.results.size} 条 · 深度 ${item.trace.graphDepth} · ${relativeTime(item.receivedAt)}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = CloverTheme.colors.textTertiary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { liveDialog = false }) { Text("关闭") } },
    )
}

@Composable
private fun DetailPanel(node: MemoryGraphNode?, traceNode: MemoryTraceNode?, neighbors: List<MemoryGraphNode>, onSelect: (String) -> Unit, modifier: Modifier = Modifier, bounded: Boolean = false) {
    val colors = CloverTheme.colors
    var showAllNeighbors by remember(node?.id) { mutableStateOf(false) }
    val panelShape = RoundedCornerShape(CloverRadii.Card)
    Column(
        modifier
            .clip(panelShape)
            .background(colors.surface)
            .border(1.dp, colors.border, panelShape)
            .then(if (bounded) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(16.dp),
    ) {
        if (node == null && traceNode == null) {
            Text("节点详情", style = MaterialTheme.typography.titleSmall, color = colors.text)
            Spacer(Modifier.height(8.dp))
            Text("点击图谱中的节点即可查看详情、召回得分和相邻节点；支持双指缩放与单指拖动。", color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        val title = node?.title ?: traceNode?.ref ?: traceNode?.id.orEmpty()
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Spacer(Modifier.height(8.dp))
        if (node != null) {
            DetailValue("连接数", (node.degree ?: 0).toString())
            node.category?.let { DetailValue("分类", memoryCategory(it)) }
            node.tier?.let { DetailValue("层级", memoryTier(it)) }
            node.importance?.let { DetailValue("重要度", "%.2f".format(it)) }
            if (node.resolved == false) DetailValue("状态", "暂无笔记内容")
            node.path?.let { Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = colors.textTertiary, modifier = Modifier.padding(vertical = 5.dp)) }
            FlowTags(node.tags)
        } else Text("未出现在当前图谱视图中", color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
        if (traceNode != null) {
            Text("本次召回详情", style = MaterialTheme.typography.labelLarge, color = colors.accent, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            traceNode.score?.let { DetailValue("综合得分", "%.3f".format(it)) }
            traceNode.directScore?.let { DetailValue("直接命中", "%.3f".format(it)) }
            traceNode.graphScore?.let { DetailValue("图谱增益", "%.3f".format(it)) }
            traceNode.contentPreview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 5, overflow = TextOverflow.Ellipsis) }
        }
        if (neighbors.isNotEmpty()) {
            Text("关联节点（${neighbors.size}）", style = MaterialTheme.typography.labelLarge, color = colors.text, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Column {
                (if (showAllNeighbors) neighbors.take(40) else neighbors.take(6)).forEach { neighbor -> TextButton(onClick = { onSelect(neighbor.id) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Text(neighbor.title ?: neighbor.id, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
                    Text("${neighbor.degree ?: 0}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
                } }
                if (neighbors.size > 6) TextButton(onClick = { showAllNeighbors = !showAllNeighbors }) {
                    Text(if (showAllNeighbors) "收起部分" else "展开剩余 ${neighbors.size - 6} 个")
                }
                if (showAllNeighbors && neighbors.size > 40) Text("仅展示前 40 / ${neighbors.size} 个节点", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable private fun DetailValue(label: String, value: String) {
    val colors = CloverTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = colors.textTertiary, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.labelSmall.tabularDigits(), fontWeight = FontWeight.Medium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable private fun FlowTags(tags: List<String>) { if (tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { tags.forEach { MetaChip("#$it") } } }

@Composable private fun TraceLayerRow(title: String, content: String, selected: Boolean, onClick: () -> Unit) {
    val colors = CloverTheme.colors
    Surface(onClick = onClick, color = if (selected) colors.accentSoft else colors.surfaceAlt, shape = RoundedCornerShape(CloverRadii.Chip)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = colors.accent, style = MaterialTheme.typography.labelSmall)
            Text(content.ifBlank { "(未直接命中)" }, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun memoryCategory(raw: String?): String = when (raw?.lowercase()) {
    "project" -> "项目"
    "preference" -> "偏好"
    "event" -> "事件"
    else -> raw?.takeIf { it.isNotBlank() } ?: "默认分类"
}

private fun memoryTier(raw: String): String = when (raw.lowercase()) {
    "short", "short_term" -> "短期"
    "medium", "medium_term" -> "中期"
    "long", "long_term" -> "长期"
    else -> raw
}

@Composable
private fun MemoryList(
    state: AppUiState,
    vm: AppViewModel,
    listState: LazyListState,
    onOpen: (String) -> Unit,
) {
    val colors = CloverTheme.colors
    val entries = remember(state.memoryEntries, state.hiddenSessionCards, state.settings.sessionId) {
        state.memoryEntries.mapIndexedNotNull { index, entry ->
            val key = memoryCardKey(entry, index)
            if (hiddenSessionCard(state.hiddenSessionCards, state.settings.sessionId, SessionCardKind.Memory, key)) null
            else key to entry
        }
    }
    // The existing endpoint uses "project" for an empty query. Only suppress its
    // initial value, never a query the user is actively entering.
    var edited by rememberSaveable { mutableStateOf(false) }
    val defaultQuery = state.memoryQuery == "project" && !edited
    LazyColumn(
        modifier = Modifier.fillMaxSize(), state = listState,
        contentPadding = rememberScreenContentPadding(top = 0.dp),
    ) {
        item(key = "recall-search") {
            CloverSearchField(
                query = if (defaultQuery) "" else state.memoryQuery,
                onQueryChange = { edited = true; vm.updateMemoryQuery(it) },
                placeholder = "搜索记忆，默认召回项目",
                imeAction = ImeAction.Search,
                onSearch = vm::refreshMemory,
                leadingIcon = null,
                trailingContent = {
                    IconButton(onClick = vm::refreshMemory) { Icon(Icons.Outlined.Search, contentDescription = "召回") }
                },
            )
            Text(
                when {
                    state.memoryLoading -> "正在召回…"
                    else -> "共 ${entries.size} 条"
                },
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                style = MaterialTheme.typography.bodySmall.tabularDigits(), color = colors.textSecondary,
            )
        }
        state.memoryError?.let { error -> item(key = "memory-error") { ErrorLine(error) } }
        if (entries.isEmpty() && !state.memoryLoading && state.memoryError == null) {
            item(key = "recall-empty") {
                EmptyState(
                    "没有匹配的记忆", "换个召回词再试。",
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(com.luckyagent.android.ui.AppDestination.Chat) },
                )
            }
        }
        items(entries, key = { "entry-${it.first}" }) { (key, entry) ->
            Column(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(key) }.padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(
                            memoryCategory(entry.category),
                            entry.tier?.takeIf { it.isNotBlank() }?.let(::memoryTier),
                            entry.importance?.let { "重要度 ${"%.2f".format(it)}" },
                        ).joinToString(" · "),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
                }
                Text(
                    entry.content.orEmpty().ifBlank { "（空内容）" },
                    style = MaterialTheme.typography.bodyMedium, color = colors.text,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(color = colors.border)
        }
    }
}

@Composable
private fun MemoryRecord(entry: MemoryEntry, onGraph: (() -> Unit)?, onHide: () -> Unit) {
    val colors = CloverTheme.colors
    var confirmHide by remember { mutableStateOf(false) }
    if (confirmHide) {
        HideSessionCardDialog(
            name = "记忆",
            onDismiss = { confirmHide = false },
            onConfirm = { confirmHide = false; onHide() },
        )
    }
    LazyColumn(contentPadding = rememberScreenContentPadding()) {
        item {
            SelectionContainer {
                Text(
                    entry.content.orEmpty().ifBlank { "（空内容）" }, style = MaterialTheme.typography.bodyLarge,
                    color = colors.text, modifier = Modifier.padding(bottom = 14.dp),
                )
            }
            DetailValue("分类", memoryCategory(entry.category))
            entry.tier?.let { DetailValue("层级", memoryTier(it)) }
            entry.importance?.let { DetailValue("重要度", "%.2f".format(it)) }
            entry.tags.takeIf { it.isNotEmpty() }?.let { FlowTags(it) }
            entry.stateKey?.let { Text("$it=${entry.stateValue ?: "?"}", color = colors.textSecondary) }
            entry.id?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary) }
            if (onGraph != null) TextButton(onClick = onGraph) { Text("在图谱中查看") }
            TextButton(onClick = { confirmHide = true }) { Text("隐藏记忆", color = colors.textSecondary) }
        }
    }
}

private fun relativeTime(time: Long): String {
    val seconds = ((System.currentTimeMillis() - time).coerceAtLeast(0) / 1000).toInt()
    return when {
        seconds < 60 -> "${seconds} 秒前"
        seconds < 3600 -> "${seconds / 60} 分钟前"
        else -> "${seconds / 3600} 小时前"
    }
}

@Composable private fun StatPill(label: String, value: String) {
    val colors = CloverTheme.colors
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.titleMedium.tabularDigits(), fontWeight = FontWeight.SemiBold, color = colors.text)
    }
}

internal fun memoryCardKey(entry: MemoryEntry, index: Int): String {
    val id = entry.id?.trim().orEmpty()
    if (id.isNotEmpty()) return id
    return "index-$index-${entry.content.orEmpty().hashCode()}"
}
