package com.luckyagent.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcher
import com.luckyagent.android.ui.OpenUiHostCall
import kotlinx.coroutines.CompletableDeferred
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.OpenUiActionItem
import com.luckyagent.android.data.openui.actionItems
import com.luckyagent.android.data.openui.actionsPreselectedId
import com.luckyagent.android.data.openui.actionsSingleUse
import com.luckyagent.android.data.openui.actionsVariant
import com.luckyagent.android.data.openui.canSendAction
import com.luckyagent.android.data.openui.canSendSandboxAction
import com.luckyagent.android.data.openui.isHtmlSandbox
import com.luckyagent.android.data.openui.openUiNodeKey
import com.luckyagent.android.data.openui.caption
import com.luckyagent.android.data.openui.htmlAllowExternalImages
import com.luckyagent.android.data.openui.htmlBaseUrl
import com.luckyagent.android.data.openui.htmlDataPatch
import com.luckyagent.android.data.openui.htmlInitialState
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.data.openui.OpenUiChartDraft
import com.luckyagent.android.data.openui.OpenUiChartScreen
import com.luckyagent.android.data.openui.chartContract
import com.luckyagent.android.data.openui.failed
import com.luckyagent.android.data.openui.loading
import com.luckyagent.android.data.openui.onServerFrame
import com.luckyagent.android.data.openui.chartRange
import com.luckyagent.android.data.openui.chartSeries
import com.luckyagent.android.data.openui.draft
import com.luckyagent.android.data.openui.optionsFor
import com.luckyagent.android.data.openui.withField
import com.luckyagent.android.data.openui.toAction
import com.luckyagent.android.data.openui.heading
import com.luckyagent.android.data.openui.openUiChartApplyValues
import com.luckyagent.android.data.openui.openUiChartBrush
import com.luckyagent.android.data.openui.openUiChartHit
import com.luckyagent.android.data.openui.openUiChartKind
import com.luckyagent.android.data.openui.openUiChartMixHit
import com.luckyagent.android.data.openui.openUiChartReadout
import com.luckyagent.android.data.openui.openUiChartWindow
import com.luckyagent.android.data.openui.openUiListDetail
import com.luckyagent.android.data.openui.openUiMixKinds
import com.luckyagent.android.data.openui.openUiTableSort
import com.luckyagent.android.data.openui.openUiTableSortCycle
import com.luckyagent.android.data.openui.OpenUiTableSortMode
import com.luckyagent.android.data.openui.OpenUiActionCollapsedItems
import com.luckyagent.android.data.openui.OpenUiActionExpandedItems
import com.luckyagent.android.data.openui.OpenUiListCollapsedItems
import com.luckyagent.android.data.openui.OpenUiListExpandedItems
import com.luckyagent.android.data.openui.OpenUiTableCollapsedRows
import com.luckyagent.android.data.openui.OpenUiTableExpandedRows
import com.luckyagent.android.data.openui.listItems
import com.luckyagent.android.data.openui.openUiActionItems
import com.luckyagent.android.data.openui.openUiActionsInteractive
import com.luckyagent.android.data.openui.mapPoints
import com.luckyagent.android.data.openui.openUiLatToTileY
import com.luckyagent.android.data.openui.openUiLonToTileX
import com.luckyagent.android.data.openui.openUiMapTiles
import com.luckyagent.android.data.openui.openUiColumnWidthDp
import com.luckyagent.android.data.openui.openUiDisplayUnits
import com.luckyagent.android.data.openui.string
import com.luckyagent.android.data.openui.stringList
import com.luckyagent.android.data.openui.tableGrid
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.IonPalette
import com.luckyagent.android.ui.theme.ionPalette
import com.luckyagent.android.ui.theme.tabularDigits
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive

private val IonControlShape = RoundedCornerShape(8.dp)

internal fun shouldRenderOuterNodeHeading(node: OpenUiNode): Boolean = !node.isHtmlSandbox()

internal fun shouldShowTreeStreamingLabel(isStreaming: Boolean, nodes: List<OpenUiNode>): Boolean =
    isStreaming && nodes.none { it.isHtmlSandbox() }

private fun isImageCreditUrlOrPath(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return true
    val lower = trimmed.lowercase()
    return lower.startsWith("http://") ||
        lower.startsWith("https://") ||
        lower.startsWith("data:") ||
        lower.startsWith("file://") ||
        trimmed.startsWith("/") ||
        lower.startsWith("workspace/") ||
        trimmed.contains("://")
}

internal fun openUiImageFooterText(node: OpenUiNode): String? {
    val caption = node.props.string("caption")?.trim()?.takeIf { it.isNotEmpty() }
    val credit = node.props.string("credit")
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !isImageCreditUrlOrPath(it) }
    val parts = listOfNotNull(caption, credit).distinct()
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun openUiSecondaryTextStyle(): TextStyle {
    val base = MaterialTheme.typography.bodySmall
    val scale = if (base.fontSize.value > 0f) base.fontSize.value / 12f else 1f
    return base.copy(
        fontSize = (13f * scale).sp,
        lineHeight = (18f * scale).sp,
    )
}

internal fun shouldRenderCartesianAxes(kinds: List<String>): Boolean =
    !(kinds.firstOrNull() == "pie" && kinds.size <= 1)

internal fun formatPieSliceReadout(
    label: String,
    seriesName: String,
    value: Float,
    total: Float,
    unit: String,
): String {
    val primaryLabel = label.trim().ifBlank { seriesName.trim() }
    val extraSeries = if (label.trim().isNotBlank() && seriesName.trim() != primaryLabel) seriesName.trim() else ""
    val base = openUiChartReadout(primaryLabel, extraSeries, value, unit)
    if (total <= 0f || value.isNaN() || value < 0f) return base
    val pct = (value / total * 100f).coerceIn(0f, 100f)
    val pctText = if (pct == pct.toInt().toFloat()) "${pct.toInt()}%" else "%.1f%%".format(pct)
    return if (base.isBlank()) pctText else "$base ($pctText)"
}

internal fun openUiActionBlockReason(
    treeState: String,
    streaming: Boolean,
    isHistoricalTurn: Boolean,
    wsConnected: Boolean,
    inFlightAction: Boolean,
    node: OpenUiNode,
): String? = when {
    streaming || treeState.equals("streaming", ignoreCase = true) -> "正在生成中，请稍候"
    isHistoricalTurn -> "历史对话中的交互已锁定"
    !wsConnected -> "未连接服务器，无法发送"
    inFlightAction -> "上一条操作正在发送，请稍候"
    node.isHtmlSandbox() && !node.canSendSandboxAction() -> "该组件当前为只读"
    node.type == "Actions" && !node.canSendAction() -> "该组件当前不可发送"
    else -> null
}

internal fun openUiActionsAreChips(node: OpenUiNode, allItems: List<OpenUiActionItem>): Boolean {
    if (allItems.isEmpty()) return false
    return when (node.actionsVariant()) {
        "quick_reply", "chips" -> true
        "" -> allItems.all { item -> !item.label.contains('\n') && openUiDisplayUnits(item.label) <= 10 }
        else -> false
    }
}

private val webSurfaceTypes = setOf("Html", "WebWidget", "Svg")

