package com.luckyagent.android.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

private val categoryLabels = listOf("Agent", "模型", "记忆", "运行时", "安全")
private val protectedPath = Regex("""^(models\.endpoints|mcp\.servers|fallbacks|custom_models|extra)$|\.(encrypt_key|proxy|pre_tool_use|post_tool_use)$""")
private val securityKey = Regex("""auto_approve|disabled_tools|allowed_.*|admin_ids|enable_cors|cors_origins|block_on_secrets|allow_.*|require_approval|require_confirmation|blocked_groups""")

private fun RuntimeConfigSchemaField.category(): String {
    if (secret || protectedPath.containsMatchIn(path) || securityKey.matches(path.substringAfterLast('.'))) return "安全"
    return when (path.substringBefore('.')) {
        "agent", "delegate", "autonomy", "proactive", "behavior" -> "Agent"
        "temperature", "stream_mode", "model_router", "models", "embedding", "limits", "tts", "image_generation" -> "模型"
        "memory", "context", "context_budget", "rag" -> "记忆"
        else -> "运行时"
    }
}

private fun RuntimeConfigSchemaField.displayName() = fieldLabels[path] ?: path.substringAfterLast('.')

private fun parseField(type: String, value: String): JsonElement? = when (type) {
    "integer" -> value.toLongOrNull()?.let { JsonPrimitive(it) }
    "number" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { JsonPrimitive(it) }
    "array" -> runCatching { Json.parseToJsonElement(value) as? JsonArray }.getOrNull()
    "object" -> runCatching { Json.parseToJsonElement(value) as? JsonObject }.getOrNull()
    else -> JsonPrimitive(value)
}

