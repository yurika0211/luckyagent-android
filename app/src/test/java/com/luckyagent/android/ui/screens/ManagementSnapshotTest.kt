package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.CronExecution
import com.luckyagent.android.data.api.CronJob
import com.luckyagent.android.data.api.GatewayStatus
import com.luckyagent.android.data.api.InstalledPlugin
import com.luckyagent.android.data.api.RuntimeConfigSchema
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.data.api.RuntimeConfigSnapshot
import com.luckyagent.android.data.api.SkillSummary
import com.luckyagent.android.data.api.SkillTool
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.PluginManagerUiState
import com.luckyagent.android.ui.resetTaskConnection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagementSnapshotTest {
    @Test fun cronExecutionUsesWorkspaceAndUnsavedNativeConfigurationRetainsItsEditor() {
        val cron = AppUiState(destination = AppDestination.Cron)
        assertTrue(cron.workspaceSnapshot() != null)
        val history = cron.copy(
            cronHistoryTaskId = "old", cronHistory = listOf(CronExecution(id = "run", result = "private")),
        ).workspaceSnapshot()!!
        assertTrue(managementAllows(history, "result", "run"))
        assertFalse(history.toString().contains("private"))
        assertFalse(managementAllows(history, "delete", "run"))
        val selected = cron.copy(
            cronHistoryTaskId = "old", cronExecutionId = "run",
            cronExecution = CronExecution(id = "run", taskId = "old", result = "本次执行结果"),
        ).workspaceSnapshot()!!
        assertTrue(selected["execution"].toString().contains("本次执行结果"))
        assertFalse(managementAllows(selected, "result", "run"))
        val config = AppUiState(destination = AppDestination.RuntimeConfig)
        assertTrue(config.workspaceSnapshot() != null)
        assertTrue(config.copy(runtimeConfigSaving = true).workspaceSnapshot() == null)
        assertTrue(config.copy(runtimeConfigDraft = JsonObject(emptyMap())).workspaceSnapshot() == null)
    }

    @Test fun protectedDiagnosticValuesOnlyAppearInAndroidOriginal() {
        val settings = ClientSettings(apiKey = "local-example-key")
        val detail = WorkspaceDetail(
            "渠道异常",
            listOf(
                "状态" to "连接失败",
                "请求" to "Authorization: Bearer generated-example",
                "返回值" to "session local-example-key",
                "url" to "https://user:pass@example.test/remote",
                "payload" to "x".repeat(8193),
            ),
        ).snapshot(settings)
        assertTrue(detail.toString().contains("连接失败"))
        assertTrue(detail["protected"] == true)
        assertFalse(detail.toString().contains("generated-example"))
        assertFalse(detail.toString().contains("local-example-key"))
        assertFalse(detail.toString().contains("user:pass"))
    }

    @Test fun compoundCredentialAssignmentsStayInTheAndroidViewer() {
        val cases = listOf(
            """{"client_secret":"compound-example"}""",
            """{"status":401,"bot_token":"compound-example"}""",
            """{"provider_api_key":"compound-example"}""",
            """BOT_TOKEN=compound-example""",
            """X-API-Key: compound-example""",
            """{"clientSecret":"compound-example"}""",
            """{"providerAPIKey":"compound-example"}""",
            """serialized response: {\"bot_token\":\"compound-example\"}""",
        )
        for (raw in cases) {
            val detail = WorkspaceDetail("渠道异常", listOf("请求" to raw))
            val projected = detail.snapshot(ClientSettings())
            assertFalse(projected.toString().contains("compound-example"))
            assertTrue(projected["protected"] == true)
            assertTrue(detail.fields.single().second == raw)
        }
        val harmless = """{"status":401,"retry_count":3}"""
        val detail = WorkspaceDetail(
            "渠道异常", listOf("请求" to harmless, "providerApiKey" to "compound-example"),
        ).snapshot(ClientSettings())
        assertTrue(detail.toString().contains(harmless))
        assertFalse(detail.toString().contains("compound-example"))
    }

    @Test fun configInspectReadsApprovedLeafAndRefusesSecretParentsAndChildren() {
        val config = JsonObject(mapOf(
            "limit" to JsonPrimitive(12),
            "host" to JsonObject(mapOf("sub" to JsonPrimitive("private"))),
        ))
        val schema = RuntimeConfigSchema(fields = listOf(
            RuntimeConfigSchemaField("limit", "integer"),
            RuntimeConfigSchemaField("host", "object", secret = true),
            RuntimeConfigSchemaField("host.sub", "string"),
        ))
        val state = AppUiState(runtimeConfig = RuntimeConfigSnapshot(config, ""), runtimeConfigSchema = schema)
        assertTrue(configValueDetail(state, "limit")?.snapshot(state.settings).toString().contains("12"))
        assertTrue(configValueDetail(state, "host.sub") == null)
        assertTrue(configValueDetail(state, "host") == null)
        assertTrue(configValueDetail(state, "other") == null)
    }

    @Test fun changingComputerRemovesStaleActions() {
        val state = AppUiState(
            destination = AppDestination.Cron,
            cronJobs = listOf(CronJob(id = "old", status = "paused")),
            skills = listOf(SkillSummary(name = "old")),
            gatewaysLoaded = true,
        ).resetTaskConnection()
        assertFalse(managementAllows(managementSnapshot(state), "resume", "old"))
        assertFalse(state.gatewaysLoaded)
        assertTrue(state.skills.isEmpty())
    }

    @Test fun cronActionTracksStateAndRejectsAmbiguousIds() {
        val job = CronJob(id = "a", status = "paused", metadata = mapOf("command" to "private"), lastError = "private")
        val state = AppUiState(destination = AppDestination.Cron, cronJobs = listOf(job))
        val page = managementSnapshot(state)
        assertTrue(managementAllows(page, "history", "a"))
        assertTrue(managementAllows(page, "delete", "a"))
        assertTrue(managementForm(page, "create", """{"name":"","schedule":"daily","command":" ","description":""}""") == null)
        assertTrue(managementAllows(page, "resume", "a"))
        assertFalse(managementAllows(page, "pause", "a"))
        assertFalse(managementAllows(page, "resume", "b"))
        assertFalse(managementAllows(managementSnapshot(state.copy(cronJobs = listOf(job, job))), "resume", "a"))
        assertFalse(managementAllows(managementSnapshot(state.copy(cronLoading = true)), "resume", "a"))
        assertFalse(page.toString().contains("private"))
    }

    @Test fun gatewayNeedsKnownStatusAndExplicitTokenAction() {
        val state = AppUiState(
            destination = AppDestination.Gateways,
            gateways = listOf(GatewayStatus(name = " Feishu ", running = true, error = "private")),
        )
        assertFalse(managementAllows(managementSnapshot(state), "stop", "feishu"))
        val loaded = state.copy(gatewaysLoaded = true)
        val page = managementSnapshot(loaded)
        assertTrue(managementAllows(page, "stop", "feishu"))
        assertFalse(managementAllows(page, "start", "feishu"))
        assertTrue(managementAllows(page, "start", "napcat"))
        assertTrue(managementAllows(page, "telegram", "telegram"))
        assertTrue(managementForm(page, "telegram", """{"id":"telegram","token":""}""") != null)
        assertTrue(managementForm(page, "telegram", """{"id":"napcat","token":"abc"}""") == null)
        assertFalse(managementAllows(page, "start", "telegram"))
        assertFalse(page.toString().contains("private"))
        val failed = managementSnapshot(loaded.copy(gatewaysError = "private"))
        assertFalse(failed.toString().contains("private"))
        assertFalse(managementAllows(failed, "stop", "feishu"))
    }

    @Test fun pluginSwitchCannotBypassTrustOrAnActiveOperation() {
        val plugin = InstalledPlugin(name = "sample", requiresTrust = true, source = "private", commands = listOf("private"))
        fun page(item: InstalledPlugin, operation: String? = null) = managementSnapshot(
            AppUiState(
                destination = AppDestination.Plugins,
                pluginManager = PluginManagerUiState(loaded = true, plugins = listOf(item), operation = operation),
            ),
        )
        val trusted = plugin.copy(trusted = true)
        val update = """{"id":"sample","trust":true,"target":"${pluginTarget(plugin)}"}"""
        assertTrue(managementForm(page(plugin), "update", update) != null)
        assertTrue(managementForm(page(trusted), "update", update) == null)
        assertTrue(managementForm(page(plugin.copy(source = "other")), "update", update) == null)
        assertTrue(managementForm(page(plugin), "update", update.replace("true", "\"true\"")) == null)
        assertTrue(managementAllows(page(plugin), "remove", "sample"))
        assertFalse(managementAllows(page(plugin.copy(name = "..")), "remove", ".."))
        assertFalse(managementAllows(page(plugin), "enable", "sample"))
        assertTrue(managementAllows(page(trusted), "enable", "sample"))
        assertTrue(managementAllows(page(trusted.copy(enabled = true)), "disable", "sample"))
        assertFalse(managementAllows(page(trusted, "update"), "enable", "sample"))
        assertFalse(managementAllows(page(trusted.copy(error = "private")), "enable", "sample"))
        assertFalse(page(plugin).toString().contains("private"))
    }

    @Test fun skillDetailsIncludeToolNamesWithoutDirectoryOrError() {
        val skill = SkillSummary(name = "weekly", tools = listOf(SkillTool(name = "toolA")), dir = "private", error = "private")
        val page = managementSnapshot(AppUiState(destination = AppDestination.Skills, skills = listOf(skill)))
        assertTrue(page.toString().contains("toolA"))
        assertFalse(page.toString().contains("private"))
        assertFalse(managementAllows(page, "enable", "weekly"))
    }

    @Test fun configurationExposesOnlySchemaAndNotValuesOrDefaults() {
        val config = JsonObject(mapOf("token" to JsonPrimitive("private")))
        val field = RuntimeConfigSchemaField("token", "string", default = JsonPrimitive("private"), secret = true)
        val page = editorSnapshot(
            AppUiState(
                destination = AppDestination.RuntimeConfig,
                runtimeConfig = RuntimeConfigSnapshot(config, "private"),
                runtimeConfigSchema = RuntimeConfigSchema(fields = listOf(field), groups = mapOf("restart" to listOf("token"))),
                runtimeConfigDraft = config,
            ),
        )
        assertTrue(page.toString().contains("重启后生效"))
        assertTrue((page["rows"] as List<*>).single().let { (it as Map<*, *>)["secret"] == true })
        assertFalse(page.toString().contains("private"))
        assertFalse(managementAllows(page, "save", "token"))
    }
}
