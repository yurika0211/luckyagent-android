package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AssignmentLate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.api.AgentMessage
import com.luckyagent.android.data.api.BlackboardEntry
import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskEvent
import com.luckyagent.android.data.api.TaskNode
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.data.api.isTerminalTaskStatus
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.TaskFilter
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.components.statusChipLabel
import com.luckyagent.android.ui.theme.CloverTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun visibleTasks(state: AppUiState): List<TaskSummary> {
    val query = state.taskQuery.trim().lowercase()
    val sessionId = state.settings.sessionId
    return state.tasks.filter { task ->
        if (hiddenSessionCard(state.hiddenSessionCards, sessionId, SessionCardKind.Task, task.id)) return@filter false
        val status = task.status.lowercase()
        val matchesFilter = when (state.taskFilter) {
            TaskFilter.All -> true
            TaskFilter.Active -> status.taskIsActive() || status == "blocked"
            TaskFilter.Completed -> status in listOf("completed", "done", "succeeded", "success")
            TaskFilter.Failed -> status in listOf("failed", "timeout", "error", "failure")
            TaskFilter.Cancelled -> status == "cancelled" || status == "canceled"
        }
        val matchesQuery = query.isBlank() || listOf(
            task.id,
            task.description,
            task.source,
            task.mode,
            task.status,
            friendlyTaskStatus(task.status),
            if (status == "blocked") "阻塞" else "",
            friendlyTaskSource(task.source),
            friendlyTaskMode(task.mode),
            friendlyTaskRole(task.role.orEmpty()),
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
    Column(
        Modifier
            .fillMaxSize(),
    ) {
        ScreenHeader(
            eyebrow = "运行时",
            title = if (!selected) "任务" else "任务详情",
            onBack = if (selected) vm::clearSelectedTask else ({ vm.navigate(com.luckyagent.android.ui.AppDestination.Chat) }),
            actions = {
                IconButton(onClick = { if (selected) vm.refreshSelectedTask() else vm.refreshTasks() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        if (!selected) {
            TaskListContent(state, tasks, vm)
            return@Column
        }

        val visit = state.taskVisit
        if (BuildConfig.FLUTTER_TASK_DETAIL) {
            var enabled by remember(visit) { mutableStateOf(vm.taskTrialEnabled()) }
            TextButton(onClick = {
                enabled = !enabled
                vm.setTaskTrialEnabled(enabled)
            }) {
                Text(if (enabled) "关闭试用并切回原版" else "开启 Flutter 试用（下次进入生效）")
            }
        }
        if (state.taskDetailLoading) {
            Text(if (detail == null) "正在读取任务详情" else "正在刷新任务详情", color = CloverTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 16.dp))
        }
        state.taskDetailError?.let { ErrorLine(it) }
        val snapshot = state.taskTrialSnapshot
        if (BuildConfig.FLUTTER_TASK_DETAIL && snapshot != null) {
            key(visit) {
                FlutterTaskHost(
                    snapshot = if (state.taskDetailCancelling) {
                        snapshot + mapOf("canCancel" to false, "cancelling" to true)
                    } else snapshot,
                    onOpenResult = { vm.handleTaskTrialAction(state, "taskResult", "") },
                    onAction = { name, value -> vm.handleTaskTrialAction(state, name, value) },
                    onFallback = { vm.fallbackTaskTrial(visit) },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        } else if (detail != null) {
            TaskDetailContent(detail, vm, state.taskDetailCancelling)
        }
    }
}

@Composable
private fun TaskListContent(state: AppUiState, tasks: List<TaskSummary>, vm: AppViewModel) {
    val palette = CloverTheme.colors
    state.tasksError?.let { ErrorLine(it) }

    val insets = LocalContentHorizontalInsets.current
    CloverSearchField(
        query = state.taskQuery,
        onQueryChange = vm::updateTaskQuery,
        placeholder = "搜索任务、代理或状态",
        modifier = Modifier.windowInsetsPadding(insets).padding(horizontal = 16.dp),
    )
    WorkStatusFilters(
        options = listOf(
            TaskFilter.All to "全部",
            TaskFilter.Active to "活跃",
            TaskFilter.Completed to "已完成",
            TaskFilter.Failed to "失败",
            TaskFilter.Cancelled to "已取消",
        ),
        selected = state.taskFilter,
        onSelect = vm::setTaskFilter,
        modifier = Modifier.windowInsetsPadding(insets),
    )

    when {
        state.tasksLoading && state.tasks.isEmpty() -> {
            Text("正在读取任务", color = palette.textSecondary, modifier = Modifier.padding(16.dp))
        }
        !state.tasksLoading && state.tasksError != null && state.tasks.isEmpty() -> {
            LoadFailedState("任务", vm::refreshTasks, Modifier.padding(16.dp))
        }
        !state.tasksLoading && tasks.isEmpty() -> {
            EmptyState(
                title = if (state.tasks.isEmpty()) "还没有任务" else "没有匹配的任务",
                body = if (state.tasks.isEmpty()) {
                    "从聊天发出的协作任务会出现在这里。"
                } else {
                    "尝试其他关键词或状态。"
                },
                modifier = Modifier.padding(16.dp),
                actionLabel = if (state.tasks.isEmpty()) "回到聊天" else "清除筛选",
                onAction = {
                    if (state.tasks.isEmpty()) vm.navigate(com.luckyagent.android.ui.AppDestination.Chat)
                    else {
                        vm.updateTaskQuery("")
                        vm.setTaskFilter(TaskFilter.All)
                    }
                },
                icon = {
                    Icon(
                        Icons.Outlined.AssignmentLate,
                        contentDescription = null,
                        tint = palette.textTertiary,
                        modifier = Modifier.size(48.dp),
                    )
                },
                centered = state.tasks.isEmpty(),
            )
        }
        else -> {
            val ordered = remember(tasks) {
                tasks.sortedBy { when {
                    it.status.taskNeedsAttention() -> 0
                    it.status.taskIsActive() -> 1
                    else -> 2
                } }
            }
            LazyColumn(
                contentPadding = rememberScreenContentPadding(top = 4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    val attention = tasks.count { it.status.taskNeedsAttention() }
                    val active = tasks.count { it.status.taskIsActive() }
                    val finished = tasks.count { friendlyTaskStatus(it.status) == "已完成" }
                    Text(
                        "需要处理 $attention　进行中 $active　已完成 $finished" + if (state.taskPolling) " · 自动更新" else "",
                        style = MaterialTheme.typography.bodySmall, color = palette.textSecondary,
                    )
                }
                items(ordered, key = { it.id }) { task ->
                    val description = listOfNotNull(
                        task.role?.takeIf { it.isNotBlank() }?.let(::friendlyTaskRole),
                        friendlyTaskMode(task.mode),
                        friendlyTaskSource(task.source),
                        if (task.origin == TaskOrigin.Legacy) "旧版" else null,
                        if (task.status.taskIsActive()) "${(task.progress.coerceIn(0.0, 1.0) * 100).toInt()}%" else null,
                        task.lastActivityAt?.let(::formatTaskTime),
                    ).distinct().joinToString(" · ")
                    WorkListRow(
                        title = task.description.trim().lineSequence().first().ifBlank { "未命名任务" },
                        status = task.status,
                        description = description,
                        problem = if (task.status.taskNeedsAttention()) task.error?.takeIf { it.isNotBlank() } ?: "原因未知" else null,
                        kind = "任务",
                        onClick = { vm.selectTask(task.id) },
                        onOpenSession = task.executionSession()?.let { { vm.openSession(it) } },
                        onHide = { vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Task, task.id) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun <T> WorkStatusFilters(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val checked = selected == value
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (checked) colors.surfaceAlt else Color.Transparent)
                    .selectable(checked, role = Role.Tab, onClick = { onSelect(value) })
                    .heightIn(min = 44.dp).widthIn(min = 44.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (checked) Icon(Icons.Outlined.Check, null, modifier = Modifier.size(16.dp), tint = colors.text)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = if (checked) colors.text else colors.textSecondary)
            }
        }
    }
}

@Composable
internal fun WorkListRow(
    title: String,
    status: String,
    description: String,
    problem: String?,
    kind: String,
    onClick: () -> Unit,
    onOpenSession: (() -> Unit)?,
    onHide: () -> Unit,
) {
    val colors = CloverTheme.colors
    var menu by remember { mutableStateOf(false) }
    var confirmHide by remember { mutableStateOf(false) }
    if (confirmHide) {
        HideSessionCardDialog(
            name = kind,
            onDismiss = { confirmHide = false },
            onConfirm = { confirmHide = false; onHide() },
        )
    }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        title, modifier = Modifier.weight(1f), color = colors.text,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val tone = when {
                        problem != null || status.taskNeedsAttention() -> colors.danger
                        friendlyTaskStatus(status) == "已完成" -> colors.success
                        else -> colors.textSecondary
                    }
                    Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
                    Text(friendlyTaskStatus(status), style = MaterialTheme.typography.bodySmall, color = tone,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp))
                }
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, "更多${kind}操作", tint = colors.textSecondary)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (onOpenSession != null) {
                        DropdownMenuItem(text = { Text("打开结果") }, onClick = { menu = false; onOpenSession() })
                    }
                    DropdownMenuItem(text = { Text("隐藏$kind") }, onClick = { menu = false; confirmHide = true })
                }
            }
        }
        if (problem != null) {
            Text(problem, style = MaterialTheme.typography.bodySmall, color = colors.danger, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(color = colors.border)
}

@Composable
private fun TaskSectionHeader(title: String, subtitle: String) {
    Column(Modifier.padding(top = 8.dp, bottom = 2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
    }
}

@Composable
private fun TaskDetailContent(detail: TaskDetail, vm: AppViewModel, cancelling: Boolean) {
    val palette = CloverTheme.colors
    val root = detail.root
    val summary = root.summary
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            CloverCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(summary.status)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(summary.description, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(summary.id, style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                    }
                    StatusChip(friendlyTaskStatus(summary.status))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaChip(friendlyTaskMode(summary.mode))
                    MetaChip(friendlyTaskSource(summary.source))
                    summary.role?.takeIf { it.isNotBlank() }?.let { MetaChip(friendlyTaskRole(it)) }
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
                    Text("还没有关联的对话", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                }
                Text(
                    summary.status.taskReadableAction(summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                LinearProgressIndicator(
                    progress = { summary.progress.coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (summary.status.equals("failed", ignoreCase = true)) palette.danger else palette.accent,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TaskMetric("进度", "${(summary.progress * 100).toInt()}%")
                    TaskMetric("进行中", summary.runningChildren.toString(), palette.accent)
                    TaskMetric("已完成", summary.completedChildren.toString(), palette.success)
                    TaskMetric("失败", summary.failedChildren.toString(), palette.danger)
                }
                if (!summary.status.isTerminalTaskStatus()) {
                    Button(onClick = { vm.cancelTask(summary) }, enabled = !cancelling) {
                        Icon(Icons.Outlined.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("取消")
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
            item { DetailPayload("阻碍原因", error, palette.danger) }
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
                TaskSectionHeader("步骤", "各步骤的状态、进度和输出")
            }
            items(root.children, key = { it.summary.id }) { child ->
                TaskNodeCard(child, onOpenSession = vm::openTaskSession)
            }
        }
        if (detail.events.isNotEmpty()) {
            item {
                TaskSectionHeader("任务动态", "按时间查看执行记录")
            }
            itemsIndexed(detail.events, key = { index, event -> "$index-${event.type}-${event.time}-${event.childId}" }) { _, event ->
                TaskEventCard(event)
            }
        } else if (detail.origin == TaskOrigin.Legacy) {
            item {
                EmptyState(
                    title = "没有事件记录",
                    body = "这条旧任务只有步骤和结果，没有保存过程。",
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(com.luckyagent.android.ui.AppDestination.Chat) },
                )
            }
        }
    }
}

@Composable
private fun BlackboardCard(entries: List<BlackboardEntry>) {
    var expanded by remember(entries.firstOrNull()?.taskId) { mutableStateOf(false) }
    CloverCard {
        Text("共享进度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "参与任务的代理共享的记录",
            style = MaterialTheme.typography.labelSmall,
            color = CloverTheme.colors.textTertiary,
        )
        (if (expanded) entries else entries.takeLast(12)).forEach { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.key, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    entry.author?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
                    }
                }
                DetailPayload("共享笔记", entry.value)
            }
        }
        if (entries.size > 12) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "只看最近的笔记" else "查看全部 ${entries.size} 条笔记")
        }
    }
}

@Composable
private fun AgentMessagesCard(messages: List<AgentMessage>) {
    val palette = CloverTheme.colors
    var expanded by remember(messages.firstOrNull()?.correlation) { mutableStateOf(false) }
    CloverCard {
        Text("代理协作", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "执行期间代理之间的消息",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textTertiary,
        )
        (if (expanded) messages else messages.takeLast(12)).forEach { message ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildString {
                            append(friendlyAgentMessageType(message.type))
                            message.payload["round"]?.let { append(" · 第 ${jsonLabel(it)} 轮") }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatTaskTime(message.timestamp), style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                }
                Text(
                    listOfNotNull(
                        message.from.takeIf { it.isNotBlank() }?.let { "来自 $it" },
                        message.to.takeIf { it.isNotBlank() }?.let { "发给 $it" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                )
                agentMessageSummary(message)?.let {
                    DetailPayload("消息", it)
                }
                if (message.correlation.isNotBlank()) Text(
                    "消息串 ${message.correlation}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
                )
            }
        }
        if (messages.size > 12) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "只看最近的消息" else "查看全部 ${messages.size} 条消息")
        }
    }
}

internal fun agentMessageSummary(message: AgentMessage): String? {
    val preferred = listOf("error", "output", "position", "vote", "content", "message", "summary", "state")
    for (key in preferred) {
        val value = message.payload[key]?.let(::jsonLabel)?.trim()
        if (!value.isNullOrBlank()) return "$key: $value"
    }
    return message.payload.takeIf { it.isNotEmpty() }?.entries
        ?.joinToString(", ") { "${it.key}=${it.value}" }
}

internal fun friendlyAgentMessageType(type: String): String = when (type.lowercase()) {
    "task_progress" -> "进度更新"
    "task_result" -> "步骤结果"
    "task_assign" -> "任务已分配"
    "task_cancel" -> "任务已取消"
    "debate_turn" -> "讨论发言"
    "debate_vote" -> "讨论投票"
    "error" -> "代理出错"
    else -> type.ifBlank { "代理消息" }.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
internal fun TaskFlowStrip(
    children: List<TaskNode>,
    mode: String,
    onOpenSession: ((TaskSummary) -> Unit)? = null,
    onOpenTask: ((TaskSummary) -> Unit)? = null,
    title: String? = null,
) {
    val palette = CloverTheme.colors
    val sequential = mode.equals("pipeline", ignoreCase = true)
    CloverCard {
        Text(title ?: friendlyTaskMode(mode), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            if (onOpenTask != null) "点击节点查看子代理任务详情" else when (mode.lowercase()) {
                "parallel" -> "各代理独立执行，完成后汇总结果。"
                "pipeline" -> "每一步的输出将传给下一步。"
                "debate" -> "参与者轮流陈述和投票，可在「代理协作」查看各轮记录。"
                else -> "点按已关联会话的代理，打开对应对话。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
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
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            node.summary.metadata["agent_id"] ?: node.summary.description,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            friendlyTaskStatus(node.summary.status),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textTertiary,
                        )
                    }
                    if (index < children.lastIndex && sequential) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = palette.textTertiary,
                            modifier = Modifier.padding(horizontal = 4.dp).size(16.dp),
                        )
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
    val palette = CloverTheme.colors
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
                Text("调度决策", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("已选 ${friendlyTaskMode(chosen)}", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = "调度详情")
            }
        }
        if (expanded) {
            trace?.get("decision_basis")?.let { Text(jsonLabel(it), style = MaterialTheme.typography.bodySmall, color = palette.textSecondary) }
            (trace?.get("candidates") as? JsonArray)?.forEach { raw ->
                val candidate = raw as? JsonObject ?: return@forEach
                val candidateMode = candidate["mode"]?.let(::jsonLabel).orEmpty()
                val chosenMode = candidateMode == chosen
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = chosenMode },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chosenMode) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        friendlyTaskMode(candidateMode),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (chosenMode) palette.accent else palette.textSecondary,
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text("权重 ${candidate["decision_weight"]?.let(::jsonLabel).orEmpty()}", style = MaterialTheme.typography.labelSmall)
                        Text("Q ${candidate["mdp_q_value"]?.let(::jsonLabel).orEmpty()}", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
                    }
                }
            }
            val mdp = trace?.get("mdp") as? JsonObject
            (mdp?.get("state") as? JsonObject)?.let { state ->
                DetailPayload("决策依据", state.entries.joinToString("\n") { "${it.key.replace('_', ' ')}: ${jsonLabel(it.value)}" })
            }
            summary.metadata["planner_trace"]?.let { DetailPayload("完整规划记录", it) }
                ?: DetailPayload("规划器", summary.metadata.filterKeys { it.startsWith("planner") || it.startsWith("mdp") }.entries.joinToString("\n"))
        }
    }
}

