package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.ConversationTask
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverCard

@Composable
internal fun ConversationDeliveryCards(state: AppUiState, vm: AppViewModel) {
    val sessionId = state.settings.sessionId
    var expanded by remember(sessionId) { mutableStateOf(false) }
    state.conversationReturn?.takeIf { state.mainSessionId == sessionId }?.let { offer ->
        CloverCard {
            Text("欢迎回来", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (offer.items.isEmpty() && offer.recap.isBlank()) {
                Text("可以接着聊。")
            }
            if (offer.recap.isNotBlank()) {
                Text("上次聊到 " + offer.recap, style = MaterialTheme.typography.bodyMedium)
            }
            for (task in offer.items) {
                Text(conversationTaskTitle(task), style = MaterialTheme.typography.bodyMedium)
                if (task.summary.isNotBlank()) {
                    Text(task.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            if (offer.items.isNotEmpty()) {
                TextButton(onClick = {
                    expanded = true
                    vm.markConversationInboxRead()
                    vm.dismissConversationReturn()
                }) { Text("查看任务进展") }
            }
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = { vm.giveConversationFeedback(offer, helpful = true) }) { Text("有用") }
                TextButton(onClick = { vm.giveConversationFeedback(offer, helpful = false) }) { Text("没用") }
                TextButton(onClick = { vm.giveConversationFeedback(offer, intrusive = true) }) { Text("打扰") }
                TextButton(onClick = vm::dismissConversationReturn) { Text("关闭") }
            }
        }
    }
    val inbox = state.conversationInbox ?: return
    val tasks = inbox.items.filter { it.deliverySessionId == sessionId }
    if (tasks.isEmpty()) return
    val unread = tasks.count { it.sequence > inbox.readThrough }
    CloverCard {
        TextButton(onClick = {
            expanded = !expanded
            if (expanded && unread > 0) vm.markConversationInboxRead()
        }) {
            val label = if (unread > 0) "后台任务（" + unread + " 条新进展）" else "后台任务"
            Text(label)
        }
        if (expanded) {
            Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                for (task in tasks) {
                    HorizontalDivider()
                    Text(conversationTaskTitle(task), style = MaterialTheme.typography.bodyMedium)
                    if (task.summary.isNotBlank()) Text(task.summary, style = MaterialTheme.typography.bodySmall)
                    Row {
                        task.executionSessionId?.takeIf { it.isNotBlank() }?.let { execution ->
                            TextButton(onClick = { vm.openSession(execution) }) { Text("打开任务会话") }
                        }
                        if (task.canCancel) {
                            TextButton(onClick = { vm.stopConversationTask(task) }) { Text("停止任务") }
                        }
                    }
                }
            }
        }
    }
}

internal fun conversationTaskTitle(task: ConversationTask): String {
    val status = when (task.status) {
        "queued" -> "排队中"
        "running" -> "进行中"
        "waiting_approval" -> "等待确认"
        "blocked" -> "阻塞"
        "partial" -> "部分结果"
        "completed" -> "已完成"
        "cancelled" -> "已取消"
        "expired" -> "已过期"
        "suspended" -> "已暂停"
        "unverified" -> "未验证"
        else -> "待确认"
    }
    return status + " · " + task.title.ifBlank { "后台任务" }
}
