package com.luckyagent.android.data.openui

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Pure Kotlin host backend contract invoked by [OpenUiHostRpcDispatcher].
 * Keeping this interface free of Android/ViewModel types enables isolated unit testing
 * while allowing AppViewModel to wire live API/state handlers cleanly.
 */
interface OpenUiHostBackend {
    // Read operations
    suspend fun listTerminalTasks(): Result<JsonElement>
    suspend fun getTerminalTaskOutput(taskId: String, offset: Long = 0L, limit: Int = 65_536): Result<JsonElement>
    suspend fun queryRuntimeLogs(
        level: String? = null,
        component: String? = null,
        q: String? = null,
        afterSeq: Long = 0L,
        limit: Int = 200,
    ): Result<JsonElement>
    suspend fun getUsageInsights(window: String? = null, sessionId: String? = null, groupBy: String? = null): Result<JsonElement>
    suspend fun listWorkspaceFiles(path: String = "", recursive: Boolean = false, limit: Int = 200): Result<JsonElement>
    suspend fun previewWorkspaceFile(path: String, startLine: Int = 1, maxLines: Int = 200): Result<JsonElement>
    suspend fun listWorkspaceLocks(): Result<JsonElement>
    suspend fun listDeliverables(): Result<JsonElement>
    suspend fun listToolDownloads(): Result<JsonElement>
    suspend fun listModels(kind: String? = null, refresh: Boolean = false): Result<JsonElement>
    suspend fun getConfig(): Result<JsonElement>
    suspend fun listSkills(): Result<JsonElement>
    suspend fun listPlugins(): Result<JsonElement>
    suspend fun listGateways(): Result<JsonElement>
    suspend fun listApprovals(): Result<JsonElement>
    suspend fun getMemoryGraph(limit: Int = 300, includeIsolated: Boolean = false): Result<JsonElement>
    suspend fun listSessions(query: String = ""): Result<JsonElement>

    // Mutation operations (interactive-only)
    suspend fun switchModel(kind: String, model: String, provider: String? = null): Result<JsonElement>
    suspend fun setModelEffort(effort: String): Result<JsonElement>
    suspend fun patchRuntimeConfig(
        patch: JsonObject,
        clearSecrets: List<String> = emptyList(),
        ifMatch: String? = null,
        dryRun: Boolean = false,
    ): Result<JsonElement>
    suspend fun setPluginEnabled(name: String, enabled: Boolean): Result<JsonElement>
    suspend fun setSkillEnabled(name: String, enabled: Boolean): Result<JsonElement>
    suspend fun startGateway(platform: String, token: String? = null): Result<JsonElement>
    suspend fun stopGateway(platform: String): Result<JsonElement>
    suspend fun resolveApproval(provider: String, approvalId: String, decision: String, input: String = ""): Result<JsonElement>
    suspend fun compactSession(sessionId: String? = null, forceLocal: Boolean = false): Result<JsonElement>
    suspend fun downloadDeliverable(
        deliverable: String,
        fileUrl: String? = null,
        fileName: String? = null,
        mimeType: String? = null,
    ): Result<JsonElement>
    suspend fun createDeliverableLink(deliverable: String, ttlSeconds: Long? = null): Result<JsonElement>
    suspend fun revokeDeliverableLink(token: String): Result<JsonElement>
    suspend fun downloadDeliverableBundle(deliverables: List<String>, bundleName: String = ""): Result<JsonElement>
    suspend fun sendTerminalInput(taskId: String, input: String, eof: Boolean = false): Result<JsonElement>
    suspend fun killTerminalTask(taskId: String): Result<JsonElement>
    suspend fun lockWorkspacePath(path: String, reason: String = ""): Result<JsonElement>
    suspend fun unlockWorkspacePath(path: String): Result<JsonElement>
    suspend fun installToolDownload(name: String): Result<JsonElement>
    suspend fun deleteToolDownload(name: String): Result<JsonElement>
}

/**
 * Closed-allowlist RPC dispatcher for OpenUI sandbox `LuckyOpenUi.invoke(...)` calls and
 * deterministic `OpenUiAction` host operations.
 */
