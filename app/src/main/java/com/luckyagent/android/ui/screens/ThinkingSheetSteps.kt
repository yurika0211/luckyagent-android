package com.luckyagent.android.ui.screens

import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.presentedFileKey
import com.luckyagent.android.ui.withoutPresentedFiles

/** Resolve the latest steps before deduplicating. Opening the sheet can race a live update. */
internal fun thinkingSheetSteps(
    timeline: List<ChatTimelineItem>,
    selected: List<ChatBubble>,
    apiBase: String,
): List<ChatBubble> {
    val firstId = selected.firstOrNull()?.id ?: return selected
    var index = timeline.indexOfFirst { it is ChatTimelineItem.Process && it.steps.firstOrNull()?.id == firstId }
    if (index < 0) {
        // A page can start with just the tool result. Prepending its call changes the
        // bubble ID and may add reasoning before it. The result ordinal stays stable.
        val file = selected.firstOrNull {
            it.role == "tool" && it.toolName == "file_send" && it.historyIndex >= 0 && !it.stepId.isNullOrBlank()
        } ?: return selected
        index = timeline.indices.singleOrNull { pos ->
            val fold = timeline[pos] as? ChatTimelineItem.Process ?: return@singleOrNull false
            fold.steps.any {
                it.role == file.role && it.toolName == file.toolName &&
                    it.historyIndex == file.historyIndex && it.stepId == file.stepId
            }
        } ?: return selected
    }
    val steps = (timeline[index] as ChatTimelineItem.Process).steps
    // Only the adjacent answer owns this fold. A later turn can reuse the same file.
    val answer = (timeline.getOrNull(index + 1) as? ChatTimelineItem.Message)?.bubble ?: return steps
    if (answer.role != "assistant" || answer.streaming || answer.interrupted || answer.attachments.isEmpty()) return steps
    val presented = answer.attachments.mapNotNullTo(mutableSetOf()) { it.presentedFileKey(apiBase) }
    return steps.map { it.withoutPresentedFiles(apiBase, presented) }
}
