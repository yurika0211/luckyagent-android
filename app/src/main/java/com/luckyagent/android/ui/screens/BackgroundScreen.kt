package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.AutonomyTaskDetail
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.AutonomyWorker
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.BackgroundFilter
import com.luckyagent.android.ui.components.BackgroundBlackboardCanvas
import com.luckyagent.android.ui.components.CardTitleRow
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverMasterDetailLayout
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.CloverSegmentedRow
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.HideSessionCardDialog
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.WorkspaceSkeletonList
import com.luckyagent.android.ui.components.WorkspaceSkeletonStyle
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.graph.localizedBoardPriority
import com.luckyagent.android.ui.graph.localizedHeartbeatMode
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun visibleBackgroundTasks(state: AppUiState): List<AutonomyTaskSummary> {
    val query = state.backgroundQuery.trim().lowercase()
    val sessionId = state.settings.sessionId
    return state.backgroundTasks.filter { task ->
        if (hiddenSessionCard(state.hiddenSessionCards, sessionId, SessionCardKind.Background, task.id)) return@filter false
        val matchesFilter = when (state.backgroundFilter) {
            BackgroundFilter.All -> true
            BackgroundFilter.Ready -> task.state.equals("ready", ignoreCase = true)
            BackgroundFilter.Running -> task.state.equals("in_progress", ignoreCase = true)
            BackgroundFilter.Blocked -> task.state.equals("blocked", ignoreCase = true)
            BackgroundFilter.Done -> task.state.equals("done", ignoreCase = true)
        }
        val matchesQuery = query.isBlank() || listOf(
            task.id,
            task.title,
            task.description,
            task.priority,
            task.state,
            task.assignedTo.orEmpty(),
            task.tags.joinToString(" "),
        ).any { value -> value.lowercase().contains(query) }
        matchesFilter && matchesQuery
    }
}