@Composable
fun RuntimeSettingsPanel(state: AppUiState, vm: AppViewModel, onEdit: () -> Unit) {
    val colors = CloverTheme.colors
    val schema = state.runtimeConfigSchema
    val fields = remember(schema) { schema?.fields.orEmpty().distinctBy { it.path } }
    val applyGroups = remember(schema) {
        buildMap<String, String> {
            schema?.groups?.forEach { (group, paths) -> paths.forEach { path -> put(path, group) } }
        }
    }
    val categories = remember(fields) { categoryLabels.filter { name -> fields.any { it.category() == name } } }
    val busy = state.runtimeConfigLoading || state.runtimeConfigSaving
    val draft = state.runtimeConfigDraft
    val originals = state.runtimeConfig?.config
    val editedText = remember { mutableStateMapOf<String, String>() }
    val invalid = remember { mutableStateMapOf<String, Boolean>() }
    var clearSecrets by remember { mutableStateOf(emptySet<String>()) }
    var query by remember { mutableStateOf("") }
    var active by remember(categories) { mutableStateOf(categories.firstOrNull()) }
    var pendingAction by remember { mutableStateOf<String?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    val changed = remember(fields, draft, originals, clearSecrets) {
        fields.filter { it.path in clearSecrets || draft?.getPath(it.path) != originals?.getPath(it.path) }
    }
    val pending = changed.isNotEmpty() || invalid.isNotEmpty()
    val groups = remember(fields, active, query) {
        val term = query.trim()
        fields.filter {
            if (term.isEmpty()) it.category() == active
            else it.path.contains(term, true) || it.displayName().contains(term, true)
        }.groupBy { it.path.substringBeforeLast('.', "") }
    }
    val list = rememberLazyListState()
    val collapsed = remember(query, active) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(query, active) { list.scrollToItem(0) }

    fun update(field: RuntimeConfigSchemaField, value: String, hidden: Boolean) {
        onEdit()
        val path = field.path
        editedText[path] = value
        if (hidden && value.isBlank()) {
            invalid.remove(path)
            vm.updateRuntimeConfigDraft(path, originals?.getPath(path))
            return
        }
        val parsed = parseField(field.type, value)
        if (parsed == null) invalid[path] = true else {
            invalid.remove(path)
            vm.updateRuntimeConfigDraft(path, parsed)
        }
    }

    fun reload(action: String) {
        pendingAction = null
        if (action == "刷新") vm.loadRuntimeConfig(force = true) else vm.reloadRuntimeConfig()
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CloverSearchField(query, { query = it }, "搜索名称或原始 key", Modifier.weight(1f))
            IconButton(onClick = { if (pending) pendingAction = "刷新" else reload("刷新") }, enabled = !busy) {
                Icon(Icons.Outlined.Refresh, "刷新")
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.runtimeConfigError?.let { Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall) }
        if (query.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            categories.forEach { name ->
                FilterChip(
                    selected = active == name, onClick = { active = name }, label = { Text(name) }, border = null,
                    leadingIcon = if (active == name) { { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) } } else null,
                )
            }
        }
        LazyColumn(Modifier.weight(1f), state = list) {
            if (!busy && groups.isEmpty()) item { Text(if (query.isBlank()) "暂无配置项" else "没有匹配的配置项") }
            groups.forEach { (group, rows) ->
                val closed = collapsed[group] == true
                item(key = "group:$group") {
                    Row(
                        Modifier.fillMaxWidth().clickable { collapsed[group] = !closed }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(groupLabels[group] ?: group, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(rows.size.toString(), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        Icon(if (closed) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                            if (closed) "展开" else "收起", tint = colors.textSecondary)
                    }
                }
                if (!closed) items(rows, key = { it.path }) { field ->
                    val path = field.path
                    val apply = applyGroups[path] ?: field.apply
                    val effect = when (apply) { "hot" -> "即时生效"; "restart" -> "需重启"; else -> "未标明" }
                    val current = draft?.getPath(path)
                    val hidden = field.secret || protectedPath.containsMatchIn(path)
                    val initial = if (hidden) "" else (current as? JsonPrimitive)?.contentOrNull ?: current?.toString().orEmpty()
                    val compact = !hidden && field.type in listOf("boolean", "integer", "number")
                    val cleared = path in clearSecrets
                    val text = editedText[path] ?: initial
                    val enabled = !busy && !cleared
                    HorizontalDivider(color = colors.border)
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                Text(field.displayName(), style = MaterialTheme.typography.bodyMedium)
                                Text("$path · $effect", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            if (field.type == "boolean") {
                                Switch(
                                    modifier = Modifier.semantics { contentDescription = path },
                                    enabled = enabled, checked = (current as? JsonPrimitive)?.booleanOrNull ?: false,
                                    onCheckedChange = { onEdit(); vm.updateRuntimeConfigDraft(path, JsonPrimitive(it)) },
                                )
                            } else if (compact) {
                                ConfigInput(field, text, enabled, false, invalid[path] == true, Modifier.width(104.dp)) { value ->
                                    update(field, value, false)
                                }
                            }
                        }
                        if (!compact && field.type != "boolean") {
                            ConfigInput(field, text, enabled, hidden, invalid[path] == true, Modifier.fillMaxWidth()) { value ->
                                update(field, value, hidden)
                            }
                        }
                        if (field.secret) TextButton(enabled = !busy, onClick = {
                            onEdit()
                            editedText.remove(path)
                            invalid.remove(path)
                            vm.updateRuntimeConfigDraft(path, originals?.getPath(path))
                            clearSecrets = if (cleared) clearSecrets - path else clearSecrets + path
                        }) { Text(if (cleared) "已标记清空 · 撤销" else "清空密钥", color = colors.danger) }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.border)
        if (invalid.isNotEmpty()) Text("请修正 ${invalid.keys.first()} 的输入格式", color = colors.danger,
            style = MaterialTheme.typography.bodySmall)
        state.runtimeConfigPreview?.takeIf { !it.dryRun && it.persisted }?.let {
            Text("已保存 · ${it.restartRequired.size} 项需重启", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (pending) pendingAction = "从文件重载" else reload("从文件重载") }, enabled = !busy) {
                Text("从文件重载")
            }
            Text(if (pending) "${changed.size} 项" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy && invalid.isEmpty() && draft != null, onClick = {
                reviewing = true
                vm.submitRuntimeConfig(dryRun = true, clearSecrets = clearSecrets.toList())
            }) { Text("校验预览") }
        }
    }
    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null }, title = { Text("放弃未保存的修改？") },
            text = { Text("$action 会替换当前草稿。") },
            confirmButton = { TextButton(onClick = { reload(action) }) { Text(action) } },
            dismissButton = { TextButton(onClick = { pendingAction = null }) { Text("取消") } },
        )
    }
    if (reviewing && !busy) state.runtimeConfigPreview?.let { result ->
        AlertDialog(
            onDismissRequest = { reviewing = false }, title = { Text("校验预览") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("修改 ${result.changed.size} 项 · 即时生效 ${result.hotReloaded.size} 项 · 需重启 ${result.restartRequired.size} 项")
                    changed.forEach { field ->
                        val path = field.path
                        Text(path, style = MaterialTheme.typography.labelMedium)
                        val delta = when {
                            path in clearSecrets -> "清空密钥"
                            field.secret || protectedPath.containsMatchIn(path) -> "替换为新值"
                            else -> "${originals?.getPath(path) ?: "未设置"} → ${draft?.getPath(path) ?: "未设置"}"
                        }
                        Text(delta, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.restartRequired.isNotEmpty()) Text("需重启 · ${result.restartRequired.joinToString()}", color = colors.warning)
                }
            },
            confirmButton = {
                Button(onClick = { reviewing = false; vm.saveRuntimeConfig(clearSecrets.toList()) },
                    enabled = pending && invalid.isEmpty()) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { reviewing = false }) { Text("返回修改") } },
        )
    }
}

