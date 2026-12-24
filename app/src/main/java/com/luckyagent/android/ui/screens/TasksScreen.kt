package com.luckyagent.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AssignmentLate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import com.luckyagent.android.BuildConfig
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.AgentMessage
import com.luckyagent.android.data.api.BlackboardEntry
import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskEvent
import com.luckyagent.android.data.api.TaskNode
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.data.api.isTerminalTaskStatus
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.TaskFilter
import com.luckyagent.android.ui.components.CardTitleRow
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverMasterDetailLayout
import com.luckyagent.android.ui.components.CloverSearchField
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
import com.luckyagent.android.ui.components.statusChipLabel
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun visibleTasks(state: AppUiState): List<TaskSummary> {
    val query = state.taskQuery.trim().lowercase()
    val sessionId = state.settings.sessionId
    return state.tasks.filter { task ->
        if (hiddenSessionCard(state.hiddenSessionCards, sessionId, SessionCardKind.Task, task.id)) return@filter false
        val status = task.status.lowercase()
        val matchesFilter = when (state.taskFilter) {
            TaskFilter.All -> true
            TaskFilter.Active -> status == "pending" || status == "running" || status == "blocked"
            TaskFilter.Completed -> status == "completed"
            TaskFilter.Failed -> status == "failed" || status == "timeout"
            TaskFilter.Cancelled -> status == "cancelled"
        }
        val matchesQuery = query.isBlank() || listOf(
            task.id,
            task.description,
            task.source,
            task.mode,
            task.status,
        ).any { it.lowercase().contains(query) }
        matchesFilter && matchesQuery
    }
}

