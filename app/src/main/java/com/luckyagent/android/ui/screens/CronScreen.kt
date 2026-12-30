package com.luckyagent.android.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.CronExecution
import com.luckyagent.android.data.api.CronJob
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CardTitleRow
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.components.statusChipLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cronDisplayFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())

@Composable
fun CronScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CronJob?>(null) }
    var pauseTarget by remember { mutableStateOf<CronJob?>(null) }
    val listState = rememberLazyListState()
    val historyId = state.cronHistoryTaskId
    val inDetail = historyId != null || state.cronExecutionId != null
    fun closeDetail() {
        if (state.cronExecutionId != null) vm.closeCronExecution() else vm.closeCronTaskHistory()
    }
    BackHandler(enabled = inDetail) { closeDetail() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            eyebrow = "定时调度",
            title = if (inDetail) "任务详情" else appDestinationTitle(AppDestination.Cron),
            onBack = if (inDetail) ({ closeDetail() }) else null,
            actions = {
                if (!inDetail) {
                    TextButton(onClick = { showCreate = true }, modifier = Modifier.semantics { contentDescription = "新建定时" }) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("新建")
                    }
                }
                IconButton(onClick = vm::refreshCron, enabled = !state.cronLoading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        LazyColumn(
            state = if (inDetail) rememberLazyListState() else listState,
            contentPadding = rememberScreenContentPadding(horizontal = 0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!inDetail && state.cronJobs.isNotEmpty()) {
                item(key = "cron-summary") {
                    Text(
                        if (state.cronRunning) "定时已开启 · ${state.cronCount} 项" else "定时已停止 · ${state.cronCount} 项",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            state.cronError?.let { error ->
                item(key = "cron-error") {
                    ErrorLine(error)
                }
            }

            if (state.cronExecutionId != null) {
                item(key = "cron-execution") {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        CronSingleExecutionCard(
                            state = state,
                            onClose = vm::closeCronExecution,
                        )
                    }
                }
            }

            if (historyId != null) {
                val job = state.cronJobs.firstOrNull { it.id == historyId }
                if (job != null) {
                    item(key = "cron-info") {
                        CronJobInfo(
                            job = job, state = state,
                            onToggle = {
                                if (job.status.equals("paused", ignoreCase = true)) vm.resumeCronJob(job.id)
                                else pauseTarget = job
                            },
                            onDelete = { deleteTarget = job },
                        )
                    }
                }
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

            if (inDetail) return@LazyColumn
            when {
                state.cronLoading && state.cronJobs.isEmpty() -> {
                    item(key = "cron-loading") {
                        Text(
                            "正在读取定时任务",
                            color = colors.textSecondary,
                            modifier = Modifier.padding(16.dp),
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
                            CronJobRow(
                                job = job,
                                onOpen = { vm.openCronTaskHistory(job.id) },
                                onToggle = {
                                    if (job.status.equals("paused", ignoreCase = true)) vm.resumeCronJob(job.id)
                                    else pauseTarget = job
                                },
                                busy = state.cronLoading,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CronCreateDialog(
            destination = state.sessions.firstOrNull { it.id == state.settings.sessionId }?.title
                ?.takeIf { it.isNotBlank() } ?: "当前会话",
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
                Button(onClick = {
                    deleteTarget = null
                    if (historyId == job.id) vm.closeCronTaskHistory()
                    vm.deleteCronJob(job.id)
                }) { Text("删除") }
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

@Composable
private fun CronToggle(job: CronJob, busy: Boolean, onToggle: () -> Unit) {
    val status = job.status.lowercase()
    val paused = status == "paused"
    if (paused || status == "idle" || status == "running" || status == "active" || !job.nextRun.isNullOrBlank()) {
        Switch(
            checked = !paused, enabled = !busy, onCheckedChange = { onToggle() },
            modifier = Modifier.semantics { contentDescription = if (paused) "启用${job.name}" else "暂停${job.name}" },
        )
    } else {
        Text(statusChipLabel(status), color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CronJobRow(
    job: CronJob,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    busy: Boolean,
) {
    val colors = CloverTheme.colors
    val paused = job.status.equals("paused", ignoreCase = true)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "查看执行历史", onClick = onOpen).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                job.name.ifBlank { "未命名定时任务" }, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (job.schedule.isNotBlank()) {
                Text(job.schedule, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            val timing = when {
                paused -> "已暂停"
                !job.nextRun.isNullOrBlank() -> "下次 ${formatCronTimestamp(job.nextRun)}"
                job.status.equals("active", ignoreCase = true) -> "已启用"
                else -> ""
            }
            if (timing.isNotBlank()) Text(timing, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall.tabularDigits())
            job.lastError?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        CronToggle(job, busy, onToggle)
    }
    HorizontalDivider(color = colors.border)
}

@Composable
private fun CronJobInfo(
    job: CronJob,
    state: AppUiState,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = CloverTheme.colors
    val paused = job.status.equals("paused", ignoreCase = true)
    val sessionId = job.metadata["session_id"]?.takeIf { it.isNotBlank() }
    val session = sessionId?.let { id -> state.sessions.firstOrNull { it.id == id }?.title?.takeIf { it.isNotBlank() } ?: id }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(job.name.ifBlank { "未命名定时任务" }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            CronToggle(job, state.cronLoading, onToggle)
        }
        Text(job.schedule, style = MaterialTheme.typography.bodyMedium)
        if (job.status.equals("failed", ignoreCase = true) && !job.nextRun.isNullOrBlank()) Text("失败", color = colors.danger)
        job.expression.takeIf { it.isNotBlank() && it != job.schedule }?.let { Text("Cron · $it", color = colors.textSecondary) }
        if (session != null) {
            Text("投递到 ${localizedCronTarget(job.metadata["platform"])} · $session", color = colors.textSecondary)
        }
        job.metadata["mode"]?.takeIf { it.isNotBlank() }?.let { Text("执行方式 · ${localizedCronMode(it)}", color = colors.textSecondary) }
        if (job.description.isNotBlank()) Text(job.description)
        val runs = listOfNotNull(
            if (paused) "已暂停" else job.nextRun?.let { "下次 ${formatCronTimestamp(it)}" },
            job.lastRun?.let { "上次 ${formatCronTimestamp(it)}" },
            "已运行 ${job.runCount} 次", "错误 ${job.errorCount} 次",
        )
        Text(runs.joinToString(" · "), color = colors.textSecondary, style = MaterialTheme.typography.bodySmall.tabularDigits())
        job.lastError?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.danger) }
        TextButton(onClick = onDelete, enabled = !state.cronLoading) { Text("删除任务", color = colors.danger) }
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

private enum class CronRepeat(val title: String) {
    Daily("每天"), Weekly("每周"), Weekday("工作日"), Once("单次"), Custom("自定义"),
}

@Composable
private fun CronCreateDialog(
    destination: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, schedule: String, command: String, description: String) -> Unit,
) {
    val colors = CloverTheme.colors
    var name by rememberSaveable { mutableStateOf("") }
    var command by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf(CronRepeat.Daily) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var weekday by rememberSaveable { mutableStateOf(LocalDate.now().dayOfWeek.value - 1) }
    var hour by rememberSaveable { mutableIntStateOf(9) }
    var minute by rememberSaveable { mutableIntStateOf(0) }
    var datePicker by remember { mutableStateOf(false) }
    var timePicker by remember { mutableStateOf(false) }
    val time = "%02d:%02d".format(Locale.ROOT, hour, minute)
    val weekdays = "一二三四五六日"
    // These are exactly the natural-language forms accepted by the cron service.
    // A date means a single execution. Recurring rules have no start-date field.
    val schedule = when (repeat) {
        CronRepeat.Once -> "$day $time"
        CronRepeat.Daily -> "每天 $time"
        CronRepeat.Weekly -> "每周${weekdays[weekday]} $time"
        CronRepeat.Weekday -> "工作日 $time"
        CronRepeat.Custom -> custom.trim()
    }
    val context = LocalContext.current
    if (timePicker) DisposableEffect(context) {
        val dialog = TimePickerDialog(context, { _, h, m -> hour = h; minute = m }, hour, minute, true)
        dialog.setOnDismissListener { timePicker = false }
        dialog.show()
        onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
    }
    if (datePicker) DisposableEffect(context) {
        val date = LocalDate.parse(day)
        val dialog = DatePickerDialog(
            context, { _, y, m, d -> day = LocalDate.of(y, m + 1, d).toString() },
            date.year, date.monthValue - 1, date.dayOfMonth,
        )
        dialog.setOnDismissListener { datePicker = false }
        dialog.show()
        onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text("新建定时任务") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("名称（可选）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = command, onValueChange = { command = it }, label = { Text("要做的事") },
                    minLines = 2, modifier = Modifier.fillMaxWidth(),
                )
                Text("重复规则", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                WorkStatusFilters(CronRepeat.entries.map { it to it.title }, repeat, { repeat = it })
                if (repeat == CronRepeat.Weekly) {
                    WorkStatusFilters(weekdays.mapIndexed { index, label -> index to "周$label" }, weekday, { weekday = it })
                }
                if (repeat == CronRepeat.Custom) {
                    OutlinedTextField(
                        value = custom, onValueChange = { custom = it },
                        label = { Text("重复规则或 Cron 表达式") },
                        supportingText = { Text("每小时、每 30 分钟或 30 8 * * 1-5") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    if (repeat == CronRepeat.Once) {
                        OutlinedButton(onClick = { datePicker = true }) { Text("日期　$day") }
                    }
                    OutlinedButton(onClick = { timePicker = true }) { Text("时间　$time") }
                }
                if (schedule.isNotBlank()) Text(schedule, style = MaterialTheme.typography.titleSmall)
                Text("投递到 $destination")
                OutlinedTextField(
                    value = description, onValueChange = { description = it }, label = { Text("备注（可选）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "按已连接电脑的时间执行。电脑关机或服务停止时不会执行。",
                    color = colors.textSecondary, style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, schedule, command, description) },
                enabled = schedule.isNotBlank() && command.isNotBlank(),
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
    "command", "shell" -> "命令"
    "webhook" -> "回调"
    "prompt" -> "提示词"
    else -> raw.trim().ifBlank { "默认" }
}
