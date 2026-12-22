package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.luckyagent.android.data.api.InstalledPlugin
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

// A replacement with the same name/version may have a different source or
// execution permissions. Bind confirmations without exposing private fields.
private val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
internal fun pluginTarget(plugin: InstalledPlugin): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(salt)
    return digest.digest(Json.encodeToString(plugin).toByteArray()).toList().joinToString()
}

internal fun managementForm(snapshot: Map<String, Any>, name: String, value: String): JsonObject? {
    if (snapshot["loading"] != false) return null
    val fields = runCatching { Json.parseToJsonElement(value) as? JsonObject }.getOrNull() ?: return null
    val names = when (name) {
        "create" -> setOf("name", "schedule", "command", "description")
        "install" -> setOf("source", "ref", "subdir", "trust")
        "update" -> setOf("id", "target", "trust")
        "telegram" -> setOf("id", "token")
        else -> return null
    }
    if (fields.keys != names) return null
    for ((key, field) in fields) {
        if (field !is JsonPrimitive) return null
        if (key == "trust") {
            if (field.isString || field.booleanOrNull == null) return null
        } else if (!field.isString) return null
    }
    when (name) {
        "create" -> if (snapshot["primary"] != name || fields.text("schedule").isBlank() ||
            fields.text("command").isBlank()) return null
        "install" -> if (snapshot["primary"] != name || fields.text("source").isBlank()) return null
        "telegram" -> if (fields.text("id") != "telegram" || !managementAllows(snapshot, name, "telegram")) return null
        "update" -> {
            val id = fields.text("id")
            if (!managementAllows(snapshot, name, id)) return null
            val row = (snapshot["rows"] as List<*>).filterIsInstance<Map<*, *>>().single { it["id"] == id }
            if (row["target"] != fields.text("target")) return null
        }
    }
    return fields
}

private fun JsonObject.text(key: String) = (getValue(key) as JsonPrimitive).content

internal fun cronExecutionDetail(state: AppUiState): WorkspaceDetail? {
    if (state.destination != AppDestination.Cron) return null
    val id = state.cronExecutionId ?: return null
    val history = state.cronHistoryTaskId
    val run = state.cronExecution?.takeIf {
        history != null && it.id == id && (it.taskId.isBlank() || it.taskId == history)
    }
    return WorkspaceDetail(
        "定时执行",
        listOf(
            "任务" to state.cronJobs.singleOrNull { it.id == history }?.name.orEmpty().ifBlank { history.orEmpty() },
            "执行编号" to id,
            "状态" to run?.status.orEmpty(),
            "计划时间" to run?.scheduledAt.orEmpty(),
            "开始时间" to run?.startedAt.orEmpty(),
            "结束时间" to run?.finishedAt.orEmpty(),
            "结果" to run?.result.orEmpty(),
            "执行错误" to run?.error.orEmpty(),
            "读取错误" to state.cronExecutionError.orEmpty(),
        ),
    )
}