@Composable
fun BackgroundScreen(state: AppUiState, vm: AppViewModel) {
    val tasks = remember(state.backgroundTasks, state.backgroundFilter, state.backgroundQuery, state.hiddenSessionCards, state.settings.sessionId) {
        visibleBackgroundTasks(state)
    }
    val detail = state.selectedBackgroundTask
    val activeBgId = state.selectedBackgroundTaskId ?: detail?.task?.id

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useMasterDetail = maxWidth >= 760.dp
        val showSingleDetailHeader = !useMasterDetail && detail != null
        val masterDetailSelected = if (useMasterDetail) activeBgId else detail?.task?.id
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                eyebrow = "后台运行",
                title = if (showSingleDetailHeader) "后台任务详情" else appDestinationTitle(AppDestination.Background),
                subtitle = if (showSingleDetailHeader) {
                    detail!!.task.id
                } else {
                    if (state.backgroundDashboard == null) "正在获取后台状态" else
                        "${state.backgroundDashboard.workers.size} 个执行节点 · ${state.backgroundTasks.size} 项任务" +
                            if (state.backgroundPolling) " · 自动更新" else ""
                },
                onBack = if (showSingleDetailHeader) vm::clearSelectedBackgroundTask else ({ vm.navigate(AppDestination.Chat) }),
                actions = {
                    IconButton(onClick = {
                        if (showSingleDetailHeader) {
                            vm.selectBackgroundTask(detail!!.task.id)
                        } else {
                            vm.refreshBackground()
                            activeBgId?.let { vm.selectBackgroundTask(it) }
                        }
                    }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新后台黑板")
                    }
                },
            )

            CloverMasterDetailLayout(
                selectedItem = masterDetailSelected,
                useMasterDetail = useMasterDetail,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                emptyDetailTitle = "选择一个后台任务",
                emptyDetailBody = "在左侧黑板或任务列表中点选任务，即可查看执行详情、检查点与关联操作。",
                masterContent = { applyHorizontalInsets ->
                    BackgroundListContent(
                        state = state,
                        tasks = tasks,
                        vm = vm,
                        selectedTaskId = activeBgId,
                        showInlineDetailStatus = !useMasterDetail,
                        applyHorizontalInsets = applyHorizontalInsets,
                    )
                },
                detailContent = { itemId, applyHorizontalInsets ->
                    val currentDetail = detail?.takeIf { it.task.id == itemId }
                    when {
                        currentDetail != null -> {
                            BackgroundDetailContent(
                                state = state,
                                task = currentDetail.task,
                                vm = vm,
                                applyHorizontalInsets = applyHorizontalInsets,
                            )
                        }
                        state.backgroundDetailLoading -> {
                            WorkspaceSkeletonList(
                                style = WorkspaceSkeletonStyle.Card,
                                rows = 3,
                                contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
                            )
                        }
                        state.backgroundDetailError != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets)),
                            ) {
                                ErrorLine(state.backgroundDetailError, Modifier.padding(horizontal = 0.dp))
                                LoadFailedState("后台任务详情", { vm.selectBackgroundTask(itemId) })
                            }
                        }
                        detail != null -> {
                            BackgroundDetailContent(
                                state = state,
                                task = detail.task,
                                vm = vm,
                                applyHorizontalInsets = applyHorizontalInsets,
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun BackgroundListContent(
    state: AppUiState,
    tasks: List<AutonomyTaskSummary>,
    vm: AppViewModel,
    selectedTaskId: String?,
    showInlineDetailStatus: Boolean,
    applyHorizontalInsets: Boolean,
) {
    val colors = CloverTheme.colors
    val horizontalInsets = if (applyHorizontalInsets) LocalContentHorizontalInsets.current else WindowInsets(0, 0, 0, 0)
    var canvasView by rememberSaveable { mutableStateOf(true) }
    var showFilters by rememberSaveable {
        mutableStateOf(state.backgroundFilter != BackgroundFilter.All || state.backgroundQuery.isNotBlank())
    }
    val hasFilter = state.backgroundFilter != BackgroundFilter.All || state.backgroundQuery.isNotBlank()
    Column(Modifier.fillMaxSize()) {
        state.backgroundError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }
        if (showInlineDetailStatus && state.backgroundDetailLoading && state.selectedBackgroundTask == null) {
            Text("正在加载任务详情…", color = colors.textSecondary, modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp))
        }
        if (showInlineDetailStatus) {
            state.backgroundDetailError?.takeIf { state.selectedBackgroundTask == null }?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(horizontalInsets)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CloverSegmentedRow(
                options = listOf(true to "画布", false to "列表"),
                selected = canvasView,
                onSelect = { canvasView = it },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { showFilters = !showFilters }) {
                Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (hasFilter) "筛选中" else "筛选")
            }
        }

        if (showFilters) {
            val filters = listOf(
                BackgroundFilter.All to "全部",
                BackgroundFilter.Ready to "待处理",
                BackgroundFilter.Running to "运行中",
                BackgroundFilter.Blocked to "阻塞",
                BackgroundFilter.Done to "已完成",
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalInsets),
            ) {
                items(filters, key = { it.first.name }) { (filter, label) ->
                    FilterChip(
                        selected = state.backgroundFilter == filter,
                        onClick = { vm.setBackgroundFilter(filter) },
                        label = { Text(label) },
                    )
                }
            }

            CloverSearchField(
                query = state.backgroundQuery,
                onQueryChange = vm::updateBackgroundQuery,
                placeholder = "搜索任务、执行节点或状态",
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalInsets)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (canvasView) {
            BackgroundBlackboardCanvas(
                dashboard = state.backgroundDashboard,
                tasks = tasks,
                loading = state.backgroundLoading,
                onOpenTask = vm::selectBackgroundTask,
                onOpenSession = vm::openBackgroundSession,
                modifier = Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets).navigationBarsPadding(),
            )
            return@Column
        }

        when {
            state.backgroundLoading && state.backgroundDashboard == null -> {
                WorkspaceSkeletonList(
                    style = WorkspaceSkeletonStyle.Card,
                    rows = 4,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.windowInsetsPadding(horizontalInsets),
                )
            }
            !state.backgroundLoading && state.backgroundError != null &&
                state.backgroundDashboard == null && state.backgroundTasks.isEmpty() -> {
                LoadFailedState("后台任务", vm::refreshBackground, Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding())
            }
            !state.backgroundLoading && tasks.isEmpty() && state.backgroundDashboard == null -> {
                EmptyState(
                    title = if (state.backgroundTasks.isEmpty()) "还没有后台任务" else "没有匹配的后台任务",
                    body = if (state.backgroundTasks.isEmpty()) {
                        "聊天里交给后台继续的工作会出现在这里。"
                    } else {
                        "换个筛选条件，或回到聊天继续这一轮。"
                    },
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(AppDestination.Chat) },
                    icon = {
                        Icon(
                            Icons.Outlined.HourglassEmpty,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(48.dp),
                        )
                    },
                    centered = state.backgroundTasks.isEmpty(),
                )
            }
            else -> {
                LazyColumn(
                    contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "runtime-overview") {
                        BackgroundOverview(state, onOpenSettings = { vm.navigate(AppDestination.Settings) })
                    }
                    item(key = "runtime-workers") { BackgroundWorkers(state, vm) }
                    item(key = "runtime-heartbeat") { BackgroundHeartbeat(state) }
                    if (tasks.isEmpty()) item(key = "empty-tasks") {
                        Text("当前筛选范围内没有任务。", color = colors.textTertiary, modifier = Modifier.padding(12.dp))
                    }
                    items(tasks, key = { it.id }) { task ->
                        BackgroundTaskCard(
                            task,
                            selected = task.id == selectedTaskId,
                            onClick = { vm.selectBackgroundTask(task.id) },
                            onOpenSession = task.executionSession()?.let { { vm.openBackgroundSession(it) } },
                            onHide = { vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Background, task.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundOverview(state: AppUiState, onOpenSettings: () -> Unit) {
    val colors = CloverTheme.colors
    val dashboard = state.backgroundDashboard ?: return
    CloverCard(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackgroundStatusDot(if (dashboard.started) "running" else "stopped")
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("自主运行引擎", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(
                    if (dashboard.started) "执行节点正在监听并处理队列任务" else "运行引擎已停止，当前仅可查看历史状态",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            StatusChip(if (dashboard.started) "running" else "idle", if (dashboard.started) "运行中" else "已停止")
        }
        if (!dashboard.started) {
            TextButton(onClick = onOpenSettings) { Text("查看配置") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BackgroundMetric("待处理", dashboard.queue.ready.toString())
            BackgroundMetric("运行中", dashboard.queue.inProgress.toString())
            BackgroundMetric("阻塞", dashboard.queue.blocked.toString(), if (dashboard.queue.blocked > 0) colors.danger else colors.textSecondary)
            BackgroundMetric("已完成", dashboard.queue.done.toString(), colors.success)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BackgroundMetric("执行节点", "${dashboard.pool.busyWorkers}/${dashboard.pool.workerCount}")
            BackgroundMetric("空闲", dashboard.pool.idleWorkers.toString())
            Spacer(Modifier.weight(1f))
            Text("最近心跳 ${formatBackgroundTime(dashboard.lastHeartbeat)}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
        }
    }
}

@Composable
private fun BackgroundWorkers(state: AppUiState, vm: AppViewModel) {
    val workers = state.backgroundDashboard?.workers.orEmpty()
    if (workers.isEmpty()) return
    CloverCard(Modifier.padding(vertical = 2.dp)) {
        Text("执行节点", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = CloverTheme.colors.text)
        workers.forEach { worker ->
            BackgroundWorkerRow(worker, onOpenSession = vm::openBackgroundSession)
        }
    }
}

@Composable
private fun BackgroundWorkerRow(worker: AutonomyWorker, onOpenSession: (String?) -> Unit) {
    val colors = CloverTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        BackgroundStatusDot(worker.state)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(worker.id, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), fontWeight = FontWeight.SemiBold, color = colors.text)
            val currentTask = worker.currentTaskTitle?.takeIf { it.isNotBlank() }
                ?: worker.currentTaskId?.takeIf { it.isNotBlank() }
            Text(
                currentTask ?: "空闲等待",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StatusChip(worker.state.ifBlank { "idle" })
            Text("${worker.taskCount} 项任务", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
        }
    }
    worker.sessionId?.takeIf { it.isNotBlank() }?.let { sessionId ->
        TextButton(onClick = { onOpenSession(sessionId) }) {
            Text("打开节点会话")
        }
    }
}

@Composable
private fun BackgroundHeartbeat(state: AppUiState) {
    val colors = CloverTheme.colors
    val events = state.backgroundDashboard?.heartbeatEvents.orEmpty().takeLast(3).asReversed()
    if (events.isEmpty()) return
    CloverCard(Modifier.padding(vertical = 2.dp)) {
        Text("最近心跳", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        events.forEach { event ->
            Row(verticalAlignment = Alignment.Top) {
                BackgroundStatusDot(event.mode)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${localizedHeartbeatMode(event.mode)} · 拉取 ${event.tasksPulled} 项",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                    )
                    event.actions.firstOrNull()?.takeIf { it.isNotBlank() }?.let { action ->
                        Text(action, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(formatBackgroundTime(event.timestamp), style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundTaskCard(
    task: AutonomyTaskSummary,
    selected: Boolean = false,
    onClick: () -> Unit,
    onOpenSession: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    var confirmHide by remember { mutableStateOf(false) }
    if (confirmHide && onHide != null) {
        HideSessionCardDialog(
            name = "后台任务",
            onDismiss = { confirmHide = false },
            onConfirm = {
                confirmHide = false
                onHide()
            },
        )
    }
    CloverCard(onClick = onClick, selected = selected) {
        CardTitleRow(
            title = task.title.ifBlank { task.id },
            subtitle = task.id.takeIf { task.title.isNotBlank() },
            monospaceSubtitle = true,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onHide != null) {
                        IconButton(onClick = { confirmHide = true }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "隐藏后台任务", modifier = Modifier.size(18.dp), tint = colors.textTertiary)
                        }
                    }
                    StatusChip(task.state.ifBlank { "unknown" })
                }
            },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MetaChip(localizedBoardPriority(task.priority))
            task.assignedTo?.takeIf { it.isNotBlank() }?.let { MetaChip(it) }
            task.tags.firstOrNull()?.let { MetaChip(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BackgroundMetric("尝试", task.attempts.toString())
            if (task.retries > 0) BackgroundMetric("重试", task.retries.toString(), colors.danger)
            if (task.checkpointPresent) BackgroundMetric("检查点", "已保存", colors.accent)
            Spacer(Modifier.weight(1f))
            Text(formatBackgroundTime(task.lastActivityAt), style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
        }
        task.blockReason?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.danger, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        onOpenSession?.let { open ->
            TextButton(onClick = open, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("打开结果")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundDetailContent(
    state: AppUiState,
    task: AutonomyTaskDetail,
    vm: AppViewModel,
    applyHorizontalInsets: Boolean = true,
) {
    val colors = CloverTheme.colors
    LazyColumn(
        contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.backgroundDetailLoading) item { Text("正在刷新后台任务…", color = colors.textSecondary) }
        state.backgroundDetailError?.let { error -> item { ErrorLine(error, Modifier.padding(horizontal = 0.dp)) } }
        item {
            CloverCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackgroundStatusDot(task.state)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(task.title.ifBlank { task.id }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(task.id, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = colors.textTertiary)
                    }
                    StatusChip(task.state.ifBlank { "unknown" })
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetaChip(localizedBoardPriority(task.priority))
                    task.assignedTo?.takeIf { it.isNotBlank() }?.let { MetaChip(it) }
                    if (task.verified) MetaChip("已验证")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BackgroundMetric("尝试", task.attempts.toString())
                    BackgroundMetric("重试", task.retries.toString())
                    BackgroundMetric("续跑", task.continuations.toString())
                }
            }
        }
        task.description.takeIf { it.isNotBlank() }?.let { description ->
            item { BackgroundDetailPayload("任务描述", description) }
        }
        task.result?.takeIf { it.isNotBlank() }?.let { result ->
            item { BackgroundDetailPayload("执行结果", result) }
        }
        task.blockReason?.takeIf { it.isNotBlank() }?.let { reason ->
            item { BackgroundDetailPayload("阻塞原因", reason, colors.danger) }
        }
        task.error?.takeIf { it.isNotBlank() }?.let { error ->
            item { BackgroundDetailPayload("错误信息", error, colors.danger) }
        }
        if (task.acceptanceCriteria.isNotEmpty()) {
            item { BackgroundDetailPayload("验收标准", task.acceptanceCriteria.joinToString("\n")) }
        }
        if (task.operations.isNotEmpty()) {
            item { Text("关联操作", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text) }
            items(task.operations, key = { it.id }) { operation ->
                CloverCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackgroundStatusDot(operation.state)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(operation.name.ifBlank { operation.id }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
                            Text(operation.id, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = colors.textTertiary)
                        }
                        StatusChip(operation.state.ifBlank { "unknown" })
                    }
                    operation.resolvedBy?.takeIf { it.isNotBlank() }?.let {
                        Text("处理方：$it", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                    }
                }
            }
        }
        item {
            CloverCard {
                BackgroundDetailPayload("所属会话", task.sessionId ?: "—")
                task.executionSession()?.let { sessionId ->
                    TextButton(
                        onClick = { vm.openBackgroundSession(sessionId) },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("打开结果")
                    }
                } ?: Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                BackgroundDetailPayload("最近活动", formatBackgroundTime(task.lastActivityAt))
                BackgroundDetailPayload("检查点", if (task.checkpointPresent) "已保存 · ${formatBackgroundTime(task.checkpointAt)}" else "暂无检查点")
                task.verification?.takeIf { it.isNotBlank() }?.let { BackgroundDetailPayload("验证信息", it) }
            }
        }
        if (task.metadata.isNotEmpty()) {
            item { BackgroundDetailPayload("元数据", task.metadata.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
        }
    }
}

@Composable
private fun BackgroundMetric(label: String, value: String, color: Color = CloverTheme.colors.textSecondary) {
    val colors = CloverTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.labelMedium.tabularDigits(), color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BackgroundDetailPayload(label: String, value: String, color: Color = CloverTheme.colors.text) {
    val colors = CloverTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = color)
    }
}

@Composable
private fun BackgroundStatusDot(status: String) {
    val colors = CloverTheme.colors
    val normalized = status.lowercase()
    val color = when {
        normalized == "done" -> colors.success
        normalized == "blocked" -> colors.danger
        normalized == "stopped" -> colors.textTertiary
        else -> colors.accent
    }
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

internal fun formatBackgroundTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    return runCatching {
        Instant.parse(raw).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault()))
    }.getOrElse { raw.take(16).replace('T', ' ') }
}
