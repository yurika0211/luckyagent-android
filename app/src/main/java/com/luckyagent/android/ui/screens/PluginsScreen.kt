package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.InstalledPlugin
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.rememberCloverHaptics
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    val manager = state.pluginManager
    var query by rememberSaveable(state.settings.apiBase) { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("全部") }
    var dialog by rememberSaveable(state.settings.apiBase) { mutableStateOf<String?>(null) }
    var detailName by remember(state.taskConnection) { mutableStateOf<String?>(null) }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var dialogChangeCount by rememberSaveable { mutableStateOf(0) }
    val busy = manager.operation != null
    val canManage = manager.loaded && manager.loadError == null && !manager.loading && !busy
    val selected = remember(manager.plugins, selectedName) { manager.plugins.firstOrNull { it.name == selectedName } }
    val needle = query.trim()
    val filtered = remember(manager.plugins, filter, needle) {
        manager.plugins.filter { plugin ->
            val matchesFilter = when (filter) {
                "已启用" -> plugin.enabled
                "已停用" -> !plugin.enabled
                "异常" -> !plugin.error.isNullOrBlank()
                else -> true
            }
            matchesFilter && (plugin.name.contains(needle, ignoreCase = true) ||
                plugin.description.contains(needle, ignoreCase = true) ||
                plugin.source.contains(needle, ignoreCase = true) ||
                plugin.version.contains(needle, ignoreCase = true))
        }
    }
    fun openDialog(kind: String, name: String = "") {
        vm.clearPluginOperationError()
        selectedName = name
        dialogChangeCount = manager.changeCount
        dialog = kind
    }
    LaunchedEffect(manager.changeCount) {
        if (manager.changeCount > dialogChangeCount) dialog = null
    }

    val alpha = effectiveCardAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.card)
    Column(Modifier.fillMaxSize().background(CloverTheme.colors.bg.copy(alpha = alpha))) {
        ScreenHeader(
            eyebrow = "扩展插件",
            title = appDestinationTitle(com.luckyagent.android.ui.AppDestination.Plugins),
            actions = {
                IconButton(onClick = vm::refreshPlugins, enabled = !manager.loading && !busy) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新插件")
                }
                IconButton(onClick = { openDialog("install") }, enabled = canManage) {
                    Icon(Icons.Outlined.Add, contentDescription = "安装插件")
                }
            },
        )
        if (manager.loading || busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(360.dp),
            contentPadding = rememberScreenContentPadding(horizontal = 16.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (manager.restartRequired) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CloverRadii.Nested),
                        color = colors.warningSoft,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                "变更已保存，重启电脑端服务后生效。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.warning,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                CloverCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Widgets, contentDescription = null, tint = colors.accent)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("已安装插件", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
                            Text(
                                when {
                                    !manager.loaded -> "正在读取服务端安装列表…"
                                    manager.loadError != null && manager.plugins.isEmpty() -> "未能获取安装列表"
                                    else -> "${manager.plugins.size} 个插件 · ${manager.plugins.count { it.enabled }} 个设为启用"
                                },
                                style = MaterialTheme.typography.bodySmall.tabularDigits(),
                                color = colors.textSecondary,
                            )
                        }
                        TextButton(onClick = { openDialog("install") }, enabled = canManage) { Text("安装") }
                    }
                    Text("插件可提供技能、命令、子智能体和 MCP 服务。", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                    Text(
                        "这里显示已保存的启用设置。安装、更新、启停或卸载后，需要重启 LuckyAgent 服务才能生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
            if (busy) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    when (manager.operation?.substringBefore(':')) {
                        "install" -> "正在下载并安装插件，请稍候…"
                        "update" -> "正在从已记录来源更新插件，请稍候…"
                        else -> "正在保存插件变更…"
                    },
                    color = colors.accent,
                )
            }
            manager.message?.let { message ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.accent)
                }
            }
            manager.loadError?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    CloverCard {
                        Text(if (manager.plugins.isEmpty()) "暂时无法读取插件" else "刷新失败，下面保留上次读取的列表", fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(error, color = colors.danger)
                        TextButton(onClick = vm::refreshPlugins, enabled = !manager.loading && !busy) { Text("重试") }
                    }
                }
            }
            if (dialog == null) manager.operationError?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) { Text(error, color = colors.danger) }
            }
            if (manager.plugins.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CloverSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索插件、来源或版本",
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("全部", "已启用", "已停用", "异常").forEach { label ->
                            FilterChip(
                                selected = filter == label, onClick = { filter = label }, label = { Text(label) },
                                leadingIcon = if (filter == label) {
                                    { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) }
                                } else null,
                                border = null,
                            )
                        }
                    }
                }
            }
            if (manager.loaded && !manager.loading && manager.loadError == null && manager.plugins.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        title = "还没有安装插件", body = "从 Git 仓库或服务端已有的插件目录安装。",
                        actionLabel = "安装插件", onAction = { openDialog("install") },
                    )
                }
            } else if (manager.plugins.isNotEmpty() && filtered.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(title = "没有匹配的插件", body = "换个关键词或筛选条件试试。")
                }
            }
            items(filtered, key = { it.name }) { plugin ->
                PluginListRow(
                    plugin = plugin, canManage = canManage,
                    onToggle = { vm.setPluginEnabled(plugin.name, it) },
                    onDetails = { detailName = plugin.name },
                )
            }
        }
    }
    manager.plugins.firstOrNull { it.name == detailName }?.let { plugin ->
        ModalBottomSheet(onDismissRequest = { detailName = null }, containerColor = colors.bg) {
            PluginDetails(
                plugin = plugin, canManage = canManage,
                onToggle = { vm.setPluginEnabled(plugin.name, it) },
                onUpdate = { detailName = null; openDialog("update", plugin.name) },
                onRemove = { detailName = null; openDialog("remove", plugin.name) },
            )
            manager.operationError?.let { Text(it, color = colors.danger, modifier = Modifier.padding(16.dp)) }
        }
    }
    dialog?.let { kind ->
        PluginChangeDialog(
            kind = kind, plugin = selected, busy = busy, error = manager.operationError,
            onDismiss = { dialog = null; vm.clearPluginOperationError() },
            onInstall = vm::installPlugin,
            onUpdate = { trust -> selected?.let { vm.updatePlugin(it.name, trust) } },
            onRemove = { selected?.let { vm.removePlugin(it.name) } },
        )
    }
}

