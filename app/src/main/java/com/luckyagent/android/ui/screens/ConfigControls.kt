package com.luckyagent.android.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class ConfigControls(
    val leave: (() -> Unit) -> Unit,
    val back: () -> Unit,
    val detail: Map<String, Any>?,
    val act: (String, String) -> Unit,
)

internal fun configValueDetail(state: AppUiState, path: String): WorkspaceDetail? {
    val fields = state.runtimeConfigSchema?.fields ?: return null
    val config = state.runtimeConfig?.config ?: return null
    if (fields.singleOrNull { it.path == path }?.secret != false ||
        fields.any { it.secret && (it.path.startsWith("$path.") || path.startsWith("${it.path}.")) }
    ) return null
    val value = path.split('.').fold(config as JsonElement?) { node, key -> (node as? JsonObject)?.get(key) }
    return when (value) {
        null, JsonNull -> WorkspaceDetail(path, listOf("当前值" to "未设置"))
        is JsonPrimitive -> WorkspaceDetail(path, listOf(path to value.content.ifEmpty { "（空字符串）" }))
        else -> WorkspaceDetail(path, emptyList(), listOf("当前值" to value.toString()))
    }
}

@Composable
internal fun rememberConfigControls(
    state: AppUiState,
    vm: AppViewModel,
    back: () -> Unit,
    visible: Boolean,
): ConfigControls {
    val context = LocalContext.current
    var dirty by remember(state.configRevision) { mutableStateOf(false) }
    var discard by remember(state.configRevision) { mutableStateOf<(() -> Unit)?>(null) }
    var inspect by remember(state.configRevision) { mutableStateOf<String?>(null) }
    val detail = inspect?.let { configValueDetail(state, it) }
    var showOriginal by remember(detail) { mutableStateOf(false) }
    val busy = state.runtimeConfigLoading
    fun leave(next: () -> Unit) {
        if (busy && dirty) Toast.makeText(context, "正在提交配置", Toast.LENGTH_SHORT).show()
        else if (dirty) discard = next
        else next()
    }
    fun handleBack() {
        if (inspect != null) inspect = null else leave(back)
    }
    BackHandler(enabled = visible && (dirty || inspect != null)) { handleBack() }
    discard?.let { proceed ->
        AlertDialog(
            onDismissRequest = { discard = null },
            title = { Text("放弃未保存的配置？") },
            confirmButton = { TextButton(onClick = { discard = null; proceed() }) { Text("放弃修改") } },
            dismissButton = { TextButton(onClick = { discard = null }) { Text("继续编辑") } },
        )
    }
    if (showOriginal && detail != null) WorkspaceOriginalDialog(detail) { showOriginal = false }
    val detailSnapshot = detail?.snapshot(state.settings)
    return ConfigControls(::leave, ::handleBack, detailSnapshot) action@{ name, value ->
        if (busy || !vm.taskConnectionMatches(state)) return@action
        val schema = state.runtimeConfigSchema
        if (detail != null) {
            when (name) {
                "closeInspection" -> inspect = null
                "originalDetail" -> if (detailSnapshot?.get("protected") == true) showOriginal = true
            }
            return@action
        }
        when (name) {
            "dirty" -> dirty = value == "true"
            "refresh" -> vm.loadRuntimeConfig(force = true)
            "reload" -> vm.reloadRuntimeConfig()
            "inspect" -> if (configValueDetail(state, value) != null) inspect = value
            "preview", "save" -> {
                val edits = schema?.let { parseConfigEdits(it, value) }
                if (edits == null || state.runtimeConfig == null) {
                    Toast.makeText(context, "请核对配置字段及类型", Toast.LENGTH_SHORT).show()
                } else vm.submitRuntimeConfig(name == "preview", edits.clear, edits.patch)
            }
        }
    }
}
