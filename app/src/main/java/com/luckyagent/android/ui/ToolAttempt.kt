package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.api.ToolTraceRecord
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Wire evidence only. A successful later call never changes this call's outcome. */
data class ToolAttempt(
    val runId: String?,
    val name: String?,
    val callId: String?,
    val status: String?,
    val success: Boolean?,
    val followedBySuccess: Boolean = false,
) {
    val queued get() = status == "tool_schema_queued"
    val confirmedSuccess get() = status == "ok" && success == true
    val preparationLabel: String? get() = when {
        !queued -> null
        followedBySuccess -> "本次未执行 · 后续调用成功"
        else -> "准备工具 · 本次未执行"
    }
}

internal fun toolStepKey(turn: String, run: String?, step: String?, callId: String?): String? = when {
    !callId.isNullOrBlank() -> "$turn:call:${run.orEmpty().length}:${run.orEmpty()}:$callId"
    !step.isNullOrBlank() -> "$turn:$step"
    else -> null
}

// A conflicting replay must not overwrite the original unexecuted step.
internal fun List<ChatBubble>.toolResultId(original: String, attempt: ToolAttempt): String {
    val prior = lastOrNull { it.id == original }?.toolAttempt
    return if (prior?.queued == true && !attempt.queued) "result-$original" else original
}

private val failures = setOf(
    "error", "failed", "timeout", "sandbox", "missing", "sudo", "cancelled", "canceled", "denied", "rejected",
)
private fun String?.isFailure() = this in failures

internal fun liveToolAttempt(runId: String?, data: JsonElement?): ToolAttempt {
    val fields = data as? JsonObject
    fun text(key: String) = (fields?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    val flag = fields?.get("success") as? JsonPrimitive
    return ToolAttempt(
        runId, text("name") ?: text("tool"), text("tool_call_id"), text("status"),
        flag?.takeUnless { it.isString }?.booleanOrNull,
    )
}

// Legacy servers omitted the flag, or sent a string. Preserve their display
// fallback without ever using that fallback to confirm a subsequent success.
internal fun ToolAttempt.liveSuccess(data: JsonElement?, output: String): Boolean? = when {
    queued -> null
    status.isFailure() -> false
    status == "ok" && success != null -> success
    rejectedToolOutput(output) -> false
    else -> (data as? JsonObject)?.get("success").textOrNull()?.toBooleanStrictOrNull() ?: true
}

internal fun ProviderMessage.historyAttempt(output: String): ToolAttempt {
    val succeeded = when {
        status == "tool_schema_queued" -> null
        status.isFailure() -> false
        // Preserve old capability-denial receipts without deriving a queued status from text.
        (runId.isNullOrBlank() || status.isNullOrBlank()) && rejectedToolOutput(output) -> false
        status == "ok" -> true
        else -> null
    }
    return ToolAttempt(runId, name, toolCallId, status, succeeded)
}

internal fun ToolTraceRecord.traceAttempt() = ToolAttempt(runId, name, id, status, success)

internal val ToolAttempt.traceSuccess: Boolean? get() = when {
    queued || status == "pending" -> null
    status.isFailure() -> false
    status == null -> success ?: true
    else -> success
}

/** One oldest-first session at a time, before filtering/visibility changes. */
internal class LaterToolCalls {
    private val successful = mutableMapOf<Pair<String, String>, MutableSet<String>>()

    fun reset() = successful.clear()

    fun observeInReverse(attempt: ToolAttempt): ToolAttempt {
        val (run, name, id) = attempt
        if (run.isNullOrBlank() || name.isNullOrBlank() || id.isNullOrBlank()) return attempt
        val key = run to name
        if (attempt.confirmedSuccess) successful.getOrPut(key) { mutableSetOf() }.add(id)
        if (!attempt.queued) return attempt
        val later = successful[key]
        val matched = later != null && (later.size > 1 || id !in later)
        return if (attempt.followedBySuccess == matched) attempt else attempt.copy(followedBySuccess = matched)
    }
}

internal fun MutableList<ChatBubble>.annotateQueuedTools(currentTurnOnly: Boolean = false) {
    val later = LaterToolCalls()
    for (index in indices.reversed()) {
        val bubble = this[index]
        if (bubble.role == "user") {
            if (currentTurnOnly) break
            later.reset()
        }
        val attempt = bubble.toolAttempt ?: continue
        val observed = later.observeInReverse(attempt)
        if (observed !== attempt) this[index] = bubble.copy(toolAttempt = observed)
    }
}
