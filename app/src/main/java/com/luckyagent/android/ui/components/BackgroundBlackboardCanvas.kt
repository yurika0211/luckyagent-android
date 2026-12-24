package com.luckyagent.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.AutonomyDashboardResponse
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.ui.graph.*
import com.luckyagent.android.ui.screens.formatBackgroundTime
import com.luckyagent.android.ui.theme.CloverColors
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** A read-only projection of the existing autonomy dashboard, with the shared graph camera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundBlackboardCanvas(
    dashboard: AutonomyDashboardResponse?,
    tasks: List<AutonomyTaskSummary>,
    loading: Boolean,
    onOpenTask: (String) -> Unit,
    onOpenSession: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val graph = remember(dashboard, tasks) { buildBackgroundBoardGraph(dashboard, tasks) }
    val routedEdges = remember(graph) { assignEdgeLanes(graph) }
    val anyRunning = remember(routedEdges) { routedEdges.any { it.isRunning } }
    var camera by remember { mutableStateOf(GraphCamera()) }
    var cameraVelocity by remember { mutableStateOf(GraphCameraVelocity()) }
    var hasInitialAutoFit by remember { mutableStateOf(false) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var autoFit by remember { mutableStateOf(true) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var browserOpen by remember { mutableStateOf(false) }
    val selected = graph.nodes.firstOrNull { it.id == selectedId }
    val context = LocalContext.current
    val motionReduced = remember(context) {
        startupMotionReduced(
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
        )
    }
    val density = LocalDensity.current
    val padding = with(density) { 18.dp.toPx() }
    val latestGraph by rememberUpdatedState(graph)
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val pathMeasure = remember { PathMeasure() }
    val scratchPath = remember { Path() }
    val colors = MaterialTheme.colorScheme
    val cloverColors = CloverTheme.colors
    val titleStyle = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = colors.onSurface)
    val secondaryStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)

    val pulseProgress by if (!motionReduced && anyRunning) {
        val transition = rememberInfiniteTransition(label = "blackboard-edge-pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "blackboard-edge-pulse-t",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val targetFitCamera = remember(graph.bounds, viewport, autoFit, padding) {
        if (!autoFit || viewport.width <= 0 || viewport.height <= 0) null
        else GraphCamera.fit(graph.bounds, viewport.width.toFloat(), viewport.height.toFloat(), padding)
    }
    val latestTargetFitState = rememberUpdatedState(targetFitCamera)
    LaunchedEffect(autoFit, targetFitCamera != null, motionReduced) {
        if (!autoFit || latestTargetFitState.value == null) return@LaunchedEffect
        cameraVelocity = GraphCameraVelocity()
        var lastNanos = 0L
        while (autoFit) {
            val target = latestTargetFitState.value ?: break
            if (!hasInitialAutoFit || motionReduced) {
                camera = target
                hasInitialAutoFit = true
                lastNanos = 0L
                snapshotFlow { latestTargetFitState.value }.first { it != target }
                continue
            }
            val dx = abs(camera.center.x - target.center.x)
            val dy = abs(camera.center.y - target.center.y)
            val ds = abs(camera.scale - target.scale)
            if (dx < 0.25f && dy < 0.25f && ds < 0.002f) {
                camera = target
                lastNanos = 0L
                snapshotFlow { latestTargetFitState.value }.first { it != target }
                continue
            }
            val now = withFrameNanos { it }
            if (lastNanos == 0L) {
                lastNanos = now
                continue
            }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            camera = camera.lerpTowards(target, dt)
        }
    }
    val isFlinging = !cameraVelocity.isZero
    LaunchedEffect(isFlinging, viewport, motionReduced) {
        if (motionReduced || !isFlinging || viewport.width <= 0 || viewport.height <= 0) {
            if (motionReduced && !cameraVelocity.isZero) cameraVelocity = GraphCameraVelocity()
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (!cameraVelocity.isZero) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) {
                lastNanos = now
                continue
            }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now
            val (nextCam, nextVel) = camera.stepInertia(
                velocity = cameraVelocity,
                dtSeconds = dt,
                width = viewport.width.toFloat(),
                height = viewport.height.toFloat(),
            )
            camera = nextCam
            cameraVelocity = nextVel
        }
    }
    LaunchedEffect(graph.nodes.map { it.id }) {
        autoFit = true
        if (selectedId != null && selected == null) selectedId = null
    }
    fun zoom(factor: Float) {
        autoFit = false
        cameraVelocity = GraphCameraVelocity()
        camera = camera.transform(
            GraphPoint(viewport.width / 2f, viewport.height / 2f),
            GraphPoint(0f, 0f),
            factor,
            viewport.width.toFloat(),
            viewport.height.toFloat(),
        )
    }
    fun browse(node: BackgroundBoardNode) {
        browserOpen = false
        selectedId = node.id
        autoFit = false
        cameraVelocity = GraphCameraVelocity()
        camera = GraphCamera(
            GraphPoint(node.position.x + node.width / 2, node.position.y + node.height / 2),
            max(camera.scale, density.density),
        )
    }

    Column(modifier.background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "协作关系 · ${tasks.size} 任务",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { autoFit = true }) {
                Icon(Icons.Outlined.CenterFocusStrong, contentDescription = "适应黑板画布")
            }
            IconButton(onClick = { zoom(.8f) }) {
                Icon(Icons.Outlined.ZoomOut, contentDescription = "缩小黑板画布")
            }
            IconButton(onClick = { zoom(1.25f) }) {
                Icon(Icons.Outlined.ZoomIn, contentDescription = "放大黑板画布")
            }
            IconButton(onClick = { browserOpen = true }) {
                Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = "浏览黑板节点")
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it }
                    .semantics {
                        contentDescription = "后台协作黑板，${graph.nodes.size} 个节点，${graph.edges.size} 条关系。可通过浏览黑板节点选择任务或执行节点。"
                        customActions = listOf(
                            CustomAccessibilityAction("浏览黑板节点") { browserOpen = true; true },
                            CustomAccessibilityAction("适应黑板画布") { autoFit = true; true },
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            cameraVelocity = GraphCameraVelocity()
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            var moved = false
                            var multiTouch = false
                            var canceled = false
                            var totalPan = Offset.Zero
                            var totalZoom = 1f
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
                                        velocityTracker.resetTracking()
                                    }
                                    if (!moved) {
                                        moved = totalPan.getDistance() > viewConfiguration.touchSlop ||
                                            abs(1f - totalZoom) * event.calculateCentroidSize(false) > viewConfiguration.touchSlop
                                    }
                                    if (moved) {
                                        autoFit = false
                                        val pointer = event.changes.firstOrNull { it.id == down.id && it.pressed }
                                        if (!multiTouch && pointer != null) {
                                            velocityTracker.addPosition(pointer.uptimeMillis, pointer.position)
                                        }
                                        val centroid = event.calculateCentroid(false)
                                        if (centroid != Offset.Unspecified) {
                                            camera = camera.transform(
                                                GraphPoint(centroid.x, centroid.y),
                                                GraphPoint(pan.x, pan.y),
                                                zoom,
                                                size.width.toFloat(),
                                                size.height.toFloat(),
                                            )
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    } else if (!multiTouch) {
                                        event.changes.firstOrNull { it.id == down.id && it.pressed }?.let { pointer ->
                                            velocityTracker.addPosition(pointer.uptimeMillis, pointer.position)
                                        }
                                    }
                                }
                                if (!event.changes.any { it.pressed }) {
                                    if (!canceled && !moved && !multiTouch) {
                                        val world = camera.toWorld(
                                            GraphPoint(down.position.x, down.position.y),
                                            size.width.toFloat(),
                                            size.height.toFloat(),
                                        )
                                        selectedId = latestGraph.nodes.lastOrNull { it.contains(world) }?.id
                                        event.changes.forEach { it.consume() }
                                    } else if (!canceled && moved && !multiTouch && !motionReduced) {
                                        val velocity = velocityTracker.calculateVelocity()
                                        cameraVelocity = GraphCameraVelocity(velocity.x, velocity.y)
                                    }
                                    break
                                }
                            } while (!canceled)
                        }
                    },
            ) {
                fun screen(point: GraphPoint): Offset = camera.toScreen(point, size.width, size.height).let { Offset(it.x, it.y) }
                val grid = (24f * camera.scale).coerceAtLeast(12.dp.toPx())
                val origin = screen(GraphPoint(0f, 0f))
                var x = ((origin.x % grid) + grid) % grid
                while (x < size.width) {
                    var y = ((origin.y % grid) + grid) % grid
                    while (y < size.height) {
                        drawCircle(colors.outlineVariant.copy(alpha = .65f), .8.dp.toPx(), Offset(x, y))
                        y += grid
                    }
                    x += grid
                }
                val nodeMap = graph.nodes.associateBy { it.id }
                val cornerMaxPx = 8.dp.toPx() * camera.scale.coerceIn(0.6f, 1.5f)
                routedEdges.forEach { route ->
                    val to = nodeMap[route.edge.to] ?: return@forEach
                    val baseColor = boardStatusColor(to.status, cloverColors)
                    val color = baseColor.copy(alpha = if (route.edge.historical) .5f else .74f)
                    val points = orthogonalRoundedPoints(route).map(::screen)
                    buildRoundedOrthogonalPath(points, cornerMaxPx, scratchPath)
                    drawPath(
                        scratchPath,
                        color,
                        style = Stroke(
                            1.3.dp.toPx(),
                            pathEffect = if (route.edge.historical) {
                                PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                            } else {
                                null
                            },
                        ),
                    )
                    if (!motionReduced && route.isRunning) {
                        pathMeasure.setPath(scratchPath, false)
                        val length = pathMeasure.length
                        if (length > 0f) {
                            val pos = pathMeasure.getPosition(length * pulseProgress)
                            drawCircle(baseColor.copy(alpha = 0.28f), 7.dp.toPx(), pos)
                            drawCircle(baseColor, 3.5.dp.toPx(), pos)
                        }
                    }
                    val end = points.last()
                    val arrow = 4.dp.toPx()
                    if (route.isTaskEdge) {
                        val direction = if (route.entryFromLeft) -1f else 1f
                        drawLine(color, end, Offset(end.x + direction * arrow * 1.5f, end.y - arrow), 1.3.dp.toPx())
                        drawLine(color, end, Offset(end.x + direction * arrow * 1.5f, end.y + arrow), 1.3.dp.toPx())
                    } else {
                        drawLine(color, end, Offset(end.x - arrow, end.y - arrow * 1.5f), 1.3.dp.toPx())
                        drawLine(color, end, Offset(end.x + arrow, end.y - arrow * 1.5f), 1.3.dp.toPx())
                    }
                }
                val textScale = camera.scale.coerceIn(0.65f, 1.25f)
                val scaledTitleStyle = titleStyle.copy(fontSize = titleStyle.fontSize * textScale)
                val scaledSecondaryStyle = secondaryStyle.copy(
                    fontSize = secondaryStyle.fontSize * textScale,
                    lineHeight = secondaryStyle.lineHeight * textScale,
                )
                graph.nodes.forEach { node ->
                    val top = screen(node.position)
                    val width = node.width * camera.scale
                    val height = node.height * camera.scale
                    if (top.x + width < 0 || top.y + height < 0 || top.x > size.width || top.y > size.height) return@forEach
                    val color = boardStatusColor(node.status, cloverColors)
                    val radius = CornerRadius(minOf(10.dp.toPx(), width / 8f))
                    drawRoundRect(colors.surface, top, Size(width, height), radius)
                    if (node.kind == BackgroundNodeKind.Blackboard) {
                        drawRoundRect(color.copy(alpha = .07f), top, Size(width, height), radius)
                    }
                    drawRoundRect(
                        color.copy(alpha = if (node.id == selectedId) 1f else .45f),
                        top,
                        Size(width, height),
                        radius,
                        style = Stroke(if (node.id == selectedId) 2.dp.toPx() else 1.dp.toPx()),
                    )
                    when (boardCardLod(width, height, density.density)) {
                        BoardCardLod.DotOnly -> {
                            drawCircle(
                                color = color,
                                radius = minOf(5.dp.toPx(), minOf(width, height) * 0.22f),
                                center = Offset(top.x + width / 2f, top.y + height / 2f),
                            )
                        }
                        BoardCardLod.CompactTitle -> {
                            val inset = (6.dp.toPx() * textScale).coerceAtLeast(3.dp.toPx())
                            val textWidth = (width - inset * 2).toInt().coerceAtLeast(1)
                            val label = when (node.kind) {
                                BackgroundNodeKind.Blackboard -> "共享黑板"
                                BackgroundNodeKind.Worker -> "执行节点 · ${backgroundStatusLabel(node.status)}"
                                BackgroundNodeKind.Task -> backgroundStatusLabel(node.status)
                            }
                            val badge = textMeasurer.measure(
                                label,
                                scaledSecondaryStyle.copy(color = color),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = textWidth),
                            )
                            var textY = top.y + inset
                            drawText(badge, topLeft = Offset(top.x + inset, textY))
                            textY += badge.size.height + 2.dp.toPx() * textScale
                            val remaining = height - (textY - top.y) - inset
                            if (remaining >= 10.dp.toPx()) {
                                val title = textMeasurer.measure(
                                    node.title,
                                    scaledTitleStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(
                                        maxWidth = textWidth,
                                        maxHeight = remaining.toInt().coerceAtLeast(1),
                                    ),
                                )
                                drawText(title, topLeft = Offset(top.x + inset, textY))
                            }
                        }
                        BoardCardLod.Full -> {
                            val inset = (8.dp.toPx() * textScale).coerceAtLeast(4.dp.toPx())
                            val textWidth = (width - inset * 2).toInt().coerceAtLeast(1)
                            val label = when (node.kind) {
                                BackgroundNodeKind.Blackboard -> "共享黑板"
                                BackgroundNodeKind.Worker -> "执行节点 · ${backgroundStatusLabel(node.status)}"
                                BackgroundNodeKind.Task -> backgroundStatusLabel(node.status)
                            }
                            val badge = textMeasurer.measure(
                                label,
                                scaledSecondaryStyle.copy(color = color),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = textWidth),
                            )
                            var textY = top.y + inset
                            drawText(badge, topLeft = Offset(top.x + inset, textY))
                            textY += badge.size.height + 2.dp.toPx() * textScale
                            val remaining = height - (textY - top.y) - inset
                            if (remaining < 12.dp.toPx()) return@forEach
                            val title = textMeasurer.measure(
                                node.title,
                                scaledTitleStyle,
                                maxLines = if (node.kind == BackgroundNodeKind.Task) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(
                                    maxWidth = textWidth,
                                    maxHeight = remaining.toInt().coerceAtLeast(1),
                                ),
                            )
                            drawText(title, topLeft = Offset(top.x + inset, textY))
                            textY += title.size.height + 2.dp.toPx() * textScale
                            val bodyHeight = top.y + height - inset - textY
                            if (bodyHeight >= with(density) { scaledSecondaryStyle.lineHeight.toPx() }) {
                                val body = textMeasurer.measure(
                                    node.subtitle,
                                    scaledSecondaryStyle,
                                    maxLines = if (node.kind == BackgroundNodeKind.Blackboard) 2 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(
                                        maxWidth = textWidth,
                                        maxHeight = bodyHeight.toInt().coerceAtLeast(1),
                                    ),
                                )
                                drawText(body, topLeft = Offset(top.x + inset, textY))
                            }
                        }
                    }
                }
            }
            if (loading && dashboard == null && tasks.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).background(colors.surface).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text("正在加载黑板…", modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        Text(
            if (tasks.isEmpty()) "当前范围没有任务 · 点击黑板或执行节点查看状态" else "拖动画布 · 双指缩放 · 点击节点查看详情",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    if (browserOpen) {
        ModalBottomSheet(onDismissRequest = { browserOpen = false }) {
            Text("节点列表", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(graph.nodes, key = { it.id }) { node ->
                    Row(Modifier.fillMaxWidth().clickable { browse(node) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(node.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(when (node.kind) { BackgroundNodeKind.Blackboard -> "共享黑板"; BackgroundNodeKind.Worker -> "执行节点"; BackgroundNodeKind.Task -> node.task?.id.orEmpty() },
                                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                        Text(backgroundStatusLabel(node.status), style = MaterialTheme.typography.labelSmall, color = boardStatusColor(node.status, cloverColors))
                    }
                }
            }
        }
    }
    if (selected != null) {
        ModalBottomSheet(onDismissRequest = { selectedId = null }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(selected.title, style = MaterialTheme.typography.titleMedium, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selectedId = null }) { Icon(Icons.Outlined.Close, contentDescription = "关闭节点详情") }
                }
                Text(backgroundStatusLabel(selected.status), color = boardStatusColor(selected.status, cloverColors), style = MaterialTheme.typography.labelLarge)
                when (selected.kind) {
                    BackgroundNodeKind.Blackboard -> {
                        Text(selected.subtitle)
                        dashboard?.let { runtime ->
                            Text("执行节点 ${runtime.pool.workerCount} · 忙碌 ${runtime.pool.busyWorkers} · 空闲 ${runtime.pool.idleWorkers}")
                            Text("最近心跳：${if (runtime.lastHeartbeat.isNullOrBlank()) "尚未收到" else formatBackgroundTime(runtime.lastHeartbeat)}", style = MaterialTheme.typography.bodySmall)
                            runtime.heartbeatEvents.takeLast(3).asReversed().forEach { event ->
                                Text("${localizedHeartbeatMode(event.mode)} · 领取 ${event.tasksPulled} · 完成 ${event.tasksDone} · 失败 ${event.tasksFailed}", style = MaterialTheme.typography.bodySmall)
                                event.actions.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                            }
                        }
                        if (tasks.isEmpty()) Text("当前筛选范围内没有任务。", color = colors.onSurfaceVariant)
                        Text("黑板连接执行节点；任务按服务器上报的归属连线。虚线表示已完成任务或未上报的执行节点。",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    BackgroundNodeKind.Worker -> {
                        Text(selected.subtitle)
                        selected.worker?.let { worker ->
                            Text("累计处理 ${worker.taskCount} 个任务", style = MaterialTheme.typography.bodySmall)
                            worker.currentTaskId?.takeIf(String::isNotBlank)?.let { taskId ->
                                TextButton(onClick = { selectedId = null; onOpenTask(taskId) }) { Text("查看当前任务") }
                            }
                            worker.sessionId?.takeIf(String::isNotBlank)?.let { sessionId ->
                                Button(onClick = { selectedId = null; onOpenSession(sessionId) }) { Text("打开执行节点对话") }
                            }
                        }
                    }
                    BackgroundNodeKind.Task -> selected.task?.let { task ->
                        Text("${task.id} · ${localizedBoardPriority(task.priority)} · ${selected.workerId ?: "待领取"}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { selectedId = null; onOpenTask(task.id) }) { Text("查看任务详情") }
                            task.executionSession()?.let { sessionId ->
                                TextButton(onClick = { selectedId = null; onOpenSession(sessionId) }) { Text("打开对话") }
                            }
                        }
                        task.description.takeIf(String::isNotBlank)?.let { Text(it, maxLines = 6, overflow = TextOverflow.Ellipsis) }
                        (task.blockReason ?: task.error ?: task.resultPreview)?.takeIf(String::isNotBlank)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private fun buildRoundedOrthogonalPath(
    points: List<Offset>,
    cornerMaxPx: Float,
    path: Path,
): Path {
    path.reset()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    if (points.size <= 2) {
        if (points.size == 2) path.lineTo(points[1].x, points[1].y)
        return path
    }
    for (i in 1 until points.lastIndex) {
        val prev = points[i - 1]
        val curr = points[i]
        val next = points[i + 1]
        val dx1 = curr.x - prev.x
        val dy1 = curr.y - prev.y
        val dx2 = next.x - curr.x
        val dy2 = next.y - curr.y
        val len1 = hypot(dx1, dy1)
        val len2 = hypot(dx2, dy2)
        if (len1 < 0.5f || len2 < 0.5f || cornerMaxPx <= 0.5f) {
            path.lineTo(curr.x, curr.y)
            continue
        }
        val r = minOf(cornerMaxPx, len1 * 0.5f, len2 * 0.5f)
        val before = Offset(curr.x - dx1 / len1 * r, curr.y - dy1 / len1 * r)
        val after = Offset(curr.x + dx2 / len2 * r, curr.y + dy2 / len2 * r)
        path.lineTo(before.x, before.y)
        path.quadraticTo(curr.x, curr.y, after.x, after.y)
    }
    val last = points.last()
    path.lineTo(last.x, last.y)
    return path
}

private fun boardStatusColor(status: String, colors: CloverColors): Color = when (status.lowercase()) {
    "blocked", "failed", "error" -> colors.danger
    "ready" -> colors.warning
    "idle", "stopped", "unknown", "" -> colors.textTertiary
    else -> colors.accent
}