@Composable
fun TasksScreen(state: AppUiState, vm: AppViewModel) {
    val tasks = remember(state.tasks, state.taskFilter, state.taskQuery, state.hiddenSessionCards, state.settings.sessionId) {
        visibleTasks(state)
    }

    val detail = state.selectedTask
    val selected = state.selectedTaskId != null
    val activeTaskId = state.selectedTaskId ?: detail?.root?.summary?.id
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useMasterDetail = maxWidth >= 760.dp
        val showSingleDetailHeader = !useMasterDetail && selected
        val masterDetailSelected = if (useMasterDetail) activeTaskId else state.selectedTaskId
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                eyebrow = "任务调度",
                title = if (showSingleDetailHeader) "任务详情" else appDestinationTitle(AppDestination.Tasks),
                subtitle = when {
                    showSingleDetailHeader && detail == null -> state.selectedTaskId.orEmpty()
                    showSingleDetailHeader && detail != null -> detail.root.summary.description.ifBlank { detail.root.summary.id }
                    state.taskPolling -> "正在跟踪进行中的任务"
                    else -> "由当前会话衍生的协作任务"
                },
                onBack = if (showSingleDetailHeader) vm::clearSelectedTask else ({ vm.navigate(AppDestination.Chat) }),
                actions = {
                    IconButton(onClick = {
                        if (showSingleDetailHeader) {
                            vm.refreshSelectedTask()
                        } else {
                            vm.refreshTasks()
                            if (selected) vm.refreshSelectedTask()
                        }
                    }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )

            CloverMasterDetailLayout(
                selectedItem = masterDetailSelected,
                useMasterDetail = useMasterDetail,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                emptyDetailTitle = "选择一个任务",
                emptyDetailBody = "在左侧任务列表中点选任意任务，即可在这里查看进度、步骤与关联对话。",
                masterContent = { applyHorizontalInsets ->
                    TaskListContent(
                        state = state,
                        tasks = tasks,
                        vm = vm,
                        selectedTaskId = activeTaskId,
                        applyHorizontalInsets = applyHorizontalInsets,
                    )
                },
                detailContent = { itemId, applyHorizontalInsets ->
                    Column(Modifier.fillMaxSize()) {
                        val visit = state.taskVisit
                        if (BuildConfig.FLUTTER_TASK_DETAIL) {
                            var enabled by remember(visit) { mutableStateOf(vm.taskTrialEnabled()) }
                            TextButton(
                                onClick = {
                                    enabled = !enabled
                                    vm.setTaskTrialEnabled(enabled)
                                },
                                modifier = Modifier.windowInsetsPadding(
                                    if (applyHorizontalInsets) LocalContentHorizontalInsets.current else WindowInsets(0, 0, 0, 0),
                                ),
                            ) {
                                Text(if (enabled) "关闭试用并切回原版" else "开启 Flutter 试用（下次进入生效）")
                            }
                        }
                        val snapshot = state.taskTrialSnapshot
                        if (BuildConfig.FLUTTER_TASK_DETAIL && snapshot != null && state.selectedTaskId == itemId) {
                            if (state.taskDetailLoading) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            state.taskDetailError?.let { ErrorLine(it) }
                            key(visit) {
                                FlutterTaskHost(
                                    snapshot = if (state.taskDetailCancelling) {
                                        snapshot + mapOf("canCancel" to false, "cancelling" to true)
                                    } else {
                                        snapshot
                                    },
                                    onOpenResult = { vm.handleTaskTrialAction(state, "taskResult", "") },
                                    onAction = { name, value -> vm.handleTaskTrialAction(state, name, value) },
                                    onFallback = { vm.fallbackTaskTrial(visit) },
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                )
                            }
                        } else {
                            val currentDetail = detail?.takeIf { it.root.summary.id == itemId }
                            when {
                                currentDetail != null -> {
                                    TaskDetailContent(
                                        state = state,
                                        detail = currentDetail,
                                        vm = vm,
                                        cancelling = state.taskDetailCancelling,
                                        applyHorizontalInsets = applyHorizontalInsets,
                                    )
                                }
                                state.taskDetailLoading -> {
                                    WorkspaceSkeletonList(
                                        style = WorkspaceSkeletonStyle.Card,
                                        rows = 3,
                                        contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
                                    )
                                }
                                state.taskDetailError != null -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets)),
                                    ) {
                                        ErrorLine(state.taskDetailError, Modifier.padding(horizontal = 0.dp))
                                        LoadFailedState("任务详情", { vm.selectTask(itemId) })
                                    }
                                }
                                detail != null -> {
                                    TaskDetailContent(
                                        state = state,
                                        detail = detail,
                                        vm = vm,
                                        cancelling = state.taskDetailCancelling,
                                        applyHorizontalInsets = applyHorizontalInsets,
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun TaskListContent(
    state: AppUiState,
    tasks: List<TaskSummary>,
    vm: AppViewModel,
    selectedTaskId: String?,
    applyHorizontalInsets: Boolean,
) {
    val colors = CloverTheme.colors
    val horizontalInsets = if (applyHorizontalInsets) LocalContentHorizontalInsets.current else WindowInsets(0, 0, 0, 0)
    Column(Modifier.fillMaxSize()) {
        state.tasksError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }

        val filters = listOf(
            TaskFilter.All to "全部",
            TaskFilter.Active to "进行中",
            TaskFilter.Completed to "已完成",
            TaskFilter.Failed to "失败",
            TaskFilter.Cancelled to "已取消",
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
                    selected = state.taskFilter == filter,
                    onClick = { vm.setTaskFilter(filter) },
                    label = { Text(label) },
                )
            }
        }

        CloverSearchField(
            query = state.taskQuery,
            onQueryChange = vm::updateTaskQuery,
            placeholder = "搜索任务、代理或状态",
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(horizontalInsets)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (tasks.isNotEmpty()) {
            TaskOverviewCard(tasks, horizontalInsets)
        }

        when {
            state.tasksLoading && state.tasks.isEmpty() -> {
                WorkspaceSkeletonList(
                    style = WorkspaceSkeletonStyle.Card,
                    rows = 4,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.windowInsetsPadding(horizontalInsets),
                )
            }
            !state.tasksLoading && state.tasksError != null && state.tasks.isEmpty() -> {
                LoadFailedState("任务", vm::refreshTasks, Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding())
            }
            !state.tasksLoading && tasks.isEmpty() -> {
                EmptyState(
                    title = if (state.tasks.isEmpty()) "还没有任务" else "没有匹配的任务",
                    body = if (state.tasks.isEmpty()) {
                        "从聊天发出的协作任务会出现在这里。"
                    } else {
                        "换个筛选条件，或回到聊天继续这一轮。"
                    },
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(AppDestination.Chat) },
                    icon = {
                        Icon(
                            Icons.Outlined.AssignmentLate,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(48.dp),
                        )
                    },
                    centered = state.tasks.isEmpty(),
                )
            }
            else -> {
                LazyColumn(
                    contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val attention = tasks.filter { it.status.taskNeedsAttention() }
                    val running = tasks.filter { it.status.taskIsActive() && !it.status.taskNeedsAttention() }
                    val recent = tasks.filter { !it.status.taskNeedsAttention() && !it.status.taskIsActive() }
                    if (attention.isNotEmpty()) {
                        item { TaskSectionHeader("需要处理", "受阻或失败的任务") }
                        items(attention, key = { it.id }) { task ->
                            TaskSummaryCard(
                                task,
                                selected = task.id == selectedTaskId,
                                onClick = { vm.selectTask(task.id) },
                                onOpenSession = task.executionSession()?.let { { vm.openSession(it) } },
                                onHide = { vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Task, task.id) },
                            )
                        }
                    }
                    if (running.isNotEmpty()) {
                        item { TaskSectionHeader("进行中", "正在执行的任务") }
                        items(running, key = { it.id }) { task ->
                            TaskSummaryCard(
                                task,
                                selected = task.id == selectedTaskId,
                                onClick = { vm.selectTask(task.id) },
                                onOpenSession = task.executionSession()?.let { { vm.openSession(it) } },
                                onHide = { vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Task, task.id) },
                            )
                        }
                    }
                    if (recent.isNotEmpty()) {
                        item { TaskSectionHeader("最近记录", "已完成或已取消的任务") }
                        items(recent, key = { it.id }) { task ->
                            TaskSummaryCard(
                                task,
                                selected = task.id == selectedTaskId,
                                onClick = { vm.selectTask(task.id) },
                                onOpenSession = task.executionSession()?.let { { vm.openSession(it) } },
                                onHide = { vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Task, task.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskOverviewCard(tasks: List<TaskSummary>, horizontalInsets: WindowInsets) {
    val colors = CloverTheme.colors
    val attention = tasks.count { it.status.taskNeedsAttention() }
    val active = tasks.count { it.status.taskIsActive() }
    val finished = tasks.count { it.status.equals("completed", ignoreCase = true) }
    CloverCard(Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text("这一轮概览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OverviewMetric("需要处理", attention.toString(), if (attention > 0) colors.danger else colors.textSecondary)
            OverviewMetric("进行中", active.toString(), colors.accent)
            OverviewMetric("已完成", finished.toString(), colors.success)
        }
    }
}

@Composable
private fun OverviewMetric(label: String, value: String, color: Color) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge.tabularDigits(), fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
    }
}

@Composable
private fun TaskSectionHeader(title: String, subtitle: String) {
    val colors = CloverTheme.colors
    Column(Modifier.padding(top = 8.dp, bottom = 2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskSummaryCard(
    task: TaskSummary,
    selected: Boolean = false,
    onClick: () -> Unit,
    onOpenSession: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    var confirmHide by remember { mutableStateOf(false) }
    if (confirmHide && onHide != null) {
        HideSessionCardDialog(
            name = "任务",
            onDismiss = { confirmHide = false },
            onConfirm = {
                confirmHide = false
                onHide()
            },
        )
    }
    CloverCard(onClick = onClick, selected = selected) {
        CardTitleRow(
            title = task.description,
            subtitle = task.id,
            monospaceSubtitle = true,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onHide != null) {
                        IconButton(onClick = { confirmHide = true }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "隐藏任务", modifier = Modifier.size(18.dp), tint = colors.textTertiary)
                        }
                    }
                    StatusChip(task.status, friendlyTaskStatus(task.status))
                }
            },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MetaChip(localizedTaskMode(task.mode))
            MetaChip(localizedTaskSource(task.source))
            task.role?.takeIf { it.isNotBlank() }?.let { MetaChip(localizedTaskRole(it)) }
            if (task.origin == TaskOrigin.Legacy) MetaChip("历史格式")
        }
        Text(
            task.status.taskReadableAction(task),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        onOpenSession?.let { open ->
            TextButton(onClick = open, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("打开结果")
            }
        }
        if (onOpenSession == null) {
            Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        }
        LinearProgressIndicator(
            progress = { task.progress.coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = if (task.status.equals("failed", ignoreCase = true)) colors.danger else colors.accent,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            TaskMetric("进度", "${(task.progress * 100).toInt()}%")
            if (task.childCount > 0) TaskMetric("步骤", task.childCount.toString())
            if (task.completedChildren > 0) TaskMetric("已完成", task.completedChildren.toString(), colors.success)
            if (task.failedChildren > 0) TaskMetric("失败", task.failedChildren.toString(), colors.danger)
            Spacer(Modifier.weight(1f))
            Text(formatTaskTime(task.lastActivityAt), style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDetailContent(
    state: AppUiState,
    detail: TaskDetail,
    vm: AppViewModel,
    cancelling: Boolean = state.taskDetailCancelling,
    applyHorizontalInsets: Boolean = true,
) {
    val colors = CloverTheme.colors
    val root = detail.root
    val summary = root.summary
    LazyColumn(
        contentPadding = rememberScreenContentPadding(applyHorizontalInsets = applyHorizontalInsets),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.taskDetailLoading) {
            item { Text("正在刷新任务详情…", color = colors.textSecondary) }
        }
        state.taskDetailError?.let { error -> item { ErrorLine(error, Modifier.padding(horizontal = 0.dp)) } }
        item {
            CloverCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(summary.status)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(summary.description, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(summary.id, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = colors.textTertiary)
                    }
                    StatusChip(summary.status, friendlyTaskStatus(summary.status))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MetaChip(localizedTaskMode(summary.mode))
                    MetaChip(localizedTaskSource(summary.source))
                    summary.role?.takeIf { it.isNotBlank() }?.let { MetaChip(localizedTaskRole(it)) }
                }
                summary.executionSession()?.let { sessionId ->
                    TextButton(
                        onClick = { vm.openSession(sessionId) },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("打开结果")
                    }
                }
                if (summary.executionSession() == null) {
                    Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                }
                Text(
                    summary.status.taskReadableAction(summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                LinearProgressIndicator(
                    progress = { summary.progress.coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (summary.status.equals("failed", ignoreCase = true)) colors.danger else colors.accent,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TaskMetric("进度", "${(summary.progress * 100).toInt()}%")
                    TaskMetric("执行中", summary.runningChildren.toString(), colors.accent)
                    TaskMetric("已完成", summary.completedChildren.toString(), colors.success)
                    TaskMetric("失败", summary.failedChildren.toString(), colors.danger)
                }
                if (!summary.status.isTerminalTaskStatus()) {
                    Button(onClick = { vm.cancelTask(summary) }, enabled = !cancelling) {
                        Icon(Icons.Outlined.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("取消任务")
                    }
                }
            }
        }
        if (!summary.input.isNullOrBlank()) {
            item { DetailPayload("输入", summary.input) }
        }
        detail.result?.takeIf { it.isNotBlank() }?.let { result ->
            item { DetailPayload("结果", result) }
        }
        summary.error?.takeIf { it.isNotBlank() }?.let { error ->
            item { DetailPayload("阻塞 / 错误", error, colors.danger) }
        }
        if (detail.plannerTrace != null || summary.metadata["planner_trace"] != null || summary.metadata["planner"] != null) {
            item { PlannerDecisionCard(summary, detail.plannerTrace) }
        }
        if (detail.blackboard.isNotEmpty()) {
            item { BlackboardCard(detail.blackboard) }
        }
        if (detail.messages.isNotEmpty()) {
            item { AgentMessagesCard(detail.messages) }
        }
        if (root.children.isNotEmpty()) {
            item { TaskFlowStrip(root.children, summary.mode, vm::openTaskSession) }
            item {
                TaskSectionHeader("执行步骤", "各子步骤的状态、进度与输出")
            }
            items(root.children, key = { it.summary.id }) { child ->
                TaskNodeCard(child, onOpenSession = vm::openTaskSession)
            }
        }
        if (detail.events.isNotEmpty()) {
            item {
                TaskSectionHeader("执行时间线", "任务推进过程中的关键事件")
            }
            itemsIndexed(detail.events, key = { index, event -> "$index-${event.type}-${event.time}-${event.childId}" }) { _, event ->
                TaskEventCard(event)
            }
        } else if (detail.origin == TaskOrigin.Legacy) {
            item {
                EmptyState(
                    title = "没有事件记录",
                    body = "这条历史任务只保留了步骤和结果，没有详细事件过程。",
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(com.luckyagent.android.ui.AppDestination.Chat) },
                )
            }
        }
    }
}

@Composable
private fun BlackboardCard(entries: List<BlackboardEntry>) {
    val colors = CloverTheme.colors
    var expanded by remember(entries.firstOrNull()?.taskId) { mutableStateOf(false) }
    CloverCard {
        Text("共享黑板", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "协作代理在执行过程中写入的共享笔记",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
        )
        (if (expanded) entries else entries.takeLast(12)).forEach { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.key, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.text, modifier = Modifier.weight(1f))
                    entry.author?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                    }
                }
                DetailPayload("共享笔记", entry.value)
            }
        }
        if (entries.size > 12) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "只看最近 12 条" else "查看全部 ${entries.size} 条笔记")
        }
    }
}

@Composable
private fun AgentMessagesCard(messages: List<AgentMessage>) {
    val colors = CloverTheme.colors
    var expanded by remember(messages.firstOrNull()?.correlation) { mutableStateOf(false) }
    CloverCard {
        Text("代理协作消息", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "任务执行期间各代理之间交换的协作消息",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
        )
        (if (expanded) messages else messages.takeLast(12)).forEach { message ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildString {
                            append(localizedAgentMessageType(message.type))
                            message.payload["round"]?.let { append(" · 第 ${jsonLabel(it)} 轮") }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatTaskTime(message.timestamp), style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
                }
                Text(
                    listOfNotNull(
                        message.from.takeIf { it.isNotBlank() }?.let { "来自 $it" },
                        message.to.takeIf { it.isNotBlank() }?.let { "发往 $it" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = colors.textTertiary,
                )
                agentMessageSummary(message)?.let {
                    DetailPayload("消息内容", it)
                }
                if (message.correlation.isNotBlank()) Text(
                    "关联串：${message.correlation}",
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = colors.textTertiary,
                )
            }
        }
        if (messages.size > 12) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "只看最近 12 条" else "查看全部 ${messages.size} 条消息")
        }
    }
}

private fun localizedAgentPayloadKey(key: String): String = when (key.lowercase()) {
    "error" -> "错误"
    "output" -> "输出"
    "position" -> "立场"
    "vote" -> "投票"
    "content" -> "内容"
    "message" -> "消息"
    "summary" -> "摘要"
    "state" -> "状态"
    "round" -> "轮次"
    "progress" -> "进度"
    "reason" -> "原因"
    else -> key.replace('_', ' ')
}
internal fun agentMessageSummary(message: AgentMessage): String? {
    val preferred = listOf("error", "output", "position", "vote", "content", "message", "summary", "state")
    for (key in preferred) {
        val value = message.payload[key]?.let(::jsonLabel)?.trim()
        if (!value.isNullOrBlank()) return "${localizedAgentPayloadKey(key)}：$value"
    }
    return message.payload.takeIf { it.isNotEmpty() }?.entries
        ?.joinToString("，") { "${localizedAgentPayloadKey(it.key)}：${jsonLabel(it.value)}" }
}

@Composable
internal fun TaskFlowStrip(
    children: List<TaskNode>,
    mode: String,
    onOpenSession: ((TaskSummary) -> Unit)? = null,
    onOpenTask: ((TaskSummary) -> Unit)? = null,
    title: String? = null,
) {
    val colors = CloverTheme.colors
    val sequential = mode.equals("pipeline", ignoreCase = true)
    CloverCard {
        Text(title ?: localizedTaskMode(mode), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            if (onOpenTask != null) "点击节点查看子代理任务详情" else when (mode.lowercase()) {
                "parallel" -> "各代理并行独立执行，最后汇总各自结果。"
                "pipeline" -> "每一步将输出传递给下一步继续处理。"
                "debate" -> "参与代理交换观点并投票，可在“代理协作消息”中查看每轮记录。"
                else -> "点击关联的代理可打开对应会话。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(children, key = { _, node -> "flow-${node.summary.id}" }) { index, node ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.width(126.dp).clickable(
                            enabled = onOpenTask != null || (onOpenSession != null && node.summary.executionSession() != null),
                            onClick = { (onOpenTask ?: onOpenSession)?.invoke(node.summary) },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(taskStatusColor(node.summary.status)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (index + 1).toString(),
                                color = colors.onAccent,
                                style = MaterialTheme.typography.labelMedium.tabularDigits(),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            node.summary.metadata["agent_id"] ?: node.summary.description,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            friendlyTaskStatus(node.summary.status),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                    if (index < children.lastIndex && sequential) {
                        Text("→", color = colors.textTertiary, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }
            }
        }
    }
}

internal fun jsonLabel(value: kotlinx.serialization.json.JsonElement): String =
    (value as? JsonPrimitive)?.content ?: value.toString()

@Composable
private fun PlannerDecisionCard(summary: TaskSummary, plannerTrace: kotlinx.serialization.json.JsonElement?) {
    val colors = CloverTheme.colors
    var expanded by remember(summary.id) { mutableStateOf(false) }
    val trace = remember(summary.id, plannerTrace, summary.metadata["planner_trace"]) {
        when {
            plannerTrace is JsonObject -> plannerTrace
            else -> runCatching { Json.parseToJsonElement(summary.metadata["planner_trace"].orEmpty()) as? JsonObject }.getOrNull()
        }
    }
    val chosen = trace?.get("mode")?.let(::jsonLabel) ?: summary.metadata["planned_mode"] ?: summary.mode
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("调度决策", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text("已选择：${localizedTaskMode(chosen)}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = "调度详情")
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                trace?.get("decision_basis")?.let { Text(jsonLabel(it), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary) }
                (trace?.get("candidates") as? JsonArray)?.forEach { raw ->
                    val candidate = raw as? JsonObject ?: return@forEach
                    val candidateMode = candidate["mode"]?.let(::jsonLabel).orEmpty()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${if (candidateMode == chosen) "✓ " else ""}${localizedTaskMode(candidateMode)}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (candidateMode == chosen) colors.accent else colors.textSecondary,
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text("权重 ${candidate["decision_weight"]?.let(::jsonLabel).orEmpty()}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textSecondary)
                            Text("Q ${candidate["mdp_q_value"]?.let(::jsonLabel).orEmpty()}", style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
                        }
                    }
                }
                val mdp = trace?.get("mdp") as? JsonObject
                (mdp?.get("state") as? JsonObject)?.let { state ->
                    DetailPayload("决策输入", state.entries.joinToString("\n") { "${localizedAgentPayloadKey(it.key)}：${jsonLabel(it.value)}" })
                }
                summary.metadata["planner_trace"]?.let { DetailPayload("完整规划轨迹", it) }
                    ?: DetailPayload("规划器参数", summary.metadata.filterKeys { it.startsWith("planner") || it.startsWith("mdp") }.entries.joinToString("\n"))
            }
        }
    }
}

@Composable
private fun TaskNodeCard(node: TaskNode, onOpenSession: (TaskSummary) -> Unit) {
    val colors = CloverTheme.colors
    var expanded by remember(node.summary.id) { mutableStateOf(false) }
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(node.summary.status)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(node.summary.description, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(
                    listOfNotNull(
                        localizedTaskSource(node.summary.source),
                        friendlyTaskStatus(node.summary.status),
                        node.summary.progress.takeIf { it > 0.0 }?.let { "${(it * 100).toInt()}%" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.tabularDigits(),
                    color = colors.textTertiary,
                )
            }
            if (node.children.isNotEmpty()) {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (expanded) "收起子步骤" else "展开子步骤")
                }
            }
        }
        if (node.summary.progress > 0.0 || node.summary.status.taskIsActive()) {
            LinearProgressIndicator(
                progress = { node.summary.progress.coerceIn(0.0, 1.0).toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = if (node.summary.status.taskNeedsAttention()) colors.danger else colors.accent,
            )
        }
        if (node.children.isNotEmpty()) {
            Text(
                "包含 ${node.children.size} 个子步骤",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
            )
        }
        node.summary.executionSession()?.let {
            TextButton(
                onClick = { onOpenSession(node.summary) },
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("打开结果")
            }
        }
        node.summary.result?.takeIf { it.isNotBlank() }?.let { DetailPayload("输出", it) }
        node.summary.error?.takeIf { it.isNotBlank() }?.let { DetailPayload("错误", it, colors.danger) }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.forEach { child -> TaskNodeCard(child, onOpenSession) }
            }
        }
    }
}

@Composable
private fun TaskEventCard(event: TaskEvent) {
    val colors = CloverTheme.colors
    var expanded by remember(event.type, event.time, event.childId) { mutableStateOf(false) }
    val hasDetails = event.evidence.isNotEmpty() || event.files.isNotEmpty() || event.tests.isNotEmpty() || !event.error.isNullOrBlank()
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(event.status ?: event.type)
            Spacer(Modifier.width(8.dp))
            Text(localizedEventType(event.type), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text, modifier = Modifier.weight(1f))
            Text(formatTaskTime(event.time), style = MaterialTheme.typography.labelSmall.tabularDigits(), color = colors.textTertiary)
            if (hasDetails) {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "收起详情" else "展开详情",
                    )
                }
            }
        }
        event.childId?.let { Text("步骤 ${it.takeLast(8)}", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary) }
        event.message?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.textSecondary, maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                event.error?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.danger) }
                if (event.evidence.isNotEmpty()) DetailPayload("依据", event.evidence.joinToString("\n"))
                if (event.files.isNotEmpty()) DetailPayload("涉及文件", event.files.joinToString("\n"))
                if (event.tests.isNotEmpty()) DetailPayload("验证测试", event.tests.joinToString("\n"))
            }
        }
    }
}

