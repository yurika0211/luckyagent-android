package com.luckyagent.android.ui.screens

import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState

// Allow-list presentation fields. Never forward a raw API model, configuration,
// credential, command, installation location or diagnostic to the Flutter view.
private fun managementRow(
    id: String,
    title: String,
    subtitle: String,
    status: String,
    group: String,
    details: List<String> = emptyList(),
    actions: List<String> = emptyList(),
) = mapOf(
    "id" to id,
    "title" to title,
    "subtitle" to subtitle,
    "status" to status,
    "group" to group,
    "details" to details,
    "actions" to actions,
)

internal fun managementAllows(snapshot: Map<String, Any>, name: String, id: String): Boolean {
    if (id.isBlank() || id.trim() != id || snapshot["loading"] != false) return false
    val rows = snapshot["rows"] as? List<*> ?: return false
    val row = rows.singleOrNull { it is Map<*, *> && it["id"] == id } as? Map<*, *> ?: return false
    return (row["actions"] as? List<*>)?.contains(name) == true
}

private val validPluginName = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")

internal fun managementSnapshot(state: AppUiState): Map<String, Any> {
    fun page(
        loading: Boolean,
        failed: Boolean,
        summary: String,
        rows: List<Map<String, Any>>,
    ) = mapOf(
        "page" to "management",
        "kind" to state.destination.name,
        "loading" to loading,
        "error" to if (failed) "读取或操作失败，请刷新重试或切回原版查看详情" else "",
        "summary" to summary,
        "rows" to rows,
    )
    return when (state.destination) {
        AppDestination.Cron -> page(
            state.cronLoading, state.cronError != null,
            when {
                state.cronError != null || state.cronLoading -> ""
                state.cronRunning -> "定时已开启 · ${state.cronCount} 项"
                else -> "定时已停止 · ${state.cronCount} 项"
            },
            state.cronJobs.map { job ->
                val paused = job.status.equals("paused", true)
                managementRow(
                    job.id, job.name.ifBlank { job.id }, job.schedule.ifBlank { job.expression },
                    when (job.status.lowercase()) {
                        "paused" -> "已暂停"
                        "active", "enabled", "scheduled" -> "已启用"
                        "running" -> "运行中"
                        "stopped", "disabled" -> "已停止"
                        "failed", "error" -> "异常"
                        "completed" -> "已完成"
                        else -> "未知"
                    },
                    if (job.deleteAfterRun) "执行后删除" else "保留任务",
                    listOfNotNull(
                        job.nextRun?.let { "下次 $it" },
                        job.lastRun?.let { "上次 $it" },
                        "执行 ${job.runCount} 次 · 失败 ${job.errorCount} 次",
                    ),
                    if (state.cronLoading || state.cronError != null || job.id.isBlank() || job.id in setOf(".", "..")) emptyList()
                    else listOf("history", if (paused) "resume" else "pause"),
                )
            },
        )
        AppDestination.Gateways -> {
            val statuses = state.gateways.groupBy { it.name.trim().lowercase() }
            val options = gatewayOptions.associateBy { it.name }
            val busy = state.gatewaysLoading || state.gatewayAction != null
            page(
                busy, state.gatewaysError != null || state.gatewayActionError != null, "",
                (options.keys + statuses.keys).filter { it.isNotBlank() }.map { name ->
                    val option = options[name]
                    val gateway = statuses[name]?.singleOrNull()
                    val known = state.gatewaysLoaded && state.gatewaysError == null &&
                        (statuses[name]?.size ?: 0) <= 1
                    val running = gateway?.running == true
                    managementRow(
                        name, option?.label ?: name, option?.description ?: "电脑端渠道",
                        when {
                            !known -> "未知"
                            running -> "运行中"
                            else -> "已停止"
                        },
                        if (option == null) "其他渠道" else "内置渠道",
                        listOfNotNull(
                            if (gateway?.connected == true) "已接通" else null,
                            gateway?.stats?.let {
                                "发出 ${it.messagesSent ?: "—"} · 收到 ${it.messagesReceived ?: "—"} · 失败 ${it.errors ?: "—"}"
                            },
                            if (gateway?.error.isNullOrBlank()) null else "渠道异常，请切回原版查看详情",
                        ),
                        when {
                            busy || !known -> emptyList()
                            running -> listOf("stop")
                            option?.needsToken == true -> listOf("manage")
                            else -> listOf("start")
                        },
                    )
                },
            )
        }
        AppDestination.Skills -> page(
            state.skillsLoading, state.skillsError != null, "",
            state.skills.map { skill ->
                managementRow(
                    skill.name, skill.name.ifBlank { "未命名技能" },
                    skill.summary?.takeIf { it.isNotBlank() } ?: skill.description.orEmpty(),
                    when {
                        !skill.error.isNullOrBlank() || skill.unhealthyTools.isNotEmpty() -> "异常"
                        skill.available == false -> "不可用"
                        skill.available == true -> "可用"
                        else -> "未知"
                    },
                    if (skill.managed == true) "托管技能" else "其他技能",
                    buildList {
                        skill.author?.takeIf { it.isNotBlank() }?.let { add("作者 $it") }
                        skill.version?.takeIf { it.isNotBlank() }?.let { add("版本 $it") }
                        if (skill.aliases.isNotEmpty()) add("别名 ${skill.aliases.joinToString()}")
                        add("工具 ${skill.toolCount ?: skill.tools.size} 个")
                        skill.tools.forEach { add(it.fullName?.ifBlank { it.name } ?: it.name) }
                    },
                )
            },
        )
        AppDestination.Plugins -> with(state.pluginManager) {
            val busy = loading || operation != null
            page(
                busy, loadError != null || operationError != null,
                if (restartRequired) "更改需重启电脑端服务后生效" else "",
                plugins.map { plugin ->
                    val blocked = plugin.requiresTrust && !plugin.trusted
                    val failed = !plugin.error.isNullOrBlank()
                    managementRow(
                        plugin.name, plugin.name, plugin.version.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty(),
                        when {
                            failed -> "异常"
                            plugin.enabled -> "已启用"
                            else -> "已停用"
                        },
                        if (blocked) "待信任" else "已安装",
                        listOf(
                            "技能 ${plugin.skills.size} · 命令 ${plugin.commands.size} · Agent ${plugin.agents.size}",
                            "MCP ${plugin.mcpServers.size} · 钩子 ${plugin.hookCount}",
                        ),
                        when {
                            busy || !loaded || loadError != null || plugin.name.isBlank() -> emptyList()
                            failed || blocked || !validPluginName.matches(plugin.name) || plugin.name.length > 48 -> listOf("manage")
                            plugin.enabled -> listOf("disable")
                            else -> listOf("enable")
                        },
                    )
                },
            )
        }
        AppDestination.RuntimeConfig -> {
            val schema = state.runtimeConfigSchema
            val groups = schema?.groups.orEmpty().flatMap { (group, paths) -> paths.map { it to group } }.toMap()
            page(
                state.runtimeConfigLoading || state.runtimeConfigSaving, state.runtimeConfigError != null,
                "仅展示字段说明，修改和保存请使用原版",
                schema?.fields.orEmpty().map { field ->
                    managementRow(
                        field.path, field.path, field.type,
                        if (field.secret) "敏感字段" else "配置项",
                        when (groups[field.path] ?: field.apply) {
                            "hot" -> "即时生效"
                            "restart" -> "重启后生效"
                            else -> "其他"
                        },
                        actions = listOf("manage"),
                    )
                },
            )
        }
        else -> error("Expected a management destination")
    }
}