// A plugin name is not evidence of a verified publisher. Use capability glyphs.
private fun pluginGlyph(plugin: InstalledPlugin) = when (plugin.name.lowercase()) {
    "github", "gitlab" -> Icons.Outlined.Code
    "google-drive", "google_drive", "google drive" -> Icons.Outlined.FolderOpen
    "google-calendar", "google_calendar", "google calendar" -> Icons.Outlined.CalendarMonth
    "google-docs", "google_docs", "google docs" -> Icons.Outlined.Description
    "google-sheets", "google_sheets", "google sheets" -> Icons.Outlined.GridOn
    "weather", "weather-query" -> Icons.Outlined.Cloud
    "timezone", "time" -> Icons.Outlined.Schedule
    else -> when {
        plugin.commands.isNotEmpty() -> Icons.Outlined.Terminal
        plugin.mcpServers.isNotEmpty() -> Icons.Outlined.Cloud
        plugin.skills.isNotEmpty() -> Icons.Outlined.Description
        else -> Icons.Outlined.Widgets
    }
}

@Composable
private fun PluginListRow(
    plugin: InstalledPlugin,
    canManage: Boolean,
    onToggle: (Boolean) -> Unit,
    onDetails: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    val haptics = rememberCloverHaptics()
    val blocked = !plugin.error.isNullOrBlank() || plugin.requiresTrust && !plugin.trusted
    val status = when {
        !plugin.error.isNullOrBlank() -> "异常"
        plugin.requiresTrust && !plugin.trusted -> "待授权执行"
        plugin.enabled -> "已启用"
        else -> "已停用"
    }
    val info = if (onDetails == null) Modifier else Modifier.clickable(onClickLabel = "查看插件详情", onClick = onDetails)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(info).heightIn(min = 68.dp).padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(pluginGlyph(plugin), null, Modifier.size(30.dp), tint = colors.textSecondary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(plugin.name, style = MaterialTheme.typography.bodyLarge, color = colors.text,
                    maxLines = if (onDetails == null) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                val version = plugin.version.takeIf { it.isNotBlank() }?.let { "v$it" }
                Text(listOfNotNull(version, status).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.tabularDigits(),
                    color = if (blocked) colors.danger else colors.textSecondary)
            }
        }
        Switch(
            checked = plugin.enabled, enabled = canManage && (plugin.enabled || !blocked),
            onCheckedChange = { haptics.toggle(it); onToggle(it) },
            modifier = Modifier.semantics { contentDescription = "${plugin.name} 的启用设置" },
        )
    }
    HorizontalDivider(color = colors.border)
}