@Composable
private fun DetailPayload(label: String, value: String, color: Color = CloverTheme.colors.text) {
    val colors = CloverTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
    }
}

@Composable
private fun TaskMetric(label: String, value: String, color: Color = CloverTheme.colors.textSecondary) {
    val colors = CloverTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.labelMedium.tabularDigits(), color = color, fontWeight = FontWeight.SemiBold)
    }
}

internal fun String.taskNeedsAttention(): Boolean = when (lowercase()) {
    "blocked", "failed", "timeout", "error" -> true
    else -> false
}

internal fun String.taskIsActive(): Boolean = when (lowercase()) {
    "pending", "queued", "running", "in_progress", "in-progress" -> true
    else -> false
}

internal fun friendlyTaskStatus(status: String): String = statusChipLabel(status)

internal fun localizedTaskMode(mode: String): String = when (mode.lowercase()) {
    "single" -> "单步执行"
    "parallel" -> "并行协作"
    "pipeline" -> "分步流水线"
    "debate" -> "多轮辩论"
    "auto" -> "自动规划"
    "autonomy_queue" -> "后台队列"
    else -> mode.ifBlank { "任务" }.replace('_', ' ')
}

internal fun localizedTaskSource(source: String): String = when (source.lowercase()) {
    "tool" -> "助手"
    "gateway" -> "网关"
    "autonomy" -> "后台"
    "legacy" -> "历史任务"
    else -> source.ifBlank { "任务" }.replace('_', ' ')
}

