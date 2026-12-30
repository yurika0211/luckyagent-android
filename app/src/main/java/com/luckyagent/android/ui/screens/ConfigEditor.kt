package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeConfigSchema
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import kotlinx.serialization.json.*

internal fun editorSnapshot(state: AppUiState): Map<String, Any> {
    val schema = state.runtimeConfigSchema
    val rows = schema?.fields.orEmpty().map { field ->
        val group = schema?.groups?.entries?.firstOrNull { field.path in it.value }?.key ?: field.apply
        mapOf(
            "path" to field.path, "type" to field.type, "secret" to field.secret,
            "group" to when (group) {
                "hot" -> "即时生效"
                "restart" -> "重启后生效"
                else -> "其他"
            },
        )
    }
    val preview = state.runtimeConfigPreview
    return mapOf(
        "page" to "config", "rows" to rows, "revision" to state.configRevision,
        "ready" to (schema != null && state.runtimeConfig != null),
        "loading" to state.runtimeConfigLoading,
        "failed" to (state.runtimeConfigError != null),
        "report" to if (preview == null) "" else
            "修改 ${preview.changed.size} 项 · 即时生效 ${preview.hotReloaded.size} 项 · 需重启 ${preview.restartRequired.size} 项",
    )
}

internal data class ConfigEdits(val patch: JsonObject, val clear: List<String>)

// The renderer sends only explicitly edited fields. Never merge arbitrary keys
// into the complete server config, or echo stored values into a page snapshot.
internal fun parseConfigEdits(schema: RuntimeConfigSchema, payload: String): ConfigEdits? = runCatching {
    require(payload.length in 1..1_048_576)
    parseConfigEdits(schema, Json.parseToJsonElement(payload).jsonObject)
}.getOrNull()

internal fun configValue(type: String, text: String): JsonElement? = runCatching {
    when (type) {
        "boolean" -> JsonPrimitive(text.toBooleanStrict())
        "integer" -> JsonPrimitive(text.toLong())
        "number" -> JsonPrimitive(text.toDouble().also { require(it.isFinite()) })
        "array" -> Json.parseToJsonElement(text).jsonArray
        "object" -> Json.parseToJsonElement(text).jsonObject
        "string" -> JsonPrimitive(text)
        else -> null
    }
}.getOrNull()

// Compose shares the same schema allowlist and explicit secret-clearing rules as
// the optional renderer. Never replay unedited (potentially redacted) config data.
internal fun nativeConfigEdits(
    schema: RuntimeConfigSchema,
    changed: List<RuntimeConfigSchemaField>,
    draft: JsonObject,
    clear: Set<String>,
): ConfigEdits? {
    val edits = changed.associate { field ->
        val path = field.path
        if (path in clear) path to JsonNull else {
            val value = draft.getPath(path) ?: return null
            val text = (value as? JsonPrimitive)?.contentOrNull ?: value.toString()
            path to JsonPrimitive(text)
        }
    }
    return parseConfigEdits(schema, JsonObject(edits))
}

private fun parseConfigEdits(schema: RuntimeConfigSchema, edits: JsonObject): ConfigEdits? = runCatching {
    require(edits.isNotEmpty())
    val clear = mutableListOf<String>()
    val paths = schema.fields.groupBy { it.path }
    fun insert(parent: JsonObject, path: List<String>, value: JsonElement): JsonObject {
        val key = path.first()
        val child = if (path.size == 1) value
            else insert(parent[key]?.jsonObject ?: JsonObject(emptyMap()), path.drop(1), value)
        return JsonObject(parent + (key to child))
    }
    var patch = JsonObject(emptyMap())
    for ((path, input) in edits) {
        val field = paths.getValue(path).single()
        val parts = path.split('.')
        require(parts.size <= 32 && parts.none { it.isBlank() })
        // Nested edits cannot overwrite siblings or an individually protected field.
        require(paths.keys.none { it.startsWith("$path.") })
        if (input == JsonNull) {
            require(field.secret)
            clear += path
            continue
        }
        require(input is JsonPrimitive && input.isString)
        val text = input.content
        require(!field.secret || text.isNotBlank())
        val value = requireNotNull(configValue(field.type, text))
        patch = insert(patch, parts, value)
    }
    ConfigEdits(patch, clear)
}.getOrNull()