@Composable
private fun TaskNodeCard(node: TaskNode, onOpenSession: (TaskSummary) -> Unit) {
    val palette = CloverTheme.colors
    var expanded by remember(node.summary.id) { mutableStateOf(false) }
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(node.summary.status)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(node.summary.description, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        friendlyTaskSource(node.summary.source),
                        friendlyTaskStatus(node.summary.status),
                        node.summary.progress.takeIf { it > 0.0 }?.let { "${(it * 100).toInt()}%" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary,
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
                color = if (node.summary.status.taskNeedsAttention()) palette.danger else palette.accent,
            )
        }
        if (node.children.isNotEmpty()) {
            Text(
                "${node.children.size} 个子步骤",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )
        }
        node.summary.executionSession()?.let { sessionId ->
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
        node.summary.error?.takeIf { it.isNotBlank() }?.let { DetailPayload("错误", it, palette.danger) }
        if (expanded) {
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.forEach { child -> TaskNodeCard(child, onOpenSession) }
            }
        }
    }
}

@Composable
private fun TaskEventCard(event: TaskEvent) {
    val palette = CloverTheme.colors
    var expanded by remember(event.type, event.time, event.childId) { mutableStateOf(false) }
    val hasDetails = event.evidence.isNotEmpty() || event.files.isNotEmpty() || event.tests.isNotEmpty() || !event.error.isNullOrBlank()
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(event.status ?: event.type)
            Spacer(Modifier.width(8.dp))
            Text(friendlyEventType(event.type), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(formatTaskTime(event.time), style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
            if (hasDetails) {
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "收起详情" else "展开详情",
                    )
                }
            }
        }
        event.childId?.let { Text("步骤 ${it.takeLast(8)}", style = MaterialTheme.typography.labelSmall, color = palette.textTertiary) }
        event.message?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = palette.textSecondary, maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        }
        if (expanded) {
            event.error?.takeIf { it.isNotBlank() }?.let { Text(it, color = palette.danger) }
            if (event.evidence.isNotEmpty()) DetailPayload("依据", event.evidence.joinToString("\n"))
            if (event.files.isNotEmpty()) DetailPayload("文件", event.files.joinToString("\n"))
            if (event.tests.isNotEmpty()) DetailPayload("测试", event.tests.joinToString("\n"))
        }
    }
}

