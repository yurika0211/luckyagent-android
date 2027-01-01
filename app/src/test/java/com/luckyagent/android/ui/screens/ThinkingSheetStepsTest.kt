package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.projectHistoryBubbles
import com.luckyagent.android.ui.toHistoryBubbles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinkingSheetStepsTest {
    private val base = "https://agent.example"
    private val file = MediaAttachment(
        type = "file",
        fileName = "report.html",
        fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2F0123456789abcdef.html",
    )

    private fun history(serverPromoted: Boolean): List<ChatBubble> {
        val messages = listOf(
            ProviderMessage(role = "user", content = "report"),
            ProviderMessage(role = "assistant", toolCalls = listOf(HistoryToolCall("c", "file_send", "{}"))),
            ProviderMessage(
                role = "tool", name = "file_send", toolCallId = "c", status = "ok",
                content = """{"file_name":"report.html"}""", attachments = listOf(file),
            ),
            ProviderMessage(role = "assistant", content = "done", attachments = if (serverPromoted) listOf(file) else emptyList()),
        )
        return projectHistoryBubbles(messages) { message, index ->
            message.toHistoryBubbles(index, message.attachments.map(::ChatMedia))
        }
    }

    @Test fun reopenedHistoryShowsOnlyOneCardAfterExpandingTool() {
        for (promoted in listOf(true, false)) {
            val rows = history(promoted)
            val timeline = buildTimeline(rows)
            val selected = timeline.filterIsInstance<ChatTimelineItem.Process>().single().steps
            val expanded = thinkingSheetSteps(timeline, selected, base).single()
            assertEquals(listOf(ChatMedia(file)), rows.last().attachments)
            assertTrue(expanded.attachments.isEmpty())
            assertNull(expanded.toolOutput)
            assertEquals(listOf(ChatMedia(file)), selected.single().attachments)
        }
    }

    @Test fun liveRefreshCannotRestoreTheRemovedCardAndStillShowsNewSteps() {
        val rows = history(true)
        val tool = rows.single { it.toolName == "file_send" }
        val selected = listOf(tool.copy(attachments = emptyList()))
        val extra = tool.copy(id = "new", toolName = "other")
        val timeline = buildTimeline(listOf(tool, extra, rows.last()))
        val expanded = thinkingSheetSteps(timeline, selected, base)
        assertEquals(listOf(tool.id, "new"), expanded.map { it.id })
        assertTrue(expanded.first().attachments.isEmpty())
        assertEquals(extra, expanded.last())
    }

    @Test fun unrelatedOrUnfinishedAnswersDoNotHideTheOnlyCopy() {
        val rows = history(true)
        val tool = rows.single { it.toolName == "file_send" }
        val answer = rows.last()
        val other = ChatMedia(file.copy(fileUrl = file.fileUrl!!.replace(".html", ".pdf")))
        for (tail in listOf(
            emptyList(),
            listOf(rows.first(), answer),
            listOf(answer.copy(attachments = listOf(other))),
            listOf(answer.copy(interrupted = true)),
            listOf(answer.copy(streaming = true)),
        )) {
            val expanded = thinkingSheetSteps(buildTimeline(listOf(tool) + tail), listOf(tool), base)
            assertEquals(tool, expanded.first())
        }
    }

    @Test fun onlyExactUrlMatchesDisappearAndTheFailedToolKeepsItsDetails() {
        val rows = history(true)
        val remote = ChatMedia(file.copy(fileUrl = "https://cdn.example/a/report.html"))
        val other = ChatMedia(file.copy(fileUrl = "https://cdn.example/b/report.html"))
        val tool = rows.single { it.toolName == "file_send" }.copy(attachments = listOf(remote, other))
        val answer = rows.last().copy(attachments = listOf(remote))
        fun expand(step: ChatBubble) =
            thinkingSheetSteps(buildTimeline(listOf(step, answer)), listOf(step), base).single()
        assertEquals(listOf(other), expand(tool).attachments)
        assertEquals(tool.copy(toolSuccess = false), expand(tool.copy(toolSuccess = false)))
    }
}
