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
    if (id.isBlank() || id.trim() != id || snapshot["loading"] != false ||
        snapshot["execution"] != null
    ) return false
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
        "error" to if (failed) "读取或操作失败，请刷新重试" else "",
        "summary" to summary,
        "rows" to rows,
    )
    return when (state.destination) {
        AppDestination.Cron -> if (state.cronExecutionId != null) {
            val detail = checkNotNull(cronExecutionDetail(state))
            page(
                state.cronExecutionLoading, state.cronExecutionError != null, "", emptyList(),
            ) + mapOf(
                "history" to state.cronHistoryTaskId.orEmpty(),
                "execution" to detail.snapshot(state.settings),
            )
        } else if (state.cronHistoryTaskId != null) {
            val id = state.cronHistoryTaskId
            val title = state.cronJobs.singleOrNull { it.id == id }?.name?.ifBlank { id } ?: id
            page(
                state.cronHistoryLoading, state.cronHistoryError != null,
                "$title · 执行历史 · ${state.cronHistory.size} 条",
                state.cronHistory.map { run ->
                    managementRow(
                        run.id, run.scheduledAt, run.finishedAt?.let { "结束 $it" }.orEmpty(),
                        run.status, "",
                        actions = listOf("result"),
                    )
                },
            ) + mapOf("history" to id)
        } else page(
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
                    else listOf("history", if (paused) "resume" else "pause", "delete"),
                ) + ("created" to job.createdAt.orEmpty())
            },
        ) + ("primary" to "create")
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
                            if (gateway?.error.isNullOrBlank()) null else "渠道异常，请检查电脑端配置",
                        ),
                        buildList {
                            if (!gateway?.error.isNullOrBlank()) add("diagnostic")
                            if (!known || busy) return@buildList
                            add(when {
                                running -> "stop"
                                option?.needsToken == true -> "telegram"
                                else -> "start"
                            })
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
                        skill.description?.takeIf { !skill.summary.isNullOrBlank() && it != skill.summary }?.let { add(it) }
                        skill.state?.takeIf { it.isNotBlank() }?.let { add("状态 $it") }
                        skill.tools.forEach { tool ->
                            add(buildString {
                                append(tool.fullName?.ifBlank { tool.name } ?: tool.name)
                                if (tool.enabled == false) append(" · 已停用")
                                if (tool.registered == false) append(" · 未注册")
                            })
                        }
                        if (skill.unhealthyTools.isNotEmpty()) add("异常工具 ${skill.unhealthyTools.size} 个")
                    },
                    if (!skill.error.isNullOrBlank() || skill.unhealthyTools.isNotEmpty()) listOf("diagnostic")
                    else emptyList(),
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
                        when {
                            blocked -> "待信任"
                            plugin.trusted -> "已信任执行"
                            else -> "提示词组件"
                        },
                        listOf(
                            plugin.description,
                            if (plugin.enabled) "设为启用" else "设为停用",
                            "技能 ${plugin.skills.size} · 命令 ${plugin.commands.size} · Agent ${plugin.agents.size}",
                            "MCP ${plugin.mcpServers.size} · 钩子 ${plugin.hookCount}",
                        ),
                        buildList {
                            if (busy || !loaded || loadError != null) return@buildList
                            add("metadata")
                            if (plugin.name.length > 48 || !validPluginName.matches(plugin.name)) return@buildList
                            if (plugin.enabled) add("disable")
                            else if (!failed && !blocked) add("enable")
                            add("update")
                            add("remove")
                        },
                    ) + ("target" to pluginTarget(plugin))
                },
            ) + ("primary" to if (loaded && loadError == null) "install" else "")
        }
        else -> error("Expected a management destination")
    }
}
