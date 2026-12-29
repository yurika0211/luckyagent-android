package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.openUiTreeFromToolArguments

/**
 * Project each message once and join tool results through their most recent
 * call/result index. Searching all prior bubbles for every tool result becomes
 * quadratic for long histories or results whose call is outside the page.
 */
internal fun projectHistoryBubbles(
    messages: List<ProviderMessage>,
    startIndex: Int = 0,
    project: (ProviderMessage, Int) -> List<ChatBubble> = { message, index -> message.toHistoryBubbles(index) },
): List<ChatBubble> {
    val bubbles = mutableListOf<ChatBubble>()
    val toolIndices = HashMap<Pair<String?, String>, Int>()
    // A stored `present_ui` call belongs to the answer that follows it, which is
    // usually the next assistant row rather than the row holding the call.
    var pendingOpenUi: OpenUiDelta? = null
    messages.forEachIndexed { index, message ->
        if (message.role == "user") {
            pendingOpenUi = null
            toolIndices.clear()
        }
        message.toolCalls.forEach { call ->
            if (call.name == "present_ui") {
                openUiTreeFromToolArguments(call.arguments)?.let { pendingOpenUi = it }
            }
        }
        project(message, startIndex + index).forEach { raw ->
            var bubble = raw
            val tree = pendingOpenUi
            if (tree != null && bubble.openUi == null && bubble.role.equals("assistant", true) &&
                !bubble.isIntermediate && bubble.content.isNotBlank()
            ) {
                bubble = bubble.copy(openUi = tree)
                pendingOpenUi = null
            }
            val callIndex = if (message.role == "tool" && bubble.role == "tool" && !message.toolCallId.isNullOrBlank()) {
                val key = message.runId to message.toolCallId
                // Some old assistant rows have no run ID. Bind such a call only once.
                val legacy = null to message.toolCallId
                val candidate = toolIndices[key] ?: toolIndices[legacy]?.takeIf { bubbles[it].toolAttempt == null }
                candidate?.takeIf { bubbles[it].toolAttempt?.queued != true || bubble.toolAttempt?.queued == true }
            } else null
            if (callIndex != null) {
                val call = bubbles[callIndex]
                val callId = requireNotNull(message.toolCallId)
                if (message.runId != null && call.toolAttempt == null) toolIndices.remove(null to callId)
                toolIndices[message.runId to callId] = callIndex
                bubbles[callIndex] = call.copy(
                    content = bubble.content,
                    searchText = bubble.searchText,
                    toolOutput = bubble.toolOutput,
                    toolSuccess = bubble.toolSuccess,
                    toolAttempt = bubble.toolAttempt,
                    attachments = if (bubble.attachments.isNotEmpty()) bubble.attachments else call.attachments,
                    // A call lives on the assistant row; its result owns these
                    // fields, including the ordinal used to expand a preview.
                    contentTruncated = bubble.contentTruncated,
                    historyIndex = bubble.historyIndex,
                )
            } else {
                bubbles += bubble
                if (bubble.role == "tool" && !bubble.stepId.isNullOrBlank()) {
                    toolIndices[message.runId to bubble.stepId] = bubbles.lastIndex
                }
            }
        }
    }
    bubbles.annotateQueuedTools()
    promoteToolMediaToAnswer(bubbles)
    val monitors = mutableSetOf<String>()
    return buildList {
        for (row in bubbles) {
            add(row)
            row.terminalMonitor(allowCancel = false)?.let { if (monitors.add(it.id)) add(it) }
        }
    }
}

/**
 * A tool that produced the thing the user asked for (`file_send`, the image and
 * audio generators) leaves its attachment on the tool row. A live turn also puts
 * it on the answer bubble, but older runtimes never persisted it on the assistant
 * row, so a reloaded session showed a delivered file only inside the collapsed
 * tool card. Mirror the live turn: copy those attachments onto the answer that
 * closes the turn and keep the tool card's own copy. Merging is idempotent, so a
 * server that already promotes them costs nothing here.
 */
private fun promoteToolMediaToAnswer(bubbles: MutableList<ChatBubble>) {
    var pending: List<ChatMedia> = emptyList()
    bubbles.forEachIndexed { index, bubble ->
        when (bubble.role.lowercase()) {
            "user" -> pending = emptyList()
            "tool" -> if (bubble.toolAttempt?.queued != true && bubble.attachments.isNotEmpty()) {
                pending = mergeMedia(pending, bubble.attachments)
            }
            // `isIntermediate` marks a row that still calls tools: the deliverable
            // belongs to the answer that ends the turn, not to that commentary.
            "assistant" -> {
                if (pending.isEmpty() || bubble.isIntermediate) return@forEachIndexed
                val merged = mergeMedia(bubble.attachments, pending)
                if (merged.size != bubble.attachments.size) {
                    bubbles[index] = bubble.copy(attachments = merged)
                }
                pending = emptyList()
            }
        }
    }
}

private fun mergeMedia(base: List<ChatMedia>, extra: List<ChatMedia>): List<ChatMedia> {
    val merged = base.toMutableList()
    val seen = base.mapTo(mutableSetOf(), ::historyMediaKey)
    extra.forEach { media ->
        if (seen.add(historyMediaKey(media))) merged += media
    }
    return merged
}

