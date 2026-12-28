package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.cache.LatestMerge
import com.luckyagent.android.data.cache.MessagePage
import com.luckyagent.android.data.cache.prependOlderPage
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.projectHistoryBubbles
import com.luckyagent.android.ui.toHistoryBubbles
import org.junit.Assert.*
import org.junit.Test

class ThinkingSheetPagingAcceptanceTest {
    private val base = "https://agent.example"
    private val file = MediaAttachment(
        type = "file", fileName = "proof.pdf",
        fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2F0123456789abcdef.pdf",
    )
    private val messages = listOf(
        ProviderMessage(role = "user", content = "deliver"),
        ProviderMessage(
            role = "assistant", reasoningContent = "preparing",
            toolCalls = listOf(HistoryToolCall("c", "file_send", "{}")),
        ),
        ProviderMessage(
            role = "tool", name = "file_send", toolCallId = "c", status = "ok",
            content = """{"file_name":"proof.pdf"}""", attachments = listOf(file),
        ),
        ProviderMessage(role = "assistant", content = "delivered", attachments = listOf(file)),
    )

    private fun MessagePage.timeline(): List<ChatTimelineItem> =
        buildTimeline(projectHistoryBubbles(messages, startIndex) { message, index ->
            message.toHistoryBubbles(index, message.attachments.map(::ChatMedia))
        })

    private fun List<ChatTimelineItem>.fold() = filterIsInstance<ChatTimelineItem.Process>().single().steps

    @Test fun olderPageJoinsResultToCallWhileSheetIsAlreadyOpen() {
        val tail = MessagePage(messages.drop(2), 2, 4, false)
        val before = tail.timeline()
        val selected = before.fold()
        assertEquals(1, selected.single().attachments.size)
        assertTrue(thinkingSheetSteps(before, selected, base).single().attachments.isEmpty())
        val merged = prependOlderPage(tail, messages.take(2), 4, false, requestedOffset = 2)
        val after = (merged as LatestMerge.Appended).page.timeline()
        val joined = after.fold().single { it.toolName == "file_send" }
        assertNotEquals(selected.single().id, joined.id)
        assertEquals(2, joined.historyIndex)
        assertEquals(selected.single().stepId, joined.stepId)
        val sheet = thinkingSheetSteps(after, selected, base)
        val tool = sheet.single { it.toolName == "file_send" }
        assertTrue("An open sheet must not restore the duplicate file after prepend", tool.attachments.isEmpty())
        assertEquals(joined.id, tool.id)
        assertEquals(after.fold().map { it.id }, sheet.map { it.id })
        assertNull(tool.toolOutput)
        assertEquals(1, joined.attachments.size)
        assertEquals(1, (after.last() as ChatTimelineItem.Message).bubble.attachments.size)
    }

    @Test fun sameCallInOtherTurnOrDifferentCallAtSameOrdinalCannotStealSelection() {
        val selected = MessagePage(messages.drop(2), 2, 4, false).timeline().fold()
        val original = selected.single()
        val answer = ChatBubble(id = "answer", role = "assistant", content = "ok", attachments = listOf(ChatMedia(file)))
        for (other in listOf(
            original.copy(id = "other", historyIndex = 9, serverOrdinal = 9),
            original.copy(id = "other", stepId = "different"),
            original.copy(id = "other", toolName = "other_tool"),
        )) {
            assertEquals(selected, thinkingSheetSteps(buildTimeline(listOf(other, answer)), selected, base))
        }
    }

    @Test fun ambiguousFallbackMatchesInSeparateFoldsLeaveSelectionIntact() {
        val selected = MessagePage(messages.drop(2), 2, 4, false).timeline().fold()
        val first = selected.single().copy(id = "new-one")
        val answer = ChatBubble(id = "answer", role = "assistant", content = "ok", attachments = listOf(ChatMedia(file)))
        val timeline = buildTimeline(listOf(
            first, answer, ChatBubble(id = "next", role = "user", content = "next"),
            first.copy(id = "new-two"), answer.copy(id = "answer-two"),
        ))
        assertEquals(selected, thinkingSheetSteps(timeline, selected, base))
    }
}