internal fun localizedTaskRole(role: String): String = when (role.lowercase()) {
    "orchestrator" -> "协调器"
    "subagent" -> "子代理"
    "worker-task" -> "执行节点"
    else -> role.replace('_', ' ')
}

internal fun localizedAgentMessageType(type: String): String = when (type.lowercase()) {
    "task_progress" -> "进度更新"
    "task_result" -> "步骤结果"
    "task_assign" -> "任务分配"
    "task_cancel" -> "取消任务"
    "debate_turn" -> "辩论发言"
    "debate_vote" -> "辩论投票"
    "error" -> "代理出错"
    else -> type.ifBlank { "代理消息" }.replace('_', ' ')
}

internal fun localizedEventType(type: String): String = when (type.lowercase()) {
    "task.created" -> "任务已创建"
    "task.planned" -> "规划就绪"
    "task.started" -> "开始执行"
    "task.child_created" -> "新增步骤"
    "task.progress" -> "进度已更新"
    "task.tool_used" -> "调用工具"
    "task.completed" -> "任务已完成"
    "task.failed" -> "任务失败"
    else -> type.ifBlank { "事件" }.replace('.', ' ').replace('_', ' ')
}

internal fun friendlyTaskMode(mode: String): String = localizedTaskMode(mode)

internal fun friendlyTaskSource(source: String): String = localizedTaskSource(source)

