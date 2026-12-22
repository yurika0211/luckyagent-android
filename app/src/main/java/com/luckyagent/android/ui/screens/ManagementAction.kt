package com.luckyagent.android.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.luckyagent.android.data.api.InstalledPlugin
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

@Composable
internal fun rememberManagementAction(
    state: AppUiState,
    vm: AppViewModel,
    snapshot: Map<String, Any>,
): (String, String) -> Unit {
    // Keep free-form diagnostics, results and installation paths on Android.
    var detail by remember(state.cronHistoryTaskId) { mutableStateOf<Pair<String, String>?>(null) }
    detail?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(title) },
            text = { SelectionContainer { Text(body, Modifier.verticalScroll(rememberScrollState())) } },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("关闭") } },
        )
    }
    return action@{ name, value ->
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
            "result" -> state.cronHistory.singleOrNull { it.id == value }?.let {
                detail = it.scheduledAt to it.result.ifBlank { it.error }
            }
            "diagnostic" -> state.skills.singleOrNull { it.name == value }?.let {
                detail = it.name to (it.unhealthyTools + listOfNotNull(it.error)).joinToString("\n")
            }
            "metadata" -> state.pluginManager.plugins.singleOrNull { it.name == value }?.let {
                detail = it.name to buildString {
                    fun line(label: String, text: String) {
                        if (text.isNotBlank()) appendLine("$label $text")
                    }
                    line("异常", it.error.orEmpty())
                    line("来源", it.source)
                    line("版本引用", it.ref)
                    line("子目录", it.subdir)
                    line("提交", it.revision)
                    line("安装时间", it.installedAt)
                    line("技能", it.skills.joinToString())
                    line("命令", it.commands.joinToString())
                    line("Agent", it.agents.joinToString())
                    line("MCP", it.mcpServers.joinToString())
                }.ifBlank { "没有更多详情" }
            }
        }
    }
}
