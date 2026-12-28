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
    val index = timeline.indexOfFirst { it is ChatTimelineItem.Process && it.steps.firstOrNull()?.id == firstId }
    if (index < 0) return selected
    val steps = (timeline[index] as ChatTimelineItem.Process).steps
    // Only the adjacent answer owns this fold. A later turn can reuse the same file.
    val answer = (timeline.getOrNull(index + 1) as? ChatTimelineItem.Message)?.bubble ?: return steps
    if (answer.role != "assistant" || answer.streaming || answer.interrupted || answer.attachments.isEmpty()) return steps
    val presented = answer.attachments.mapNotNullTo(mutableSetOf()) { it.presentedFileKey(apiBase) }
    return steps.map { it.withoutPresentedFiles(apiBase, presented) }
}