@Composable
private fun ConfigInput(
    field: RuntimeConfigSchemaField,
    text: String,
    enabled: Boolean,
    hidden: Boolean,
    invalid: Boolean,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = text, onValueChange = onChange, enabled = enabled, isError = invalid,
        singleLine = field.type != "array" && field.type != "object",
        placeholder = if (hidden) { { Text("留空保持不变") } } else null,
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.semantics { contentDescription = field.path }, textStyle = MaterialTheme.typography.bodyMedium,
    )
}

private fun JsonObject.getPath(path: String): JsonElement? {
    var value: JsonElement = this
    path.split('.').forEach { part -> value = (value as? JsonObject)?.get(part) ?: return null }
    return value
}

// Translations from the approved V5 prototype. Only the live schema determines fields and types.
private val groupLabels = mapOf(
    "agent" to "Agent",
    "agent.foreground" to "前台任务",
    "agent.request_profiles.chat" to "对话",
    "agent.request_profiles.code_task" to "编程",
    "agent.request_profiles.tool_task" to "任务工具",
    "agent.simple_local_inspection" to "本地检查",
    "autonomy" to "自主执行",
    "autonomy.heartbeat" to "心跳",
    "autonomy.pool" to "工作池",
    "autonomy.recovery" to "恢复",
    "autonomy.worker" to "后台工作",
    "behavior" to "事件采集",
    "circuit_breaker" to "熔断",
    "context" to "上下文",
    "context_budget" to "上下文预算",
    "" to "通用",
    "delegate.child" to "委托子任务",
    "delegate" to "委托",
    "embedding" to "向量化",
    "hooks" to "工具钩子",
    "image_generation" to "图像生成",
    "limits" to "调用限制",
    "mcp" to "MCP",
    "memory" to "记忆",
    "memory.tidal" to "潮汐记忆",
    "model_router" to "模型路由",
    "models" to "模型分配",
    "msg_gateway" to "渠道网关",
    "msg_gateway.feishu" to "飞书",
    "msg_gateway.napcat" to "NapCat",
    "msg_gateway.napcat.cross_group_read" to "跨群读取",
    "msg_gateway.openclawweixin" to "OpenClaw微信",
    "msg_gateway.qqofficial" to "QQ官方",
    "msg_gateway.telegram" to "Telegram",
    "msg_gateway.weixin" to "微信",
    "proactive" to "主动行为",
    "rag" to "检索",
    "rate_limit" to "限流",
    "retry" to "重试",
    "server" to "服务器",
    "skills" to "技能",
    "skills.install" to "技能安装",
    "tool_trace" to "工具轨迹",
    "tools.computer_use" to "电脑操作",
    "tools.filesystem" to "文件系统",
    "tts" to "语音合成",
    "web_search" to "网页搜索",
)