internal fun managementDetail(
    state: AppUiState,
    snapshot: Map<String, Any>,
    name: String,
    id: String,
): WorkspaceDetail? {
    if (snapshot["execution"] != null) return null
    if (name == "pageDiagnostic" && id.isEmpty()) {
        val failures = when (state.destination) {
            AppDestination.Gateways ->
                listOf("列表" to state.gatewaysError.orEmpty(), "操作" to state.gatewayActionError.orEmpty())
            AppDestination.Plugins ->
                listOf("列表" to state.pluginManager.loadError.orEmpty(), "操作" to state.pluginManager.operationError.orEmpty())
            AppDestination.Skills -> listOf("列表" to state.skillsError.orEmpty())
            AppDestination.Cron ->
                listOf("列表" to (if (state.cronHistoryTaskId == null) state.cronError else state.cronHistoryError).orEmpty())
            else -> emptyList()
        }
        return failures.takeIf { fields -> fields.any { it.second.isNotBlank() } }
            ?.let { WorkspaceDetail("错误详情", it) }
    }
    if (!managementAllows(snapshot, name, id)) return null
    return when (name) {
        "diagnostic" -> when (state.destination) {
            AppDestination.Gateways -> state.gateways.singleOrNull {
                it.name.trim().equals(id, ignoreCase = true)
            }?.let { WorkspaceDetail(it.name, listOf("异常" to it.error.orEmpty())) }
            AppDestination.Skills -> state.skills.singleOrNull { it.name == id }?.let {
                WorkspaceDetail(
                    it.name,
                    listOf("异常工具" to it.unhealthyTools.joinToString("\n"), "异常" to it.error.orEmpty()),
                    listOf("目录" to it.dir.orEmpty()),
                )
            }
            else -> null
        }
        "metadata" -> state.pluginManager.plugins.singleOrNull { it.name == id }?.let {
            WorkspaceDetail(
                it.name,
                listOf(
                    "异常" to it.error.orEmpty(), "版本引用" to it.ref, "提交" to it.revision, "安装时间" to it.installedAt,
                    "技能" to it.skills.joinToString(), "命令" to it.commands.joinToString(),
                    "Agent" to it.agents.joinToString(), "MCP" to it.mcpServers.joinToString(),
                ),
                listOf("来源" to it.source, "子目录" to it.subdir),
            )
        }
        else -> null
    }
}

internal class ManagementControls(
    val detail: Map<String, Any>?,
    val close: () -> Unit,
    val act: (String, String) -> Unit,
)

@Composable
internal fun rememberManagementControls(
    state: AppUiState,
    vm: AppViewModel,
    snapshot: Map<String, Any>,
): ManagementControls {
    var selection by remember(state.cronHistoryTaskId, state.cronExecutionId) { mutableStateOf<Pair<String, String>?>(null) }
    val detail = selection?.let { (name, id) -> managementDetail(state, snapshot, name, id) }
    val original = detail ?: cronExecutionDetail(state)
    var showOriginal by remember(original) { mutableStateOf(false) }
    if (showOriginal && original != null) WorkspaceOriginalDialog(original) { showOriginal = false }

    return ManagementControls(detail?.snapshot(state.settings), { selection = null }) action@{ name, value ->
        when (name) {
            "closeInspection" -> {
                selection = null
                return@action
            }
            "originalDetail" -> {
                if (original?.snapshot(state.settings)?.get("protected") == true) showOriginal = true
                return@action
            }
            "closeExecution" -> {
                if (state.cronExecutionId != null) vm.closeCronExecution()
                return@action
            }
            "pageDiagnostic", "diagnostic", "metadata" -> {
                if (managementDetail(state, snapshot, name, value) != null) selection = name to value
                return@action
            }
        }
        if (detail != null || snapshot["execution"] != null) return@action
        if (name == "closeHistory" && snapshot["history"] == value) {
            vm.closeCronTaskHistory()
            return@action
        }
        if (name in setOf("create", "install", "update", "telegram")) {
            val form = managementForm(snapshot, name, value) ?: return@action
            when (name) {
                "create" -> vm.createCronJob(form.text("name"), form.text("schedule"), form.text("command"), form.text("description"))
                "install" -> vm.installPlugin(form.text("source"), form.text("ref"), form.text("subdir"), form.text("trust").toBooleanStrict())
                "update" -> vm.updatePlugin(form.text("id"), form.text("trust").toBooleanStrict())
                "telegram" -> vm.startGateway("telegram", form.text("token").trim())
            }
            return@action
        }
        if (!managementAllows(snapshot, name, value)) return@action
        when (name) {
            "history" -> vm.openCronTaskHistory(value)
            "pause" -> vm.pauseCronJob(value)
            "resume" -> vm.resumeCronJob(value)
            "delete" -> vm.deleteCronJob(value)
            "start" -> vm.startGateway(value)
            "stop" -> vm.stopGateway(value)
            "enable", "disable" -> vm.setPluginEnabled(value, name == "enable")
            "remove" -> vm.removePlugin(value)
            "result" -> state.cronHistoryTaskId?.let { vm.selectCronExecution(it, value) }
        }
    }
}
