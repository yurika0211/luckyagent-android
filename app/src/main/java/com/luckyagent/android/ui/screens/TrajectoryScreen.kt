package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlaylistRemove
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.api.ToolTraceRecord
import com.luckyagent.android.ui.LaterToolCalls
import com.luckyagent.android.ui.traceAttempt
import com.luckyagent.android.ui.traceSuccess
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.TrajectoryFilter
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.HideSessionCardDialog
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits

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
            subtitle = state.settings.sessionId.ifBlank { "先打开一个会话" },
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

        val summary = trace
        if (summary != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(horizontalInsets)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SummaryStat("调用", (summary.totalCalls ?: summary.tools.size).toString(), Modifier.weight(1f))
                SummaryStat("成功", (summary.successes ?: rows.count { it.ok == true }).toString(), Modifier.weight(1f))
                SummaryStat("失败", (summary.failures ?: rows.count { it.ok == false }).toString(), Modifier.weight(1f))
                val rate = summary.successRate
                SummaryStat(
                    "成功率",
                    if (rate != null) "${(rate * 100).toInt()}%" else "—",
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(horizontalInsets)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                TrajectoryFilter.All to "全部",
                TrajectoryFilter.Success to "成功",
                TrajectoryFilter.Failure to "失败",
            ).forEach { (value, label) ->
                FilterChip(
                    selected = state.trajectoryFilter == value,
                    onClick = { vm.setTrajectoryFilter(value) },
                    label = { Text(label) },
                )
            }
        }

        CloverSearchField(
            query = state.trajectoryQuery,
            onQueryChange = vm::updateTrajectoryQuery,
            placeholder = "搜索工具、参数或结果",
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(horizontalInsets)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(records, key = { _, row -> row.key }) { _, row ->
                        TrajectoryEventCard(
                            row,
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

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = CloverTheme.colors
    Column(
        modifier.padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.titleMedium.tabularDigits(), fontWeight = FontWeight.SemiBold, color = colors.text)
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
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(tone),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                record.name.ifBlank { "未命名工具" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                modifier = Modifier.weight(1f),
            )
            if (onHide != null) {
                IconButton(onClick = { confirmHide = true }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "隐藏轨迹", modifier = Modifier.size(18.dp), tint = colors.textTertiary)
                }
            }
            when (row.ok) {
                true -> StatusChip("success")
                false -> StatusChip("failure")
                null -> Unit
            }
            record.durationMs?.let {
                Spacer(Modifier.width(6.dp))
                MetaChip("${it} ms")
            }
        }
        row.neutralLabel?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
        if (!record.annotation.isNullOrBlank()) {
            Text(record.annotation, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        DetailDisclosure("调用参数", record.arguments, json = true, previewLines = 2)
        DetailDisclosure("返回结果", record.result, json = true, previewLines = 3)
        if (!record.error.isNullOrBlank()) {
            Text(record.error, color = if (row.ok == null) colors.textSecondary else colors.danger, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