private fun historyMediaKey(media: ChatMedia): String {
    val descriptor = media.descriptor
    return listOf(descriptor.fileUrl, descriptor.filePath, descriptor.fileId, descriptor.fileName)
        .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
        .map(::canonicalMediaKey)
        .firstOrNull()
        .orEmpty()
}

/**
 * The user message that produced [assistantId]. Later user turns in the same
 * thread are not this reply. Null when this bubble is missing or no user
 * message precedes it, so retry must stay hidden.
 */
internal fun retrySourceForAssistant(bubbles: List<ChatBubble>, assistantId: String): ChatBubble? {
    if (assistantId.isBlank()) return null
    val index = bubbles.indexOfLast { it.id == assistantId }
    if (index < 0) return null
    return bubbles.asSequence()
        .take(index)
        .lastOrNull { bubble ->
            bubble.role.equals("user", ignoreCase = true) && bubble.content.isNotBlank()
        }
}

/**
 * Shared history projection, kept pure so tool-round commentary and final answers can be regression tested.
 * Every bubble carries [idx], the session-wide oldest-first index of the server
 * message it came from. That index is the identity a live turn is reconciled
 * against; a page offset moves when the window moves, this does not.
 */
internal fun ProviderMessage.toHistoryBubbles(
    idx: Int,
    messageAttachments: List<ChatMedia> = emptyList(),
    compactLabel: String? = null,
): List<ChatBubble> {
    val role = role ?: "assistant"
    val raw = content.orEmpty()
    val base = if (role == "tool") raw else capUiText(raw, MAX_UI_MESSAGE_CHARS)
    val bubbleBase = clientMessageId?.trim()?.takeIf { it.isNotEmpty() } ?: "h-$idx"
    val result = mutableListOf<ChatBubble>()
    reasoningContent?.takeIf { it.isNotBlank() }?.let { reasoning ->
        result += ChatBubble(
            id = "$bubbleBase-reasoning",
            role = "reasoning",
            content = reasoning,
            reasoningHasContent = true,
            serverOrdinal = idx,
        )
    }
    toolCalls.forEachIndexed { toolIndex, tool ->
        // `present_ui` carries a catalog tree, not work: keep it out of the
        // process fold and hang the closed tree under the final answer instead.
        if (tool.name == "present_ui") {
            return@forEachIndexed
        }
        result += ChatBubble(
            id = "$bubbleBase-tool-$toolIndex",
            role = "tool",
            content = buildToolContent(
                name = tool.name ?: "tool",
                args = tool.arguments.orEmpty(),
                output = null,
                done = true,
                success = null,
            ),
            toolName = tool.name,
            toolArgs = tool.arguments?.takeIf { it.isNotEmpty() },
            toolDone = true,
            stepId = tool.id,
            toolAttempt = runId?.let { ToolAttempt(it, tool.name, tool.id, null, null) },
            attachments = messageAttachments,
            serverOrdinal = idx,
        )
    }
    if (role == "tool") {
        // The acknowledgement text of a rendered tree is not a step the user reads.
        if (name == "present_ui") return result
        val attempt = historyAttempt(raw)
        result += ChatBubble(
            id = "$bubbleBase-tool-result",
            role = "tool",
            content = base,
            toolName = name ?: "tool",
            toolOutput = base.takeIf { it.isNotBlank() },
            toolSuccess = attempt.success,
            toolAttempt = attempt.takeIf { status != null || runId != null },
            toolDone = true,
            stepId = toolCallId,
            attachments = messageAttachments,
            contentTruncated = contentTruncated,
            historyIndex = idx,
            serverOrdinal = idx,
        )
    } else if (role == "system" && compactLabel != null) {
        result += ChatBubble(
            id = "$bubbleBase-compact",
            role = "compact",
            content = compactLabel,
            searchText = raw.takeIf { it != compactLabel },
            createdAt = createdAt,
            serverOrdinal = idx,
        )
    } else if (base.isNotBlank() || (result.isEmpty() && toolCalls.isEmpty())) {
        result += ChatBubble(
            id = if (role.equals("user", ignoreCase = true)) bubbleBase else "$bubbleBase-${role.hashCode()}",
            role = role,
            content = base,
            searchText = raw.takeIf { it != base },
            createdAt = createdAt,
            usage = usage,
            attachments = messageAttachments,
            isIntermediate = role == "assistant" && toolCalls.isNotEmpty(),
            contentTruncated = contentTruncated,
            historyIndex = idx,
            outboundId = clientMessageId,
            serverOrdinal = idx,
        )
    }
    return result
}

internal fun buildToolContent(
    name: String,
    args: String?,
    output: String?,
    done: Boolean,
    success: Boolean?,
    preparation: String? = null,
): String {
    val status = when {
        preparation != null -> preparation
        !done -> "running"
        success == false -> "failed"
        else -> "done"
    }
    val parts = mutableListOf("$name · $status")
    if (!args.isNullOrBlank()) parts += "args: ${args.take(400)}"
    if (!output.isNullOrBlank()) parts += "out: ${output.take(600)}"
    return parts.joinToString("\n")
}
