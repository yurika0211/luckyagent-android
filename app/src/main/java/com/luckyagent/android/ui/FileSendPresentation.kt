package com.luckyagent.android.ui

import com.luckyagent.android.data.openui.canSendSandboxAction
import com.luckyagent.android.data.openui.htmlInitialState
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.ui.components.deliverableIdentifier
import com.luckyagent.android.ui.components.shouldHideRawFileSendToolOutput
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val stagedId = Regex("[0-9a-f]{16}")

internal fun ChatBubble.isFileSendWidget() =
    openUi?.treeId?.startsWith("file-send-") == true &&
        openUi.nodes.singleOrNull()?.id == "file-send-card"

internal fun ChatBubble.boundDeliveryId(apiBase: String): String? {
    if (role != "assistant" || streaming || interrupted || !isFileSendWidget()) return null
    val tree = openUi ?: return null
    val node = tree.nodes.single()
    if (tree.state != "complete" || node.type != "WebWidget" ||
        !node.canSendSandboxAction() || node.htmlSource().isBlank()) return null
    val state = node.htmlInitialState() as? JsonObject ?: return null
    // Older server cards send URL and filename parameters and can fall back to a model action.
    if ("file_url" in state) return null
    val id = (state["deliverable_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    if (!stagedId.matches(id) || tree.treeId != "file-send-" + id) return null
    return id.takeIf {
        attachments.any { media -> deliverableIdentifier(media, apiBase)?.substringBeforeLast('.') == id }
    }
}

// Only change display rows. Keep original attachments for history, export and host checks.
internal fun ChatBubble.fileSendPresentation(apiBase: String, interactive: Boolean): ChatBubble {
    if (!isFileSendWidget()) return this
    val id = boundDeliveryId(apiBase)
    if (!interactive || id == null) return copy(openUi = null)
    return copy(attachments = attachments.filterNot {
        deliverableIdentifier(it, apiBase)?.substringBeforeLast('.') == id
    })
}

internal fun ChatBubble.permitsDeliveryCall(apiBase: String, op: String, params: JsonObject): Boolean {
    val id = boundDeliveryId(apiBase) ?: return false
    return (op == "downloadDeliverable" || op == "createDeliverableLink") &&
        params.size == 1 && params["deliverable_id"] == JsonPrimitive(id)
}

// Match a complete local stored name or an exact URL. A display name alone is not unique.
internal fun ChatMedia.presentedFileKey(apiBase: String): String? {
    if (localUri != null) return null
    return deliverableIdentifier(this, apiBase)?.let { "local:$it" }
        ?: descriptor.fileUrl?.takeIf { it.isNotBlank() }?.let { "url:$it" }
}

internal fun ChatBubble.withoutPresentedFiles(apiBase: String, presented: Set<String>): ChatBubble {
    if (presented.isEmpty() || role != "tool" || toolName != "file_send" || toolSuccess == false || toolAttempt?.queued == true) return this
    val remaining = attachments.filterNot { it.presentedFileKey(apiBase) in presented }
    if (remaining.size == attachments.size) return this
    val hideRaw = shouldHideRawFileSendToolOutput(toolName, toolSuccess, toolOutput, attachments)
    return copy(attachments = remaining, toolOutput = if (hideRaw) null else toolOutput)
}