@Composable
internal fun OpenUiTree(
    tree: OpenUiDelta,
    interactive: Boolean,
    onAction: (widgetId: String, label: String) -> Unit = { _, _ -> },
    selectedWidgetId: String? = null,
    selectedWidgetIds: Map<String, String> = emptyMap(),
    onNodeAction: (nodeId: String, widgetId: String, label: String) -> Unit = { _, widgetId, label ->
        onAction(widgetId, label)
    },
    imageHeaders: Map<String, String> = emptyMap(),
    imageBaseUrl: String = "",
    onNotice: (String) -> Unit = {},
    onChartApply: (widgetId: String, values: Map<String, String>, chart: OpenUiAction?) -> Boolean = { _, _, _ -> false },
    chartServerError: String? = null,
    chartServerErrors: Map<String, String> = emptyMap(),
    active: Boolean = true,
    isHistoricalTurn: Boolean = false,
    inFlightAction: Boolean = false,
    wsConnected: Boolean = true,
    streaming: Boolean = false,
    actionBlockReason: String? = null,
    readWidgetState: (widgetId: String) -> String? = { null },
    writeWidgetState: (widgetId: String, stateJson: String) -> Boolean = { _, _ -> true },
    onStructuredAction: (OpenUiAction) -> Boolean = { false },
    onOpenUiInvoke: ((OpenUiHostCall) -> Unit)? = null,
    session: OpenUiSession? = null,
    messageId: String = "",
    visible: (() -> Boolean)? = null,
) {
    if (tree.nodes.isEmpty()) return
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val ion = ionPalette(CloverTheme.isDark)
    val isStreaming = streaming || tree.state.equals("streaming", ignoreCase = true)
    val measureNodes = session != null && tree.nodes.count { it.type in webSurfaceTypes } > 1
    val canAct = interactive && !isStreaming && wsConnected
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (shouldShowTreeStreamingLabel(isStreaming, tree.nodes)) {
            Text(
                "生成中",
                style = openUiSecondaryTextStyle(),
                color = ion.text3,
            )
        }
        tree.nodes.forEachIndexed { index, node ->
            if (index > 0) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(ion.line))
            }
            val nodeKey = openUiNodeKey(tree.treeId, node.id)
            val resolvedSelectedId = selectedWidgetIds[nodeKey] ?: selectedWidgetId
            val resolvedChartError = chartServerErrors[nodeKey] ?: chartServerError
            val resolvedBlockReason = actionBlockReason ?: openUiActionBlockReason(
                treeState = tree.state,
                streaming = isStreaming,
                isHistoricalTurn = isHistoricalTurn,
                wsConnected = wsConnected,
                inFlightAction = inFlightAction,
                node = node,
            )
            val entry = remember(session, messageId, tree.treeId, node) {
                if (session == null || messageId.isBlank() || tree.treeId.isBlank() || node.id.isBlank()) null
                else session.entry(OpenUiAddress(messageId, tree.treeId, node.id), node)
            }
            if (entry != null) SideEffect { entry.session.register(entry) }
            // Let an already-rendered row rejoin even during a fling. New heavy content
            // still waits for the settled visibility signal, including lazy prefetch.
            val inViewport by remember(visible) { derivedStateOf { visible?.invoke() ?: true } }
            key(session, messageId, tree.treeId, node.id, entry) {
                // A single list item can itself contain many screens of WebWidgets.
                val trackBounds = measureNodes && node.type in webSurfaceTypes
                var onScreen by remember(trackBounds) { mutableStateOf(!trackBounds) }
                val surfaceLive = lifecycle.isAtLeast(Lifecycle.State.STARTED) && onScreen &&
                    if (visible != null && entry?.loaded == true) inViewport else active
                Column(
                    modifier = if (trackBounds) Modifier.onGloballyPositioned {
                        onScreen = !it.boundsInWindow().isEmpty
                    } else Modifier,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (shouldRenderOuterNodeHeading(node)) {
                        NodeHeading(node, ion)
                    }
                    val prompt = node.props.string("prompt") ?: node.props.string("question")
                    if (node.type == "Actions" && !prompt.isNullOrBlank() && prompt != node.heading()) {
                        Text(prompt, color = ion.text3, style = openUiSecondaryTextStyle())
                    }
                    val actionsWaiting = tree.state == "waiting_input" && node.type == "Actions"
                    val body: @Composable () -> Unit = {
                        CompositionLocalProvider(LocalOpenUiNativeState provides entry?.native) {
                            OpenUiNodeView(
                                entry = entry,
                                treeId = tree.treeId,
                                treeState = tree.state,
                                node = node,
                                interactive = canAct,
                                selectedWidgetId = resolvedSelectedId,
                                onAction = { widgetId, label -> onNodeAction(node.id, widgetId, label) },
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBaseUrl,
                                ion = ion,
                                onNotice = onNotice,
                                onChartApply = onChartApply,
                                chartServerError = resolvedChartError,
                                active = surfaceLive,
                                isHistoricalTurn = isHistoricalTurn,
                                inFlightAction = inFlightAction,
                                streaming = isStreaming,
                                actionBlockReason = resolvedBlockReason,
                                readWidgetState = readWidgetState,
                                writeWidgetState = writeWidgetState,
                                onStructuredAction = onStructuredAction,
                                onOpenUiInvoke = onOpenUiInvoke,
                            )
                        }
                    }
                    if (actionsWaiting) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 8.dp)) {
                            Box(
                                Modifier
                                    .padding(top = 2.dp, bottom = 2.dp)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(ion.clay),
                            )
                            Box(Modifier.weight(1f).padding(start = 12.dp)) { body() }
                        }
                    } else {
                        body()
                    }
                }
            }
        }
    }
}

@Composable
private fun NodeHeading(node: OpenUiNode, ion: IonPalette) {
    val title = node.heading()
    val note = if (node.type == "Image") null else node.caption()
    if (title == null && note == null) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (title != null) {
            Text(title, color = ion.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
        }
        if (note != null) {
            Text(note, color = ion.text3, style = openUiSecondaryTextStyle())
        }
    }
}

