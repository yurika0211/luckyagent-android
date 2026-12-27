package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.AttachmentDownloadUi
import com.luckyagent.android.ui.AttachmentNotice
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.SessionRecapPreview
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class ChatParityTest {
    private val base = AppUiState()

    @Test fun recapRequiresCurrentSessionAndEndpointAndFollowsResponding() {
        val recap = SessionRecapPreview(base.settings.sessionId, base.settings.apiBase, "今天")
        val state = base.copy(sessionRecap = recap, settings = base.settings.copy(recapOpacity = 34))
        val header = state.flutterRecap(true, 0)
        assertEquals("回顾", header["label"])
        assertEquals(34, header["opacity"])
        assertFalse(header.containsKey("body"))
        assertEquals("今天", state.flutterRecap(false, 0)["body"])
        assertTrue(state.copy(isResponding = true).flutterRecap(false, 0).isEmpty())
        listOf(recap.copy(endpoint = "elsewhere"), recap.copy(sessionId = "other"), recap.copy(text = " ")).forEach {
            assertTrue(state.copy(sessionRecap = it).flutterRecap(false, 0).isEmpty())
        }
    }

    @Test fun longRecapPagesAndLocalizedLabelsUseUncutSource() {
        val text = "a".repeat(12287) + "🙂こんにちは"
        val state = base.copy(sessionRecap = SessionRecapPreview(base.settings.sessionId, base.settings.apiBase, text))
        assertEquals("振り返り", state.flutterRecap(true, 0)["label"])
        assertEquals(text, (state.flutterRecap(false, 0)["body"] as String) + state.flutterRecap(false, 1)["body"])
    }

    private fun rows(state: AppUiState) =
        (chatHistorySnapshot(state)["rows"] as List<*>).filterIsInstance<Map<*, *>>()

    @Test fun onlyOwningProcessShowsLiveSummaryAndReasoning() {
        val input = ChatBubble("q", "user", "question")
        val step = ChatBubble("r", "reasoning", "正在读文档", reasoningHasContent = true)
        val state = base.copy(bubbles = listOf(input, step), isResponding = true, liveSummary = "正在检查")
        val live = rows(state).last()
        assertEquals("正在检查", live["body"])
        assertEquals("正在读文档", live["round"])
        val history = rows(state.copy(bubbles = listOf(input, step, ChatBubble("a", "assistant", "done"))))
        assertEquals("思考了 1 步", history[1]["body"])
        assertFalse(history[1].containsKey("round"))
    }

    @Test fun composerHonorsPriorityAndProjectsProgressWithoutUris() {
        val state = base.copy(commandExecuting = true, attachmentDownload = AttachmentDownloadUi(
            phase = AttachmentDownloadPhase.Running, bytesCopied = 3, bytesTotal = 10,
        ))
        val status = state.flutterComposerStatus()
        assertEquals("Executing", status["activity"])
        assertEquals(30, (status["download"] as Map<*, *>)["percent"])
        assertEquals("Generating", state.copy(isResponding = true).flutterComposerStatus()["activity"])
        val done = base.copy(attachmentNotice = AttachmentNotice("完成", isComplete = true, openUri = "privateUri"))
        assertEquals("完成", done.flutterComposerStatus()["notice"])
        assertFalse(done.flutterComposerStatus().toString().contains("privateUri"))
    }

    @Test fun historyMapsFailureRetryAndRealOpacity() {
        val state = base.copy(settings = base.settings.copy(bubbleOpacity = 25), bubbles = listOf(
            ChatBubble("q", "user", "question", outboundId = "queued", outboundStatus = OutboundQueueStatus.Failed),
            ChatBubble("a", "assistant", "answer", interrupted = true),
            ChatBubble("b", "assistant", "next"),
        ))
        assertEquals(25, chatHistorySnapshot(state)["bubbleOpacity"])
        assertEquals("queued", rows(state)[0]["failedId"])
        assertEquals(true, rows(state)[1]["retry"])
        assertEquals(false, rows(state)[1]["actions"])
        assertEquals(true, rows(state)[2]["actions"])
    }

    @Test fun inlineChoiceCannotCrossRowsTreesOrTurnBoundaries() {
        val node = OpenUiNode("choices", "Actions", props = Json.parseToJsonElement(
            """{"items":[{"id":"one","label":"第一项"}]}""",
        ).jsonObject)
        val tree = OpenUiDelta("tree", "waiting_input", listOf(node))
        val message = ChatBubble("answer", "assistant", "choose", openUi = tree)
        val state = base.copy(socketState = SocketState.Connected, bubbles = listOf(message))
        val history = chatHistorySnapshot(state)
        val guard = ((history["rows"] as List<*>).single() as Map<*, *>)["guard"] as String
        fun choice(now: AppUiState, ticket: String = guard) =
            now.validInlineNode(history, state, message.id, ticket, 0, "inlineChoice")
        assertEquals(node, choice(state))
        assertNull(choice(state, "old frame"))
        assertNull(choice(state.copy(socketState = base.socketState)))
        assertNull(choice(state.copy(openUiInFlightTreeIds = setOf("tree"))))
        assertNull(choice(state.copy(bubbles = listOf(message.copy(streaming = true)))))
        assertNull(choice(state.copy(bubbles = listOf(message.copy(openUi = tree.copy(treeId = "new"))))))
        assertNull(choice(state.copy(bubbles = listOf(message, ChatBubble("next", "user", "other")))))
    }
}
