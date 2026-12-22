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
    @Test fun nativeDetailsAndConfigurationEditsCannotBeReplaced() {
        val cron = AppUiState(destination = AppDestination.Cron)
        assertTrue(cron.workspaceSnapshot() != null)
        val history = cron.copy(
            cronHistoryTaskId = "old", cronHistory = listOf(CronExecution(id = "run", result = "private")),
        ).workspaceSnapshot()!!
        assertTrue(managementAllows(history, "result", "run"))
        assertFalse(history.toString().contains("private"))
        assertFalse(managementAllows(history, "delete", "run"))
        assertTrue(cron.copy(cronExecutionId = "run").workspaceSnapshot() == null)
        val config = AppUiState(destination = AppDestination.RuntimeConfig)
        assertTrue(config.workspaceSnapshot() != null)
        assertTrue(config.copy(runtimeConfigSaving = true).workspaceSnapshot() == null)
        assertTrue(config.copy(runtimeConfigDraft = JsonObject(emptyMap())).workspaceSnapshot() == null)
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