@Composable
private fun PluginDetails(
    plugin: InstalledPlugin,
    canManage: Boolean,
    onToggle: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = CloverTheme.colors
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("插件详情", style = MaterialTheme.typography.titleMedium)
        PluginListRow(plugin, canManage, onToggle)
        if (plugin.description.isNotBlank()) Text(plugin.description, style = MaterialTheme.typography.bodyMedium, color = colors.text)
        plugin.error?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.danger) }
        Text(when {
            plugin.trusted -> "已信任执行"
            plugin.requiresTrust -> "包含执行组件。请在更新时授予执行信任，再启用插件。"
            else -> "提示词组件"
        }, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        if (plugin.hookCount > 0) Text("${plugin.hookCount} 个钩子")
        val metadata = buildString {
            appendLine("来源：${plugin.source}")
            if (plugin.ref.isNotBlank()) appendLine("版本引用：${plugin.ref}")
            if (plugin.subdir.isNotBlank()) appendLine("子目录：${plugin.subdir}")
            if (plugin.installedAt.isNotBlank()) appendLine("安装时间：${plugin.installedAt}")
            if (plugin.revision.isNotBlank()) appendLine("提交：${plugin.revision}")
        }.trim()
        SelectionContainer { Text(metadata, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colors.textSecondary) }
        if (plugin.skills.isNotEmpty()) DetailDisclosure("技能", plugin.skills.joinToString("\n"), monospace = true)
        if (plugin.commands.isNotEmpty()) DetailDisclosure("命令", plugin.commands.joinToString("\n") { "/${plugin.name}:$it" }, monospace = true)
        if (plugin.agents.isNotEmpty()) DetailDisclosure("智能体", plugin.agents.joinToString("\n"), monospace = true)
        if (plugin.mcpServers.isNotEmpty()) DetailDisclosure("MCP 服务", plugin.mcpServers.joinToString("\n"), monospace = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onUpdate, enabled = canManage) {
                Icon(Icons.Outlined.Update, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("更新")
            }
            TextButton(onClick = onRemove, enabled = canManage) {
                Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp), tint = colors.danger)
                Spacer(Modifier.width(4.dp))
                Text("卸载", color = colors.danger)
            }
        }
    }
}

@Composable
private fun PluginChangeDialog(
    kind: String,
    plugin: InstalledPlugin?,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onInstall: (String, String, String, Boolean) -> Unit,
    onUpdate: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = CloverTheme.colors
    var source by rememberSaveable(kind) { mutableStateOf("") }
    var ref by rememberSaveable(kind) { mutableStateOf("") }
    var subdir by rememberSaveable(kind) { mutableStateOf("") }
    var trust by rememberSaveable(kind, plugin?.name) { mutableStateOf(false) }
    var advanced by rememberSaveable(kind) { mutableStateOf(false) }
    val installing = kind == "install"
    val removing = kind == "remove"
    val title = when (kind) { "install" -> "安装插件"; "update" -> "更新 ${plugin?.name.orEmpty()}"; else -> "卸载 ${plugin?.name.orEmpty()}" }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text(title) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    installing -> {
                        OutlinedTextField(
                            value = source, onValueChange = { source = it }, enabled = !busy,
                            label = { Text("Git 仓库或服务端目录") },
                            placeholder = { Text("https://github.com/team/plugins.git") },
                            modifier = Modifier.fillMaxWidth(), maxLines = 3,
                        )
                        Text("本地目录指运行 LuckyAgent 的电脑上的路径。", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { advanced = !advanced }, enabled = !busy) { Text(if (advanced) "收起安装选项" else "指定版本和子目录") }
                        if (advanced) {
                            OutlinedTextField(value = ref, onValueChange = { ref = it }, enabled = !busy, label = { Text("版本 / 分支（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = subdir, onValueChange = { subdir = it }, enabled = !busy, label = { Text("仓库内插件目录（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    removing -> Text("将 ${plugin?.name.orEmpty()} 从安装列表移除，重启服务后停止加载。已有会话保留。")
                    else -> {
                        Text("从已记录的来源重新安装。新版本需要重新授予执行信任。")
                        plugin?.let { SelectionContainer { Text(it.source, style = MaterialTheme.typography.bodySmall) } }
                    }
                }
                if (!removing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = trust, onCheckedChange = { trust = it }, enabled = !busy)
                        Text("信任本次安装版本的执行组件", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        "勾选后允许插件声明的 MCP、钩子及脚本按服务端权限运行。未勾选时，含 MCP 或钩子的插件将保存为停用。",
                        style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    )
                    if (!installing && plugin?.enabled == false) Text("更新保留当前停用设置，完成后可手动启用。", style = MaterialTheme.typography.bodySmall)
                }
                Text("变更保存后，重启 LuckyAgent 服务生效。", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = colors.danger) }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp)); Text("正在处理，请稍候…")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && if (installing) source.isNotBlank() else plugin != null,
                onClick = { when { installing -> onInstall(source, ref, subdir, trust); removing -> onRemove(); else -> onUpdate(trust) } },
            ) { Text(when { installing -> "安装"; removing -> "卸载"; else -> "更新" }) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}
