package com.luckyagent.android.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class DraftExpandRequest(
    val message: String,
    val intent: String = "expand",
)

@Serializable
data class DraftExpandResponse(
    val response: String = "",
    val error: String? = null,
)

@Serializable
data class SoulInfo(
    val name: String = "",
    @SerialName("system_prompt") val systemPrompt: String = "",
)

@Serializable
data class SessionsResponse(
    val sessions: List<RuntimeSession> = emptyList(),
    val count: Int? = null,
    val total: Int? = null,
    val limit: Int? = null,
    val offset: Int? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
)

@Serializable
data class RuntimeSession(
    val id: String,
    val title: String? = null,
    val recap: String? = null,
    @SerialName("recap_updated_at") val recapUpdatedAt: String? = null,
    @SerialName("agent_role") val agentRole: String? = null,
    val pinned: Boolean = false,
    val project: String? = null,
    @SerialName("message_count") val messageCount: Int? = null,
    /** On-disk size when the server reports it (segment_v1 / legacy md). */
    @SerialName("byte_size") val byteSize: Long? = null,
    /** Session storage format: legacy_md or segment_v1. */
    val format: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/**
 * A history fetch. [notModified] means the refresh has nothing to apply: the
 * server answered 304, or it answered 200 with an empty body on its unchanged
 * check. Until the server sends validators, callers still decode the body and
 * compare it with the stored page before writing cache.
 */
data class SessionHistoryFetch(
    val history: SessionHistory? = null,
    val notModified: Boolean = false,
)

internal fun sessionHistoryFetch(code: Int, body: String, decode: (String) -> SessionHistory): SessionHistoryFetch {
    if (code == 304) return SessionHistoryFetch(notModified = true)
    if (code !in 200..299) error("session history $code: $body")
    if (body.isBlank()) return SessionHistoryFetch(notModified = true)
    return SessionHistoryFetch(history = decode(body))
}

@Serializable
data class SessionHistory(
    val id: String? = null,
    val title: String? = null,
    val recap: String? = null,
    @SerialName("recap_updated_at") val recapUpdatedAt: String? = null,
    @SerialName("agent_role") val agentRole: String? = null,
    @SerialName("agent_system_prompt") val agentSystemPrompt: String? = null,
    val pinned: Boolean = false,
    val project: String? = null,
    @SerialName("message_count") val messageCount: Int? = null,
    val format: String? = null,
    @SerialName("byte_size") val byteSize: Long? = null,
    /** True when message bodies were capped; pass include=full for complete text. */
    @SerialName("content_truncated") val contentTruncated: Boolean? = null,
    val messages: List<ProviderMessage> = emptyList(),
    val limit: Int? = null,
    val offset: Int? = null,
    val returned: Int? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** POST /api/v1/sessions/{id}/compact response. */
@Serializable
data class CompactSessionResult(
    @SerialName("boundary_id") val boundaryId: String? = null,
    val trigger: String? = null,
    val summary: String? = null,
    @SerialName("from_message") val fromMessage: Int? = null,
    @SerialName("to_message") val toMessage: Int? = null,
    @SerialName("pre_token_estimate") val preTokenEstimate: Int? = null,
    @SerialName("post_token_estimate") val postTokenEstimate: Int? = null,
    @SerialName("summary_tokens") val summaryTokens: Int? = null,
    @SerialName("dropped_messages") val droppedMessages: Int? = null,
    @SerialName("retained_messages") val retainedMessages: Int? = null,
    @SerialName("restored_attachments") val restoredAttachments: Int? = null,
    @SerialName("summary_source") val summarySource: String? = null,
    @SerialName("dry_run") val dryRun: Boolean? = null,
    val display: CompactDisplay? = null,
)

@Serializable
data class CompactTraceRecord(
    val id: String? = null,
    val trigger: String? = null,
    val summary: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("pre_token_estimate") val preTokenEstimate: Int? = null,
    @SerialName("post_token_estimate") val postTokenEstimate: Int? = null,
    @SerialName("summary_tokens") val summaryTokens: Int? = null,
    @SerialName("dropped_messages") val droppedMessages: Int? = null,
    @SerialName("retained_messages") val retainedMessages: Int? = null,
    @SerialName("summary_source") val summarySource: String? = null,
)

@Serializable
data class CompactDisplay(
    val title: String? = null,
    val subtitle: String? = null,
    val message: String? = null,
)

@Serializable
data class CompactSessionRequest(
    @SerialName("dry_run") val dryRun: Boolean = false,
    @SerialName("force_local") val forceLocal: Boolean = false,
)

@Serializable
data class ProviderMessage(
    val role: String? = null,
    val content: String? = null,
    @SerialName("reasoning_content") val reasoningContent: String? = null,
    @SerialName("content_parts") val contentParts: List<ProviderContentPart> = emptyList(),
    val attachments: List<MediaAttachment> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
    val usage: TokenUsage? = null,
    val name: String? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    @SerialName("tool_calls") val toolCalls: List<HistoryToolCall> = emptyList(),
    /**
     * True when this copy is a server preview, not the stored body.
     * Not serialized: a preview must not be written back as a complete message.
     */
    @kotlinx.serialization.Transient val contentTruncated: Boolean = false,
    /** Present when large tool/assistant bodies are externalized server-side. */
    @SerialName("blob_hash") val blobHash: String? = null,
    @SerialName("blob_bytes") val blobBytes: Int? = null,
    /** Stable client id used to reconcile a local outbox bubble with server history. */
    @SerialName("client_message_id") val clientMessageId: String? = null,
    val status: String? = null,
    @SerialName("run_id") val runId: String? = null,
)

@Serializable
data class ProviderContentPart(
    val type: String? = null,
    val text: String? = null,
    val image: ProviderImagePart? = null,
)

@Serializable
data class ProviderImagePart(
    val url: String? = null,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
)

@Serializable
data class TokenUsage(
    @SerialName("input_tokens") val inputTokens: Int = 0,
    @SerialName("output_tokens") val outputTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0,
    @SerialName("cached_input_tokens") val cachedInputTokens: Int = 0,
    val model: String? = null,
)

@Serializable
data class HistoryToolCall(
    val id: String? = null,
    val name: String? = null,
    val arguments: String? = null,
)

@Serializable
data class HealthLive(
    val status: String? = null,
    val ok: Boolean? = null,
)

@Serializable
data class WsEnvelope(
    val type: String,
    @SerialName("session_id") val sessionId: String? = null,
    val id: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("run_id") val runId: String? = null,
    val timestamp: String? = null,
    val data: JsonElement? = null,
    val error: String? = null,
)

data class WsEvent(
    val connectionId: String,
    val sessionId: String,
    val envelope: WsEnvelope,
    val cursorKey: String = "",
)

data class WsChatHandle(
    val connectionId: String,
    val sessionId: String,
    val requestId: String,
    val ownsLease: Boolean = true,
    // A replayed handoff can have a different parent and server run ID.
    val runId: String? = null,
    internal val cursorKey: String = "",
)

@Serializable
data class ChatOutboundData(
    val message: String,
    val stream: Boolean = true,
    @SerialName("max_iterations") val maxIterations: Int = 0,
    val attachments: List<MediaAttachment> = emptyList(),
)

@Serializable
data class MediaAttachment(
    val type: String = "document",
    @SerialName("file_id") val fileId: String? = null,
    @SerialName("file_url") val fileUrl: String? = null,
    @SerialName("file_path") val filePath: String? = null,
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("file_size") val fileSize: Long? = null,
)

@Serializable
data class UploadResponse(val attachments: List<MediaAttachment> = emptyList())

/** Model kinds supported by the LuckyAgent runtime model switch API. */
enum class FunctionalModelKind(val wireValue: String, val label: String) {
    Chat("chat", "对话"),
    Vision("vision", "视觉"),
    Embedding("embedding", "向量"),
    Transcription("transcription", "转写"),
    Image("image", "生图"),
    Tts("tts", "语音"),
    Reranker("reranker", "重排"),
    Compact("compact", "压缩"),
}

val FunctionalModelKinds: List<FunctionalModelKind> = FunctionalModelKind.entries

fun modelKindLabel(kind: String): String =
    FunctionalModelKind.entries.firstOrNull { it.wireValue == kind.lowercase() }?.label
        ?: kind.ifBlank { "其他" }

/** A model advertised by GET /api/v1/models. */
@Serializable
data class ModelRef(
    val id: String,
    val kind: String,
    val provider: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("api_base") val apiBase: String? = null,
    val protocol: String? = null,
    val capabilities: JsonElement? = null,
    val current: Boolean = false,
)

@Serializable
data class ModelsResponse(
    val models: List<ModelRef> = emptyList(),
    val count: Int? = null,
    val source: String? = null,
    val error: String? = null,
)

@Serializable
data class SwitchModelRequest(
    val kind: String,
    val model: String,
    val provider: String? = null,
)

/** Keeps grouping behavior deterministic for the composer sheet and unit tests. */
fun modelsByKind(models: List<ModelRef>): Map<String, List<ModelRef>> =
    models.groupBy { it.kind.trim().lowercase() }

/**
 * Sheet sections in runtime order, then any extra kind the server returned.
 * Empty known kinds stay out so the sheet does not show a blank "视觉" header.
 */
fun modelSheetSections(models: List<ModelRef>): List<Pair<String, List<ModelRef>>> {
    val grouped = modelsByKind(models)
    val known = FunctionalModelKinds.map { it.wireValue }
    val ordered = known.mapNotNull { kind -> grouped[kind]?.takeIf { it.isNotEmpty() }?.let { kind to it } }
    val extra = grouped.keys.filter { it !in known }.sorted().mapNotNull { kind ->
        grouped[kind]?.takeIf { it.isNotEmpty() }?.let { kind to it }
    }
    return ordered + extra
}

@Serializable
data class ChatOutbound(
    val type: String = "chat",
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val data: ChatOutboundData,
)

@Serializable
data class ApprovalResponseOutbound(
    val type: String = "approval_response",
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val data: ApprovalResponseOutboundData,
)

@Serializable
data class ApprovalResponseOutboundData(
    @SerialName("request_id") val requestId: String,
    val provider: String = "runtime",
    val decision: String,
    val input: String = "",
)

@Serializable
data class LuckyOutbound(
    val type: String = "lucky",
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val data: LuckyOutboundData,
)

@Serializable
data class LuckyOutboundData(
    val action: String,
)

@Serializable
data class UIActionOutbound(
    val type: String = "ui_action",
    val id: String,
    @SerialName("session_id") val sessionId: String,
    val data: UIActionOutboundData,
)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
data class UIActionOutboundData(
    @SerialName("tree_id") val treeId: String,
    @SerialName("widget_id") val widgetId: String,
    val values: Map<String, String> = emptyMap(),
    @SerialName("action_id") val actionId: String = "",
    @SerialName("chart_id") val chartId: String = "",
    @SerialName("schema_version") val schemaVersion: Int = 0,
    @SerialName("data_version") val dataVersion: Long = 0,
    val operation: String = "",
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val payload: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
data class ApprovalOption(
    val id: String,
    val label: String,
    val kind: String? = null,
)

@Serializable
data class PendingApproval(
    val provider: String,
    val id: String,
    val method: String? = null,
    @SerialName("thread_id") val threadId: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("turn_id") val turnId: String? = null,
    val reason: String? = null,
    val summary: String? = null,
    val params: kotlinx.serialization.json.JsonElement? = null,
    val options: List<ApprovalOption> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class ApprovalsResponse(
    val approvals: List<PendingApproval>? = emptyList(),
    val count: Int? = null,
)

@Serializable
data class ApprovalResolutionRequest(
    val provider: String,
    @SerialName("approval_id") val approvalId: String,
    val decision: String,
    val input: String = "",
)

fun PendingApproval.needsTextInput(): Boolean {
    if (method.equals("input", ignoreCase = true) || method.equals("credential", ignoreCase = true)) return true
    return options.any { option ->
        option.kind.equals("submit", ignoreCase = true) || option.id.equals("submit", ignoreCase = true)
    }
}

fun PendingApproval.isSecureCredentialForm(): Boolean {
    if (method.equals("credential", ignoreCase = true)) return true
    val obj = params as? JsonObject ?: return false
    val kind = (obj["kind"] as? JsonPrimitive)?.content
    val secure = (obj["secure"] as? JsonPrimitive)?.content
    return kind.equals("credential", ignoreCase = true) || secure.equals("true", ignoreCase = true)
}

fun PendingApproval.inputPrompt(): String {
    val fromParams = (params as? JsonObject)?.get("prompt") as? JsonPrimitive
    return fromParams?.content?.takeIf { it.isNotBlank() }
        ?: reason?.takeIf { it.isNotBlank() }
        ?: summary?.takeIf { it.isNotBlank() }
        ?: "请补充完成任务所需的信息"
}

/** GET /api/v1/context?inspect=1. Local planner estimate, not billed usage. */
@Serializable
data class ContextInspectResponse(
    @SerialName("max_tokens") val maxTokens: Int = 0,
    @SerialName("reserved_tokens") val reservedTokens: Int = 0,
    @SerialName("available_tokens") val availableTokens: Int = 0,
    @SerialName("sliding_window_size") val slidingWindowSize: Int? = null,
    @SerialName("max_conversation_turns") val maxConversationTurns: Int? = null,
    @SerialName("memory_budget") val memoryBudget: Int? = null,
    @SerialName("summarize_threshold") val summarizeThreshold: Double? = null,
    val strategy: String? = null,
    @SerialName("compact_trace") val compactTrace: CompactTraceRecord? = null,
    val usage: ContextUsage? = null,
    val sections: List<ContextSection> = emptyList(),
)

@Serializable
data class ContextUsage(
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0,
    @SerialName("available_tokens") val availableTokens: Int = 0,
    val ratio: Double = 0.0,
    @SerialName("headroom_tokens") val headroomTokens: Int = 0,
    val estimate: String? = null,
    val buckets: Map<String, ContextBucketUsage> = emptyMap(),
)

@Serializable
data class ContextBucketUsage(
    val tokens: Int = 0,
    val messages: Int = 0,
    val budget: Int = 0,
)

@Serializable
data class ContextSection(
    val index: Int = 0,
    val role: String = "",
    val bucket: String = "",
    val label: String = "",
    val tokens: Int = 0,
    val chars: Int = 0,
    val preview: String = "",
    val content: String = "",
)

@Serializable
data class ReconnectOutbound(
    val type: String = "reconnect",
    val data: ReconnectOutboundData,
)

@Serializable
data class ReconnectOutboundData(
    @SerialName("last_message_id") val lastMessageId: String = "",
)

@Serializable
data class SessionCreateRequest(
    val title: String? = null,
)

@Serializable
data class SessionPatchRequest(
    val title: String? = null,
    val pinned: Boolean? = null,
    val project: String? = null,
)

@Serializable
data class CommandCatalogResponse(
    val commands: List<RuntimeCommand> = emptyList(),
    val count: Int? = null,
)

@Serializable
data class RuntimeCommand(
    val name: String,
    val usage: String,
    val description: String,
    val group: String = "other",
)

@Serializable
data class CommandRequest(
    val command: String,
    val args: String = "",
    @SerialName("session_id") val sessionId: String = "",
)

@Serializable
data class CommandExecution(
    val command: String = "",
    val ok: Boolean = false,
    val output: String = "",
)

@Serializable
data class MemoryListResponse(
    val entries: List<MemoryEntry> = emptyList(),
    val results: List<MemoryEntry> = emptyList(),
    val count: Int? = null,
    val total: Int? = null,
    val stats: MemoryStats? = null,
)

@Serializable
data class MemoryStats(
    val total: Int? = null,
    val active: Int? = null,
    val categories: Int? = null,
    val short: Int? = null,
    val medium: Int? = null,
    val long: Int? = null,
    @SerialName("long_term") val longTerm: Int? = null,
)

@Serializable
data class MemoryEntry(
    val id: String? = null,
    val content: String? = null,
    val category: String? = null,
    val tier: String? = null,
    val importance: Double? = null,
    val tags: List<String> = emptyList(),
    @SerialName("access_count") val accessCount: Int? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("state_key") val stateKey: String? = null,
    @SerialName("state_value") val stateValue: String? = null,
)

@Serializable
data class MemoryGraphResponse(
    val nodes: List<MemoryGraphNode> = emptyList(),
    val edges: List<MemoryGraphEdge> = emptyList(),
    @SerialName("total_notes") val totalNotes: Int? = null,
    @SerialName("total_edges") val totalEdges: Int? = null,
    @SerialName("isolated_count") val isolatedCount: Int? = null,
    val unresolved: Int? = null,
    val truncated: Boolean? = null,
    val categories: List<String> = emptyList(),
)

@Serializable
data class MemoryGraphNode(
    val id: String,
    val title: String? = null,
    val category: String? = null,
    val tier: String? = null,
    val path: String? = null,
    val tags: List<String> = emptyList(),
    val importance: Double? = null,
    val degree: Int? = null,
    val resolved: Boolean? = null,
)

@Serializable
data class MemoryGraphEdge(
    val source: String,
    val target: String,
    val weight: Int? = null,
)

@Serializable
data class MemoryTraceNode(
    val id: String,
    val ref: String? = null,
    val category: String? = null,
    val tier: String? = null,
    val score: Double? = null,
    @SerialName("direct_score") val directScore: Double? = null,
    @SerialName("graph_score") val graphScore: Double? = null,
    @SerialName("content_preview") val contentPreview: String? = null,
    val rank: Int? = null,
)

@Serializable
data class MemoryTraceHop(
    val depth: Int,
    @SerialName("from_id") val fromId: String,
    @SerialName("from_ref") val fromRef: String? = null,
    @SerialName("to_id") val toId: String,
    @SerialName("to_ref") val toRef: String? = null,
    val via: String? = null,
    val kind: String? = null,
    val weight: Double? = null,
    val boost: Double? = null,
    @SerialName("source_score") val sourceScore: Double? = null,
    @SerialName("target_score") val targetScore: Double? = null,
)

@Serializable
data class MemoryTraceFilters(
    val category: String? = null,
    val tier: String? = null,
    @SerialName("include_inactive") val includeInactive: Boolean? = null,
    @SerialName("include_expired") val includeExpired: Boolean? = null,
    @SerialName("as_of") val asOf: String? = null,
)

@Serializable
data class MemorySearchTrace(
    val query: String = "",
    val mode: String? = null,
    val source: String? = null,
    val limit: Int? = null,
    @SerialName("graph_depth") val graphDepth: Int = 1,
    val filters: MemoryTraceFilters? = null,
    val seeds: List<MemoryTraceNode> = emptyList(),
    val hops: List<MemoryTraceHop> = emptyList(),
    val results: List<MemoryTraceNode> = emptyList(),
    @SerialName("temporal_notes") val temporalNotes: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    @SerialName("duration_ms") val durationMs: Long? = null,
)

data class ReceivedMemoryTrace(val trace: MemorySearchTrace, val receivedAt: Long)

@Serializable
data class ToolTraceRecord(
    val id: String? = null,
    val name: String = "",
    val arguments: String? = null,
    val result: String? = null,
    val success: Boolean? = null,
    val error: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val annotation: String? = null,
    val status: String? = null,
    @SerialName("run_id") val runId: String? = null,
)

@Serializable
data class SessionToolTrace(
    @SerialName("session_id") val sessionId: String? = null,
    val tools: List<ToolTraceRecord> = emptyList(),
    @SerialName("total_calls") val totalCalls: Int? = null,
    val successes: Int? = null,
    val failures: Int? = null,
    @SerialName("success_rate") val successRate: Double? = null,
    val limit: Int? = null,
    val offset: Int? = null,
    val returned: Int? = null,
    @SerialName("has_more") val hasMore: Boolean = false,
)

@Serializable
data class GatewayStats(
    @SerialName("MessagesSent") val messagesSent: Long? = null,
    @SerialName("MessagesReceived") val messagesReceived: Long? = null,
    @SerialName("Errors") val errors: Long? = null,
)

@Serializable
data class GatewayStatus(
    val name: String = "",
    val running: Boolean = false,
    val stats: GatewayStats? = null,
    val platform: String? = null,
    val connected: Boolean? = null,
    val error: String? = null,
)

/** Optional credentials sent when a gateway is started from a remote client. */
@Serializable
data class GatewayStartRequest(
    val token: String? = null,
)

@Serializable
data class GatewaysResponse(
    val gateways: List<GatewayStatus> = emptyList(),
    val items: List<GatewayStatus> = emptyList(),
    val count: Int? = null,
)

@Serializable
data class GatewayErrorResponse(
    val error: String = "",
)

@Serializable
data class SkillTool(
    val name: String = "",
    @SerialName("full_name") val fullName: String? = null,
    val description: String? = null,
    @SerialName("expose_to_model") val exposeToModel: Boolean? = null,
    val registered: Boolean? = null,
    val enabled: Boolean? = null,
)

@Serializable
data class SkillSummary(
    val name: String = "",
    val description: String? = null,
    val summary: String? = null,
    val state: String? = null,
    val dir: String? = null,
    val aliases: List<String> = emptyList(),
    val tools: List<SkillTool> = emptyList(),
    @SerialName("tool_count") val toolCount: Int? = null,
    val available: Boolean? = null,
    val version: String? = null,
    val author: String? = null,
    @SerialName("loaded_at") val loadedAt: String? = null,
    val error: String? = null,
    @SerialName("unhealthy_tools") val unhealthyTools: List<String> = emptyList(),
    val managed: Boolean? = null,
)

@Serializable
data class SkillsResponse(
    val skills: List<SkillSummary> = emptyList(),
    val count: Int? = null,
    @SerialName("skills_dir") val skillsDir: String? = null,
)

/** Keep loose JsonObject fallback for unknown dashboard blobs. */
@Serializable
data class JsonBlobResponse(
    val data: JsonObject? = null,
)

@Serializable
data class TerminalTaskSummary(
    @SerialName("task_id") val taskId: String = "",
    val command: String = "",
    val workdir: String = "",
    val state: String = "",
    @SerialName("started_at") val startedAt: String = "",
    @SerialName("finished_at") val finishedAt: String? = null,
    @SerialName("exit_code") val exitCode: Int? = null,
    @SerialName("total_bytes") val totalBytes: Long = 0L,
    @SerialName("retained_start_offset") val retainedStartOffset: Long = 0L,
)

@Serializable
data class TerminalTasksResponse(
    val tasks: List<TerminalTaskSummary> = emptyList(),
    val count: Int? = null,
)

@Serializable
data class TerminalTaskOutputResponse(
    @SerialName("task_id") val taskId: String = "",
    val chunk: String = "",
    val offset: Long = 0L,
    @SerialName("next_offset") val nextOffset: Long = 0L,
    val truncated: Boolean = false,
    val state: String = "",
    @SerialName("exit_code") val exitCode: Int? = null,
    @SerialName("total_bytes") val totalBytes: Long? = null,
)

@Serializable
data class TerminalInputRequest(
    val input: String,
    val eof: Boolean = false,
)

@Serializable
data class RuntimeLogEntry(
    val seq: Long = 0L,
    val timestamp: String = "",
    val level: String = "",
    val message: String = "",
    val component: String? = null,
    val attrs: JsonObject? = null,
)

@Serializable
data class RuntimeLogsResponse(
    val entries: List<RuntimeLogEntry> = emptyList(),
    @SerialName("latest_seq") val latestSeq: Long = 0L,
    val count: Int? = null,
    val capacity: Int? = null,
)

@Serializable
data class UsageBucket(
    val key: String = "",
    val requests: Long = 0L,
    val errors: Long = 0L,
    @SerialName("prompt_tokens") val promptTokens: Long = 0L,
    @SerialName("completion_tokens") val completionTokens: Long = 0L,
    @SerialName("cached_tokens") val cachedTokens: Long = 0L,
    @SerialName("total_tokens") val totalTokens: Long = 0L,
    @SerialName("avg_latency_ms") val avgLatencyMs: Double = 0.0,
    @SerialName("avg_ttft_ms") val avgTtftMs: Double = 0.0,
    @SerialName("cost_usd") val costUsd: Double = 0.0,
)

@Serializable
data class UsageInsightsResponse(
    val window: String = "",
    @SerialName("generated_at") val generatedAt: String = "",
    val totals: UsageBucket = UsageBucket(),
    @SerialName("by_model") val byModel: List<UsageBucket> = emptyList(),
    @SerialName("by_provider") val byProvider: List<UsageBucket> = emptyList(),
    val timeline: List<UsageBucket> = emptyList(),
    @SerialName("by_session") val bySession: List<UsageBucket> = emptyList(),
)

@Serializable
data class WorkspaceEntry(
    val name: String = "",
    val path: String = "",
    @SerialName("is_dir") val isDir: Boolean = false,
    val size: Long = 0L,
    @SerialName("mod_time") val modTime: String = "",
    @SerialName("is_symlink") val isSymlink: Boolean = false,
    val locked: Boolean = false,
    @SerialName("lock_reason") val lockReason: String? = null,
)

@Serializable
data class WorkspaceFilesResponse(
    val root: String = "",
    val path: String = "",
    val entries: List<WorkspaceEntry> = emptyList(),
    val truncated: Boolean = false,
    val count: Int? = null,
)

@Serializable
data class WorkspaceFilePreviewResponse(
    val path: String = "",
    val size: Long = 0L,
    @SerialName("start_line") val startLine: Int = 0,
    @SerialName("end_line") val endLine: Int = 0,
    @SerialName("total_lines") val totalLines: Int? = null,
    val content: String = "",
    val truncated: Boolean = false,
    val binary: Boolean = false,
    val locked: Boolean = false,
    @SerialName("lock_reason") val lockReason: String? = null,
    val sha256: String? = null,
)

@Serializable
data class WorkspaceLock(
    val path: String = "",
    val reason: String? = null,
    @SerialName("locked_by") val lockedBy: String? = null,
    @SerialName("locked_at") val lockedAt: String = "",
)

@Serializable
data class WorkspaceLocksResponse(
    val locks: List<WorkspaceLock> = emptyList(),
    val count: Int? = null,
)

@Serializable
data class WorkspaceLockRequest(
    val path: String,
    val reason: String = "",
)

@Serializable
data class DeliverableEntry(
    val id: String = "",
    @SerialName("file_name") val fileName: String = "",
    @SerialName("mime_type") val mimeType: String = "",
    @SerialName("file_size") val fileSize: Long = 0L,
    @SerialName("file_path") val filePath: String = "",
    @SerialName("file_url") val fileUrl: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val sha256: String? = null,
)

@Serializable
data class DeliverablesResponse(
    val deliverables: List<DeliverableEntry> = emptyList(),
    val entries: List<DeliverableEntry> = emptyList(),
    val links: List<DeliverableLinkSummary> = emptyList(),
    val count: Int? = null,
)

@Serializable
data class DeliverableStageRequest(
    val path: String,
    val name: String = "",
)

@Serializable
data class DeliverableStageResponse(
    val deliverable: DeliverableEntry? = null,
    val ok: Boolean? = null,
)

@Serializable
data class DeliverableLinkRequest(
    val deliverable: String,
    @SerialName("ttl_seconds") val ttlSeconds: Long? = null,
)

@Serializable
data class DeliverableLinkSummary(
    val id: String = "",
    val token: String = "",
    val url: String = "",
    val deliverable: String = "",
    @SerialName("file_name") val fileName: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("ttl_seconds") val ttlSeconds: Long? = null,
    val revoked: Boolean = false,
)

@Serializable
data class DeliverableLinkResponse(
    val id: String = "",
    val link: DeliverableLinkSummary? = null,
    val token: String = "",
    val url: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class DeliverableBundleRequest(
    val deliverables: List<String>,
    @SerialName("bundle_name") val bundleName: String = "",
)

@Serializable
data class ToolDownloadEntry(
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val description: String = "",
    val version: String = "",
    @SerialName("binary_name") val binaryName: String = "",
    val installed: Boolean = false,
    val supported: Boolean = false,
    @SerialName("sha256_pinned") val sha256Pinned: Boolean = false,
    val path: String? = null,
    val url: String? = null,
    val size: Long? = null,
    @SerialName("mod_time") val modTime: String? = null,
)

@Serializable
data class ToolDownloadsResponse(
    val tools: List<ToolDownloadEntry> = emptyList(),
    @SerialName("bin_dir") val binDir: String = "",
    val count: Int? = null,
)

@Serializable
data class ToolDownloadInstallRequest(
    val name: String,
)

@Serializable
data class ToolDownloadInstallResponse(
    val tool: ToolDownloadEntry? = null,
    val ok: Boolean? = null,
)