@Composable
private fun OpenUiNodeView(
    entry: OpenUiEntry?,
    treeId: String,
    treeState: String,
    node: OpenUiNode,
    interactive: Boolean,
    selectedWidgetId: String?,
    onAction: (String, String) -> Unit,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    ion: IonPalette,
    onNotice: (String) -> Unit = {},
    onChartApply: (widgetId: String, values: Map<String, String>, chart: OpenUiAction?) -> Boolean = { _, _, _ -> false },
    chartServerError: String? = null,
    active: Boolean = true,
    isHistoricalTurn: Boolean = false,
    inFlightAction: Boolean = false,
    streaming: Boolean = false,
    actionBlockReason: String? = null,
    readWidgetState: (widgetId: String) -> String? = { null },
    writeWidgetState: (widgetId: String, stateJson: String) -> Boolean = { _, _ -> true },
    onStructuredAction: (OpenUiAction) -> Boolean = { false },
    onOpenUiInvoke: ((OpenUiHostCall) -> Unit)? = null,
) {
    when (node.type) {
        "Table" -> OpenUiTable(node, ion)
        "List" -> OpenUiList(node, ion)
        "Chart" -> OpenUiChart(
            node = node,
            ion = ion,
            onNotice = onNotice,
            onChartApply = onChartApply,
            chartServerError = chartServerError,
            interactive = interactive,
            isHistoricalTurn = isHistoricalTurn,
            inFlightAction = inFlightAction,
            actionBlockReason = actionBlockReason,
        )
        "Map" -> OpenUiMap(node, ion)
        "Citation" -> OpenUiCitation(node, ion)
        "Image" -> {
            val alt = node.props.string("alt").orEmpty()
            MarkdownImage(
                source = node.props.string("src").orEmpty(),
                alt = alt,
                headers = imageHeaders,
                baseUrl = imageBaseUrl,
            )
            openUiImageFooterText(node)?.let { footer ->
                Text(
                    footer,
                    color = ion.text3,
                    style = openUiSecondaryTextStyle(),
                )
            }
        }
        "Svg" -> {
            val markup = node.props.string("markup").orEmpty()
            val configuration = LocalConfiguration.current
            val viewport = configuration.screenHeightDp.toFloat()
            val svgKey = remember(markup, configuration.screenWidthDp, configuration.screenHeightDp) {
                LazyUiHeightCache.svgKey(
                    source = markup,
                    screenWidthDp = configuration.screenWidthDp,
                    viewportDp = configuration.screenHeightDp,
                    scope = "openui",
                )
            }
            val cachedHeightDp = remember(svgKey, active) { LazyUiHeightCache.get(svgKey) }
            val state = LocalOpenUiNativeState.current
            var document by remember(state, markup) { mutableStateOf(state?.svg?.get()) }
            var parsed by remember(state, markup) { mutableStateOf(document != null) }
            LaunchedEffect(state, markup, active) {
                if (active && !parsed) {
                    document = withContext(Dispatchers.Default) { staticSvgDocument(markup) }
                    state?.svg = document?.let { java.lang.ref.WeakReference(it) }
                    parsed = true
                }
            }
            val svg = document
            if (svg != null || (!parsed && cachedHeightDp != null)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(IonControlShape)
                        .background(ion.header)
                        .padding(8.dp),
                ) {
                    if (svg != null && active) {
                        InlineSvgPreview(source = markup, svg = svg, cacheScope = "openui", entry = entry)
                    } else if (svg != null) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val widthDp = maxWidth.value.takeIf { it > 0f } ?: 320f
                            val reservedDp = if (svg.frame != null) {
                                svgCardHeight(svg.frame, widthDp, viewport)
                            } else {
                                cachedHeightDp
                            }
                            HeavyBlockPlaceholder(
                                label = "示意图离屏，滚回来再画",
                                reservedHeight = reservedDp?.dp,
                            )
                        }
                    } else {
                        HeavyBlockPlaceholder(
                            label = if (active) "示意图加载中…" else "示意图离屏，滚回来再画",
                            reservedHeight = cachedHeightDp?.dp,
                        )
                    }
                }
            } else {
                Text("示意图", color = ion.text2, style = MaterialTheme.typography.bodySmall)
            }
        }
        "Markdown" -> MarkdownText(
            markdown = node.props.string("text").orEmpty(),
            color = ion.text,
            active = active,
        )
        "Actions" -> OpenUiActions(
            node = node,
            treeState = treeState,
            interactive = interactive,
            isHistoricalTurn = isHistoricalTurn,
            inFlightAction = inFlightAction,
            selectedWidgetId = selectedWidgetId,
            onAction = onAction,
            ion = ion,
        )
        "Html", "WebWidget" -> {
            val canWrite = active && interactive && !isHistoricalTurn && !inFlightAction && node.canSendSandboxAction()
            val gate = remember(treeId, node) { CardConfirmation() }
            DisposableEffect(gate, canWrite) {
                gate.active = canWrite
                onDispose {
                    gate.active = false
                    gate.decide(false)
                }
            }
            // Function references to a local function may compare equal after the node changes.
            // Hand both WebViews a new callback carrying the current node and confirmation gate.
            val invokeHost: (String, String, (Result<String>) -> Unit) -> Unit =
                remember(node, gate, onOpenUiInvoke) {
                    { op, params, reply ->
                        if (onOpenUiInvoke == null) {
                            reply(Result.failure(IllegalStateException("当前组件未启用宿主机调用")))
                        } else {
                            onOpenUiInvoke(OpenUiHostCall(node, op, params, gate::confirm, reply))
                        }
                    }
                }
            OpenUiHtmlSandbox(
                entry = entry,
                treeId = treeId,
                nodeId = node.id,
                source = node.htmlSource(),
                baseUrl = node.htmlBaseUrl().ifBlank { imageBaseUrl },
                authBaseUrl = imageBaseUrl,
                dataPatch = node.htmlDataPatch(),
                initialState = node.htmlInitialState(),
                allowExternalImages = node.htmlAllowExternalImages(),
                canSendAction = canWrite,
                active = active,
                streaming = streaming,
                actionBlockReason = actionBlockReason,
                headers = imageHeaders,
                readWidgetState = { id -> readWidgetState(entry?.storageKey ?: id) },
                writeWidgetState = { id, raw -> writeWidgetState(entry?.storageKey ?: id, raw) },
                onStructuredAction = { action ->
                    if (OpenUiHostRpcDispatcher.isDeterministicAction(action)) {
                        if (onOpenUiInvoke == null || !canWrite || action.widgetId != node.id) {
                            false
                        } else {
                            invokeHost(action.operation, OpenUiHostRpcDispatcher.actionParams(action).toString()) { result ->
                                result.onFailure { onNotice(it.message ?: "操作失败") }
                            }
                            true
                        }
                    } else {
                        onStructuredAction(action.copy(treeId = treeId.ifBlank { action.treeId }))
                    }
                },
                onNotice = onNotice,
                onOpenUiInvoke = invokeHost,
            )
            gate.pending?.let { prompt ->
                AlertDialog(
                    onDismissRequest = { gate.decide(false) },
                    title = { Text(prompt.title) },
                    text = {
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            Text("卡片请求在已连接的电脑上执行以下操作。")
                            Text(prompt.details, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = canWrite, onClick = { gate.decide(true) }) { Text("确认执行") }
                    },
                    dismissButton = { TextButton(onClick = { gate.decide(false) }) { Text("取消") } },
                )
            }
        }
        else -> {}
    }
}

private class CardConfirmation {
    class Prompt(val title: String, val details: String, val result: CompletableDeferred<Boolean>)

    var active = false
    var pending by mutableStateOf<Prompt?>(null)
        private set

    suspend fun confirm(title: String, details: String): Boolean {
        if (!active || pending != null) return false
        val prompt = Prompt(title, details, CompletableDeferred())
        pending = prompt
        return try {
            prompt.result.await() && active
        } finally {
            if (pending === prompt) pending = null
        }
    }

    fun decide(approved: Boolean) {
        pending?.result?.complete(approved && active)
    }
}

