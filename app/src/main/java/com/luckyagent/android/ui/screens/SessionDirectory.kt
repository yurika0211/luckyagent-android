package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.ui.*
import com.luckyagent.android.ui.components.FullWindowDialog
import com.luckyagent.android.ui.theme.CloverTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Projects are the existing session property. A pinned conversation retains its project. */
internal fun projectSessions(sessions: List<RuntimeSession>): Map<String, List<RuntimeSession>> =
    sessions.filterNot { isFixedRoleSession(it) || it.project.isNullOrBlank() }
        .groupBy { it.project.orEmpty().trim() }

internal fun historyGroups(
    sessions: List<RuntimeSession>,
    main: String?,
    today: LocalDate,
    zone: ZoneId,
): Map<String, List<RuntimeSession>> {
    val groups = sessions.filterNot { it.id == main }.groupBy { row ->
        val time = row.updatedAt ?: row.createdAt
        val date = time?.let { runCatching { Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull() }
        when (fixedSessionRole(row.agentRole)) {
            FixedSessionRole.Worker -> SESSION_GROUP_WORKER
            FixedSessionRole.Delegated -> SESSION_GROUP_DELEGATED
            null -> when {
                row.pinned -> SESSION_GROUP_PINNED
                date == null -> "更早"
                !date.isBefore(today) -> "今天"
                !date.isBefore(today.minusDays(7)) -> "过去七天"
                else -> "更早"
            }
        }
    }
    return listOf(SESSION_GROUP_PINNED, "今天", "过去七天", "更早", SESSION_GROUP_DELEGATED, SESSION_GROUP_WORKER)
        .mapNotNull { title -> groups[title]?.let { title to it } }.toMap()
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun DirectoryRow(
    row: RuntimeSession, state: AppUiState, open: (String) -> Unit, more: ((RuntimeSession) -> Unit)? = null,
) {
    val c = CloverTheme.colors
    val current = row.id == state.settings.sessionId
    val draft = state.draftPreviews[row.id]
    val item = remember(row, draft) { sessionDrawerRowContent(row, draft) }
    val unread = !current && (row.messageCount ?: 0) > 0 && row.id !in state.readSessionIds
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .then(if (current) Modifier.background(c.text.copy(alpha = .06f)) else Modifier)
            .semantics { selected = current }
            .combinedClickable(role = Role.Button, onLongClick = more?.let { { it(row) } }, onClick = { open(row.id) })
            .heightIn(min = 56.dp).padding(start = 8.dp, end = if (more != null) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.pinned) Icon(Icons.Outlined.PushPin, "置顶", Modifier.size(14.dp), c.textSecondary)
                Text(item.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = c.text, style = MaterialTheme.typography.bodyMedium)
                if (current) Icon(Icons.Outlined.Check, "当前会话", Modifier.size(15.dp), c.text)
                if (unread) Text("未读", style = MaterialTheme.typography.labelSmall, color = c.accent)
                if (row.id in state.workingSessionIds) Text("运行中", style = MaterialTheme.typography.labelSmall, color = c.success)
                (row.updatedAt ?: row.createdAt)?.let {
                    Text(formatSessionRowTime(it), style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
                }
            }
            if (item.summary.isNotBlank()) Text(if (!draft.isNullOrBlank()) "草稿 · ${item.summary}" else item.summary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            val details = listOfNotNull(row.project?.takeIf { !item.fixedRole && it.isNotBlank() },
                row.messageCount?.let { "$it 条消息" }).joinToString(" · ")
            if (details.isNotBlank()) Text(details, color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        if (more != null) IconButton(onClick = { more(row) }) {
            Icon(Icons.Outlined.MoreHoriz, "管理${item.title}", Modifier.size(18.dp), c.textSecondary)
        }
    }
    HorizontalDivider(color = c.border.copy(alpha = .65f))
}

@Composable
internal fun ProjectStrip(projects: Map<String, List<RuntimeSession>>) {
    val open = LocalSessionTools.current
    val c = CloverTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { open(SessionTool.Projects()) }.padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("项目", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("全部项目", style = MaterialTheme.typography.labelMedium)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(17.dp))
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(projects.keys.toList(), key = { it }) { name ->
            Column(Modifier.width(146.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceAlt)
                .clickable { open(SessionTool.Projects(name)) }.padding(12.dp)) {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = c.text)
                Text("${projects[name].orEmpty().size} 个会话", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
            }
        }
    }
}

@Composable
internal fun ProjectDirectory(tool: SessionTool.Projects, state: AppUiState, vm: AppViewModel, close: () -> Unit) {
    val c = CloverTheme.colors
    val groups = remember(state.sessions) { projectSessions(state.sessions) }
    var current by remember(tool) { mutableStateOf(tool.name) }
    val active = current
    val rows = groups[active].orEmpty()
    var title by remember(active) { mutableStateOf<String?>(null) }
    fun back() { if (active != null && tool.name == null) current = null else close() }
    fun returnToChat() {
        close()
        if (state.destination != AppDestination.Chat) vm.navigate(AppDestination.Chat)
    }
    FullWindowDialog(onDismissRequest = ::back) {
        Column(Modifier.fillMaxSize().background(c.bg).safeDrawingPadding().padding(horizontal = 12.dp)) {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
                Text(active ?: "项目", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (active != null && rows.isNotEmpty()) IconButton(onClick = { title = "" }) {
                    Icon(Icons.Outlined.Add, "在此项目新建会话")
                }
            }
            if (state.sessionQuery.isNotBlank()) TextButton(onClick = {
                vm.updateSessionQuery("")
                vm.refreshSessions()
            }) { Text("清除搜索并显示全部项目") }
            if (state.sessionsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.sessionsError?.let { Text(it, color = c.danger) }
            key(active) {
                LazyColumn {
                    if (active == null) {
                        items(groups.keys.toList(), key = { it }) { name ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { current = name }.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Outlined.Folder, null, Modifier.size(20.dp))
                                Text(name, Modifier.weight(1f))
                                Text("${groups[name].orEmpty().size} 个会话", color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp))
                            }
                            HorizontalDivider(color = c.border)
                        }
                        if (groups.isEmpty() && !state.sessionsLoading) item { Text("没有已分类的会话", Modifier.padding(16.dp)) }
                    } else {
                        item { Text("会话 · ${rows.size}", Modifier.padding(8.dp), style = MaterialTheme.typography.titleSmall) }
                        items(rows, key = { it.id }) { row ->
                            DirectoryRow(row, state, { id ->
                                if (vm.chatCurrent(state)) {
                                    if (id != state.settings.sessionId) vm.selectSession(id)
                                    returnToChat()
                                }
                            })
                        }
                        if (rows.isNotEmpty()) item {
                            TextButton(onClick = { title = "" }, modifier = Modifier.fillMaxWidth()) { Text("在此项目新建会话") }
                        }
                    }
                }
            }
        }
        if (title != null && active != null) AlertDialog(
            onDismissRequest = { title = null }, title = { Text("新建会话") },
            text = { OutlinedTextField(title.orEmpty(), { title = it }, singleLine = true, label = { Text("会话标题") }) },
            confirmButton = {
                TextButton(enabled = !title.isNullOrBlank() && rows.isNotEmpty(), onClick = {
                    if (vm.chatCurrent(state) && vm.ui.value.sessions.any { !isFixedRoleSession(it) && it.project?.trim() == active }) {
                        vm.createSession(title.orEmpty().trim(), active)
                        title = null
                        returnToChat()
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { title = null }) { Text("取消") } },
        )
    }
}