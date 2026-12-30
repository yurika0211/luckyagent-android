package com.luckyagent.android.ui

import android.content.SharedPreferences
import com.luckyagent.android.data.api.AttachmentDownload
import com.luckyagent.android.data.api.LuckyAgentApi
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcher
import com.luckyagent.android.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppViewModelOpenUiRpcTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true; pending.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    @Test
    fun structuredActionRoutesDeterministicHostOpsSeparatelyFromWebSocketTurns() {
        val deterministicOps = listOf(
            "switchModel",
            "setModelEffort",
            "patchRuntimeConfig",
            "setPluginEnabled",
            "setSkillEnabled",
            "startGateway",
            "stopGateway",
            "resolveApproval",
            "compactSession",
            "downloadDeliverable",
            "createDeliverableLink",
            "revokeDeliverableLink",
            "downloadDeliverableBundle",
            "models.list",
            "terminal.tasks.list",
            "usage.insights",
            "workspace.files",
        )
        for (op in deterministicOps) {
            val action = OpenUiAction(treeId = "t1", widgetId = "w1", operation = op)
            assertEquals(
                "Expected DeterministicHost route for $op",
                OpenUiStructuredActionRoute.DeterministicHost,
                classifyOpenUiStructuredAction(action),
            )
        }

        val llmActions = listOf(
            OpenUiAction(treeId = "t1", widgetId = "w1", operation = ""),
            OpenUiAction(treeId = "t1", widgetId = "w1", operation = "submit"),
            OpenUiAction(treeId = "t1", widgetId = "w1", operation = "answer_quiz"),
            OpenUiAction(treeId = "t1", widgetId = "w1", operation = "shell.exec"),
        )
        for (action in llmActions) {
            assertEquals(
                "Expected WebSocketTurn route for ${action.operation}",
                OpenUiStructuredActionRoute.WebSocketTurn,
                classifyOpenUiStructuredAction(action),
            )
        }
    }

    @Test
    fun invokeOpenUiRpcGatesStandaloneConnectionMismatchAndHistoricalMutations() {
        // Standalone blocks both read and mutation operations
        assertNotNull(
            openUiRpcBlockReason(
                isStandalone = true,
                apiBaseBlank = false,
                connectionMatches = true,
                op = "models.list",
                isInteractive = true,
            ),
        )
        assertNotNull(
            openUiRpcBlockReason(
                isStandalone = true,
                apiBaseBlank = false,
                connectionMatches = true,
                op = "switchModel",
                isInteractive = true,
            ),
        )

        // Blank API base blocks RPC
        assertNotNull(
            openUiRpcBlockReason(
                isStandalone = false,
                apiBaseBlank = true,
                connectionMatches = true,
                op = "models.list",
                isInteractive = true,
            ),
        )

        // taskConnectionMatches == false blocks immediately up front
        val mismatchErr = openUiRpcBlockReason(
            isStandalone = false,
            apiBaseBlank = false,
            connectionMatches = false,
            op = "models.list",
            isInteractive = true,
        )
        assertTrue(mismatchErr is IllegalStateException)
        assertEquals("连接已切换", mismatchErr?.message)

        // Historical / non-interactive allows all read operations
        for (op in OpenUiHostRpcDispatcher.readOps) {
            assertNull(
                "Expected read op $op to be allowed when non-interactive",
                openUiRpcBlockReason(
                    isStandalone = false,
                    apiBaseBlank = false,
                    connectionMatches = true,
                    op = op,
                    isInteractive = false,
                ),
            )
        }

        // Historical / non-interactive rejects all mutation operations with IllegalArgumentException
        for (op in OpenUiHostRpcDispatcher.mutationOps) {
            val err = openUiRpcBlockReason(
                isStandalone = false,
                apiBaseBlank = false,
                connectionMatches = true,
                op = op,
                isInteractive = false,
            )
            assertTrue("Expected IllegalArgumentException for $op", err is IllegalArgumentException)
        }

        // Interactive connected mode allows mutation operations
        for (op in OpenUiHostRpcDispatcher.mutationOps) {
            assertNull(
                "Expected mutation op $op to be allowed when interactive",
                openUiRpcBlockReason(
                    isStandalone = false,
                    apiBaseBlank = false,
                    connectionMatches = true,
                    op = op,
                    isInteractive = true,
                ),
            )
        }
    }

    @Test
    fun hostBackendPinsOriginAndRoundTripsRuntimeConfigModelsDeliverablesAndDownloadResult() = runBlocking {
        val server = MockWebServer().apply { start() }
        val settingsJob = Job()
        try {
            val prefs = InMemorySharedPreferences().apply {
                edit()
                    .putString("api_base", server.url("/").toString())
                    .putString("api_key", "pinned-key")
                    .putBoolean("use_bearer", true)
                    .commit()
            }
            val repo = SettingsRepository({ prefs }, CoroutineScope(Dispatchers.Unconfined + settingsJob))
            repo.awaitReady()
            val pinnedSettings = repo.snapshot()
            val api = LuckyAgentApi(repo)

            // Mutate repository after capturing origin so we prove pinned origin.settings is used.
            prefs.edit()
                .putString("api_base", "http://127.0.0.1:1")
                .putString("api_key", "wrong-key")
                .commit()

            val originState = AppUiState(
                settings = pinnedSettings,
                runtimeConfigEtag = "\"v-1\"",
            )
            var capturedAttachment: MediaAttachment? = null
            var capturedSettingsBase: String? = null

            val backend = createOpenUiHostBackend(
                api = api,
                origin = originState,
                downloadAttachment = { descriptor, settings ->
                    capturedAttachment = descriptor
                    capturedSettingsBase = settings.apiBase
                    Result.failure(IllegalStateException("capture-verified"))
                },
                downloadDeliverableBundle = { _, _, _ ->
                    Result.failure(IllegalStateException("unused"))
                },
            )

            // 1) RuntimeConfig getConfig + patchRuntimeConfig round-trip
            server.enqueue(
                MockResponse()
                    .setHeader("ETag", "\"v-1\"")
                    .setBody("""{"agent":{"max_iterations":8}}"""),
            )
            val cfgJson = OpenUiHostRpcDispatcher.dispatch("config.get", "{}", isInteractive = false, backend = backend)
                .getOrThrow()
            val cfgObj = Json.parseToJsonElement(cfgJson).jsonObject
            assertEquals("\"v-1\"", cfgObj["etag"]?.jsonPrimitive?.content)
            assertEquals(8, cfgObj["config"]?.jsonObject?.get("agent")?.jsonObject?.get("max_iterations")?.jsonPrimitive?.content?.toInt())
            val reqCfg = server.takeRequest()
            assertEquals("Bearer pinned-key", reqCfg.getHeader("Authorization"))

            server.enqueue(
                MockResponse().setBody(
                    """{"config":{"agent":{"max_iterations":12}},"changed":["agent.max_iterations"],"hot_reloaded":["agent.max_iterations"],"restart_required":[],"applied":true,"persisted":true,"dry_run":false,"version":"\"v-2\""}""",
                ),
            )
            val patchJson = OpenUiHostRpcDispatcher.dispatch(
                "patchRuntimeConfig",
                """{"patch":{"agent":{"max_iterations":12}}}""",
                isInteractive = true,
                backend = backend,
            ).getOrThrow()
            val patchObj = Json.parseToJsonElement(patchJson).jsonObject
            assertEquals(true, patchObj["applied"]?.jsonPrimitive?.boolean)
            assertEquals("\"v-2\"", patchObj["version"]?.jsonPrimitive?.content)
            val reqPatch = server.takeRequest()
            assertTrue(reqPatch.body.readUtf8().contains("\"if_match\":\"\\\"v-1\\\"\""))

            // 2) ModelRef listModels + switchModel round-trip
            server.enqueue(
                MockResponse().setBody(
                    """{"models":[{"id":"gpt-5","provider":"openai","kind":"chat","display_name":"GPT-5","current":true,"context_window":128000}]}""",
                ),
            )
            val modelsJson = OpenUiHostRpcDispatcher.dispatch(
                "models.list",
                """{"kind":"chat"}""",
                isInteractive = false,
                backend = backend,
            ).getOrThrow()
            val firstModel = Json.parseToJsonElement(modelsJson).jsonObject["models"]?.jsonArray?.single()?.jsonObject
            assertEquals("gpt-5", firstModel?.get("id")?.jsonPrimitive?.content)
            assertEquals("openai", firstModel?.get("provider")?.jsonPrimitive?.content)
            assertEquals(true, firstModel?.get("current")?.jsonPrimitive?.boolean)
            server.takeRequest()

            server.enqueue(MockResponse().setBody("{}"))
            val switchJson = OpenUiHostRpcDispatcher.dispatch(
                "switchModel",
                """{"kind":"chat","model":"gpt-5","provider":"openai"}""",
                isInteractive = true,
                backend = backend,
            ).getOrThrow()
            val switchObj = Json.parseToJsonElement(switchJson).jsonObject
            assertEquals(true, switchObj["ok"]?.jsonPrimitive?.boolean)
            assertEquals("gpt-5", switchObj["model"]?.jsonPrimitive?.content)
            server.takeRequest()

            // 3) DeliverableEntry listDeliverables + downloadDeliverable metadata resolution
            server.enqueue(
                MockResponse().setBody(
                    """{"deliverables":[{"id":"deliv-42","file_name":"report.pdf","mime_type":"application/pdf","file_size":4096,"file_path":"~/.luckyagent/workspace/deliverables/report.pdf","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Freport.pdf","created_at":"2026-12-25T10:00:00Z"}],"count":1}""",
                ),
            )
            val delivJson = OpenUiHostRpcDispatcher.dispatch(
                "deliverables.list",
                "{}",
                isInteractive = false,
                backend = backend,
            ).getOrThrow()
            val entry = Json.parseToJsonElement(delivJson).jsonObject["deliverables"]?.jsonArray?.single()?.jsonObject
            assertEquals("deliv-42", entry?.get("id")?.jsonPrimitive?.content)
            assertEquals("report.pdf", entry?.get("file_name")?.jsonPrimitive?.content)
            assertEquals(4096L, entry?.get("file_size")?.jsonPrimitive?.content?.toLong())
            server.takeRequest()

            server.enqueue(
                MockResponse().setBody(
                    """{"deliverables":[{"id":"deliv-42","file_name":"report.pdf","mime_type":"application/pdf","file_size":4096,"file_path":"~/.luckyagent/workspace/deliverables/report.pdf","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Freport.pdf"}],"count":1}""",
                ),
            )
            val dlAttempt = OpenUiHostRpcDispatcher.dispatch(
                "downloadDeliverable",
                """{"id":"deliv-42"}""",
                isInteractive = true,
                backend = backend,
            )
            assertTrue(dlAttempt.isFailure)
            assertEquals(pinnedSettings.apiBase, capturedSettingsBase)
            assertEquals("report.pdf", capturedAttachment?.fileName)
            assertEquals("application/pdf", capturedAttachment?.mimeType)
            assertEquals("/api/v1/artifacts?path=workspace%2Fdeliverables%2Freport.pdf", capturedAttachment?.fileUrl)
            server.takeRequest()

            // The WebWidget in agent/openui_tool.go submits these fields, without an "id" alias.
            val id = "6ff88c2187aa1b5f"
            val template = """{"deliverable_id":"$id","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2F$id.pdf","file_name":"report.pdf"}"""
            val linkPath = "/api/v1/deliverables/links/test-token"
            server.enqueue(MockResponse().setResponseCode(503).setBody("{}"))
            assertTrue(OpenUiHostRpcDispatcher.dispatch("createDeliverableLink", template, true, backend).isFailure)
            val first = server.takeRequest()
            val key = first.getHeader("Idempotency-Key")
            assertNotNull(key)
            // Retry the native entry after reopening the settings store. Auth/rate-limit errors
            // can occur before the handler checks whether the first request was committed.
            val reopened = SettingsRepository({ prefs }, CoroutineScope(Dispatchers.Unconfined + settingsJob))
            reopened.awaitReady()
            val native = LuckyAgentApi(reopened)
            for (code in listOf(401, 429, 409)) {
                server.enqueue(MockResponse().setResponseCode(code).setBody("{}"))
                assertTrue(native.createDeliverableLink("$id.pdf", origin = pinnedSettings).isFailure)
                assertEquals(key, server.takeRequest().getHeader("Idempotency-Key"))
            }
            server.enqueue(MockResponse().setResponseCode(201).setBody(
                """{"id":"link-1","token":"test-token","url":"$linkPath","expires_at":"2026-12-30T00:00:00Z"}""",
            ))
            val link = OpenUiHostRpcDispatcher.dispatch("createDeliverableLink", template, true, backend).getOrThrow()
            assertEquals(server.url(linkPath).toString(), Json.parseToJsonElement(link).jsonObject["url"]?.jsonPrimitive?.content)
            val retry = server.takeRequest()
            assertEquals(key, retry.getHeader("Idempotency-Key"))
            assertEquals(id, Json.parseToJsonElement(retry.body.readUtf8()).jsonObject["deliverable"]?.jsonPrimitive?.content)
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"link request already completed, check the deliverables list"}"""))
            val conflict = OpenUiHostRpcDispatcher.dispatch("createDeliverableLink", template, true, backend)
            assertTrue(conflict.exceptionOrNull()?.message.orEmpty().contains("核实"))
            assertTrue(key != server.takeRequest().getHeader("Idempotency-Key"))

            // 4) AttachmentDownload JSON round-trip payload
            val downloadResult = encodeAttachmentDownloadResult(
                displayName = "report.pdf",
                uriString = "content://media/external/downloads/42",
            )
            assertEquals(true, downloadResult["ok"]?.jsonPrimitive?.boolean)
            assertEquals("report.pdf", downloadResult["display_name"]?.jsonPrimitive?.content)
            assertEquals("content://media/external/downloads/42", downloadResult["uri"]?.jsonPrimitive?.content)
        } finally {
            settingsJob.cancel()
            server.shutdown()
        }
    }
}
