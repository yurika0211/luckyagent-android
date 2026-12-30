package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeConfigPatchResponse
import com.luckyagent.android.data.api.RuntimeConfigSchema
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.resetTaskConnection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class ConfigEditorTest {
    private val schema = RuntimeConfigSchema(fields = listOf(
        RuntimeConfigSchemaField("server.key", "string", secret = true),
        RuntimeConfigSchemaField("server.port", "integer"),
        RuntimeConfigSchemaField("server.enabled", "boolean"),
        RuntimeConfigSchemaField("temperature", "number"),
        RuntimeConfigSchemaField("options", "object"),
        RuntimeConfigSchemaField("labels", "array"),
    ))

    @Test fun changingModeOrEndpointInvalidatesEditorAndPendingOperations() {
        val previous = AppUiState(runtimeConfigSchema = schema, runtimeConfigLoading = true, runtimeConfigSaving = true)
        val next = previous.resetTaskConnection()
        assertNull(next.runtimeConfigSchema)
        assertFalse(next.runtimeConfigLoading || next.runtimeConfigSaving)
        assertNotEquals(previous.configRevision, next.configRevision)
    }

    @Test fun typedPatchPreservesSiblingsAndClearsOnlyExplicitSecrets() {
        val edits = requireNotNull(parseConfigEdits(schema,
            """{"server.key":null,"server.port":"9090","server.enabled":"false","temperature":"0.5","options":"{}","labels":"[]"}"""))
        assertEquals(listOf("server.key"), edits.clear)
        assertEquals(Json.parseToJsonElement("""{"server":{"port":9090,"enabled":false},"temperature":0.5,"options":{},"labels":[]}"""), edits.patch)
        assertEquals(emptyList<String>(), parseConfigEdits(schema, """{"server.key":"new"}""")?.clear)
    }

    @Test fun rejectsUnknownDuplicateAndMalformedEditsAsAWhole() {
        for (bad in listOf(
            """{"server.port":null}""", """{"server.port":"11","unknown":"value"}""",
            """{"server.key":" "}""", """{"server.enabled":"yes"}""", """{"temperature":"NaN"}""",
            """{"labels":"{}"}""", """{"options":"[]"}""", """{"server.port":"1.5"}""", "{}", "[1]",
        )) assertNull(parseConfigEdits(schema, bad))
        assertNull(parseConfigEdits(schema.copy(fields = schema.fields + schema.fields), """{"server.port":"42"}"""))
        assertNull(parseConfigEdits(schema.copy(fields = schema.fields + RuntimeConfigSchemaField("server", "object")),
            """{"server":"{}"}"""))
    }

    @Test fun nativeSubmissionKeepsOnlyEditedLeavesAndExplicitSecretClears() {
        val draft = Json.parseToJsonElement(
            """{"server":{"key":"masked","port":7890,"enabled":false},"temperature":0.5,"other":"ignored"}"""
        ).jsonObject
        val selected = schema.fields.filter { it.path in setOf("server.port", "server.key", "temperature") }
        val edits = requireNotNull(nativeConfigEdits(schema, selected, draft, setOf("server.key")))
        assertEquals(listOf("server.key"), edits.clear)
        assertEquals(Json.parseToJsonElement("""{"server":{"port":7890},"temperature":0.5}"""), edits.patch)
        assertNull(nativeConfigEdits(schema, selected, draft, setOf("server.port")))
        assertNull(nativeConfigEdits(schema, emptyList(), draft, emptySet()))
        assertNull(nativeConfigEdits(schema, schema.fields, draft, emptySet())) // Some leaves are missing.
    }

    @Test fun configGroupsMatchLiveFieldsAcrossAllCategoriesAndRespectApplyGroups() {
        val live = RuntimeConfigSchema(
            fields = listOf(
                RuntimeConfigSchemaField("agent.foreground.enabled", "boolean"),
                RuntimeConfigSchemaField("agent.max_iterations", "integer", apply = "hot"),
                RuntimeConfigSchemaField("temperature", "number"),
                RuntimeConfigSchemaField("memory.enabled", "boolean"),
                RuntimeConfigSchemaField("server.api_keys", "array", secret = true),
                RuntimeConfigSchemaField("vendor.port", "integer"),
            ),
            groups = mapOf("restart" to listOf("vendor.port")),
        )
        assertEquals(listOf("Agent", "模型", "记忆", "运行时", "安全"), configCategories(live.fields))
        assertEquals(listOf("agent", "agent.foreground"), configGroups(live, "Agent", "").keys.toList())
        fun paths(query: String) = configGroups(live, "模型", query).values.flatten().map { it.path }
        assertEquals(listOf("agent.max_iterations"), paths(" 最大迭代次数 "))
        assertEquals(listOf("agent.foreground.enabled"), paths("前台任务"))
        assertEquals(listOf("vendor.port"), paths("需重启"))
        assertEquals(listOf("agent.max_iterations"), paths("即时生效"))
        assertEquals(listOf("server.api_keys"), paths("SERVER.API_KEYS"))
        assertEquals(listOf("安全"), configCategories(live.fields.filter { it.secret }))
        assertTrue(paths("不存在").isEmpty())
        val runtime = RuntimeConfigPatchResponse(hotReloaded = listOf("request_runtime"), dryRun = true)
        assertEquals("需重启", previewEffect(live.fields.last(), runtime, live))
        val direct = runtime.copy(hotReloaded = listOf("vendor.port"))
        assertEquals("即时生效", previewEffect(live.fields.last(), direct, live))
    }

    @Test fun previewNeverEchoesSensitiveOrOpaqueValues() {
        val original = Json.parseToJsonElement(
            """{"server":{"key":"before","port":3000},"models":{"endpoints":[1]}}"""
        ).jsonObject
        val draft = Json.parseToJsonElement(
            """{"server":{"key":"after","port":3001},"models":{"endpoints":[2]}}"""
        ).jsonObject
        val sensitive = schema.fields.first { it.secret }
        val opaque = RuntimeConfigSchemaField("models.endpoints", "array")
        val port = schema.fields.first { it.path == "server.port" }
        assertEquals("替换为新值", configDelta(sensitive, emptySet(), original, draft))
        assertEquals("替换为新值", configDelta(opaque, emptySet(), original, draft))
        assertEquals("清空密钥", configDelta(sensitive, setOf("server.key"), original, draft))
        assertEquals("3000 → 3001", configDelta(port, emptySet(), original, draft))
    }
}