object OpenUiHostRpcDispatcher {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val readOps: Set<String> = setOf(
        "terminal.tasks.list",
        "terminal.tasks.output",
        "logs.query",
        "usage.insights",
        "workspace.files",
        "workspace.file",
        "workspace.locks.list",
        "deliverables.list",
        "tools.downloads.list",
        "models.list",
        "config.get",
        "skills.list",
        "plugins.list",
        "gateways.list",
        "approvals.list",
        "memory.graph",
        "sessions.list",
    )

    val mutationOps: Set<String> = setOf(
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
        "terminalInput",
        "terminalKill",
        "lockWorkspacePath",
        "unlockWorkspacePath",
        "installToolDownload",
        "deleteToolDownload",
    )

    fun isReadOperation(op: String): Boolean = op.trim() in readOps

    fun isMutationOperation(op: String): Boolean = op.trim() in mutationOps

    fun isAllowedOperation(op: String): Boolean {
        val trimmed = op.trim()
        return trimmed in readOps || trimmed in mutationOps
    }

    fun isDeterministicAction(action: OpenUiAction): Boolean = isAllowedOperation(action.operation)

    suspend fun dispatch(
        op: String,
        paramsJson: String,
        isInteractive: Boolean,
        backend: OpenUiHostBackend,
    ): Result<String> {
        val trimmedOp = op.trim()
        if (trimmedOp.isEmpty()) {
            return Result.failure(IllegalArgumentException("宿主机操作名不能为空"))
        }
        val isRead = trimmedOp in readOps
        val isMutation = trimmedOp in mutationOps
        if (!isRead && !isMutation) {
            return Result.failure(IllegalArgumentException("不允许的宿主机操作: $trimmedOp"))
        }
        if (isMutation && !isInteractive) {
            return Result.failure(IllegalArgumentException("非交互状态下禁止执行变更操作: $trimmedOp"))
        }
        val params = parseParamsObject(paramsJson).getOrElse { return Result.failure(it) }
        return dispatchParams(trimmedOp, params, backend).map { it.toString() }
    }

    suspend fun dispatchAction(
        action: OpenUiAction,
        isInteractive: Boolean,
        backend: OpenUiHostBackend,
    ): Result<String> {
        val trimmedOp = action.operation.trim()
        if (!isAllowedOperation(trimmedOp)) {
            return Result.failure(IllegalArgumentException("不允许的确定性动作: $trimmedOp"))
        }
        if (trimmedOp in mutationOps && !isInteractive) {
            return Result.failure(IllegalArgumentException("非交互状态下禁止执行变更操作: $trimmedOp"))
        }
        return dispatchParams(trimmedOp, actionParams(action), backend).map { it.toString() }
    }

    internal fun actionParams(action: OpenUiAction): JsonObject = buildJsonObject {
        action.values.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
        (action.payload as? JsonObject)?.forEach { (k, v) ->
            if (v !is JsonNull) put(k, v)
        }
    }

    internal data class ApprovalChoice(val provider: String, val id: String, val decision: String, val input: String)

    internal fun approvalChoice(params: JsonObject) = ApprovalChoice(
        provider = optionalString(params, "provider") ?: "runtime",
        id = requireString(params, "approval_id", "approvalId", "id", label = "approval_id"),
        decision = requireString(params, "decision", label = "decision"),
        input = optionalRawString(params, "input") ?: "",
    )

    internal fun parseParamsObject(paramsJson: String): Result<JsonObject> {
        val raw = paramsJson.trim()
        if (raw.isEmpty()) return Result.success(JsonObject(emptyMap()))
        return try {
            val element = json.parseToJsonElement(raw)
            val obj = element as? JsonObject
                ?: return Result.failure(IllegalArgumentException("invoke 参数必须是 JSON 对象"))
            Result.success(obj)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(IllegalArgumentException("invoke 参数 JSON 解析失败: ${t.message ?: "格式无效"}"))
        }
    }