private val fieldLabels = mapOf(
    "agent.auto_approve" to "自动批准",
    "agent.context_debug" to "上下文调试",
    "agent.duplicate_fetch_limit" to "重复抓取上限",
    "agent.enable_citations" to "启用引用",
    "agent.foreground.enabled" to "启用",
    "agent.foreground.max_retries" to "重试上限",
    "agent.foreground.max_slices" to "最大分段数",
    "agent.foreground.max_total_seconds" to "总时限（秒）",
    "agent.foreground.resume_sources" to "恢复来源",
    "agent.max_iterations" to "最大迭代次数",
    "agent.repeat_tool_call_limit" to "重复工具调用上限",
    "agent.request_profiles.chat.closing_prompt" to "收尾提示词",
    "agent.request_profiles.chat.max_iterations" to "最大迭代次数",
    "agent.request_profiles.chat.timeout_seconds" to "超时（秒）",
    "agent.request_profiles.code_task.closing_prompt" to "收尾提示词",
    "agent.request_profiles.code_task.max_iterations" to "最大迭代次数",
    "agent.request_profiles.code_task.timeout_seconds" to "超时（秒）",
    "agent.request_profiles.tool_task.closing_prompt" to "收尾提示词",
    "agent.request_profiles.tool_task.max_iterations" to "最大迭代次数",
    "agent.request_profiles.tool_task.timeout_seconds" to "超时（秒）",
    "agent.simple_local_inspection.max_iterations" to "最大迭代次数",
    "agent.simple_local_inspection.repeat_tool_call_limit" to "重复工具调用上限",
    "agent.simple_local_inspection.timeout_seconds" to "超时（秒）",
    "agent.simple_local_inspection.tool_only_iteration_limit" to "仅调用工具轮数上限",
    "agent.timeout_seconds" to "超时（秒）",
    "agent.tool_only_iteration_limit" to "仅调用工具轮数上限",
    "autonomy.enabled" to "启用",
    "autonomy.heartbeat.active_end" to "活跃结束时间",
    "autonomy.heartbeat.active_start" to "活跃开始时间",
    "autonomy.heartbeat.interval_seconds" to "间隔（秒）",
    "autonomy.heartbeat.max_tasks_per_beat" to "每次心跳任务上限",
    "autonomy.heartbeat.mode" to "模式",
    "autonomy.pool.auto_scale" to "自动伸缩",
    "autonomy.pool.max_workers" to "最大工作线程数",
    "autonomy.pool.min_workers" to "最少工作线程数",
    "autonomy.pool.queue_buffer" to "队列缓冲",
    "autonomy.queue_buffer" to "队列缓冲",
    "autonomy.recovery.max_retries" to "重试上限",
    "autonomy.recovery.max_slices" to "最大分段数",
    "autonomy.recovery.max_total_seconds" to "总时限（秒）",
    "autonomy.recovery.resume_on_start" to "启动时恢复",
    "autonomy.recovery.retry_initial_seconds" to "首次重试（秒）",
    "autonomy.recovery.retry_max_seconds" to "最长重试间隔（秒）",
    "autonomy.worker.auto_approve" to "自动批准",
    "autonomy.worker.disabled_tools" to "禁用的工具",
    "autonomy.worker.duplicate_fetch_limit" to "重复抓取上限",
    "autonomy.worker.max_iterations" to "最大迭代次数",
    "autonomy.worker.repeat_tool_call_limit" to "重复工具调用上限",
    "autonomy.worker.timeout_seconds" to "超时（秒）",
    "autonomy.worker.tool_only_iteration_limit" to "仅调用工具轮数上限",
    "behavior.background_max_concurrency" to "后台并发上限",
    "behavior.batch_size" to "批次大小",
    "behavior.capture_interval_seconds" to "采集间隔（秒）",
    "behavior.daily_token_limit" to "每日用量上限",
    "behavior.enabled" to "启用",
    "behavior.event_ttl_seconds" to "事件有效期（秒）",
    "behavior.foreground_reserve" to "前台预留",
    "behavior.intent_cooldown_seconds" to "意图冷却（秒）",
    "behavior.intent_valid_seconds" to "意图有效期（秒）",
    "behavior.listen_addr" to "监听地址",
    "behavior.local_capture" to "本地采集",
    "behavior.max_batch_window_seconds" to "批次窗口上限（秒）",
    "behavior.max_output_tokens" to "最大输出用量",
    "behavior.model" to "模型",
    "behavior.recent_context_window" to "近期上下文窗口",
    "behavior.scope_id" to "范围标识",
    "behavior.summary_window" to "摘要窗口",
    "behavior.task_validity_seconds" to "任务有效期（秒）",
    "behavior.token" to "访问令牌",
    "behavior.upload_enabled" to "允许上传",
    "circuit_breaker.enabled" to "启用",
    "circuit_breaker.error_threshold" to "错误阈值",
    "circuit_breaker.half_open_max_requests" to "半开请求上限",
    "circuit_breaker.timeout_seconds" to "超时（秒）",
    "circuit_breaker.window_seconds" to "统计窗口（秒）",
    "context.auto_compact" to "自动压缩",
    "context.auto_compact_cooldown_turns" to "压缩冷却轮数",
    "context.auto_compact_min_messages" to "压缩最低消息数",
    "context.auto_compact_reserved_summary_tokens" to "摘要预留量",
    "context.auto_compact_retain_turns" to "压缩保留轮数",
    "context.auto_compact_target_ratio" to "压缩目标比例",
    "context.auto_compact_threshold" to "自动压缩阈值",
    "context.compact_background" to "后台压缩",
    "context.compact_cache_margin_seconds" to "缓存余量（秒）",
    "context.compact_chunk_fallback" to "分块回退",
    "context.compact_keep_tokens" to "压缩保留量",
    "context.compact_max_chunk_tokens" to "单块用量上限",
    "context.compact_max_parallel" to "压缩并发上限",
    "context.compact_model" to "压缩模型",
    "context.compact_precompute_lead_tokens" to "提前预计算量",
    "context.compact_precompute_max_failures" to "预计算失败上限",
    "context.compression_threshold" to "压缩阈值",
    "context.history_preview_chars" to "历史预览字数",
    "context.max_context_tokens" to "上下文用量上限",
    "context.max_history_turns" to "最大历史轮数",
    "context.memory_hygiene_action" to "记忆检查处理方式",
    "context.memory_hygiene_before_context" to "组装上下文前检查",
    "context.memory_hygiene_max_findings" to "检查结果上限",
    "context.memory_hygiene_min_severity" to "检查最低严重级别",
    "context.session_auto_roll" to "自动滚动会话",
    "context.session_max_bytes" to "会话字节上限",
    "context.session_max_messages" to "会话消息数上限",
    "context.session_roll_retain_turns" to "滚动保留轮数",
    "context_budget.history_floor" to "历史最低预算",
    "context_budget.history_ratio" to "历史占比",
    "context_budget.memory_floor" to "记忆最低预算",
    "context_budget.memory_ratio" to "记忆占比",
    "context_budget.rag_floor" to "检索最低预算",
    "context_budget.rag_ratio" to "检索占比",
    "context_budget.reserved_ratio" to "预留占比",
    "context_budget.system_floor" to "系统最低预算",
    "context_budget.system_ratio" to "系统占比",
    "context_budget.tool_result_floor" to "工具结果最低预算",
    "context_budget.tool_result_ratio" to "工具结果占比",
    "custom_models" to "自定义模型",
    "delegate.child.allow_recursive_delegate" to "允许递归委托",
    "delegate.child.auto_approve" to "自动批准",
    "delegate.child.disabled_tools" to "禁用的工具",
    "delegate.child.duplicate_fetch_limit" to "重复抓取上限",
    "delegate.child.max_iterations" to "最大迭代次数",
    "delegate.child.repeat_tool_call_limit" to "重复工具调用上限",
    "delegate.child.timeout_seconds" to "超时（秒）",
    "delegate.child.tool_only_iteration_limit" to "仅调用工具轮数上限",
    "delegate.max_children" to "子任务数上限",
    "delegate.max_concurrent" to "并发上限",
    "delegate.max_result_bytes_inline" to "内联结果字节上限",
    "delegate.max_timeout_seconds" to "最长超时（秒）",
    "delegate.min_timeout_seconds" to "最短超时（秒）",
    "delegate.timeout_seconds" to "超时（秒）",
    "embedding.dimension" to "向量维度",
    "extra" to "扩展配置",
    "fallbacks" to "回退链",
    "hooks.enabled" to "启用",
    "hooks.fail_closed" to "失败时阻止执行",
    "hooks.post_tool_use" to "调用工具后",
    "hooks.pre_tool_use" to "调用工具前",
    "hooks.timeout_seconds" to "超时（秒）",
    "image_generation.auth_mode" to "认证方式",
    "image_generation.background" to "背景",
    "image_generation.count" to "数量",
    "image_generation.output_compression" to "输出压缩",
    "image_generation.output_format" to "输出格式",
    "image_generation.quality" to "质量",
    "image_generation.size" to "尺寸",
    "limits.max_concurrent_tool_calls" to "并发工具调用数",
    "limits.max_timeout_seconds" to "最长超时（秒）",
    "limits.max_tokens" to "用量上限",
    "limits.max_tool_calls" to "工具调用上限",
    "limits.temperature" to "采样温度",
    "limits.timeout_seconds" to "超时（秒）",
    "max_tokens" to "用量上限",
    "mcp.servers" to "服务列表",
    "memory.backend" to "后端",
    "memory.midterm_expire_days" to "中期记忆有效期（天）",
    "memory.midterm_max_summaries" to "中期摘要上限",
    "memory.short_term_max_turns" to "短期记忆轮数",
    "memory.tidal.beta" to "β系数",
    "memory.tidal.enabled" to "启用",
    "memory.tidal.learning_rate" to "学习率",
    "memory.tidal.max_boost" to "提升上限",
    "memory.tidal.min_samples" to "最少样本数",
    "memory.tidal.store_path" to "存储路径",
    "model_router.complex_model" to "复杂任务模型",
    "model_router.enable" to "启用",
    "model_router.local_base_url" to "本地服务地址",
    "model_router.local_model" to "本地模型",
    "model_router.simple_model" to "简单任务模型",
    "model_router.token_threshold" to "用量阈值",
    "models.active" to "当前模型",
    "models.endpoints" to "模型端点",
    "models.profiles" to "配置方案",
    "models.vision_mode" to "视觉模式",
    "msg_gateway.api_addr" to "接口地址",
    "msg_gateway.feishu.allowed_chats" to "允许的会话",
    "msg_gateway.feishu.allowed_users" to "允许的用户",
    "msg_gateway.feishu.api_base_url" to "接口基础地址",
    "msg_gateway.feishu.app_id" to "应用标识",
    "msg_gateway.feishu.app_secret" to "应用密钥",
    "msg_gateway.feishu.card_progress" to "进度卡片",
    "msg_gateway.feishu.encrypt_key" to "加密密钥",
    "msg_gateway.feishu.group_trigger_mode" to "群聊触发方式",
    "msg_gateway.feishu.listen_addr" to "监听地址",
    "msg_gateway.feishu.max_media_bytes" to "媒体字节上限",
    "msg_gateway.feishu.media_enabled" to "启用媒体",
    "msg_gateway.feishu.path" to "路径",
    "msg_gateway.feishu.remove_at" to "移除提及",
    "msg_gateway.feishu.render_mode" to "渲染方式",
    "msg_gateway.feishu.verification_token" to "验证令牌",
    "msg_gateway.napcat.access_token" to "访问令牌",
    "msg_gateway.napcat.allowed_chats" to "允许的会话",
    "msg_gateway.napcat.allowed_users" to "允许的用户",
    "msg_gateway.napcat.cross_group_read.allowed_groups" to "允许的群组",
    "msg_gateway.napcat.cross_group_read.blocked_groups" to "屏蔽的群组",
    "msg_gateway.napcat.cross_group_read.enabled" to "启用",
    "msg_gateway.napcat.cross_group_read.log_access" to "记录访问",
    "msg_gateway.napcat.cross_group_read.require_confirmation" to "需要确认",
    "msg_gateway.napcat.group_trigger_mode" to "群聊触发方式",
    "msg_gateway.napcat.listen_addr" to "监听地址",
    "msg_gateway.napcat.path" to "路径",
    "msg_gateway.napcat.progress_summary_prompt" to "进度摘要提示词",
    "msg_gateway.napcat.progress_summary_with_llm" to "用模型概括进度",
    "msg_gateway.napcat.remove_at" to "移除提及",
    "msg_gateway.napcat.show_tool_details_in_result" to "显示工具详情",
    "msg_gateway.openclawweixin.account_id" to "账号标识",
    "msg_gateway.openclawweixin.allowed_users" to "允许的用户",
    "msg_gateway.openclawweixin.dm_policy" to "私聊策略",
    "msg_gateway.openclawweixin.group_allowed_users" to "群内允许的用户",
    "msg_gateway.openclawweixin.group_policy" to "群聊策略",
    "msg_gateway.openclawweixin.poll_timeout_ms" to "轮询超时（毫秒）",
    "msg_gateway.openclawweixin.send_chunk_delay_ms" to "分段发送延迟（毫秒）",
    "msg_gateway.openclawweixin.split_multiline_messages" to "拆分多行消息",
    "msg_gateway.openclawweixin.state_dir" to "状态目录",
    "msg_gateway.platform" to "平台",
    "msg_gateway.qqofficial.allowed_chats" to "允许的会话",
    "msg_gateway.qqofficial.allowed_users" to "允许的用户",
    "msg_gateway.qqofficial.api_base_url" to "接口基础地址",
    "msg_gateway.qqofficial.app_id" to "应用标识",
    "msg_gateway.qqofficial.app_secret" to "应用密钥",
    "msg_gateway.qqofficial.final_answer_only" to "仅发送最终回复",
    "msg_gateway.qqofficial.gateway_url" to "网关地址",
    "msg_gateway.qqofficial.heartbeat_sec" to "心跳间隔（秒）",
    "msg_gateway.qqofficial.intents" to "事件意图",
    "msg_gateway.qqofficial.proxy" to "代理",
    "msg_gateway.qqofficial.reconnect_wait_seconds" to "重连等待（秒）",
    "msg_gateway.qqofficial.remove_at" to "移除提及",
    "msg_gateway.qqofficial.sandbox" to "沙盒",
    "msg_gateway.start_all" to "启动所有渠道",
    "msg_gateway.telegram.admin_ids" to "管理员标识",
    "msg_gateway.telegram.allowed_chats" to "允许的会话",
    "msg_gateway.telegram.chat_timeout_seconds" to "会话超时（秒）",
    "msg_gateway.telegram.disable_auto_reaction" to "禁用自动响应",
    "msg_gateway.telegram.max_concurrent_sessions" to "最大并发会话数",
    "msg_gateway.telegram.memory_trace" to "记忆追踪",
    "msg_gateway.telegram.memory_trace_level" to "记忆追踪级别",
    "msg_gateway.telegram.memory_trace_max_hops" to "最大追踪跳数",
    "msg_gateway.telegram.memory_trace_max_results" to "追踪结果上限",
    "msg_gateway.telegram.progress_as_messages" to "进度单独发送",
    "msg_gateway.telegram.progress_as_natural_language" to "自然语言进度",
    "msg_gateway.telegram.progress_summary_prompt" to "进度摘要提示词",
    "msg_gateway.telegram.progress_summary_with_llm" to "用模型概括进度",
    "msg_gateway.telegram.proxy" to "代理",
    "msg_gateway.telegram.show_tool_details_in_result" to "显示工具详情",
    "msg_gateway.telegram.token" to "访问令牌",
    "msg_gateway.weixin.account_id" to "账号标识",
    "msg_gateway.weixin.allowed_users" to "允许的用户",
    "msg_gateway.weixin.base_url" to "基础地址",
    "msg_gateway.weixin.dm_policy" to "私聊策略",
    "msg_gateway.weixin.group_allowed_users" to "群内允许的用户",
    "msg_gateway.weixin.group_policy" to "群聊策略",
    "msg_gateway.weixin.poll_timeout_ms" to "轮询超时（毫秒）",
    "msg_gateway.weixin.send_chunk_delay_ms" to "分段发送延迟（毫秒）",
    "msg_gateway.weixin.split_multiline_messages" to "拆分多行消息",
    "msg_gateway.weixin.token" to "访问令牌",
    "proactive.action_cooldown_seconds" to "操作冷却（秒）",
    "proactive.action_interval_seconds" to "操作间隔（秒）",
    "proactive.allowed_actions" to "允许的操作",
    "proactive.confidence_threshold" to "置信度阈值",
    "proactive.controller" to "控制器",
    "proactive.dry_run" to "仅预演",
    "proactive.enabled" to "启用",
    "proactive.horizon_seconds" to "预测窗口（秒）",
    "proactive.kernel_learning_enabled" to "内核学习",
    "proactive.kernel_learning_rate" to "内核学习率",
    "proactive.kernel_min_samples" to "内核最少样本数",
    "proactive.max_actions" to "最大操作数",
    "proactive.store_path" to "存储路径",
    "rag.dense_weight" to "稠密向量权重",
    "rag.min_score" to "最低得分",
    "rag.mmr_lambda" to "多样性权重",
    "rag.rewrite_followups" to "改写追问",
    "rag.top_k" to "召回数",
    "rag.use_hybrid" to "混合检索",
    "rag.use_mmr" to "最大边际相关性",
    "rate_limit.burst_size" to "突发容量",
    "rate_limit.enabled" to "启用",
    "rate_limit.requests_per_minute" to "每分钟请求数",
    "rate_limit.tokens_per_minute" to "每分钟用量",
    "retry.enabled" to "启用",
    "retry.initial_delay_ms" to "初始延迟（毫秒）",
    "retry.max_attempts" to "最大尝试次数",
    "retry.max_delay_ms" to "最长延迟（毫秒）",
    "retry.retry_on_rate_limit" to "限流后重试",
    "retry.retry_on_server_error" to "服务端错误时重试",
    "retry.retry_on_timeout" to "超时后重试",
    "server.addr" to "服务地址",
    "server.api_keys" to "接口密钥",
    "server.cors_origins" to "允许跨域的来源",
    "server.enable_cors" to "允许跨域",
    "server.log_format" to "日志格式",
    "server.log_level" to "日志级别",
    "server.metrics_addr" to "指标服务地址",
    "server.progress_summary_prompt" to "进度摘要提示词",
    "server.progress_summary_with_llm" to "用模型概括进度",
    "server.rate_limit" to "速率限制",
    "skills.auto_enable" to "自动启用",
    "skills.dir" to "目录",
    "skills.install.allowed_local_roots" to "允许的本地目录",
    "skills.install.block_on_secrets" to "检出密钥时阻止",
    "skills.install.disabled" to "禁用",
    "skills.install.keep_versions" to "保留版本数",
    "skills.install.max_archive_bytes" to "压缩包字节上限",
    "skills.install.max_compression_ratio" to "最大压缩比",
    "skills.install.max_files" to "最大文件数",
    "skills.install.max_path_depth" to "目录深度上限",
    "skills.install.max_single_file_bytes" to "单文件字节上限",
    "skills.install.max_uncompressed_bytes" to "解压字节上限",
    "skills.install.probe_cli" to "命令行探测",
    "skills.install.probe_timeout_seconds" to "探测超时（秒）",
    "skills.install.staging_ttl_hours" to "暂存有效期（小时）",
    "skills.install.trial_timeout_seconds" to "试运行超时（秒）",
    "soul_path" to "人格文件路径",
    "stream_mode" to "流式输出模式",
    "temperature" to "采样温度",
    "tool_trace.templates" to "追踪模板",
    "tools.computer_use.allow_high_risk_actions" to "允许高风险操作",
    "tools.computer_use.allow_text_input" to "允许输入文本",
    "tools.computer_use.allowed_sources" to "允许的来源",
    "tools.computer_use.allowed_windows" to "允许的窗口",
    "tools.computer_use.backend" to "后端",
    "tools.computer_use.capture_dir" to "采集目录",
    "tools.computer_use.enabled" to "启用",
    "tools.computer_use.frame_ttl_seconds" to "帧有效期（秒）",
    "tools.computer_use.keep_frames" to "保留帧数",
    "tools.computer_use.max_batch_actions" to "批量操作上限",
    "tools.computer_use.max_consecutive_observe_only" to "连续观察上限",
    "tools.computer_use.max_observation_bytes" to "观察字节上限",
    "tools.computer_use.max_screenshot_width" to "截图宽度上限",
    "tools.computer_use.max_steps" to "最大步数",
    "tools.computer_use.mode" to "模式",
    "tools.computer_use.require_approval" to "需要批准",
    "tools.computer_use.retain_frames" to "帧留存",
    "tools.computer_use.settle_milliseconds" to "等待时间（毫秒）",
    "tools.computer_use.settle_mode" to "等待模式",
    "tools.computer_use.settle_ms" to "稳定时间（毫秒）",
    "tools.computer_use.step_timeout_seconds" to "单步超时（秒）",
    "tools.computer_use.timeout_seconds" to "超时（秒）",
    "tools.filesystem.allowed_read_roots" to "允许读取的目录",
    "tools.filesystem.allowed_write_roots" to "允许写入的目录",
    "tts.auth_mode" to "认证方式",
    "tts.format" to "格式",
    "tts.speed" to "语速",
    "tts.voice" to "音色",
    "web_search.api_key" to "接口密钥",
    "web_search.base_url" to "基础地址",
    "web_search.max_results" to "最大结果数",
    "web_search.provider" to "提供方",
    "web_search.proxy" to "代理",
)
