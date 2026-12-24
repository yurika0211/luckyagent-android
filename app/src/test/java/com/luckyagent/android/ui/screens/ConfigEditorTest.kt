package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeConfigSchema
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.resetTaskConnection
import kotlinx.serialization.json.Json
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
}
