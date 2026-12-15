package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.api.ProviderMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryDeliveryTest {
    private val deliverable = MediaAttachment(
        type = "file",
        fileName = "pelican-bike.html",
        fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2F84e254eec0a6e3d5.html",
    )

    private fun project(messages: List<ProviderMessage>): List<ChatBubble> =
        projectHistoryBubbles(messages) { message, index ->
            message.toHistoryBubbles(index, message.attachments.map(::ChatMedia))
        }

    private fun sendCall() = ProviderMessage(
        role = "assistant",
        content = "我来做",
        toolCalls = listOf(HistoryToolCall(id = "c1", name = "file_send", arguments = "{}")),
    )

    private fun sendResult() = ProviderMessage(
        role = "tool",
        toolCallId = "c1",
        content = "sent",
        attachments = listOf(deliverable),
    )

    @Test
    fun fileSendAttachmentReachesTheAnswerBubble() {
        val bubbles = project(
            listOf(
                ProviderMessage(role = "user", content = "做个页面"),
                sendCall(),
                sendResult(),
                ProviderMessage(role = "assistant", content = "已发送 pelican-bike.html"),
            ),
        )

        val answer = bubbles.last()
        assertEquals("assistant", answer.role)
        assertEquals("已发送 pelican-bike.html", answer.content)
        assertEquals(listOf(ChatMedia(deliverable)), answer.attachments)
    }

    @Test
    fun toolCardKeepsItsOwnCopy() {
        val bubbles = project(
            listOf(
                ProviderMessage(role = "user", content = "做个页面"),
                sendCall(),
                sendResult(),
                ProviderMessage(role = "assistant", content = "已发送"),
            ),
        )

        val toolCard = bubbles.single { it.role == "tool" }
        assertEquals(listOf(ChatMedia(deliverable)), toolCard.attachments)
    }

    @Test
    fun promotionIsIdempotentWhenTheServerAlreadyAttachedIt() {
        val bubbles = project(
            listOf(
                ProviderMessage(role = "user", content = "做个页面"),
                sendCall(),
                sendResult(),
                ProviderMessage(
                    role = "assistant",
                    content = "已发送",
                    attachments = listOf(deliverable),
                ),
            ),
        )

        assertEquals(listOf(ChatMedia(deliverable)), bubbles.last().attachments)
    }

    @Test
    fun intermediateCommentaryDoesNotTakeTheDeliverable() {
        val bubbles = project(
            listOf(
                ProviderMessage(role = "user", content = "做个页面"),
                sendCall(),
                sendResult(),
                ProviderMessage(
                    role = "assistant",
                    content = "再看看别的",
                    toolCalls = listOf(HistoryToolCall(id = "c2", name = "file_read", arguments = "{}")),
                ),
                ProviderMessage(role = "tool", toolCallId = "c2", content = "ok"),
                ProviderMessage(role = "assistant", content = "做好了"),
            ),
        )

        val commentary = bubbles.filter { it.role == "assistant" }.dropLast(1)
        assertTrue("expected commentary rows before the answer", commentary.isNotEmpty())
        assertTrue(
            "commentary must not own the deliverable",
            commentary.all { it.attachments.isEmpty() },
        )
        assertEquals(listOf(ChatMedia(deliverable)), bubbles.last().attachments)
    }

    @Test
    fun aNewUserTurnDoesNotInheritThePreviousDeliverable() {
        val bubbles = project(
            listOf(
                ProviderMessage(role = "user", content = "做个页面"),
                sendCall(),
                sendResult(),
                ProviderMessage(role = "user", content = "顺便问个事"),
                ProviderMessage(role = "assistant", content = "你问"),
            ),
        )

        assertTrue("crossing a user turn must clear the pending deliverable", bubbles.last().attachments.isEmpty())
    }
}
