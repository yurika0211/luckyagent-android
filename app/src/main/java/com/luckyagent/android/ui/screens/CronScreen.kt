package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.CronExecution
import com.luckyagent.android.data.api.CronJob
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CardTitleRow
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverMasterDetailLayout
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.WorkspaceSkeletonList
import com.luckyagent.android.ui.components.WorkspaceSkeletonStyle
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.components.statusChipLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cronDisplayFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())

@Composable
fun CronScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CronJob?>(null) }
    var pauseTarget by remember { mutableStateOf<CronJob?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useMasterDetail = maxWidth >= 760.dp
        val detailKey = state.cronHistoryTaskId ?: state.cronExecutionId
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                eyebrow = "定时调度",
                title = appDestinationTitle(AppDestination.Cron),
                subtitle = when {
                    state.cronLoading -> "正在读取定时任务"
                    state.cronError != null && state.cronJobs.isEmpty() -> "没能读到定时任务。重试这一条。"
                    state.cronRunning -> "定时已开启 · ${state.cronCount} 项"
                    else -> "定时已停止 · ${state.cronCount} 项"
                },
                actions = {
                    IconButton(onClick = { showCreate = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "新建定时")
                    }
                    IconButton(onClick = vm::refreshCron, enabled = !state.cronLoading) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )

            CloverMasterDetailLayout(
                selectedItem = if (useMasterDetail) detailKey else null,
                useMasterDetail = useMasterDetail,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                emptyDetailTitle = "选择一条定时任务",
                emptyDetailBody = "在左侧列表中点选定时任务，即可在这里查看执行历史与最近运行结果。",
                masterContent = { applyHorizontalInsets ->
                    LazyColumn(
                        contentPadding = rememberScreenContentPadding(
                            horizontal = 0.dp,
                            applyHorizontalInsets = applyHorizontalInsets,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        state.cronError?.let { error ->
                            item(key = "cron-error") {
                                ErrorLine(error)
                            }
                        }

                        if (!useMasterDetail && state.cronExecutionId != null) {
                            item(key = "cron-execution") {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    CronSingleExecutionCard(
                                        state = state,
                                        onClose = vm::closeCronExecution,
                                    )
                                }
                            }
                        }

                        if (!useMasterDetail && state.cronHistoryTaskId != null) {
                            item(key = "cron-history") {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    CronHistoryCard(
                                        state = state,
                                        onClose = vm::closeCronTaskHistory,
                                        onRefresh = vm::refreshCronHistory,
                                    )
                                }
                            }
                        }

                        when {
                            state.cronLoading && state.cronJobs.isEmpty() -> {
                                item(key = "cron-loading") {
                                    WorkspaceSkeletonList(
                                        style = WorkspaceSkeletonStyle.Card,
                                        rows = 4,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            !state.cronLoading && state.cronError != null && state.cronJobs.isEmpty() -> {
                                item(key = "cron-load-failed") {
                                    LoadFailedState("定时任务", vm::refreshCron, Modifier.padding(16.dp))
                                }
                            }
                            !state.cronLoading && state.cronJobs.isEmpty() -> {
                                item(key = "cron-empty") {
                                    EmptyState(
                                        title = "还没有定时任务",
                                        body = "在这台电脑上创建一个以后执行的提醒。电脑关机或服务停止时不会运行。",
                                        modifier = Modifier.padding(16.dp),
                                        actionLabel = "新建定时",
                                        onAction = { showCreate = true },
                                        icon = {
                                            Icon(
                                                Icons.Outlined.EventBusy,
                                                contentDescription = null,
                                                tint = colors.textTertiary,
                                                modifier = Modifier.size(48.dp),
                                            )
                                        },
                                        centered = false,
                                    )
                                }
                            }
                            else -> {
                                items(state.cronJobs, key = { it.id }) { job ->
                                    Box(Modifier.padding(horizontal = 16.dp)) {
                                        CronJobCard(
                                            job = job,
                                            selected = useMasterDetail && job.id == state.cronHistoryTaskId,
                                            onOpen = { vm.openCronTaskHistory(job.id) },
                                            onPause = { pauseTarget = job },
                                            onResume = { vm.resumeCronJob(job.id) },
                                            onDelete = { deleteTarget = job },
                                            busy = state.cronLoading,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                detailContent = { _, applyHorizontalInsets ->
                    LazyColumn(
                        contentPadding = rememberScreenContentPadding(
                            horizontal = 16.dp,
                            applyHorizontalInsets = applyHorizontalInsets,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (state.cronExecutionId != null) {
                            item(key = "cron-execution-detail") {
                                CronSingleExecutionCard(
                                    state = state,
                                    onClose = vm::closeCronExecution,
                                )
                            }
                        }
                        if (state.cronHistoryTaskId != null) {
                            item(key = "cron-history-detail") {
                                CronHistoryCard(
                                    state = state,
                                    onClose = vm::closeCronTaskHistory,
                                    onRefresh = vm::refreshCronHistory,
                                )
                            }
                        }
                    }
                },
            )
        }
    }

    if (showCreate) {
        CronCreateDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, schedule, command, description ->
                showCreate = false
                vm.createCronJob(name, schedule, command, description)
            },
        )
    }
    deleteTarget?.let { job ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(CloverRadii.Sheet),
            title = { Text("删除定时任务？") },
            text = {
                Text(
                    "“${job.name.ifBlank { job.id }}”会停止以后的调度，历史结果也不再显示。" +
                        "已经开始的这一次仍会跑完，但不再发新通知。" +
                        "已经发出的模型调用、工具调用和外部动作不会撤回。已经进推送的消息也不保证能撤回。",
                )
            },
            confirmButton = {
                Button(onClick = { deleteTarget = null; vm.deleteCronJob(job.id) }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
    pauseTarget?.let { job ->
        AlertDialog(
            onDismissRequest = { pauseTarget = null },
            shape = RoundedCornerShape(CloverRadii.Sheet),
            title = { Text("暂停定时任务？") },
            text = {
                Text(
                    "“${job.name.ifBlank { job.id }}”暂停后不再领取下一次。" +
                        "已经开始的这一次还会跑完，并按原规则发通知。" +
                        "暂停期间错过的点不会补跑。",
                )
            },
            confirmButton = {
                Button(onClick = { pauseTarget = null; vm.pauseCronJob(job.id) }) { Text("暂停") }
            },
            dismissButton = { TextButton(onClick = { pauseTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun CronSingleExecutionCard(
    state: AppUiState,
    onClose: () -> Unit,
) {
    val colors = CloverTheme.colors
    CloverCard {
        CardTitleRow(
            title = "定时执行",
            trailing = {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "关闭",
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
        when {
            state.cronExecutionLoading -> Text("正在读取这次执行…", color = colors.textSecondary)
            state.cronExecutionError != null -> Text(state.cronExecutionError!!, color = colors.danger)
            state.cronExecution != null -> {
                val execution = state.cronExecution!!
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusChip(execution.status)
                    Text(
                        formatCronTimestamp(execution.scheduledAt),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall.tabularDigits(),
                    )
                }
                execution.result.ifBlank { execution.error }.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = colors.textSecondary, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClose) { Text("关闭") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CronJobCard(
    job: CronJob,
    selected: Boolean = false,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    busy: Boolean,
) {
    val colors = CloverTheme.colors
    CloverCard(onClick = onOpen, selected = selected) {
        CardTitleRow(
            title = job.name.ifBlank { job.id.ifBlank { "定时任务" } },
            subtitle = job.schedule.ifBlank { null },
            monospaceSubtitle = true,
            trailing = { StatusChip(job.status.ifBlank { "unknown" }) },
        )
        job.description.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val timing = listOfNotNull(
            job.nextRun?.let { "下次 ${formatCronTimestamp(it)}" },
            job.lastRun?.let { "上次 ${formatCronTimestamp(it)}" },
        ).joinToString(" · ")
        if (timing.isNotBlank()) {
            Text(timing, color = colors.textTertiary, style = MaterialTheme.typography.bodySmall.tabularDigits())
        }
        job.metadata["session_id"]?.takeIf { it.isNotBlank() }?.let { sessionId ->
            val platform = localizedCronTarget(job.metadata["platform"])
            Text(
                "结果发到 $platform · $sessionId",
                color = colors.textTertiary,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetaChip("已运行 ${job.runCount} 次")
            if (job.errorCount > 0) MetaChip("错误 ${job.errorCount} 次")
            job.metadata["mode"]?.takeIf { it.isNotBlank() }?.let { MetaChip(localizedCronMode(it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val paused = job.status.equals("paused", ignoreCase = true)
            TextButton(onClick = if (paused) onResume else onPause, enabled = !busy) {
                Icon(
                    if (paused) Icons.Outlined.PlayCircleOutline else Icons.Outlined.PauseCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(if (paused) "启用" else "暂停")
            }
            TextButton(onClick = onDelete, enabled = !busy) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("删除")
            }
        }
        job.lastError?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text("查看执行历史", color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
    }
}

/** One task's runs, newest first. The server already orders them; sorting keeps it stable. */
@Composable
private fun CronHistoryCard(
    state: AppUiState,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = CloverTheme.colors
    var showAllHistory by remember(state.cronHistoryTaskId) { mutableStateOf(false) }
    val visibleHistory = if (showAllHistory) state.cronHistory else state.cronHistory.take(15)
    CloverCard {
        CardTitleRow(
            title = "任务执行",
            subtitle = "按执行时间倒序 · ${state.cronHistory.size} 条",
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onRefresh, enabled = !state.cronHistoryLoading) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = "刷新执行历史",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "关闭执行历史",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
        )
        when {
            state.cronHistoryError != null && state.cronHistory.isEmpty() -> {
                Text(state.cronHistoryError!!, color = colors.danger)
            }
            state.cronHistoryLoading && state.cronHistory.isEmpty() -> {
                Text("正在读取执行历史…", color = colors.textSecondary)
            }
            state.cronHistory.isEmpty() -> {
                Text("这条任务还没有执行记录。到点跑完一次后，每次执行都会记在这里。", color = colors.textSecondary)
            }
            else -> {
                visibleHistory.forEach { execution ->
                    CronHistoryRow(
                        execution = execution,
                        highlighted = execution.id == state.cronExecutionId,
                    )
                }
                if (state.cronHistory.size > 15) {
                    TextButton(onClick = { showAllHistory = !showAllHistory }) {
                        Text(if (showAllHistory) "仅看最近 15 条" else "展开全部 ${state.cronHistory.size} 条")
                    }
                }
                state.cronHistoryError?.let { Text(it, color = colors.danger) }
            }
        }
    }
}

@Composable
private fun CronHistoryRow(execution: CronExecution, highlighted: Boolean) {
    val colors = CloverTheme.colors
    val detail = execution.result.ifBlank { execution.error }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatCronTimestamp(execution.scheduledAt),
                color = if (highlighted) colors.accent else colors.textSecondary,
                style = MaterialTheme.typography.bodySmall.tabularDigits(),
            )
            StatusChip(execution.status)
            if (highlighted) {
                Text("通知指向这一次", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall)
            }
        }
        execution.finishedAt?.takeIf { it.isNotBlank() }?.let {
            Text("结束 ${formatCronTimestamp(it)}", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall.tabularDigits())
        }
        detail.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.textTertiary, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun formatCronTimestamp(
    value: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return "—"
    runCatching {
        return Instant.parse(trimmed).atZone(zone).format(cronDisplayFormatter)
    }
    runCatching {
        return OffsetDateTime.parse(trimmed).atZoneSameInstant(zone).format(cronDisplayFormatter)
    }
    runCatching {
        return LocalDateTime.parse(trimmed).format(cronDisplayFormatter)
    }
    return trimmed
        .replace('T', ' ')
        .removeSuffix("Z")
        .substringBefore('.')
        .ifBlank { "—" }
}

@Composable
private fun CronCreateDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, schedule: String, command: String, description: String) -> Unit,
) {
    val colors = CloverTheme.colors
    var name by remember { mutableStateOf("") }
    var schedule by remember { mutableStateOf("每天 09:00") }
    var command by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val canCreate = schedule.isNotBlank() && command.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text("新建定时") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("任务会在已连接的电脑上运行。电脑关机或服务停止时不会执行。", color = colors.textSecondary)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = schedule,
                    onValueChange = { schedule = it },
                    label = { Text("何时发生") },
                    supportingText = { Text("例如：每天 09:00、每小时、每 30 分钟") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("要做的事") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, schedule, command, description) },
                enabled = canCreate,
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

internal fun localizedCronTarget(raw: String?): String = when (val key = raw?.trim()?.lowercase().orEmpty()) {
    "", "android" -> "Android 客户端"
    else -> gatewayDisplayName(key)
}

internal fun localizedCronMode(raw: String): String = when (raw.trim().lowercase()) {
    "agent" -> "智能体"
    "command" -> "命令"
    "webhook" -> "回调"
    "prompt" -> "提示词"
    else -> raw.trim().ifBlank { "默认" }
}