    private suspend fun dispatchParams(
        op: String,
        params: JsonObject,
        backend: OpenUiHostBackend,
    ): Result<JsonElement> = try {
        when (op) {
            "terminal.tasks.list" -> backend.listTerminalTasks()
            "terminal.tasks.output" -> backend.getTerminalTaskOutput(
                taskId = requireString(params, "task_id", "taskId", "id", label = "task_id"),
                offset = optionalLong(params, "offset") ?: 0L,
                limit = optionalInt(params, "limit") ?: 65_536,
            )
            "logs.query" -> backend.queryRuntimeLogs(
                level = optionalString(params, "level"),
                component = optionalString(params, "component"),
                q = optionalString(params, "q", "contains"),
                afterSeq = optionalLong(params, "after_seq", "afterSeq") ?: 0L,
                limit = optionalInt(params, "limit") ?: 200,
            )
            "usage.insights" -> backend.getUsageInsights(
                window = optionalString(params, "window"),
                sessionId = optionalString(params, "session_id", "sessionId"),
                groupBy = optionalString(params, "group_by", "groupBy"),
            )
            "workspace.files" -> backend.listWorkspaceFiles(
                path = optionalString(params, "path") ?: "",
                recursive = optionalBoolean(params, "recursive") ?: false,
                limit = optionalInt(params, "limit") ?: 200,
            )
            "workspace.file" -> backend.previewWorkspaceFile(
                path = requireString(params, "path", label = "path"),
                startLine = optionalInt(params, "start_line", "startLine") ?: 1,
                maxLines = optionalInt(params, "max_lines", "maxLines") ?: 200,
            )
            "workspace.locks.list" -> backend.listWorkspaceLocks()
            "deliverables.list" -> backend.listDeliverables()
            "tools.downloads.list" -> backend.listToolDownloads()
            "models.list" -> backend.listModels(
                kind = optionalString(params, "kind"),
                refresh = optionalBoolean(params, "refresh") ?: false,
            )
            "config.get" -> backend.getConfig()
            "skills.list" -> backend.listSkills()
            "plugins.list" -> backend.listPlugins()
            "gateways.list" -> backend.listGateways()
            "approvals.list" -> backend.listApprovals()
            "memory.graph" -> backend.getMemoryGraph(
                limit = optionalInt(params, "limit") ?: 300,
                includeIsolated = optionalBoolean(params, "isolated", "include_isolated", "includeIsolated") ?: false,
            )
            "sessions.list" -> backend.listSessions(
                query = optionalString(params, "q", "query") ?: "",
            )

            "switchModel" -> backend.switchModel(
                kind = optionalString(params, "kind") ?: "chat",
                model = requireString(params, "model", "id", label = "model"),
                provider = optionalString(params, "provider"),
            )
            "setModelEffort" -> backend.setModelEffort(
                effort = requireString(params, "effort", "value", label = "effort"),
            )
            "patchRuntimeConfig" -> {
                val patch = params["patch"] as? JsonObject
                    ?: throw IllegalArgumentException("patch 必须是 JSON 对象")
                backend.patchRuntimeConfig(
                    patch = patch,
                    clearSecrets = optionalStringList(params, "clear_secrets", "clearSecrets"),
                    ifMatch = optionalString(params, "if_match", "ifMatch"),
                    dryRun = optionalBoolean(params, "dry_run", "dryRun") ?: false,
                )
            }
            "setPluginEnabled" -> backend.setPluginEnabled(
                name = requireString(params, "name", label = "name"),
                enabled = requireBoolean(params, "enabled", label = "enabled"),
            )
            "setSkillEnabled" -> backend.setSkillEnabled(
                name = requireString(params, "name", label = "name"),
                enabled = requireBoolean(params, "enabled", label = "enabled"),
            )
            "startGateway" -> backend.startGateway(
                platform = requireString(params, "platform", "name", label = "platform"),
                token = optionalString(params, "token"),
            )
            "stopGateway" -> backend.stopGateway(
                platform = requireString(params, "platform", "name", label = "platform"),
            )
            "resolveApproval" -> approvalChoice(params).let {
                backend.resolveApproval(it.provider, it.id, it.decision, it.input)
            }
            "compactSession" -> backend.compactSession(
                sessionId = optionalString(params, "session_id", "sessionId"),
                forceLocal = optionalBoolean(params, "force_local", "forceLocal") ?: false,
            )
            "downloadDeliverable" -> {
                val fileUrl = optionalString(params, "file_url", "fileUrl", "url")
                val deliverable = optionalString(params, "deliverable_id", "deliverableId", "id", "deliverable", "file_path", "path")
                    ?: fileUrl.orEmpty()
                if (deliverable.isBlank() && fileUrl.isNullOrBlank()) {
                    throw IllegalArgumentException("deliverable 或 file_url 不能为空")
                }
                backend.downloadDeliverable(
                    deliverable = deliverable,
                    fileUrl = fileUrl,
                    fileName = optionalString(params, "file_name", "fileName", "name"),
                    mimeType = optionalString(params, "mime_type", "mimeType"),
                )
            }
            "createDeliverableLink" -> backend.createDeliverableLink(
                deliverable = requireString(params, "deliverable_id", "deliverableId", "deliverable", "id", "path", label = "deliverable"),
                ttlSeconds = optionalLong(params, "ttl_seconds", "ttlSeconds"),
            )
            "revokeDeliverableLink" -> backend.revokeDeliverableLink(
                token = requireString(params, "token", label = "token"),
            )
            "downloadDeliverableBundle" -> backend.downloadDeliverableBundle(
                deliverables = requireNonEmptyStringList(params, "deliverables", "ids", label = "deliverables"),
                bundleName = optionalString(params, "bundle_name", "bundleName") ?: "",
            )
            "terminalInput" -> {
                val taskId = requireString(params, "task_id", "taskId", "id", label = "task_id")
                val input = optionalRawString(params, "input")
                val eof = optionalBoolean(params, "eof") ?: false
                if (input == null && !eof) {
                    throw IllegalArgumentException("input 或 eof 至少提供一个")
                }
                backend.sendTerminalInput(taskId = taskId, input = input.orEmpty(), eof = eof)
            }
            "terminalKill" -> backend.killTerminalTask(
                taskId = requireString(params, "task_id", "taskId", "id", label = "task_id"),
            )
            "lockWorkspacePath" -> backend.lockWorkspacePath(
                path = requireString(params, "path", label = "path"),
                reason = optionalString(params, "reason") ?: "",
            )
            "unlockWorkspacePath" -> backend.unlockWorkspacePath(
                path = requireString(params, "path", label = "path"),
            )
            "installToolDownload" -> backend.installToolDownload(
                name = requireString(params, "name", label = "name"),
            )
            "deleteToolDownload" -> backend.deleteToolDownload(
                name = requireString(params, "name", label = "name"),
            )
            else -> Result.failure(IllegalArgumentException("不允许的宿主机操作: $op"))
        }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private fun optionalString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val v = (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!v.isNullOrEmpty()) return v
        }
        return null
    }

    private fun optionalRawString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            val content = prim.contentOrNull
            if (content != null) return content
        }
        return null
    }

    private fun requireString(obj: JsonObject, vararg keys: String, label: String): String =
        optionalString(obj, *keys) ?: throw IllegalArgumentException("$label 不能为空")

    private fun optionalBoolean(obj: JsonObject, vararg keys: String): Boolean? {
        for (key in keys) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            prim.booleanOrNull?.let { return it }
            when (prim.contentOrNull?.trim()?.lowercase()) {
                "true" -> return true
                "false" -> return false
            }
        }
        return null
    }

    private fun requireBoolean(obj: JsonObject, vararg keys: String, label: String): Boolean =
        optionalBoolean(obj, *keys) ?: throw IllegalArgumentException("缺少布尔参数 $label")

    private fun optionalInt(obj: JsonObject, vararg keys: String): Int? {
        for (key in keys) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            prim.intOrNull?.let { return it }
            prim.contentOrNull?.trim()?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun optionalLong(obj: JsonObject, vararg keys: String): Long? {
        for (key in keys) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            prim.longOrNull?.let { return it }
            prim.contentOrNull?.trim()?.toLongOrNull()?.let { return it }
        }
        return null
    }

    private fun optionalStringList(obj: JsonObject, vararg keys: String): List<String> {
        for (key in keys) {
            val arr = obj[key] as? JsonArray ?: continue
            return arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
        }
        return emptyList()
    }

    private fun requireNonEmptyStringList(obj: JsonObject, vararg keys: String, label: String): List<String> {
        val list = optionalStringList(obj, *keys)
        if (list.isEmpty()) throw IllegalArgumentException("$label 不能为空")
        return list
    }
}