@Composable
private fun DetailPayload(label: String, value: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = color,
        )
    }
}

@Composable
private fun TaskMetric(label: String, value: String, color: androidx.compose.ui.graphics.Color = CloverTheme.colors.textSecondary) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = CloverTheme.colors.textTertiary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
    }
}

internal fun String.taskNeedsAttention(): Boolean = when (lowercase()) {
    "blocked", "failed", "failure", "timeout", "error" -> true
    else -> false
}

internal fun String.taskIsActive(): Boolean = when (lowercase()) {
    "pending", "queued", "running", "in_progress", "in-progress" -> true
    else -> false
}

@Composable
internal fun HideSessionCardDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从当前会话拿掉$name") },
        text = { Text("只从这台手机的当前会话拿掉。电脑上的记录还在。") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("删除") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

internal fun friendlyTaskStatus(status: String): String = statusChipLabel(status)

internal fun friendlyTaskMode(mode: String): String = when (mode.lowercase()) {
    "single" -> "单步"
    "parallel" -> "并行"
    "pipeline" -> "依次执行"
    "debate" -> "多轮讨论"
    "auto" -> "自动规划"
    "autonomy_queue" -> "后台"
    else -> mode.ifBlank { "任务" }.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun friendlyTaskSource(source: String): String = when (source.lowercase()) {
    "tool" -> "助手"
    "gateway" -> "渠道"
    "autonomy" -> "后台"
    "legacy" -> "旧版任务"
    else -> source.ifBlank { "任务" }.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun friendlyTaskRole(role: String): String = when (role.lowercase()) {
    "orchestrator" -> "协调代理"
    "subagent" -> "子代理"
    "worker-task" -> "执行代理"
    else -> role.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun String.taskReadableAction(task: TaskSummary): String = when {
    taskNeedsAttention() -> task.error?.takeIf { it.isNotBlank() } ?: "此任务需要处理"
    taskIsActive() && task.childCount > 0 -> "已完成 ${task.completedChildren} / ${task.childCount} 步"
    taskIsActive() -> "正在执行任务"
    equals("completed", ignoreCase = true) -> task.result?.takeIf { it.isNotBlank() }?.lineSequence()?.firstOrNull() ?: "任务已完成"
    equals("cancelled", ignoreCase = true) -> "任务已取消"
    else -> "查看任务详情"
}

@Composable
private fun taskStatusColor(status: String): androidx.compose.ui.graphics.Color {
    val palette = CloverTheme.colors
    val normalized = status.lowercase()
    return when {
        normalized == "completed" || normalized == "done" -> palette.success
        normalized == "failed" || normalized == "timeout" || normalized == "error" || normalized == "blocked" -> palette.danger
        normalized == "cancelled" || normalized == "canceled" -> palette.textTertiary
        else -> palette.accent
    }
}

internal fun friendlyEventType(type: String): String = when (type.lowercase()) {
    "task.created" -> "任务已创建"
    "task.planned" -> "计划已就绪"
    "task.started" -> "已开始执行"
    "task.child_created" -> "已添加步骤"
    "task.progress" -> "进度已更新"
    "task.tool_used" -> "已调用工具"
    "task.completed" -> "任务已完成"
    "task.failed" -> "任务失败"
    else -> type.ifBlank { "动态" }.replace('.', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
private fun StatusDot(status: String) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(taskStatusColor(status)))
}

private val taskTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())

internal fun formatTaskTime(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    return runCatching {
        Instant.parse(raw).atZone(ZoneId.systemDefault()).format(taskTimeFormatter)
    }.getOrElse { raw.take(16).replace('T', ' ') }
}
