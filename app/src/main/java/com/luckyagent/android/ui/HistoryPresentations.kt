package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.openUiTreeFromToolArguments
import com.luckyagent.android.data.openui.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The model's stored call can use a dispatcher even though live frames use the tool name. */
private fun HistoryToolCall.presentation(): HistoryToolCall? {
    if (name == "present_ui") return this
    if (name != "capability_execute") return null
    val envelope = runCatching { Json.parseToJsonElement(arguments.orEmpty()) as? JsonObject }.getOrNull()
        ?: return null
    if (envelope.string("id") != "tool:present_ui") return null
    // Only an object is executable. Still hide a malformed presentation from the tool fold.
    val args = (envelope["arguments"] as? JsonObject)?.takeIf { envelope.size == 2 && it["tree"] is JsonObject }
    return copy(name = "present_ui", arguments = args?.toString())
}

/**
 * A call is a proposal, never proof of display. Scope receipts to this answer
 * and consume them only after all rows have arrived, including conflicting replays.
 */
internal class HistoryPresentations {
    private class Proposal(val name: String?, val tree: OpenUiDelta?) {
        var receipt: ProviderMessage? = null
        var ambiguous = false
    }

    private val calls = mutableMapOf<Pair<String?, String>, Proposal>()
    private val seen = mutableSetOf<Pair<String?, String>>()

    private fun reset() {
        calls.clear()
        seen.clear()
    }

    fun observe(row: ProviderMessage): ProviderMessage {
        if (row.role == "user") reset()
        if (row.role == "assistant" && row.toolCalls.isNotEmpty()) {
            var changed = false
            val normalized = row.toolCalls.map { call ->
                val presentation = call.presentation()
                val id = call.id?.takeIf { it.isNotBlank() }
                if (id != null) {
                    val key = row.runId to id
                    val duplicate = !seen.add(key)
                    if (duplicate) calls[key]?.ambiguous = true
                    if (presentation != null && !calls.containsKey(key)) {
                        val tree = runCatching { openUiTreeFromToolArguments(presentation.arguments) }.getOrNull()
                        calls[key] = Proposal(call.name, tree).apply { ambiguous = duplicate }
                    }
                }
                if (presentation != null && presentation !== call) changed = true
                presentation ?: call
            }
            return if (changed) row.copy(toolCalls = normalized) else row
        }
        if (row.role != "tool") return row
        val id = row.toolCallId ?: return row
        // Older assistant rows may omit run_id. Different explicit runs never match.
        val key = row.runId to id
        val proposal = if (key in seen) calls[key] else calls[null to id]
        if (proposal == null) return row
        if (row.name != proposal.name) {
            proposal.ambiguous = true
            return row
        }
        val earlier = proposal.receipt
        if (earlier != null && earlier != row) proposal.ambiguous = true
        proposal.receipt = row
        return row.copy(name = "present_ui")
    }

    fun takeForAnswer(row: ProviderMessage): OpenUiDelta? {
        if (row.role != "assistant" || row.toolCalls.isNotEmpty()) return null
        val accepted = calls.values.lastOrNull { proposal ->
            val tree = proposal.tree ?: return@lastOrNull false
            val receipt = proposal.receipt ?: return@lastOrNull false
            if (proposal.ambiguous || tree.patch) return@lastOrNull false
            if (row.runId != null && receipt.runId != null && row.runId != receipt.runId) return@lastOrNull false
            // Older direct calls predate status. Even "ok" may mean all nodes were dropped.
            val legacy = receipt.name == "present_ui" && receipt.status == null
            val note = "OpenUI tree ${tree.treeId} accepted"
            (legacy || receipt.status == "ok") &&
                (receipt.content == note || receipt.content.orEmpty().startsWith("$note ("))
        }
        reset()
        return accepted?.tree
    }
}