internal fun friendlyTaskRole(role: String): String = localizedTaskRole(role)

internal fun friendlyAgentMessageType(type: String): String = localizedAgentMessageType(type)

internal fun friendlyEventType(type: String): String = localizedEventType(type)

internal fun String.taskReadableAction(task: TaskSummary): String = when {
    taskNeedsAttention() -> task.error?.takeIf { it.isNotBlank() } ?: "此任务需要留意或处理"
    taskIsActive() && task.childCount > 0 -> "已完成 ${task.completedChildren} / ${task.childCount} 个步骤"
    taskIsActive() -> "正在处理该任务"
    equals("completed", ignoreCase = true) -> task.result?.takeIf { it.isNotBlank() }?.lineSequence()?.firstOrNull() ?: "任务已顺利完成"
    equals("cancelled", ignoreCase = true) -> "任务已取消"
    else -> "点开查看任务详情"
}

@Composable
private fun taskStatusColor(status: String): Color {
    val colors = CloverTheme.colors
    val normalized = status.lowercase()
    return when {
        normalized == "completed" || normalized == "done" -> colors.success
        normalized == "failed" || normalized == "timeout" || normalized == "error" || normalized == "blocked" -> colors.danger
        normalized == "cancelled" || normalized == "canceled" -> colors.textTertiary
        else -> colors.accent
    }
}

@Composable
private fun StatusDot(status: String) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(taskStatusColor(status)))
}

internal fun formatTaskTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    return runCatching {
        Instant.parse(raw).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault()))
    }.getOrElse { raw.take(16).replace('T', ' ') }
}
