package com.luckyagent.android.data.api

import android.content.SharedPreferences
import com.luckyagent.android.data.openui.openUiTreeFromToolArguments
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.SettingsRepository
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.CompletedReply
import com.luckyagent.android.ui.projectHistoryBubbles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LuckyAgentApiConsoleEndpointsTest {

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

    private val settingsJob = Job()
    private lateinit var server: MockWebServer
    private lateinit var api: LuckyAgentApi
    private lateinit var origin: ClientSettings
    private lateinit var repo: SettingsRepository

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val prefs = InMemorySharedPreferences().apply {
            edit()
                .putString("api_base", server.url("/").toString())
                .putString("api_key", "secret-token")
                .putBoolean("use_bearer", true)
                .commit()
        }
        repo = SettingsRepository({ prefs }, CoroutineScope(Dispatchers.Unconfined + settingsJob))
        runBlocking { repo.awaitReady() }
        api = LuckyAgentApi(repo)
        origin = repo.snapshot()
    }

    @After
    fun tearDown() {
        settingsJob.cancel()
        server.shutdown()
    }

    @Test
    fun onlineHistoryRefreshRetainsTheWidgetAfterReplacingTheLiveAnswer() = runBlocking {
        val args = """{"id":"tool:present_ui","arguments":{"tree":{"tree_id":"chart","state":"complete","nodes":[{"id":"w","type":"WebWidget","props":{"html":"<div>synthetic</div>"}}]}}}"""
        val encoded = kotlinx.serialization.json.JsonPrimitive(args)
        server.enqueue(MockResponse().setBody(
            """{"id":"s1","message_count":4,"messages":[
              {"role":"user","client_message_id":"req","content":"demo"},
              {"role":"assistant","run_id":"r","tool_calls":[{"id":"c","name":"capability_execute","arguments":$encoded}]},
              {"role":"tool","name":"capability_execute","run_id":"r","tool_call_id":"c","status":"ok","content":"OpenUI tree chart accepted (1 nodes, state complete)."},
              {"role":"assistant","content":"done","run_id":"r"}
            ]}""",
        ))
        val history = requireNotNull(api.sessionHistory("s1").getOrThrow().history)
        assertEquals("/api/v1/sessions/s1", server.takeRequest().requestUrl?.encodedPath)
        val stored = projectHistoryBubbles(history.messages)
        val live = listOf(
            ChatBubble("req", "user", "demo", outboundId = "req"),
            ChatBubble("live", "assistant", "done", openUi = openUiTreeFromToolArguments(
                """{"tree_id":"chart","state":"complete","nodes":[{"id":"w","type":"WebWidget","props":{"html":"<div>synthetic</div>"}}]}""",
            )),
        )
        val recent = CompletedReply("s1", "req", "live", 0).missingRows("s1", live, stored)
        assertTrue(recent.isEmpty())
        assertEquals("chart", live.last().openUi?.treeId)
        assertEquals(live.last().openUi, (stored + recent).last().openUi)
        assertEquals(listOf("user", "assistant"), stored.map { it.role })
    }

    @Test
    fun pendingDeliveryKeepsOriginalHostAndCredentialAfterSwitch() = runBlocking {
        MockWebServer().use { other ->
            other.start()
            repo.update { it.copy(apiBase = other.url("/").toString(), apiKey = "other", useBearer = false) }
            assertEquals("other", repo.snapshot().apiKey)
            server.enqueue(MockResponse().setResponseCode(204))
            other.enqueue(MockResponse().setBody("ok"))
            api.ackCronDelivery("part/1", "device", origin).getOrThrow()
            val original = requireNotNull(server.takeRequest(2, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("/api/v1/cron/results/deliveries/part%2F1/ack", original.path)
            assertEquals("Bearer secret-token", original.getHeader("Authorization"))
            assertEquals(null, original.getHeader("X-API-Key"))
            assertEquals(0, other.requestCount)
            api.healthLive().getOrThrow()
            val fresh = requireNotNull(other.takeRequest(2, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("other", fresh.getHeader("X-API-Key"))
            assertEquals(null, fresh.getHeader("Authorization"))
        }
    }

    @Test
    fun legacyEndpointDoesNotForwardApiKeyOnRedirect() = runBlocking {
        MockWebServer().use { other ->
            other.start()
            repo.update { it.copy(useBearer = false) }
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/redirected")))
            other.enqueue(MockResponse().setBody("ok"))
            assertTrue(api.healthLive().isFailure)
            assertEquals(0, other.requestCount)
        }
    }

    @Test
    fun terminalEndpointsSendAuthAndDecodePayloads() = runBlocking {
        origin = origin.copy(sessionId = "local/test & 1")
        server.enqueue(
            MockResponse().setBody(
                """{"tasks":[{"task_id":"shell-1","command":"npm test","workdir":"/ws","state":"running","started_at":"2026-12-25T10:00:00Z","total_bytes":512,"retained_start_offset":0}],"count":1}""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"task_id":"shell-1","chunk":"PASS\n","offset":100,"next_offset":105,"truncated":false,"state":"exited","exit_code":0}""",
            ),
        )
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))

        val tasks = api.listTerminalTasks(origin).getOrThrow()
        assertEquals(1, tasks.tasks.size)
        assertEquals("shell-1", tasks.tasks.single().taskId)
        assertEquals("running", tasks.tasks.single().state)
        val r1 = server.takeRequest()
        assertEquals(origin.sessionId, r1.requestUrl?.queryParameter("session_id"))
        assertEquals("GET", r1.method)
        assertEquals("/api/v1/terminal/tasks", r1.requestUrl?.encodedPath)
        assertEquals("Bearer secret-token", r1.getHeader("Authorization"))

        val output = api.getTerminalTaskOutput("shell-1", offset = 100L, limit = 8192, origin = origin).getOrThrow()
        assertEquals("PASS\n", output.chunk)
        assertEquals(105L, output.nextOffset)
        assertEquals(0, output.exitCode)
        val r2 = server.takeRequest()
        assertEquals(origin.sessionId, r2.requestUrl?.queryParameter("session_id"))
        assertEquals("GET", r2.method)
        assertEquals("/api/v1/terminal/tasks/shell-1/output", r2.requestUrl?.encodedPath)
        assertEquals("100", r2.requestUrl?.queryParameter("offset"))
        assertEquals("8192", r2.requestUrl?.queryParameter("limit"))

        api.sendTerminalInput("shell-1", "y\n", eof = true, origin = origin).getOrThrow()
        val r3 = server.takeRequest()
        assertEquals(origin.sessionId, r3.requestUrl?.queryParameter("session_id"))
        assertEquals("POST", r3.method)
        assertEquals("/api/v1/terminal/tasks/shell-1/input", r3.requestUrl?.encodedPath)
        val r3Body = r3.body.readUtf8()
        assertTrue(r3Body.contains("\"input\":\"y\\n\""))
        assertTrue(r3Body.contains("\"eof\":true"))

        api.killTerminalTask("shell-1", origin).getOrThrow()
        val r4 = server.takeRequest()
        assertEquals(origin.sessionId, r4.requestUrl?.queryParameter("session_id"))
        assertEquals("POST", r4.method)
        assertEquals("/api/v1/terminal/tasks/shell-1/kill", r4.requestUrl?.encodedPath)
    }

    @Test
    fun logsAndUsageInsightsEndpointsQueryAndDecode() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"entries":[{"seq":42,"timestamp":"2026-12-25T10:00:00Z","level":"WARN","message":"slow","component":"ws"}],"latest_seq":42,"count":1,"capacity":2000}""",
            ),
        )
        server.enqueue(MockResponse().setBody("""{"seq":42,"level":"WARN"}""" + "\n"))
        server.enqueue(
            MockResponse().setBody(
                """{"window":"24h","generated_at":"2026-12-25T10:00:00Z","totals":{"key":"total","requests":10,"errors":1,"prompt_tokens":1000,"completion_tokens":500,"cached_tokens":200,"total_tokens":1500,"avg_latency_ms":120.5,"avg_ttft_ms":35.0,"cost_usd":0.12},"by_model":[{"key":"gpt-5","requests":10,"total_tokens":1500}]}""",
            ),
        )

        val logs = api.queryRuntimeLogs(level = "warn", component = "ws", q = "slow", afterSeq = 40L, limit = 50, origin = origin).getOrThrow()
        assertEquals(42L, logs.latestSeq)
        assertEquals("slow", logs.entries.single().message)
        val r1 = server.takeRequest()
        assertEquals("/api/v1/logs", r1.requestUrl?.encodedPath)
        assertEquals("warn", r1.requestUrl?.queryParameter("level"))
        assertEquals("ws", r1.requestUrl?.queryParameter("component"))
        assertEquals("slow", r1.requestUrl?.queryParameter("q"))
        assertEquals("40", r1.requestUrl?.queryParameter("after_seq"))
        assertEquals("50", r1.requestUrl?.queryParameter("limit"))

        val exported = api.exportRuntimeLogs(format = "ndjson", level = "warn", origin = origin).getOrThrow()
        assertTrue(exported.contains("\"seq\":42"))
        val r2 = server.takeRequest()
        assertEquals("/api/v1/logs/export", r2.requestUrl?.encodedPath)
        assertEquals("ndjson", r2.requestUrl?.queryParameter("format"))
        assertEquals("warn", r2.requestUrl?.queryParameter("level"))

        val usage = api.getUsageInsights(window = "24h", sessionId = "s1", groupBy = "model", origin = origin).getOrThrow()
        assertEquals("24h", usage.window)
        assertEquals(1500L, usage.totals.totalTokens)
        assertEquals("gpt-5", usage.byModel.single().key)
        val r3 = server.takeRequest()
        assertEquals("/api/v1/usage/insights", r3.requestUrl?.encodedPath)
        assertEquals("24h", r3.requestUrl?.queryParameter("window"))
        assertEquals("s1", r3.requestUrl?.queryParameter("session_id"))
        assertEquals("model", r3.requestUrl?.queryParameter("group_by"))
    }

    @Test
    fun workspaceFilesPreviewAndLocksUseExpectedRoutes() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"root":"/ws","path":"src","entries":[{"name":"main.go","path":"src/main.go","is_dir":false,"size":128,"mod_time":"2026-12-25T00:00:00Z","locked":true,"lock_reason":"freeze"}],"truncated":false,"count":1}""",
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """{"path":"src/main.go","size":128,"start_line":1,"end_line":5,"total_lines":5,"content":"package main","truncated":false,"binary":false,"locked":true,"lock_reason":"freeze","sha256":"abc"}""",
            ),
        )
        server.enqueue(
            MockResponse().setBody("""{"locks":[{"path":"src/main.go","reason":"freeze","locked_by":"mobile","locked_at":"2026-12-25T00:00:00Z"}],"count":1}"""),
        )
        server.enqueue(
            MockResponse().setBody("""{"path":"docs/spec.md","reason":"review","locked_by":"mobile","locked_at":"2026-12-25T00:00:00Z"}"""),
        )
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))

        val files = api.listWorkspaceFiles(path = "src", recursive = true, limit = 100, origin = origin).getOrThrow()
        assertEquals("/ws", files.root)
        assertTrue(files.entries.single().locked)
        val r1 = server.takeRequest()
        assertEquals("/api/v1/workspace/files", r1.requestUrl?.encodedPath)
        assertEquals("src", r1.requestUrl?.queryParameter("path"))
        assertEquals("true", r1.requestUrl?.queryParameter("recursive"))
        assertEquals("100", r1.requestUrl?.queryParameter("limit"))

        val preview = api.previewWorkspaceFile(path = "src/main.go", startLine = 1, maxLines = 50, origin = origin).getOrThrow()
        assertEquals("package main", preview.content)
        val r2 = server.takeRequest()
        assertEquals("/api/v1/workspace/file", r2.requestUrl?.encodedPath)
        assertEquals("src/main.go", r2.requestUrl?.queryParameter("path"))
        assertEquals("1", r2.requestUrl?.queryParameter("start_line"))
        assertEquals("50", r2.requestUrl?.queryParameter("max_lines"))

        val locks = api.listWorkspaceLocks(origin).getOrThrow()
        assertEquals(1, locks.locks.size)
        assertEquals("/api/v1/workspace/locks", server.takeRequest().requestUrl?.encodedPath)

        val added = api.addWorkspaceLock("docs/spec.md", "review", origin).getOrThrow()
        assertEquals("docs/spec.md", added.path)
        val r4 = server.takeRequest()
        assertEquals("POST", r4.method)
        assertEquals("/api/v1/workspace/locks", r4.requestUrl?.encodedPath)

        api.removeWorkspaceLock("docs/spec.md", origin).getOrThrow()
        val r5 = server.takeRequest()
        assertEquals("DELETE", r5.method)
        assertEquals("/api/v1/workspace/locks", r5.requestUrl?.encodedPath)
        assertEquals("docs/spec.md", r5.requestUrl?.queryParameter("path"))
    }

    @Test
    fun deliverableHistoryCanBeRevokedByIdWithoutReceivingTheSecretToken() = runBlocking {
        server.enqueue(MockResponse().setBody(
            """{"deliverables":[],"links":[
                {"id":"dl_a","deliverable":"10ab.pdf","expires_at":"2099-01-01T00:00:00Z","revoked":false},
                {"id":"dl_b","deliverable":"10ab.pdf","expires_at":"2099-01-01T00:00:01Z","revoked":false}
            ]}""",
        ))
        val links = api.listDeliverables(origin).getOrThrow().links
        assertEquals("/api/v1/deliverables", server.takeRequest().path)
        assertEquals(listOf("dl_a", "dl_b"), links.map { it.id })
        links.forEach { link ->
            assertTrue(link.token.isEmpty() && link.url.isEmpty())
            assertEquals("10ab.pdf", link.deliverable)
            server.enqueue(MockResponse().setBody("""{"ok":true}"""))
            api.revokeDeliverableLink(link.id, origin).getOrThrow()
            val request = server.takeRequest()
            assertEquals("DELETE", request.method)
            assertEquals("/api/v1/deliverables/links/${link.id}", request.path)
            assertEquals("Bearer secret-token", request.getHeader("Authorization"))
        }
    }

    @Test
    fun deliverablesToolDownloadsAndSkillsEndpointsWorkWithAuthAndErrors() = runBlocking {
        val xApiKeyOrigin = origin.copy(useBearer = false, apiKey = "raw-key")
        val bundleBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

        server.enqueue(MockResponse().setBody("""{"deliverables":[{"id":"d1","file_name":"out.pdf","mime_type":"application/pdf","file_size":42,"file_path":"workspace/deliverables/out.pdf","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fout.pdf","created_at":"2026-12-25T00:00:00Z"}],"links":[{"id":"lnk-1","token":"tok-1","url":"https://host/share/tok-1","deliverable":"d1","ttl_seconds":3600}],"count":1}"""))
        server.enqueue(MockResponse().setBody("""{"deliverable":{"id":"d2","file_name":"report.md","mime_type":"text/markdown","file_size":10,"file_path":"workspace/deliverables/report.md","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Freport.md","created_at":"2026-12-25T00:00:00Z"}}"""))
        server.enqueue(MockResponse().setBody("""{"id":"lnk-1","link":{"id":"lnk-1","token":"tok-1","url":"https://host/share/tok-1","deliverable":"d1","ttl_seconds":3600}}"""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(bundleBytes)))
        server.enqueue(MockResponse().setBody("""{"tools":[{"name":"rg","display_name":"ripgrep","version":"14.1.0","binary_name":"rg","installed":true,"supported":true,"sha256_pinned":true}],"bin_dir":"/home/u/.luckyagent/bin","count":1}"""))
        server.enqueue(MockResponse().setBody("""{"tool":{"name":"uv","display_name":"uv","version":"0.6.6","binary_name":"uv","installed":true,"supported":true,"sha256_pinned":true}}"""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setBody("""{"name":"my-skill","state":"enabled"}"""))
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"skill conflict"}"""))

        val listDel = api.listDeliverables(xApiKeyOrigin).getOrThrow()
        assertEquals("out.pdf", listDel.deliverables.single().fileName)
        assertEquals("lnk-1", listDel.links.single().id)
        val r1 = server.takeRequest()
        assertEquals("raw-key", r1.getHeader("X-API-Key"))

        val staged = api.stageDeliverable("reports/report.md", "report.md", xApiKeyOrigin).getOrThrow()
        assertEquals("d2", staged.id)
        val r2 = server.takeRequest()
        assertEquals("POST", r2.method)
        assertEquals("/api/v1/deliverables/stage", r2.requestUrl?.encodedPath)

        val link = api.createDeliverableLink("d1", 3600L, xApiKeyOrigin).getOrThrow()
        assertEquals("lnk-1", link.id)
        assertEquals("lnk-1", link.link?.id)
        assertEquals("tok-1", link.link?.token)
        assertEquals("/api/v1/deliverables/links", server.takeRequest().requestUrl?.encodedPath)

        api.revokeDeliverableLink("tok-1", xApiKeyOrigin).getOrThrow()
        val r4 = server.takeRequest()
        assertEquals("DELETE", r4.method)
        assertEquals("/api/v1/deliverables/links/tok-1", r4.requestUrl?.encodedPath)

        val bundle = api.fetchDeliverableBundle(listOf("d1", "d2"), "bundle", xApiKeyOrigin).getOrThrow()
        assertArrayEquals(bundleBytes, bundle)
        val r5 = server.takeRequest()
        assertEquals("POST", r5.method)
        assertEquals("/api/v1/deliverables/bundle", r5.requestUrl?.encodedPath)

        val tools = api.listToolDownloads(xApiKeyOrigin).getOrThrow()
        assertEquals("rg", tools.tools.single().name)
        assertEquals("/api/v1/tools/downloads", server.takeRequest().requestUrl?.encodedPath)

        val installed = api.installToolDownload("uv", xApiKeyOrigin).getOrThrow()
        assertTrue(installed.installed)
        assertEquals("uv", installed.name)
        val r7 = server.takeRequest()
        assertEquals("POST", r7.method)
        assertEquals("/api/v1/tools/downloads/install", r7.requestUrl?.encodedPath)

        api.deleteToolDownload("uv", xApiKeyOrigin).getOrThrow()
        val r8 = server.takeRequest()
        assertEquals("DELETE", r8.method)
        assertEquals("/api/v1/tools/downloads/uv", r8.requestUrl?.encodedPath)

        api.setSkillEnabled("my-skill", true, xApiKeyOrigin).getOrThrow()
        val r9 = server.takeRequest()
        assertEquals("POST", r9.method)
        assertEquals("/api/v1/skills/my-skill/enable", r9.requestUrl?.encodedPath)

        val conflict = api.setSkillEnabled("my-skill", false, xApiKeyOrigin)
        assertFalse(conflict.isSuccess)
        assertTrue(conflict.exceptionOrNull()?.message?.contains("skill conflict") == true)
    }
}
