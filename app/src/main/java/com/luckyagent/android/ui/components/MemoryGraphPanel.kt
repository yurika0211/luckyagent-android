package com.luckyagent.android.ui.components

import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.MemoryGraphEdge
import com.luckyagent.android.data.api.MemoryGraphNode
import com.luckyagent.android.ui.graph.*
import com.luckyagent.android.ui.theme.cloverColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

@Composable
fun MemoryGraphPanel(
    nodes: List<MemoryGraphNode>,
    edges: List<MemoryGraphEdge>,
    search: String,
    revealed: Map<String, Int>,
    revealedEdges: Map<String, Int>,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    includeIsolated: Boolean = false,
    truncated: Boolean = false,
) {
    val nodeMap = remember(nodes) { nodes.associateBy { it.id } }
    val topology = remember(nodes, edges) {
        GraphTopology(nodes.map { it.id }, edges.map { GraphLink(it.source, it.target, it.weight ?: 1) })
    }
    var localRoot by remember { mutableStateOf<String?>(null) }
    var depth by remember { mutableIntStateOf(1) }
    var incoming by remember { mutableStateOf(true) }
    var outgoing by remember { mutableStateOf(true) }
    var showUnresolved by remember { mutableStateOf(true) }
    var forces by remember { mutableStateOf(GraphForces()) }
    var optionsOpen by remember { mutableStateOf(false) }
    var browserOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var paused by remember {
        mutableStateOf(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f)
    }
    var reheat by remember { mutableIntStateOf(0) }
    var layoutActive by remember { mutableStateOf(false) }
    var dragged by remember { mutableStateOf<GraphPin?>(null) }
    // Keep hidden nodes' positions so switching search/local views does not reshuffle the vault.
    var positions by remember { mutableStateOf(emptyMap<String, GraphPoint>()) }
    var camera by remember { mutableStateOf(GraphCamera()) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var autoFit by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    val padding = with(density) { 32.dp.toPx() }
    val hitRadius = with(density) { 24.dp.toPx() }
    val dashEffect = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) }
    }
    val labelFontSize = MaterialTheme.typography.labelMedium.fontSize
    val labelSize = with(density) { labelFontSize.toPx() }
    val labelWidth = with(density) { 160.dp.toPx() }

    LaunchedEffect(topology) {
        if (localRoot !in topology.nodeIds) localRoot = null
        positions = positions.filterKeys { it in nodeMap }
    }
    val graph = remember(topology, search, localRoot, depth, incoming, outgoing, showUnresolved, includeIsolated) {
        val term = search.trim()
        val allowed = nodes.filter { node ->
            (showUnresolved || node.resolved != false) &&
                (term.isEmpty() || listOf(node.title.orEmpty(), node.category.orEmpty(), node.path.orEmpty(), node.id)
                    .plus(node.tags).any { it.contains(term, ignoreCase = true) })
        }.mapTo(hashSetOf()) { it.id }
        topology.view(allowed, localRoot, depth, incoming, outgoing,
            includeIsolated = includeIsolated || term.isNotEmpty())
    }
    val visibleIds = remember(graph) { graph.nodeIds.toSet() }
    val focusIds = remember(topology, selected) {
        if (selected == null) emptySet() else topology.neighbors[selected].orEmpty() + selected
    }
    val standingLabels = remember(graph) {
        graph.nodeIds.sortedByDescending { nodeMap[it]?.degree ?: 0 }.take(if (graph.nodeIds.size > 40) 14 else 40).toSet()
    }
    val labelPaint = remember {
        TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }
    }
    val labels = remember(nodes, labelSize, labelWidth) {
        labelPaint.textSize = labelSize
        nodes.associate { node ->
            node.id to TextUtils.ellipsize(node.title ?: node.id, labelPaint, labelWidth, TextUtils.TruncateAt.END).toString()
        }
    }

    val edgeHops = remember(graph, revealedEdges) {
        Array(graph.links.size) { i ->
            val edge = graph.links[i]
            revealedEdges["${edge.source}|${edge.target}"] ?: revealedEdges["${edge.target}|${edge.source}"]
        }
    }
    val latestAutoFit by rememberUpdatedState(autoFit)
    val latestViewport by rememberUpdatedState(viewport)
    LaunchedEffect(graph, forces, paused, reheat, dragged?.id) {
        layoutActive = false
        if (graph.nodeIds.isEmpty()) return@LaunchedEffect
        val seeds = positions.filterKeys { it in nodeMap }
        val simulation = withContext(Dispatchers.Default) { ForceSimulation(graph, seeds, forces) }
        if (paused && seeds.isEmpty()) {
            // System reduced-motion users receive one settled frame, then the layout stops.
            val settled = withContext(Dispatchers.Default) {
                var steps = 0
                while (simulation.active && steps < 300) {
                    ensureActive()
                    simulation.tick()
                    steps++
                }
                simulation.snapshot()
            }
            positions = settled
            val vp = latestViewport
            if (latestAutoFit && vp.width > 0 && vp.height > 0) {
                camera = GraphCamera.fit(settled.filterKeys { it in visibleIds }.values,
                    vp.width.toFloat(), vp.height.toFloat(), padding)
            }
            return@LaunchedEffect
        }
        val initialFrame = seeds + simulation.snapshot()
        positions = initialFrame
        if (paused) return@LaunchedEffect
        layoutActive = true
        try {
            var lastTick = 0L
            while (simulation.active) {
                val time = withFrameNanos { it }
                // High refresh-rate screens should not speed up cooling or double CPU use.
                if (time - lastTick < 16_000_000L) continue
                lastTick = time
                val pin = dragged
                val frame = withContext(Dispatchers.Default) {
                    if (simulation.active || pin != null) simulation.tick(pin)
                    simulation.snapshot()
                }
                if (!simulation.active && pin == null) break
                val nextPositions = if (dragged == null) frame else frame + (dragged!!.id to dragged!!.point)
                positions = nextPositions
                val vp = latestViewport
                if (latestAutoFit && vp.width > 0 && vp.height > 0) {
                    camera = GraphCamera.fit(nextPositions.filterKeys { it in visibleIds }.values,
                        vp.width.toFloat(), vp.height.toFloat(), padding)
                }
            }
        } finally {
            layoutActive = false
        }
    }
    LaunchedEffect(graph, viewport, autoFit, padding) {
        if (autoFit && viewport.width > 0 && viewport.height > 0 && positions.isNotEmpty()) {
            camera = GraphCamera.fit(positions.filterKeys { it in visibleIds }.values,
                viewport.width.toFloat(), viewport.height.toFloat(), padding)
        }
    }

    fun zoom(factor: Float) {
        autoFit = false
        camera = camera.transform(GraphPoint(viewport.width / 2f, viewport.height / 2f), GraphPoint(0f, 0f),
            factor, viewport.width.toFloat(), viewport.height.toFloat())
    }
    fun browseSelect(id: String) {
        onSelect(id)
        positions[id]?.let { camera = camera.copy(center = it, scale = max(camera.scale, .9f)); autoFit = false }
        browserOpen = false
    }

    val latestGraph by rememberUpdatedState(graph)
    val latestSelected by rememberUpdatedState(selected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestNodeMap by rememberUpdatedState(nodeMap)
    val colors = cloverColors()
    Column(modifier.shadow(2.dp, MaterialTheme.shapes.large).clip(MaterialTheme.shapes.large).background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${graph.nodeIds.size} / ${topology.nodeIds.size} 节点 · ${graph.links.size} 连线" +
                    if (truncated) " · 部分视图" else "",
                    style = MaterialTheme.typography.labelMedium, color = colors.text2)
                localRoot?.let { root ->
                    Text("围绕 ${nodeMap[root]?.title ?: root}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall, color = colors.text3)
                }
            }
            TextButton(onClick = { browserOpen = true }, enabled = graph.nodeIds.isNotEmpty()) { Text("笔记") }
            TextButton(onClick = { optionsOpen = true }) { Text("选项") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { autoFit = true }) { Text("适配") }
            TextButton(onClick = { zoom(.8f) }, modifier = Modifier.semantics { contentDescription = "缩小" }) { Text("−") }
            TextButton(onClick = { zoom(1.25f) }, modifier = Modifier.semantics { contentDescription = "放大" }) { Text("+") }
            TextButton(onClick = { if (!paused && !layoutActive) reheat++ else paused = !paused }) {
                Text(if (paused) "恢复布局" else if (layoutActive) "暂停布局" else "重新舒展")
            }
            FilterChip(localRoot == null, { localRoot = null; autoFit = true }, label = { Text("全部笔记") })
            FilterChip(localRoot != null, { localRoot = selected; autoFit = true }, enabled = selected != null && selected in nodeMap,
                label = { Text(if (localRoot == null) "围绕选中" else "${depth} 跳局部") })
        }
        if (graph.nodeIds.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(if (loading) "正在加载记忆图谱…" else if (nodes.isEmpty()) "暂无已关联记忆"
                    else "没有符合筛选的笔记", color = colors.text3, style = MaterialTheme.typography.bodySmall)
            }
        } else Canvas(Modifier.weight(1f).fillMaxWidth().onSizeChanged { viewport = it }
            .semantics {
                contentDescription = "记忆图谱，共 ${graph.nodeIds.size} 个节点、${graph.links.size} 条连线，可通过“笔记”按钮直接选择节点。"
                customActions = listOf(
                    CustomAccessibilityAction("浏览图谱笔记") { browserOpen = true; true },
                    CustomAccessibilityAction("适配图谱视野") { autoFit = true; true },
                )
            }
            .pointerInput(Unit) {
                fun world(point: Offset) = camera.toWorld(GraphPoint(point.x, point.y), size.width.toFloat(), size.height.toFloat())
                fun hit(point: Offset): String? = latestGraph.nodeIds.mapNotNull { id ->
                    positions[id]?.let { p ->
                        val screen = camera.toScreen(p, size.width.toFloat(), size.height.toFloat())
                        val distance = hypot(screen.x - point.x, screen.y - point.y)
                        val radius = ForceSimulation.nodeRadius(latestNodeMap[id]?.degree ?: 0) * camera.scale
                        if (distance <= max(radius, hitRadius)) id to distance else null
                    }
                }.minByOrNull { it.second }?.first
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val hitId = hit(down.position)
                    val startPoint = hitId?.let { positions[it] }
                    val downWorld = world(down.position)
                    if (hitId != null) autoFit = false
                    var moved = false
                    var multiTouch = false
                    var canceled = false
                    var totalPan = Offset.Zero
                    var totalZoom = 1f
                    try {
                        do {
                            val event = awaitPointerEvent()
                            canceled = event.changes.any { it.isConsumed }
                            if (!canceled) {
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                totalPan += pan
                                totalZoom *= zoom
                                if (event.changes.count { it.pressed } > 1) {
                                    multiTouch = true
                                    dragged = null
                                }
                                if (!moved) moved = totalPan.getDistance() > viewConfiguration.touchSlop ||
                                    abs(1f - totalZoom) * event.calculateCentroidSize(false) > viewConfiguration.touchSlop
                                if (moved) {
                                    autoFit = false
                                    val pointer = event.changes.firstOrNull { it.id == down.id && it.pressed }
                                    if (!multiTouch && hitId != null && startPoint != null && pointer != null) {
                                        val point = world(pointer.position)
                                        val pin = GraphPoint(startPoint.x + point.x - downWorld.x, startPoint.y + point.y - downWorld.y)
                                        if (dragged == null) latestOnSelect(hitId)
                                        dragged = GraphPin(hitId, pin)
                                        positions = positions + (hitId to pin)
                                    } else {
                                        val centroid = event.calculateCentroid(false)
                                        if (centroid != Offset.Unspecified) camera = camera.transform(
                                            GraphPoint(centroid.x, centroid.y), GraphPoint(pan.x, pan.y), zoom,
                                            size.width.toFloat(), size.height.toFloat())
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                            if (!event.changes.any { it.pressed }) {
                                if (!canceled && !moved && !multiTouch) {
                                    latestOnSelect(if (hitId == latestSelected) null else hitId)
                                    event.changes.forEach { it.consume() }
                                }
                                break
                            }
                        } while (!canceled)
                    } finally {
                        dragged = null
                    }
                }
            }) {
            val width = size.width
            val height = size.height
            fun screen(point: GraphPoint): Offset = camera.toScreen(point, width, height).let { Offset(it.x, it.y) }
            graph.links.forEachIndexed { linkIndex, edge ->
                val from = positions[edge.source] ?: return@forEachIndexed
                val to = positions[edge.target] ?: return@forEachIndexed
                val a = screen(from)
                val b = screen(to)
                if ((a.x < 0 && b.x < 0) || (a.x > width && b.x > width) ||
                    (a.y < 0 && b.y < 0) || (a.y > height && b.y > height)) return@forEachIndexed
                val hop = edgeHops.getOrNull(linkIndex)
                val color = when {
                    hop != null -> colors.graphTraceColor(hop)
                    revealed.isNotEmpty() -> colors.line.copy(alpha = .25f)
                    selected == edge.source || selected == edge.target -> colors.accent
                    selected != null -> colors.line.copy(alpha = .25f)
                    else -> colors.line
                }
                drawLine(color, a, b, strokeWidth = (edge.weight.coerceIn(1, 4) * .65f).dp.toPx())
            }
            labelPaint.textSize = labelSize
            graph.nodeIds.forEach { id ->
                val node = nodeMap[id] ?: return@forEach
                val point = positions[id] ?: return@forEach
                val p = screen(point)
                val radius = max(ForceSimulation.nodeRadius(node.degree ?: 0) * camera.scale, 4.dp.toPx())
                if (p.x + radius + 80.dp.toPx() < 0 || p.x - radius - 80.dp.toPx() > width ||
                    p.y + radius + labelSize * 2 < 0 || p.y - radius - labelSize * 2 > height) return@forEach
                val fill = revealed[id]?.let(colors::graphTraceColor) ?: when {
                    (node.degree ?: 0) >= 12 -> colors.graphHub
                    (node.degree ?: 0) >= 6 -> colors.graphHigh
                    (node.degree ?: 0) >= 3 -> colors.graphMid
                    else -> colors.graphLow
                }
                val alpha = if (focusIds.isNotEmpty() && id !in focusIds && id !in revealed) .3f else 1f
                if (node.resolved != false) drawCircle(fill.copy(alpha = alpha), radius, p)
                else drawCircle(colors.accent.copy(alpha = alpha), radius, p, style = Stroke(2.dp.toPx(),
                    pathEffect = dashEffect))
                if (id == selected || id == localRoot) drawCircle(colors.accent, radius + 4.dp.toPx(), p, style = Stroke(2.dp.toPx()))
                if (id == selected || id == localRoot || id in revealed || id in standingLabels || camera.scale > 1.5f) {
                    labelPaint.color = colors.text2.copy(alpha = alpha).toArgb()
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawText(labels.getValue(id),
                            p.x, p.y + radius + labelSize + 4.dp.toPx(), labelPaint)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (revealed.isEmpty()) {
                LegendDot("0–2 连线", colors.graphLow)
                LegendDot("3–5", colors.graphMid)
                LegendDot("6–11", colors.graphHigh)
                LegendDot("12+", colors.graphHub)
            } else (0..3).forEach { LegendDot(if (it == 0) "起点" else "${it} 跳", colors.graphTraceColor(it)) }
            LegendDot("未建笔记", colors.accent, hollow = true)
        }
    }

    if (browserOpen) AlertDialog(
        onDismissRequest = { browserOpen = false },
        title = { Text("图谱笔记 · ${graph.nodeIds.size}") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(graph.nodeIds, key = { it }) { id ->
                    val node = nodeMap.getValue(id)
                    TextButton(onClick = { browseSelect(id) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(node.title ?: id, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${node.degree ?: 0} 条连线 · ${if (node.resolved == false) "未建笔记" else node.category ?: "笔记"}",
                                style = MaterialTheme.typography.labelSmall, color = colors.text3)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { browserOpen = false }) { Text("关闭") } },
    )
    if (optionsOpen) AlertDialog(
        onDismissRequest = { optionsOpen = false },
        title = { Text("图谱选项") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GraphToggle("显示未建笔记连线", showUnresolved) { showUnresolved = it }
                Text("局部图谱", style = MaterialTheme.typography.titleSmall)
                Text("先选中一个节点，再点“围绕选中”。筛选时中心节点保持可见。",
                    style = MaterialTheme.typography.bodySmall, color = colors.text3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..3).forEach { hops -> FilterChip(depth == hops, { depth = hops }, label = { Text("$hops 跳") }) }
                }
                GraphToggle("入向连线", incoming) { incoming = it }
                GraphToggle("出向连线", outgoing) { outgoing = it }
                Text("布局力学", style = MaterialTheme.typography.titleSmall)
                ForceSlider("中心聚合", forces.center, 0f..0.2f) { forces = forces.copy(center = it) }
                ForceSlider("节点斥力", forces.repulsion, 0f..3000f) { forces = forces.copy(repulsion = it) }
                ForceSlider("连线引力", forces.linkStrength, 0f..1f) { forces = forces.copy(linkStrength = it) }
                ForceSlider("连线间距", forces.linkDistance, 30f..400f) { forces = forces.copy(linkDistance = it) }
                Text("拖动节点可调整位置；拖空白处平移，双指捏合缩放。调整仅影响当前视图。",
                    style = MaterialTheme.typography.bodySmall, color = colors.text3)
            }
        },
        dismissButton = { TextButton(onClick = {
            forces = GraphForces(); showUnresolved = true; incoming = true; outgoing = true; depth = 1; localRoot = null; autoFit = true
        }) { Text("恢复默认") } },
        confirmButton = { TextButton(onClick = { optionsOpen = false }) { Text("完成") } },
    )
}

@Composable
private fun GraphToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Checkbox(checked, onCheckedChange = null)
    }
}

@Composable
private fun ForceSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Slider(value, onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
}

@Composable
private fun LegendDot(label: String, color: Color, hollow: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).then(
            if (hollow) Modifier.border(1.dp, color, RoundedCornerShape(50)) else Modifier.background(color)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = cloverColors().text3)
    }
}
