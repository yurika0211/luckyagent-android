package com.luckyagent.android.data.openui

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiHostRpcDispatcherTest {

    internal class RecordingHostBackend : OpenUiHostBackend {
        val calls = mutableListOf<Pair<String, Map<String, Any?>>>()

        private fun ok(op: String, args: Map<String, Any?> = emptyMap()): Result<JsonElement> {
            calls += (op to args)
            return Result.success(buildJsonObject { put("op", op); put("ok", true) })
        }

        override suspend fun listTerminalTasks() = ok("terminal.tasks.list")
        override suspend fun getTerminalTaskOutput(taskId: String, offset: Long, limit: Int) =
            ok("terminal.tasks.output", mapOf("taskId" to taskId, "offset" to offset, "limit" to limit))
        override suspend fun queryRuntimeLogs(level: String?, component: String?, q: String?, afterSeq: Long, limit: Int) =
            ok("logs.query", mapOf("level" to level, "component" to component, "q" to q, "afterSeq" to afterSeq, "limit" to limit))
        override suspend fun getUsageInsights(window: String?, sessionId: String?, groupBy: String?) =
            ok("usage.insights", mapOf("window" to window, "sessionId" to sessionId, "groupBy" to groupBy))
        override suspend fun listWorkspaceFiles(path: String, recursive: Boolean, limit: Int) =
            ok("workspace.files", mapOf("path" to path, "recursive" to recursive, "limit" to limit))
        override suspend fun previewWorkspaceFile(path: String, startLine: Int, maxLines: Int) =
            ok("workspace.file", mapOf("path" to path, "startLine" to startLine, "maxLines" to maxLines))
        override suspend fun listWorkspaceLocks() = ok("workspace.locks.list")
        override suspend fun listDeliverables() = ok("deliverables.list")
        override suspend fun listToolDownloads() = ok("tools.downloads.list")
        override suspend fun listModels(kind: String?, refresh: Boolean) =
            ok("models.list", mapOf("kind" to kind, "refresh" to refresh))
        override suspend fun getConfig() = ok("config.get")
        override suspend fun listSkills() = ok("skills.list")
        override suspend fun listPlugins() = ok("plugins.list")
        override suspend fun listGateways() = ok("gateways.list")
        override suspend fun listApprovals() = ok("approvals.list")
        override suspend fun getMemoryGraph(limit: Int, includeIsolated: Boolean) =
            ok("memory.graph", mapOf("limit" to limit, "includeIsolated" to includeIsolated))
        override suspend fun listSessions(query: String) =
            ok("sessions.list", mapOf("query" to query))

        override suspend fun switchModel(kind: String, model: String, provider: String?) =
            ok("switchModel", mapOf("kind" to kind, "model" to model, "provider" to provider))
        override suspend fun setModelEffort(effort: String) =
            ok("setModelEffort", mapOf("effort" to effort))
        override suspend fun patchRuntimeConfig(patch: JsonObject, clearSecrets: List<String>, ifMatch: String?, dryRun: Boolean) =
            ok("patchRuntimeConfig", mapOf("patch" to patch, "clearSecrets" to clearSecrets, "ifMatch" to ifMatch, "dryRun" to dryRun))
        override suspend fun setPluginEnabled(name: String, enabled: Boolean) =
            ok("setPluginEnabled", mapOf("name" to name, "enabled" to enabled))
        override suspend fun setSkillEnabled(name: String, enabled: Boolean) =
            ok("setSkillEnabled", mapOf("name" to name, "enabled" to enabled))
        override suspend fun startGateway(platform: String, token: String?) =
            ok("startGateway", mapOf("platform" to platform, "token" to token))
        override suspend fun stopGateway(platform: String) =
            ok("stopGateway", mapOf("platform" to platform))
        override suspend fun resolveApproval(provider: String, approvalId: String, decision: String, input: String) =
            ok("resolveApproval", mapOf("provider" to provider, "approvalId" to approvalId, "decision" to decision, "input" to input))
        override suspend fun compactSession(sessionId: String?, forceLocal: Boolean) =
            ok("compactSession", mapOf("sessionId" to sessionId, "forceLocal" to forceLocal))
        override suspend fun downloadDeliverable(deliverable: String, fileUrl: String?, fileName: String?, mimeType: String?) =
            ok("downloadDeliverable", mapOf("deliverable" to deliverable, "fileUrl" to fileUrl, "fileName" to fileName, "mimeType" to mimeType))
        override suspend fun createDeliverableLink(deliverable: String, ttlSeconds: Long?) =
            ok("createDeliverableLink", mapOf("deliverable" to deliverable, "ttlSeconds" to ttlSeconds))
        override suspend fun revokeDeliverableLink(token: String) =
            ok("revokeDeliverableLink", mapOf("token" to token))
        override suspend fun downloadDeliverableBundle(deliverables: List<String>, bundleName: String) =
            ok("downloadDeliverableBundle", mapOf("deliverables" to deliverables, "bundleName" to bundleName))
        override suspend fun sendTerminalInput(taskId: String, input: String, eof: Boolean) =
            ok("terminalInput", mapOf("taskId" to taskId, "input" to input, "eof" to eof))
        override suspend fun killTerminalTask(taskId: String) =
            ok("terminalKill", mapOf("taskId" to taskId))
        override suspend fun lockWorkspacePath(path: String, reason: String) =
            ok("lockWorkspacePath", mapOf("path" to path, "reason" to reason))
        override suspend fun unlockWorkspacePath(path: String) =
            ok("unlockWorkspacePath", mapOf("path" to path))
        override suspend fun installToolDownload(name: String) =
            ok("installToolDownload", mapOf("name" to name))
        override suspend fun deleteToolDownload(name: String) =
            ok("deleteToolDownload", mapOf("name" to name))
    }

    @Test
    fun unknownAndMalformedOperationsFailClosedWithoutTouchingBackend() = runBlocking {
        val backend = RecordingHostBackend()
        val rejectedOps = listOf("", "   ", "eval", "shell.exec", "fs.delete", "models.delete", "switch_model")
        for (op in rejectedOps) {
            val res = OpenUiHostRpcDispatcher.dispatch(op, "{}", isInteractive = true, backend = backend)
            assertTrue("Expected failure for op '$op'", res.isFailure)
            assertTrue(res.exceptionOrNull() is IllegalArgumentException)
        }
        val nonObject = OpenUiHostRpcDispatcher.dispatch("models.list", "[1,2]", isInteractive = true, backend = backend)
        assertTrue(nonObject.isFailure)
        val badJson = OpenUiHostRpcDispatcher.dispatch("models.list", "{bad", isInteractive = true, backend = backend)
        assertTrue(badJson.isFailure)
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun allMutationOperationsRequireInteractiveModeAndFailClosedWhenNonInteractive() = runBlocking {
        val backend = RecordingHostBackend()
        val sampleParams = mapOf(
            "switchModel" to """{"kind":"chat","model":"gpt-5"}""",
            "setModelEffort" to """{"effort":"high"}""",
            "patchRuntimeConfig" to """{"patch":{"agent":{"max_iterations":12}}}""",
            "setPluginEnabled" to """{"name":"my-plugin","enabled":true}""",
            "setSkillEnabled" to """{"name":"my-skill","enabled":false}""",
            "startGateway" to """{"platform":"telegram"}""",
            "stopGateway" to """{"platform":"feishu"}""",
            "resolveApproval" to """{"approval_id":"apr-1","decision":"approve"}""",
            "compactSession" to """{"session_id":"s1","force_local":true}""",
            "downloadDeliverable" to """{"id":"d1","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fa.txt"}""",
            "createDeliverableLink" to """{"deliverable":"d1","ttl_seconds":3600}""",
            "revokeDeliverableLink" to """{"token":"tok-1"}""",
            "downloadDeliverableBundle" to """{"deliverables":["d1","d2"],"bundle_name":"report"}""",
            "terminalInput" to """{"task_id":"shell-1","input":"yes\n","eof":false}""",
            "terminalKill" to """{"task_id":"shell-1"}""",
            "lockWorkspacePath" to """{"path":"src/main.go","reason":"freeze"}""",
            "unlockWorkspacePath" to """{"path":"src/main.go"}""",
            "installToolDownload" to """{"name":"rg"}""",
            "deleteToolDownload" to """{"name":"rg"}""",
        )
        assertEquals(OpenUiHostRpcDispatcher.mutationOps, sampleParams.keys)

        // Historical / non-interactive must fail closed for every single mutation op
        for ((op, params) in sampleParams) {
            val blocked = OpenUiHostRpcDispatcher.dispatch(op, params, isInteractive = false, backend = backend)
            assertTrue("Expected non-interactive rejection for $op", blocked.isFailure)
            assertTrue(blocked.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(backend.calls.isEmpty())

        // Interactive mode allows every mutation op with exact parameters
        for ((op, params) in sampleParams) {
            val allowed = OpenUiHostRpcDispatcher.dispatch(op, params, isInteractive = true, backend = backend)
            assertTrue("Expected success for $op: ${allowed.exceptionOrNull()}", allowed.isSuccess)
            assertTrue(allowed.getOrThrow().contains(op))
        }
        assertEquals(sampleParams.size, backend.calls.size)
    }

    @Test
    fun allReadOperationsDispatchEvenWhenNonInteractive() = runBlocking {
        val backend = RecordingHostBackend()
        val readCalls = mapOf(
            "terminal.tasks.list" to "{}",
            "terminal.tasks.output" to """{"task_id":"shell-2","offset":12,"limit":4096}""",
            "logs.query" to """{"level":"warn","component":"server","q":"timeout","after_seq":5,"limit":50}""",
            "usage.insights" to """{"window":"24h","session_id":"s1","group_by":"model"}""",
            "workspace.files" to """{"path":"reports","recursive":true,"limit":100}""",
            "workspace.file" to """{"path":"reports/summary.md","start_line":10,"max_lines":80}""",
            "workspace.locks.list" to "",
            "deliverables.list" to "{}",
            "tools.downloads.list" to "{}",
            "models.list" to """{"kind":"chat","refresh":true}""",
            "config.get" to "{}",
            "skills.list" to "{}",
            "plugins.list" to "{}",
            "gateways.list" to "{}",
            "approvals.list" to "{}",
            "memory.graph" to """{"limit":150,"isolated":true}""",
            "sessions.list" to """{"q":"design"}""",
        )
        assertEquals(OpenUiHostRpcDispatcher.readOps, readCalls.keys)

        for ((op, params) in readCalls) {
            val res = OpenUiHostRpcDispatcher.dispatch(op, params, isInteractive = false, backend = backend)
            assertTrue("Expected read op $op to succeed: ${res.exceptionOrNull()}", res.isSuccess)
        }
        assertEquals(readCalls.size, backend.calls.size)
        val outputCall = backend.calls.first { it.first == "terminal.tasks.output" }.second
        assertEquals("shell-2", outputCall["taskId"])
        assertEquals(12L, outputCall["offset"])
        assertEquals(4096, outputCall["limit"])
    }

    @Test
    fun deterministicActionDetectionAndDispatchWorkAsExpected() = runBlocking {
        val backend = RecordingHostBackend()
        val llmAction = OpenUiAction(treeId = "t1", widgetId = "quiz", operation = "submit", values = mapOf("answer" to "A"))
        val emptyOpAction = OpenUiAction(treeId = "t1", widgetId = "btn", values = mapOf("label" to "继续"))
        assertFalse(OpenUiHostRpcDispatcher.isDeterministicAction(llmAction))
        assertFalse(OpenUiHostRpcDispatcher.isDeterministicAction(emptyOpAction))

        val hostAction = OpenUiAction(
            treeId = "t1",
            widgetId = "model_picker",
            operation = "switchModel",
            values = mapOf("kind" to "chat", "model" to "old"),
            payload = buildJsonObject {
                put("model", JsonPrimitive("gpt-5"))
                put("provider", JsonPrimitive("openai"))
            },
        )
        assertTrue(OpenUiHostRpcDispatcher.isDeterministicAction(hostAction))
        assertTrue(OpenUiHostRpcDispatcher.dispatchAction(hostAction, isInteractive = false, backend = backend).isFailure)
        assertTrue(backend.calls.isEmpty())

        val ok = OpenUiHostRpcDispatcher.dispatchAction(hostAction, isInteractive = true, backend = backend)
        assertTrue(ok.isSuccess)
        val recorded = backend.calls.single()
        assertEquals("switchModel", recorded.first)
        assertEquals("chat", recorded.second["kind"])
        assertEquals("gpt-5", recorded.second["model"])
        assertEquals("openai", recorded.second["provider"])
    }

    @Test
    fun missingRequiredParamsFailClosedWithDescriptiveErrors() = runBlocking {
        val backend = RecordingHostBackend()
        assertTrue(OpenUiHostRpcDispatcher.dispatch("workspace.file", "{}", true, backend).isFailure)
        assertTrue(OpenUiHostRpcDispatcher.dispatch("terminal.tasks.output", "{}", true, backend).isFailure)
        assertTrue(OpenUiHostRpcDispatcher.dispatch("setPluginEnabled", """{"name":"x"}""", true, backend).isFailure)
        assertTrue(OpenUiHostRpcDispatcher.dispatch("patchRuntimeConfig", """{"patch":"bad"}""", true, backend).isFailure)
        assertTrue(OpenUiHostRpcDispatcher.dispatch("downloadDeliverableBundle", """{"deliverables":[]}""", true, backend).isFailure)
        assertTrue(backend.calls.isEmpty())
    }
}