@Composable
private fun OpenUiTable(node: OpenUiNode, ion: IonPalette) {
    val columns = node.props.stringList("columns")
    val state = rememberOpenUiNativeState(node.id)
    var expanded by state.expanded
    var sortColumn by state.sortColumn
    var sortMode by state.sortMode
    val (rawGrid, extra) = node.tableGrid(if (expanded) OpenUiTableExpandedRows else OpenUiTableCollapsedRows)
    val grid = openUiTableSort(rawGrid, headerRow = columns.isNotEmpty(), column = sortColumn, mode = sortMode)
    if (grid.isEmpty()) return
    val colCount = grid.maxOf { it.size }
    val numeric = List(colCount) { col ->
        val body = if (columns.isNotEmpty()) grid.drop(1) else grid
        body.count { it.getOrNull(col)?.trim()?.toFloatOrNull() != null } >= (body.size / 2).coerceAtLeast(1)
    }
    val widths = List(colCount) { col ->
        openUiColumnWidthDp(grid, col).dp
    }
    val totalWidthDp = tableTotalWidthDp(widths, dividerThickness = 0.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(LocalOpenUiNativeState.current?.tableScroll ?: rememberScrollState()),
    ) {
        Column(Modifier.width(totalWidthDp)) {
            grid.forEachIndexed { row, cells ->
                val header = row == 0 && columns.isNotEmpty()
                Row {
                    repeat(colCount) { col ->
                        val mark = if (header && sortColumn == col) {
                            when (sortMode) {
                                OpenUiTableSortMode.Asc -> " ↑"
                                OpenUiTableSortMode.Desc -> " ↓"
                                OpenUiTableSortMode.None -> ""
                            }
                        } else ""
                        Text(
                            cells.getOrNull(col).orEmpty() + mark,
                            color = if (header && sortColumn == col && sortMode != OpenUiTableSortMode.None) ion.clayEmphasis else if (header) ion.text3 else ion.text,
                            style = when {
                                header -> openUiSecondaryTextStyle()
                                numeric[col] -> MaterialTheme.typography.bodySmall.tabularDigits()
                                else -> MaterialTheme.typography.bodySmall
                            },
                            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
                            textAlign = if (numeric[col] && !header) TextAlign.End else TextAlign.Start,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(widths[col])
                                .then(if (header) Modifier.clickable {
                                    if (sortColumn == col) sortMode = openUiTableSortCycle(sortMode) else {
                                        sortColumn = col
                                        sortMode = OpenUiTableSortMode.Asc
                                    }
                                } else Modifier)
                                .padding(end = 12.dp, top = if (header) 0.dp else 11.dp, bottom = if (header) 8.dp else 11.dp),
                        )
                    }
                }
                val rule = if (header) ion.lineStrong else ion.line
                val lastBody = row == grid.lastIndex
                if (!lastBody) {
                    Box(Modifier.width(totalWidthDp).height(1.dp).background(rule))
                }
            }
            if (extra > 0 && !expanded) {
                Text(
                    "其余 $extra 行",
                    color = ion.clayEmphasis,
                    style = openUiSecondaryTextStyle().copy(fontWeight = FontWeight.Medium),
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .clickable { expanded = true },
                )
            } else if (extra > 0) {
                Text(
                    "仍有 $extra 行未显示",
                    color = ion.text3,
                    style = openUiSecondaryTextStyle(),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OpenUiList(node: OpenUiNode, ion: IonPalette) {
    val state = rememberOpenUiNativeState(node.id)
    var expanded by state.expanded
    var openDetail by state.openDetails
    val (items, extra) = node.listItems(if (expanded) OpenUiListExpandedItems else OpenUiListCollapsedItems)
    val details = node.props["items"]?.jsonArray.orEmpty()
    Column {
        items.forEachIndexed { i, item ->
            val detail = openUiListDetail(details.getOrNull(i), item)
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(ion.line))
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (!detail.isNullOrBlank()) Modifier.clickable {
                        openDetail = if (i in openDetail) openDetail - i else openDetail + i
                    } else Modifier)
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .padding(top = 7.dp)
                        .size(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(ion.text3),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item, color = ion.text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    if (!detail.isNullOrBlank() && i in openDetail) {
                        Text(detail, color = ion.text2, style = openUiSecondaryTextStyle())
                    }
                }
            }
        }
        if (extra > 0 && !expanded) {
            Text(
                "其余 $extra 项",
                color = ion.clayEmphasis,
                style = openUiSecondaryTextStyle().copy(fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clickable { expanded = true },
            )
        } else if (extra > 0) {
            Text("仍有 $extra 项未显示", color = ion.text3, style = openUiSecondaryTextStyle())
        }
    }
}

@Composable
private fun OpenUiCitation(node: OpenUiNode, ion: IonPalette) {
    val source = node.props.string("source").orEmpty()
    val title = node.props.string("title") ?: node.props.string("label")
    val label = title ?: source.ifBlank { "来源" }
    val host = sourceHost(source)
    val url = source.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    val handler = LocalUriHandler.current
    val line = if (host != null && host != label) "$label · $host" else label
    Row(
        Modifier
            .then(if (url != null) Modifier.clickable { runCatching { handler.openUri(url) } } else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ion.clay),
            contentAlignment = Alignment.Center,
        ) {
            Text((host ?: label).take(1).uppercase(), color = ion.onClay, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
        Text(
            line,
            color = ion.text2,
            style = openUiSecondaryTextStyle(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun sourceHost(source: String): String? {
    if (!source.startsWith("http://") && !source.startsWith("https://")) return null
    return source.substringAfter("://").substringBefore("/").substringBefore("?").ifBlank { null }
}

private val chartKindChips = listOf(
    "bar" to "柱",
    "line" to "折",
    "area" to "面积",
    "pie" to "饼",
    "scatter" to "散点",
    "mix" to "混",
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun OpenUiChart(
    node: OpenUiNode,
    ion: IonPalette,
    onNotice: (String) -> Unit,
    onChartApply: (widgetId: String, values: Map<String, String>, chart: OpenUiAction?) -> Boolean,
    chartServerError: String? = null,
    interactive: Boolean = true,
    isHistoricalTurn: Boolean = false,
    inFlightAction: Boolean = false,
    actionBlockReason: String? = null,
) {
    val rawSeries = node.chartSeries().filter { it.values.isNotEmpty() }
    val contract = node.chartContract()
    val canMutate = interactive && !isHistoricalTurn && !inFlightAction
    var chartDraft by remember(node.id, contract?.dataVersion) {
        mutableStateOf<OpenUiChartDraft?>(null)
    }
    var chartPhase by remember(node.id, contract?.dataVersion) { mutableStateOf("complete") }
    var chartMessage by remember(node.id, contract?.dataVersion) { mutableStateOf("") }
    LaunchedEffect(contract, chartServerError) {
        val current = contract ?: return@LaunchedEffect
        val updated = OpenUiChartScreen(
            chart = current,
            draft = chartDraft,
            phase = chartPhase,
            message = chartMessage,
        ).onServerFrame(OpenUiDelta(treeId = "", state = "complete", nodes = listOf(node)), chartServerError)
        chartPhase = updated.phase
        chartMessage = updated.message
        chartDraft = updated.draft
    }
    val unit = node.props.string("unit").orEmpty()
    val fullLabels = node.props.stringList("labels").ifEmpty { node.props.stringList("categories") }
    val pointCount = rawSeries.maxOfOrNull { it.values.size } ?: 0
    val sliceCount = rawSeries.firstOrNull()?.values?.size ?: 0
    val pieSum = rawSeries.firstOrNull()?.values?.sum() ?: 0f
    val resolvedKind = openUiChartKind(node.props.string("kind").orEmpty(), sliceCount, pieSum)
    val usable = rawSeries.any { ser -> ser.values.any { !it.isNaN() && it != 0f } }
    if (rawSeries.isEmpty() || pointCount == 0 || !usable) {
        Text("没有可显示的数据", color = ion.text2, style = MaterialTheme.typography.bodySmall)
        return
    }
    val range = node.chartRange()
    val display = rememberOpenUiNativeState(node.id).chart(resolvedKind, range?.value ?: pointCount.toFloat())
    var chosenKind by display.chosenKind
    var window by display.window
    var brushOrigin by display.brushOrigin
    val windowSize = window.toInt().coerceIn(1, pointCount)
    val tailStart = (brushOrigin ?: (pointCount - windowSize)).coerceIn(0, (pointCount - windowSize).coerceAtLeast(0))
    val cropped = rawSeries.map { ser ->
        val values = ser.values.drop(tailStart).take(windowSize)
        ser.copy(values = values, xs = ser.xs.drop(tailStart).take(values.size))
    }
    val labels = List(windowSize) { i -> fullLabels.getOrElse(tailStart + i) { "" } }
    var hidden by display.hidden
    val visible = cropped.mapIndexedNotNull { index, ser -> if (index in hidden) null else index to ser }
    val drawSliceCount = visible.firstOrNull()?.second?.values?.size ?: 0
    val drawPieSum = visible.firstOrNull()?.second?.values?.sum() ?: 0f
    val drawKinds = openUiMixKinds(chosenKind, resolvedKind, visible.map { it.second.kind }).map { raw ->
        openUiChartKind(raw, drawSliceCount, drawPieSum)
    }
    val pieIsolated = drawKinds.size == 1 && drawKinds.first() == "pie" &&
        (chosenKind == "pie" || visible.any { it.second.kind == "pie" } || chosenKind == "mix")
    val cartesian = drawKinds.none { it == "pie" }
    var readout by display.readout
    var hit by display.hit
    // Only a completed selection survives recycling, never a drag in progress.
    var brush by remember(node.id, windowSize, chosenKind) { mutableStateOf<Pair<Int, Int>?>(null) }
    val colors = ion.series
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.combinedClickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null,
            onClick = {},
            onLongClick = {
                if (canMutate && contract != null && contract.editable && contract.fields.isNotEmpty()) {
                    chartDraft = contract.draft(chartDraft?.fields.orEmpty())
                } else if (!canMutate && contract != null && contract.editable && contract.fields.isNotEmpty()) {
                    actionBlockReason?.let(onNotice)
                }
            },
        ),
    ) {
        if (chartPhase == "loading" || (chartPhase == "error" && chartMessage.isNotBlank())) {
            Text(
                if (chartPhase == "loading") "正在计算" else chartMessage,
                color = if (chartPhase == "error") ion.clayEmphasis else ion.text2,
                style = openUiSecondaryTextStyle(),
            )
        }
        chartDraft?.takeIf { contract != null && contract.fields.isNotEmpty() && chartPhase != "loading" }?.let { draft ->
            ChartParameterDialog(
                note = contract?.note.orEmpty(),
                fields = contract?.fields.orEmpty(),
                draft = draft,
                ion = ion,
                canApply = canMutate,
                errorMessage = if (chartPhase == "error") chartMessage else "",
                onChange = { chartDraft = it },
                onCancel = { chartDraft = null },
                onApply = {
                    if (!canMutate) {
                        val reason = actionBlockReason ?: "当前不可提交"
                        chartPhase = "error"
                        chartMessage = reason
                        onNotice(reason)
                        return@ChartParameterDialog
                    }
                    val sent = onChartApply(
                        node.id,
                        draft.applyValues(),
                        draft.toAction("", node.id, java.util.UUID.randomUUID().toString()),
                    )
                    if (sent) {
                        chartPhase = "loading"
                        chartMessage = ""
                    } else {
                        val reason = actionBlockReason ?: "无法发给模型"
                        chartPhase = "error"
                        chartMessage = reason
                        onNotice(reason)
                    }
                },
            )
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 24.dp), contentAlignment = Alignment.CenterStart) {
            if (!readout.isNullOrBlank()) {
                Text(
                    readout.orEmpty(),
                    color = ion.clayEmphasis,
                    style = openUiSecondaryTextStyle().tabularDigits(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    "点击图表元素查看数值",
                    color = ion.text3,
                    style = openUiSecondaryTextStyle(),
                    maxLines = 1,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chartKindChips.forEach { (id, label) ->
                val selected = chosenKind == id
                Text(
                    label,
                    color = if (selected) ion.onClay else ion.text2,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .heightIn(min = 24.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) ion.clay else ion.raised)
                        .border(1.dp, if (selected) ion.clay else ion.lineStrong, RoundedCornerShape(999.dp))
                        .clickable {
                            chosenKind = id
                            readout = null
                            hit = null
                            brush = null
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cropped.forEachIndexed { i, ser ->
                val off = i in hidden
                Row(
                    Modifier.clickable {
                        hidden = if (off) hidden - i else hidden + i
                        readout = null
                        hit = null
                        brush = null
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (off) ion.lineStrong else if (i == 0) ion.clay else colors[i % colors.size]),
                    )
                    Text(
                        ser.name,
                        color = if (off) ion.text3 else if (i == 0) ion.clayEmphasis else ion.text2,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        if (visible.isEmpty()) {
            Text("没有可显示的数据", color = ion.text2, style = MaterialTheme.typography.bodySmall)
        } else {
            OpenUiChartCanvas(
                kinds = if (pieIsolated) listOf("pie") else drawKinds,
                series = if (pieIsolated) visible.take(1).map { it.second } else visible.map { it.second },
                colorIndexes = if (pieIsolated) visible.take(1).map { it.first } else visible.map { it.first },
                labels = labels,
                unit = unit,
                ion = ion,
                hit = hit,
                brush = if (cartesian) brush else null,
                onReadout = { seriesIndex, index ->
                    if (seriesIndex < 0 || index < 0) {
                        readout = null
                        hit = null
                        brush = null
                        return@OpenUiChartCanvas
                    }
                    val drawn = visible.getOrNull(seriesIndex)?.second ?: return@OpenUiChartCanvas
                    val value = drawn.values.getOrNull(index) ?: return@OpenUiChartCanvas
                    if (pieIsolated) {
                        val sliceLabel = labels.getOrElse(index) { "" }
                        val total = drawn.values.sumOf { if (it.isNaN() || it < 0f) 0.0 else it.toDouble() }.toFloat()
                        readout = formatPieSliceReadout(sliceLabel, drawn.name, value, total, unit)
                    } else {
                        val label = labels.getOrElse(index) { "" }
                        readout = openUiChartReadout(label, drawn.name, value, unit)
                    }
                    hit = seriesIndex to index
                },
                onBrush = { span, released ->
                    if (!cartesian) return@OpenUiChartCanvas
                    if (!released) {
                        brush = span
                        return@OpenUiChartCanvas
                    }
                    brush = null
                    readout = null
                    hit = null
                    if (span == null) return@OpenUiChartCanvas
                    val (start, count) = openUiChartBrush(span.first, span.second, labels.size.coerceAtLeast(1))
                    if (count >= labels.size && start == 0) return@OpenUiChartCanvas
                    brushOrigin = (tailStart + start).coerceIn(0, (pointCount - 1).coerceAtLeast(0))
                    window = count.toFloat().coerceAtLeast(1f)
                },
            )
            val ticks = chartAxisLabels(labels)
            if (shouldRenderCartesianAxes(if (pieIsolated) listOf("pie") else drawKinds) && ticks.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    ticks.forEach { label ->
                        Text(label, color = ion.text3, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (range != null && pointCount > 1) {
            val intervals = (((range.max - range.min) / range.step).toInt()).coerceAtLeast(1)
            Slider(
                value = window.coerceIn(range.min, range.max.coerceAtMost(pointCount.toFloat())),
                onValueChange = {
                    window = it
                    brushOrigin = null
                    readout = null
                    hit = null
                    brush = null
                },
                valueRange = range.min..range.max.coerceAtLeast(range.min),
                steps = (intervals - 1).coerceIn(0, (pointCount - 2).coerceAtLeast(0)),
            )
            if (contract?.mode != "data") {
                Text(
                    "应用这些参数",
                    color = if (canMutate) ion.text else ion.text3,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(ion.raised)
                        .border(1.dp, if (canMutate) ion.lineStrong else ion.line, RoundedCornerShape(999.dp))
                        .clickable(enabled = canMutate) {
                            val values = openUiChartApplyValues(
                                window = windowSize,
                                kind = chosenKind,
                                start = if (cartesian) brushOrigin else null,
                            )
                            val chart = contract?.let {
                                OpenUiAction(
                                    treeId = "",
                                    widgetId = node.id,
                                    values = values,
                                    actionId = java.util.UUID.randomUUID().toString(),
                                    chartId = it.chartId,
                                    schemaVersion = it.schemaVersion,
                                    dataVersion = it.dataVersion,
                                    operation = "apply",
                                )
                            }
                            val sent = onChartApply(node.id, values, chart)
                            if (!sent) onNotice(actionBlockReason ?: "无法发给模型")
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ChartParameterDialog(
    note: String,
    fields: List<com.luckyagent.android.data.openui.OpenUiChartField>,
    draft: OpenUiChartDraft,
    ion: IonPalette,
    canApply: Boolean = true,
    errorMessage: String = "",
    onChange: (OpenUiChartDraft) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(ion.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("图表参数", color = ion.text, style = MaterialTheme.typography.titleSmall)
            if (note.isNotBlank()) {
                Text(note, color = ion.text2, style = MaterialTheme.typography.bodySmall)
            }
            if (errorMessage.isNotBlank()) {
                Text(errorMessage, color = ion.clayEmphasis, style = openUiSecondaryTextStyle())
            }
            fields.forEach { field ->
                Text(field.label, color = if (field.agentFilled) ion.clay else ion.text, style = openUiSecondaryTextStyle())
                val options = field.optionsFor(field.type)
                if (options.isEmpty()) {
                    Text(draft.fields[field.id].orEmpty().ifBlank { "未填" }, color = ion.text2, style = MaterialTheme.typography.bodySmall)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { option ->
                            val selected = draft.fields[field.id] == option
                            Text(
                                option,
                                color = if (selected) ion.onClay else ion.text,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) ion.clay else ion.raised)
                                    .clickable { onChange(draft.withField(field.id, option)) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("取消", color = ion.text2, modifier = Modifier.clickable(onClick = onCancel).padding(8.dp))
                Text(
                    "应用",
                    color = if (canApply) ion.clay else ion.text3,
                    modifier = Modifier.clickable(enabled = canApply, onClick = onApply).padding(8.dp),
                )
            }
        }
    }
}

private fun chartAxisLabels(labels: List<String>): List<String> {
    val present = labels.filter { it.isNotBlank() }
    if (present.size <= 8) return present
    val step = ((present.size + 7) / 8).coerceAtLeast(1)
    return present.filterIndexed { index, _ -> index % step == 0 }
}

@Composable
private fun OpenUiChartCanvas(
    kinds: List<String>,
    series: List<com.luckyagent.android.data.openui.OpenUiChartSeries>, // visible series in draw order
    colorIndexes: List<Int>,
    labels: List<String>,
    unit: String,
    ion: IonPalette,
    hit: Pair<Int, Int>? = null,
    brush: Pair<Int, Int>? = null,
    onReadout: (seriesIndex: Int, index: Int) -> Unit,
    onBrush: (span: Pair<Int, Int>?, released: Boolean) -> Unit = { _, _ -> },
) {
    val showAxes = shouldRenderCartesianAxes(kinds)
    val pie = !showAxes
    val rightSeries = remember(series, kinds) {
        series.filterIndexed { i, _ -> kinds.getOrElse(i) { "bar" } != "pie" && series.getOrNull(i)?.yAxis == "right" }
    }
    val leftScale = remember(series, kinds, rightSeries) {
        val leftSeries = series.filterIndexed { i, _ -> kinds.getOrElse(i) { "bar" } != "pie" && series.getOrNull(i)?.yAxis != "right" }
        val leftFinite = (if (rightSeries.isEmpty()) series else leftSeries.ifEmpty { series }).flatMap { it.values }.filter { !it.isNaN() }
        val lMax = (leftFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val lMin = (leftFinite.minOrNull() ?: 0f).coerceAtMost(0f)
        val lSpan = (lMax - lMin).let { if (it == 0f) 1f else it }
        Triple(lMin, lMax, lSpan)
    }
    val rightScale = remember(rightSeries) {
        val rightFinite = rightSeries.flatMap { it.values }.filter { !it.isNaN() }
        val rMax = (rightFinite.maxOrNull() ?: 0f).coerceAtLeast(0f)
        val rMin = (rightFinite.minOrNull() ?: 0f).coerceAtMost(0f)
        val rSpan = (rMax - rMin).let { if (it == 0f) 1f else it }
        Triple(rMin, rMax, rSpan)
    }
    val (leftMin, leftMax, leftSpan) = leftScale
    val (rightMin, rightMax, rightSpan) = rightScale
    val groups = remember(series) { series.maxOf { it.values.size }.coerceAtLeast(1) }
    val barIndexes = remember(kinds) { kinds.mapIndexedNotNull { i, kind -> if (kind == "bar") i else null } }
    val scatterIndexes = remember(kinds) { kinds.mapIndexedNotNull { i, kind -> if (kind == "scatter") i else null } }
    val pathIndexes = remember(kinds) { kinds.mapIndexedNotNull { i, kind -> if (kind == "line" || kind == "area") i else null } }
    val density = LocalDensity.current
    val crosshairDash = remember(density) {
        val segment = with(density) { 4.dp.toPx() }
        PathEffect.dashPathEffect(floatArrayOf(segment, segment))
    }
    val chartLinePaths = remember(pathIndexes.size) { List(pathIndexes.size) { Path() } }
    val chartFillPaths = remember(pathIndexes.size) { List(pathIndexes.size) { Path().apply { fillType = PathFillType.NonZero } } }
    val colors = ion.series
    val mid = leftMin + leftSpan / 2f
    Row(Modifier.fillMaxWidth().height(148.dp)) {
        if (showAxes) {
            Column(
                Modifier.width(44.dp).fillMaxHeight().padding(bottom = 8.dp, top = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text(chartTickLabel(leftMax, unit), color = ion.text3, style = MaterialTheme.typography.labelSmall.tabularDigits(), textAlign = TextAlign.End, maxLines = 1)
                Text(formatChartTick(mid), color = ion.text3, style = MaterialTheme.typography.labelSmall.tabularDigits(), textAlign = TextAlign.End, maxLines = 1)
                Text(formatChartTick(leftMin), color = ion.text3, style = MaterialTheme.typography.labelSmall.tabularDigits(), textAlign = TextAlign.End, maxLines = 1)
            }
        }
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .let { if (showAxes) it.padding(start = 8.dp) else it }
                .pointerInput(kinds, groups, series, pie) {
                    if (!pie) {
                        var anchor = 0
                        var span = 0 to 0
                        detectDragGestures(
                            onDragStart = { offset ->
                                val pad = 8.dp.toPx()
                                val w = (size.width - pad).coerceAtLeast(1f)
                                val x = ((offset.x - pad) / w).coerceIn(0f, 0.999999f)
                                anchor = (x * groups).toInt().coerceIn(0, groups - 1)
                                span = anchor to anchor
                                onBrush(span, false)
                            },
                            onDrag = { change, _ ->
                                val pad = 8.dp.toPx()
                                val w = (size.width - pad).coerceAtLeast(1f)
                                val x = ((change.position.x - pad) / w).coerceIn(0f, 0.999999f)
                                val index = (x * groups).toInt().coerceIn(0, groups - 1)
                                span = anchor to index
                                onBrush(span, false)
                            },
                            onDragEnd = { onBrush(span, true) },
                            onDragCancel = { onBrush(null, true) },
                        )
                    }
                }
                .pointerInput(kinds, groups, series, pie) {
                    detectTapGestures { offset ->
                        val tapX: Float
                        val tapY: Float
                        val yAxes = series.map { it.yAxis }
                        if (pie) {
                            val pad = 8.dp.toPx()
                            val diameter = (minOf(size.width, size.height) - pad * 2f - 12.dp.toPx()).coerceAtLeast(24f)
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            tapX = 0.5f + (offset.x - cx) / diameter
                            tapY = 0.5f + (offset.y - cy) / diameter
                        } else {
                            val pad = 8.dp.toPx()
                            val w = (size.width - pad).coerceAtLeast(1f)
                            val h = (size.height - pad * 2).coerceAtLeast(1f)
                            tapX = (offset.x - pad) / w
                            tapY = (offset.y - pad) / h
                        }
                        val nonNullYAxes = yAxes.map { it.orEmpty() }
                        val hit = if (kinds.size > 1 && kinds.toSet().size > 1) {
                            openUiChartMixHit(kinds, groups, tapX, tapY, series.map { it.values }, series.map { it.xs }, nonNullYAxes)
                        } else {
                            openUiChartHit(
                                kind = kinds.firstOrNull() ?: "bar",
                                seriesCount = series.size,
                                groups = groups,
                                tapX = tapX,
                                tapY = tapY,
                                values = series.map { it.values },
                                xs = series.map { it.xs },
                                yAxes = nonNullYAxes,
                            )
                        }
                        if (hit == null) onReadout(-1, -1) else onReadout(hit.first, hit.second)
                    }
                },
        ) {
            val pad = 8.dp.toPx()
            val w = size.width - pad
            val h = size.height - pad * 2
            val originX = pad
            val originY = pad + h
            val min = leftMin
            val span = leftSpan
            val zeroY = originY - ((0f - min) / span) * h
            if (!pie) {
                drawLine(ion.line, Offset(originX, pad), Offset(originX, originY), strokeWidth = 1.dp.toPx())
                drawLine(ion.line, Offset(originX, pad), Offset(originX + w, pad), strokeWidth = 1.dp.toPx())
                drawLine(ion.line, Offset(originX, originY - h / 2f), Offset(originX + w, originY - h / 2f), strokeWidth = 1.dp.toPx())
                drawLine(ion.line, Offset(originX, zeroY), Offset(originX + w, zeroY), strokeWidth = 1.dp.toPx())
                drawLine(ion.lineStrong, Offset(originX, originY), Offset(originX + w, originY), strokeWidth = 1.dp.toPx())
            }
            fun colorAt(s: Int): Color {
                val index = colorIndexes.getOrElse(s) { s }
                return if (index == 0) ion.clay else colors[index % colors.size]
            }
            fun scaleOf(s: Int): Triple<Float, Float, Float> {
                val right = series.getOrNull(s)?.yAxis == "right" && rightSeries.isNotEmpty()
                return if (right) Triple(rightMin, rightMax, rightSpan) else Triple(leftMin, leftMax, leftSpan)
            }
            if (!pie && brush != null) {
                val a = minOf(brush.first, brush.second).coerceIn(0, groups - 1)
                val b = maxOf(brush.first, brush.second).coerceIn(0, groups - 1)
                val slot = w / groups
                drawRoundRect(
                    ion.clay.copy(alpha = 0.18f),
                    Offset(originX + a * slot, pad),
                    Size(slot * (b - a + 1), h),
                    CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
            }
            if (pie) {
                val slices = series.first().values.map { if (it.isNaN() || it < 0f) 0f else it }
                val total = slices.sum().coerceAtLeast(0.0001f)
                val diameter = (minOf(size.width, size.height) - pad * 2f - 12.dp.toPx()).coerceAtLeast(24f)
                val baseTopLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val pieSize = Size(diameter, diameter)
                var start = -90f
                slices.forEachIndexed { i, v ->
                    val sweep = 360f * (v / total)
                    val marked = hit?.first == 0 && hit.second == i
                    val shift = if (marked) 6.dp.toPx() else 0f
                    val angle = Math.toRadians((start + sweep / 2f).toDouble())
                    val sliceTopLeft = Offset(
                        baseTopLeft.x + kotlin.math.cos(angle).toFloat() * shift,
                        baseTopLeft.y + kotlin.math.sin(angle).toFloat() * shift,
                    )
                    val sliceColor = if (i == 0) ion.clay else colors[i % colors.size]
                    drawArc(
                        color = sliceColor,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = true,
                        topLeft = sliceTopLeft,
                        size = pieSize,
                        style = Fill,
                    )
                    if (slices.size > 1) {
                        drawArc(
                            color = ion.surface,
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = true,
                            topLeft = sliceTopLeft,
                            size = pieSize,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                    if (marked) {
                        drawArc(
                            color = ion.text,
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = true,
                            topLeft = sliceTopLeft,
                            size = pieSize,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    start += sweep
                }
            } else {
                val slot = w / groups
                val inner = slot * 0.72f
                val gap = 2.dp.toPx()
                val barW = ((inner - gap * (barIndexes.size - 1).coerceAtLeast(0)) / barIndexes.size.coerceAtLeast(1)).coerceAtLeast(3f)
                val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                barIndexes.forEachIndexed { order, s ->
                    val ser = series.getOrNull(s) ?: return@forEachIndexed
                    val (sMin, _, sSpan) = scaleOf(s)
                    val sZero = originY - ((0f - sMin) / sSpan) * h
                    ser.values.forEachIndexed { i, v ->
                        if (v.isNaN()) return@forEachIndexed
                        val y = originY - ((v - sMin) / sSpan) * h
                        val top = minOf(y, sZero)
                        val bh = kotlin.math.abs(sZero - y).coerceAtLeast(1f)
                        val x = originX + i * slot + (slot - inner) / 2 + order * (barW + gap)
                        val marked = hit?.first == s && hit.second == i
                        drawRoundRect(if (marked) ion.clayEmphasis else colorAt(s), Offset(x, top), Size(barW, bh), radius)
                    }
                }
                if (scatterIndexes.isNotEmpty()) {
                    val finiteX = scatterIndexes.flatMap { s ->
                        val ser = series.getOrNull(s) ?: return@flatMap emptyList()
                        ser.values.mapIndexedNotNull { i, v ->
                            if (v.isNaN()) null else ser.xs.getOrNull(i)?.takeUnless { it.isNaN() } ?: i.toFloat()
                        }
                    }
                    val minX = finiteX.minOrNull() ?: 0f
                    val spanX = ((finiteX.maxOrNull() ?: minX) - minX).let { if (it == 0f) 1f else it }
                    fun plotX(ser: com.luckyagent.android.data.openui.OpenUiChartSeries, i: Int): Float {
                        val rawX = ser.xs.getOrNull(i)?.takeUnless { it.isNaN() } ?: i.toFloat()
                        return originX + w * ((rawX - minX) / spanX)
                    }
                    scatterIndexes.forEach { s ->
                        val ser = series.getOrNull(s) ?: return@forEach
                        val (sMin, _, sSpan) = scaleOf(s)
                        ser.values.forEachIndexed { i, v ->
                            if (v.isNaN()) return@forEachIndexed
                            val marked = hit?.first == s && hit.second == i
                            val x = plotX(ser, i)
                            val y = originY - ((v - sMin) / sSpan) * h
                            drawCircle(if (marked) ion.clayEmphasis else colorAt(s), radius = if (marked) 6.dp.toPx() else 3.5.dp.toPx(), center = Offset(x, y))
                        }
                    }
                }
                val denom = (groups - 1).coerceAtLeast(1)
                pathIndexes.forEachIndexed { pathSlot, s ->
                    val ser = series.getOrNull(s) ?: return@forEachIndexed
                    val kind = kinds.getOrElse(s) { "line" }
                    val (sMin, _, sSpan) = scaleOf(s)
                    val sZero = originY - ((0f - sMin) / sSpan) * h
                    val path = chartLinePaths[pathSlot].apply { reset() }
                    val fill = chartFillPaths[pathSlot].apply { reset() }
                    ser.values.forEachIndexed { i, v ->
                        val value = if (v.isNaN()) sMin else v
                        val x = originX + w * i / denom
                        val y = originY - ((value - sMin) / sSpan) * h
                        if (i == 0) {
                            path.moveTo(x, y)
                            fill.moveTo(x, sZero)
                            fill.lineTo(x, y)
                        } else {
                            path.lineTo(x, y)
                            fill.lineTo(x, y)
                        }
                        val marked = hit?.first == s && hit.second == i
                        drawCircle(if (marked) ion.clayEmphasis else colorAt(s), radius = if (marked) 6.dp.toPx() else 3.dp.toPx(), center = Offset(x, y))
                    }
                    if (ser.values.isNotEmpty()) {
                        val lastX = originX + w * ser.values.lastIndex / denom
                        fill.lineTo(lastX, sZero)
                        fill.close()
                    }
                    if (kind == "area") {
                        drawPath(
                            path = fill,
                            brush = Brush.verticalGradient(
                                colors = listOf(colorAt(s).copy(alpha = 0.28f), colorAt(s).copy(alpha = 0.02f)),
                                startY = pad,
                                endY = originY,
                            ),
                        )
                    }
                    drawPath(
                        path = path,
                        color = colorAt(s),
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                hit?.let { (s, i) ->
                    if (kinds.getOrElse(s) { "" } == "bar") return@let
                    val x = if (kinds.getOrElse(s) { "" } == "scatter") {
                        val ser = series.getOrNull(s) ?: return@let
                        val finiteX = scatterIndexes.flatMap { si ->
                            val row = series.getOrNull(si) ?: return@flatMap emptyList()
                            row.values.mapIndexedNotNull { pi, v ->
                                if (v.isNaN()) null else row.xs.getOrNull(pi)?.takeUnless { it.isNaN() } ?: pi.toFloat()
                            }
                        }
                        val minX = finiteX.minOrNull() ?: 0f
                        val spanX = ((finiteX.maxOrNull() ?: minX) - minX).let { if (it == 0f) 1f else it }
                        val rawX = ser.xs.getOrNull(i)?.takeUnless { it.isNaN() } ?: i.toFloat()
                        originX + w * ((rawX - minX) / spanX)
                    } else {
                        originX + w * i / denom
                    }
                    drawLine(
                        ion.lineStrong,
                        Offset(x, pad),
                        Offset(x, originY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = crosshairDash,
                    )
                }
            }
        }
    }
}

private fun chartTickLabel(value: Float, unit: String): String {
    val number = formatChartTick(value)
    return if (unit.isBlank()) number else "$number $unit"
}

private fun formatChartTick(value: Float): String =
    if (value == value.toLong().toFloat()) value.toLong().toString() else "%.1f".format(value)

private fun formatCoord(value: Double): String = "%.2f".format(value)

private fun openUiMapPinOffset(
    lng: Double,
    lat: Double,
    width: Float,
    height: Float,
    tileZ: Int?,
    tileMinX: Int?,
    tileMinY: Int?,
    tileCols: Int,
    tileRows: Int,
    minLat: Double,
    maxLat: Double,
    minLng: Double,
    maxLng: Double,
    pad: Float,
): Pair<Float, Float> {
    if (tileZ != null && tileMinX != null && tileMinY != null && tileCols > 0 && tileRows > 0) {
        val x = ((openUiLonToTileX(lng, tileZ) - tileMinX) / tileCols.toDouble()).toFloat() * width
        val y = ((openUiLatToTileY(lat, tileZ) - tileMinY) / tileRows.toDouble()).toFloat() * height
        return x to y
    }
    val dLat = (maxLat - minLat).let { if (it == 0.0) 1.0 else it }
    val dLng = (maxLng - minLng).let { if (it == 0.0) 1.0 else it }
    val plotW = (width - pad * 2).coerceAtLeast(1f)
    val plotH = (height - pad * 2).coerceAtLeast(1f)
    return (pad + (((lng - minLng) / dLng) * plotW).toFloat()) to
        (pad + plotH - (((lat - minLat) / dLat) * plotH).toFloat())
}

@Composable
private fun OpenUiMapTileImage(url: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    val painter = rememberAsyncImagePainter(
        model = ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .build(),
    )
    if (painter.state is AsyncImagePainter.State.Success) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

@Composable
private fun OpenUiMap(node: OpenUiNode, ion: IonPalette) {
    val points = node.mapPoints()
    if (points.isEmpty()) {
        Text("地图", color = ion.text2, style = MaterialTheme.typography.bodySmall)
        return
    }
    val state = rememberOpenUiNativeState(node.id)
    var selected by state.selectedPoint
    var expanded by state.expanded
    val located = points.mapIndexedNotNull { index, point ->
        if (point.lat != null && point.lng != null) index to point else null
    }
    val shown = if (expanded) points.take(OpenUiListExpandedItems) else points.take(OpenUiListCollapsedItems)
    val extra = (points.size - shown.size).coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (located.size >= 1) {
            val minLat = located.minOf { it.second.lat!! }
            val maxLat = located.maxOf { it.second.lat!! }
            val minLng = located.minOf { it.second.lng!! }
            val maxLng = located.maxOf { it.second.lng!! }
            val tiles = openUiMapTiles(located.map { it.second })
            val tileZ = tiles.firstOrNull()?.z
            val tileMinX = tiles.minOfOrNull { it.x }
            val tileMaxX = tiles.maxOfOrNull { it.x }
            val tileMinY = tiles.minOfOrNull { it.y }
            val tileMaxY = tiles.maxOfOrNull { it.y }
            val tileCols = if (tileMinX != null && tileMaxX != null) tileMaxX - tileMinX + 1 else 0
            val tileRows = if (tileMinY != null && tileMaxY != null) tileMaxY - tileMinY + 1 else 0
            val pin = ion.clay
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
            if (tileCols > 0 && tileRows > 0 && tileMinX != null && tileMinY != null) {
                Column(Modifier.fillMaxSize()) {
                    for (row in 0 until tileRows) {
                        Row(Modifier.weight(1f).fillMaxWidth()) {
                            for (col in 0 until tileCols) {
                                val tile = tiles.firstOrNull { it.x == tileMinX + col && it.y == tileMinY + row }
                                OpenUiMapTileImage(
                                    url = tile?.url,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .fillMaxSize()
                    .pointerInput(located, tiles, minLat, maxLat, minLng, maxLng) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            var best = -1
                            var bestDist = Float.POSITIVE_INFINITY
                            located.forEach { (index, p) ->
                                val (x, y) = openUiMapPinOffset(
                                    p.lng!!,
                                    p.lat!!,
                                    w,
                                    h,
                                    tileZ,
                                    tileMinX,
                                    tileMinY,
                                    tileCols,
                                    tileRows,
                                    minLat,
                                    maxLat,
                                    minLng,
                                    maxLng,
                                    14.dp.toPx(),
                                )
                                val dist = (offset.x - x) * (offset.x - x) + (offset.y - y) * (offset.y - y)
                                if (dist < bestDist) {
                                    bestDist = dist
                                    best = index
                                }
                            }
                            val hitRadius = 18.dp.toPx()
                            selected = if (best >= 0 && bestDist <= hitRadius * hitRadius) best else null
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                located.forEach { (index, p) ->
                    val marked = index == selected
                    val (x, y) = openUiMapPinOffset(
                        p.lng!!,
                        p.lat!!,
                        w,
                        h,
                        tileZ,
                        tileMinX,
                        tileMinY,
                        tileCols,
                        tileRows,
                        minLat,
                        maxLat,
                        minLng,
                        maxLng,
                        14.dp.toPx(),
                    )
                    val color = if (marked) ion.clayEmphasis else pin
                    drawCircle(color = color.copy(alpha = 0.22f), radius = if (marked) 14.dp.toPx() else 9.dp.toPx(), center = Offset(x, y))
                    drawCircle(color = color, radius = if (marked) 6.dp.toPx() else 4.dp.toPx(), center = Offset(x, y))
                }
            }
            }
            Text("© OpenStreetMap", color = ion.text3, style = openUiSecondaryTextStyle())
            Text(
                "${located.size} 个点 · ${formatCoord(minLat)}–${formatCoord(maxLat)}",
                color = ion.text3,
                style = openUiSecondaryTextStyle(),
            )
        }
        val handler = LocalUriHandler.current
        shown.forEachIndexed { index, p ->
            val coord = listOfNotNull(p.lat, p.lng).joinToString(", ")
            val label = if (coord.isBlank()) p.name else "${p.name}  $coord"
            val geo = if (p.lat != null && p.lng != null) "geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}(${p.name})" else null
            val marked = index == selected
            Text(
                label,
                color = if (marked) ion.clayEmphasis else ion.text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (marked) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.clickable {
                    selected = index
                    if (geo != null) runCatching { handler.openUri(geo) }
                },
            )
        }
        if (extra > 0 && !expanded) {
            Text(
                "其余 $extra 个点",
                color = ion.clayEmphasis,
                style = openUiSecondaryTextStyle().copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.clickable { expanded = true },
            )
        } else if (extra > 0) {
            Text("仍有 $extra 个点未显示", color = ion.text3, style = openUiSecondaryTextStyle())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenUiActions(
    node: OpenUiNode,
    treeState: String,
    interactive: Boolean,
    isHistoricalTurn: Boolean,
    inFlightAction: Boolean,
    selectedWidgetId: String?,
    onAction: (String, String) -> Unit,
    ion: IonPalette,
) {
    var expanded by rememberOpenUiNativeState(node.id).expanded
    val allItems = node.actionItems()
    val (items, extra) = openUiActionItems(allItems, if (expanded) OpenUiActionExpandedItems else OpenUiActionCollapsedItems)
    val isQuickReply = node.actionsVariant() == "quick_reply"
    val effectiveSelectedId = selectedWidgetId ?: node.actionsPreselectedId()
    val singleUse = node.actionsSingleUse()
    val canSend = interactive &&
        node.canSendAction() &&
        openUiActionsInteractive(
            treeState = treeState,
            isHistoricalTurn = isHistoricalTurn,
            selectedId = effectiveSelectedId,
            singleUse = singleUse,
            inFlight = inFlightAction,
        )
    val chips = openUiActionsAreChips(node, allItems)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chips) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    val isSelected = effectiveSelectedId == item.id
                    val borderColor = when {
                        isSelected -> ion.clay
                        !canSend -> ion.line
                        isQuickReply -> ion.clay.copy(alpha = 0.45f)
                        else -> ion.lineStrong
                    }
                    val container = when {
                        isSelected -> ion.clay
                        isQuickReply -> ion.header
                        else -> ion.raised
                    }
                    Button(
                        onClick = { if (canSend) onAction(item.id, item.label) },
                        enabled = canSend,
                        modifier = Modifier.heightIn(min = 32.dp).semantics { selected = isSelected },
                        shape = RoundedCornerShape(CloverRadii.Pill),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = container,
                            contentColor = if (isSelected) ion.onClay else ion.text,
                            disabledContainerColor = if (isSelected) ion.clay else container,
                            disabledContentColor = if (isSelected) ion.onClay else ion.text3,
                        ),
                        border = BorderStroke(1.dp, borderColor),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isSelected) Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                item.label,
                                style = if (isQuickReply) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (inFlightAction && isSelected) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                    color = ion.onClay,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item ->
                    val isSelected = effectiveSelectedId == item.id
                    Button(
                        onClick = { if (canSend) onAction(item.id, item.label) },
                        enabled = canSend,
                        modifier = Modifier.fillMaxWidth().semantics { selected = isSelected },
                        shape = RoundedCornerShape(CloverRadii.Nested),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) ion.clay else ion.raised,
                            contentColor = if (isSelected) ion.onClay else ion.text,
                            disabledContainerColor = if (isSelected) ion.clay else ion.raised,
                            disabledContentColor = if (isSelected) ion.onClay else ion.text3,
                        ),
                        border = if (isSelected) BorderStroke(1.dp, ion.clay) else BorderStroke(1.dp, if (canSend) ion.lineStrong else ion.line),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isSelected) Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                Text(
                                    item.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Start,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.hint.isNotBlank()) {
                                    Text(
                                        item.hint,
                                        style = openUiSecondaryTextStyle(),
                                        textAlign = TextAlign.Start,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isSelected) ion.onClay.copy(alpha = 0.82f) else ion.text3,
                                    )
                                }
                            }
                            if (inFlightAction && isSelected) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.6.dp,
                                    color = ion.onClay,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (inFlightAction && items.none { it.id == effectiveSelectedId }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = ion.text3,
                )
                Text("发送中…", color = ion.text3, style = openUiSecondaryTextStyle())
            }
        }
        if (extra > 0 && !expanded) {
            Text(
                "其余 $extra 项",
                color = ion.clayEmphasis,
                style = openUiSecondaryTextStyle().copy(fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clickable { expanded = true },
            )
        } else if (extra > 0) {
            Text("仍有 $extra 项未显示", color = ion.text3, style = openUiSecondaryTextStyle())
        }
    }
}
