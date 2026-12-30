package com.luckyagent.android.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlaylistRemove
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.api.ToolTraceRecord
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.LaterToolCalls
import com.luckyagent.android.ui.TrajectoryFilter
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.HideSessionCardDialog
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits
import com.luckyagent.android.ui.traceAttempt
import com.luckyagent.android.ui.traceSuccess

@Composable
fun TrajectoryScreen(state: AppUiState, vm: AppViewModel) {
    val trace = state.trajectory?.takeIf { it.sessionId.isNullOrBlank() || it.sessionId == state.settings.sessionId }
    val rows = remember(trace) { trace?.trajectoryRows().orEmpty() }
    val records = remember(rows, state.trajectoryFilter, state.trajectoryQuery, state.hiddenSessionCards, state.settings.sessionId) {
        val q = state.trajectoryQuery.trim().lowercase()
        val sessionId = state.settings.sessionId
        rows.filter { row ->
            val record = row.record
            if (hiddenSessionCard(state.hiddenSessionCards, sessionId, SessionCardKind.Trace, row.key)) return@filter false
            val okFilter = row.matches(state.trajectoryFilter)
            val okQuery = q.isEmpty() || listOfNotNull(
                record.name,
                record.annotation,
                record.arguments,
                record.result,
                record.error,
            ).any { it.lowercase().contains(q) }
            okFilter && okQuery
        }
    }

    val colors = CloverTheme.colors
    Column(
        Modifier
            .fillMaxSize(),
    ) {
        ScreenHeader(
            eyebrow = "工具轨迹",
            title = appDestinationTitle(AppDestination.Trajectory),
            onBack = { vm.navigate(AppDestination.Chat) },
            actions = {
                IconButton(onClick = vm::refreshTrajectory) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        val horizontalInsets = LocalContentHorizontalInsets.current
        if (state.trajectoryLoading) {
            Text(
                "正在读取本轮轨迹",
                color = colors.textSecondary,
                modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp),
            )
        }
        state.trajectoryError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }

        CloverSearchField(
            query = state.trajectoryQuery,
            onQueryChange = vm::updateTrajectoryQuery,
            placeholder = "搜索工具、参数或结果",
            modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp),
        )
        WorkStatusFilters(
            options = listOf(
                TrajectoryFilter.All to "全部",
                TrajectoryFilter.Success to "成功",
                TrajectoryFilter.Failure to "失败",
            ),
            selected = state.trajectoryFilter,
            onSelect = vm::setTrajectoryFilter,
            modifier = Modifier.windowInsetsPadding(horizontalInsets),
        )
        if (trace != null) {
            val title = state.sessions.firstOrNull { it.id == state.settings.sessionId }?.title
            val counts = remember(trace, rows) {
                listOfNotNull(
                    "共 ${trace.totalCalls ?: trace.tools.size} 次",
                    "成功 ${trace.successes ?: rows.count { it.ok == true }}",
                    "失败 ${trace.failures ?: rows.count { it.ok == false }}",
                    trace.successRate?.let { "成功率 ${(it * 100).toInt()}%" },
                ).joinToString("　")
            }
            Text(
                title?.takeIf { it.isNotBlank() }?.let { "$it · $counts" } ?: counts,
                modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall.tabularDigits(), color = colors.textSecondary,
            )
        }
        when {
            state.settings.sessionId.isBlank() -> {
                EmptyState(
                    title = "还没有会话",
                    body = "先回聊天打开一轮对话，工具调用会出现在这里。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "打开聊天",
                    onAction = { vm.navigate(AppDestination.Chat) },
                )
            }
            !state.trajectoryLoading && state.trajectoryError != null && records.isEmpty() -> {
                LoadFailedState("轨迹", vm::refreshTrajectory, Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding())
            }
            !state.trajectoryLoading && state.trajectoryError == null && records.isEmpty() && trace?.tools.isNullOrEmpty() -> {
                EmptyState(
                    title = "这轮还没有轨迹",
                    body = "聊天里用到工具之后，调用会按步骤出现在这里。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(AppDestination.Chat) },
                    icon = {
                        Icon(
                            Icons.Outlined.PlaylistRemove,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(48.dp),
                        )
                    },
                    centered = true,
                )
            }
            !state.trajectoryLoading && records.isEmpty() -> {
                EmptyState(
                    title = "没有匹配的轨迹",
                    body = "换个筛选，或回到聊天继续这一轮。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "回到聊天",
                    onAction = { vm.navigate(AppDestination.Chat) },
                )
            }
            else -> {
                LazyColumn(
                    contentPadding = rememberScreenContentPadding(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(records, key = { _, row -> row.key }) { index, row ->
                        TrajectoryEventCard(
                            row,
                            last = index == records.lastIndex,
                            onHide = {
                                vm.hideSessionCard(
                                    state.settings.sessionId,
                                    SessionCardKind.Trace,
                                    row.key,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun traceRecordKey(record: ToolTraceRecord, index: Int, offset: Int): String {
    val id = record.id?.trim().orEmpty()
    if (id.isNotEmpty()) return id
    return "page-${offset + index}-${record.name}-${record.arguments.orEmpty().hashCode()}"
}

internal data class TrajectoryRow(
    val record: ToolTraceRecord,
    val key: String,
    val ok: Boolean?,
    val neutralLabel: String?,
) {
    fun matches(filter: TrajectoryFilter) = when (filter) {
        TrajectoryFilter.All -> true
        TrajectoryFilter.Success -> ok == true
        TrajectoryFilter.Failure -> ok == false
    }
}

internal fun SessionToolTrace.trajectoryRows(): List<TrajectoryRow> {
    val later = LaterToolCalls()
    val keys = mutableSetOf<String>()
    return tools.indices.reversed().map { index ->
        val record = tools[index]
        val attempt = later.observeInReverse(record.traceAttempt())
        val key = traceRecordKey(record, index, offset ?: 0)
        val unique = if (keys.add(key)) key else "$key-duplicate-$index"
        val label = attempt.preparationLabel ?: if (attempt.traceSuccess == null) "等待结果" else null
        TrajectoryRow(record, unique, attempt.traceSuccess, label)
    }.asReversed()
}

@Composable
private fun TrajectoryEventCard(
    row: TrajectoryRow,
    last: Boolean,
    onHide: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    var confirmHide by remember { mutableStateOf(false) }
    if (confirmHide && onHide != null) {
        HideSessionCardDialog(
            name = "轨迹",
            onDismiss = { confirmHide = false },
            onConfirm = {
                confirmHide = false
                onHide()
            },
        )
    }
    val record = row.record
    val tone = when (row.ok) {
        true -> colors.success
        false -> colors.danger
        null -> colors.textTertiary
    }
    var expanded by rememberSaveable(row.key) { mutableStateOf(false) }
    val line = colors.border
    Column(
        Modifier.fillMaxWidth().drawBehind {
            val x = 5.dp.toPx()
            val y = 17.dp.toPx()
            if (!last) drawLine(line, Offset(x, y), Offset(x, size.height + y), 1.dp.toPx())
            drawCircle(tone, 4.dp.toPx(), Offset(x, y))
        }.padding(start = 20.dp, bottom = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = if (expanded) "收起记录" else "展开记录") { expanded = !expanded }
                .heightIn(min = 48.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        record.name.ifBlank { "未命名工具" }, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall, color = colors.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val status = when (row.ok) {
                        true -> "完成"
                        false -> "失败"
                        null -> row.neutralLabel ?: "等待结果"
                    }
                    Text(status, color = tone, style = MaterialTheme.typography.bodySmall)
                }
                val info = listOfNotNull(
                    record.annotation?.takeIf { it.isNotBlank() },
                    record.durationMs?.let { "$it ms" },
                ).joinToString(" · ")
                if (info.isNotBlank()) Text(
                    info, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
                if (!record.error.isNullOrBlank()) Text(
                    record.error, color = if (row.ok == null) colors.textSecondary else colors.danger,
                    style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null, modifier = Modifier.size(32.dp).padding(5.dp), tint = colors.textSecondary,
            )
        }
        if (expanded) {
            if (!record.arguments.isNullOrBlank()) {
                Text("调用参数", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                DetailDisclosure("调用参数", record.arguments, json = true, previewLines = 8)
            }
            if (!record.result.isNullOrBlank()) {
                Text("返回结果", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                DetailDisclosure("返回结果", record.result, json = true, previewLines = 8)
            }
            if (onHide != null) {
                TextButton(onClick = { confirmHide = true }) { Text("隐藏轨迹", color = colors.textSecondary) }
            }
        }
    }
}
