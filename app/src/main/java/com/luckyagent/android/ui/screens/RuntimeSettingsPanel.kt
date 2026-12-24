package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuntimeSettingsPanel(state: AppUiState, vm: AppViewModel, onEdit: () -> Unit = {}) {
    val colors = CloverTheme.colors
    val schema = state.runtimeConfigSchema
    var clearSecrets by remember(state.runtimeConfigRevision) { mutableStateOf(emptySet<String>()) }
    var invalidFields by remember(state.runtimeConfigRevision) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(state.runtimeConfigRevision) {
        clearSecrets = emptySet()
        invalidFields = emptySet()
    }
    val busy = state.runtimeConfigLoading || state.runtimeConfigSaving
    val canSubmit = runtimeConfigCanSubmit(
        loading = state.runtimeConfigLoading,
        saving = state.runtimeConfigSaving,
        hasDraft = state.runtimeConfigDraft != null,
        invalidFieldCount = invalidFields.size,
    )
    CloverCard {
        Text("运行时配置", fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("配置来自服务器。修改先暂存，可预览校验后保存；需要重启的项不会自动重启。", color = colors.textSecondary)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { vm.loadRuntimeConfig(force = true) }, enabled = !busy) { Text("刷新") }
            OutlinedButton(onClick = { vm.reloadRuntimeConfig() }, enabled = !busy) { Text("从文件重载") }
            Button(onClick = { vm.previewRuntimeConfig() }, enabled = canSubmit) { Text("校验预览") }
            Button(onClick = { vm.saveRuntimeConfig(clearSecrets.toList()) }, enabled = canSubmit) { Text("保存") }
        }
        if (invalidFields.isNotEmpty()) {
            Text(
                "存在 ${invalidFields.size} 项格式有误，修正后才能校验预览或保存。",
                color = colors.danger,
            )
        }
        state.runtimeConfigError?.let { Text(it, color = colors.danger) }
        if (state.runtimeConfigLoading) CircularProgressIndicator()
        schema?.let { currentSchema ->
            currentSchema.groups.entries.sortedBy { it.key }.forEach { (group, paths) ->
                val fields = paths.mapNotNull { path -> currentSchema.fields.firstOrNull { it.path == path } }
                if (fields.isNotEmpty()) {
                    Text(
                        if (group == "hot") "即时生效" else if (group == "restart") "重启后生效" else "其他",
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    fields.forEach { field ->
                        RuntimeConfigField(
                            field = field,
                            revision = state.runtimeConfigRevision,
                            root = state.runtimeConfigDraft,
                            vm = vm,
                            cleared = clearSecrets.contains(field.path),
                            enabled = !busy,
                            onEdit = onEdit,
                            onClearChanged = { cleared ->
                                onEdit()
                                clearSecrets = if (cleared) clearSecrets + field.path else clearSecrets - field.path
                            },
                            onValidationChanged = { hasError ->
                                invalidFields = if (hasError) invalidFields + field.path else invalidFields - field.path
                            },
                        )
                    }
                }
            }
        }
        state.runtimeConfigPreview?.let { result ->
            val prefix = if (state.runtimeConfigPreviewIsDryRun) "预览：" else "已保存："
            Text(
                "${prefix}修改 ${result.changed.size} 项；即时生效 ${result.hotReloaded.size} 项；需重启 ${result.restartRequired.size} 项。",
                color = if (state.runtimeConfigPreviewIsDryRun) colors.textSecondary else colors.accent,
            )
        }
    }
}

internal fun runtimeConfigCanSubmit(
    loading: Boolean,
    saving: Boolean,
    hasDraft: Boolean,
    invalidFieldCount: Int,
): Boolean = !loading && !saving && hasDraft && invalidFieldCount <= 0

internal data class RuntimeConfigParseResult(
    val element: JsonElement? = null,
    val error: String? = null,
)

internal fun parseRuntimeConfigValue(kind: String, draft: String): RuntimeConfigParseResult {
    val trimmed = draft.trim()
    return when (kind) {
        "integer" -> {
            val parsed = trimmed.toLongOrNull()
            if (parsed == null) RuntimeConfigParseResult(error = "请输入有效整数")
            else RuntimeConfigParseResult(element = JsonPrimitive(parsed))
        }
        "number" -> {
            val parsed = trimmed.toDoubleOrNull()?.takeIf { it.isFinite() }
            if (parsed == null) RuntimeConfigParseResult(error = "请输入有效数字")
            else RuntimeConfigParseResult(element = JsonPrimitive(parsed))
        }
        "array" -> {
            val parsed = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
            if (parsed !is JsonArray) RuntimeConfigParseResult(error = "请输入有效 JSON 数组")
            else RuntimeConfigParseResult(element = parsed)
        }
        "object" -> {
            val parsed = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
            if (parsed !is JsonObject) RuntimeConfigParseResult(error = "请输入有效 JSON 对象")
            else RuntimeConfigParseResult(element = parsed)
        }
        else -> RuntimeConfigParseResult(element = JsonPrimitive(draft))
    }
}

internal fun formatRuntimeConfigInitial(current: JsonElement?): String = when {
    current == null || current is JsonNull -> ""
    current is JsonPrimitive -> current.contentOrNull.orEmpty()
    else -> current.toString()
}

internal fun runtimeConfigBoolean(current: JsonElement?): Boolean =
    (current as? JsonPrimitive)?.booleanOrNull ?: false

@Composable
private fun RuntimeConfigField(
    field: RuntimeConfigSchemaField,
    revision: Int,
    root: JsonObject?,
    vm: AppViewModel,
    cleared: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onClearChanged: (Boolean) -> Unit,
    onValidationChanged: (Boolean) -> Unit,
) {
    val colors = CloverTheme.colors
    val current = root?.getPath(field.path)
    val initial = formatRuntimeConfigInitial(current)
    var text by remember(field.path, revision) { mutableStateOf(initial) }
    var parseError by remember(field.path, revision) { mutableStateOf<String?>(null) }
    LaunchedEffect(field.path, revision) {
        text = initial
        parseError = null
        onValidationChanged(false)
    }
    if (field.type == "boolean") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(field.path + if (field.secret) "（密钥）" else "", color = colors.text)
            Checkbox(
                enabled = enabled,
                checked = runtimeConfigBoolean(current),
                onCheckedChange = {
                    onEdit()
                    vm.updateRuntimeConfigDraft(field.path, JsonPrimitive(it))
                },
            )
        }
    } else {
        OutlinedTextField(
            enabled = enabled,
            value = text,
            onValueChange = { value ->
                onEdit()
                text = value
                if (field.secret && value.isEmpty()) {
                    parseError = null
                    onValidationChanged(false)
                    vm.updateRuntimeConfigDraft(field.path, null)
                } else {
                    val parsed = parseRuntimeConfigValue(field.type, value)
                    parseError = parsed.error
                    onValidationChanged(parsed.error != null)
                    parsed.element?.let { vm.updateRuntimeConfigDraft(field.path, it) }
                }
            },
            label = { Text(field.path + if (field.secret) "（留空保持不变）" else "") },
            isError = parseError != null,
            supportingText = parseError?.let { msg -> { Text(msg) } },
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            singleLine = field.type != "object" && field.type != "array",
        )
        if (field.secret) {
            TextButton(enabled = enabled, onClick = { onClearChanged(!cleared) }) { Text(if (cleared) "已标记清空" else "清空密钥") }
        }
    }
}

private fun JsonObject.getPath(path: String): JsonElement? {
    var value: JsonElement = this
    path.split('.').forEach { part -> value = (value as? JsonObject)?.get(part) ?: return null }
    return value
}
