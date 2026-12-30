package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcherTest.RecordingHostBackend
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TerminalMonitorTest {
    private val id = "shell-12345678-1234-1234-1234-123456789abc"
    private fun history(output: String, status: String = "ok", background: Boolean = true) =
        projectHistoryBubbles(listOf(
            ProviderMessage(role = "assistant", toolCalls = listOf(
                HistoryToolCall(id = "1", name = "terminal", arguments = """{"background":$background}"""),
            )),
            ProviderMessage(role = "tool", name = "terminal", toolCallId = "1", content = output, status = status),
        ))

    @Test fun historyRestoresOnlyValidStartReceipts() {
        val receipt = "task_id=$id\nbackground terminal started"
        val rows = history(receipt)
        val card = rows.last()
        assertEquals("terminal-monitor-$id", card.id)
        assertEquals(rows.first().terminalMonitor(allowCancel = false), card)
        assertEquals("WebWidget", card.openUi!!.nodes.single().type)
        val html = card.openUi.nodes.single().htmlSource()
        assertTrue(html.contains("terminal.tasks.output"))
        assertFalse(html.contains("setInterval"))
        assertFalse(html.contains(".innerHTML"))
        assertEquals(1, history(receipt, background = false).size)
        assertEquals(1, history(receipt, status = "error").size)
        assertEquals(1, history(receipt.replace(id, "</script>")).size)
        assertEquals(1, history("task_id=shell-1\nbackground terminal started").size)
    }

    @Test fun latestRestoredMonitorIsReadOnlyEvenWhenConnected() = runBlocking {
        val rows = history("task_id=$id\nbackground terminal started")
        val restored = rows.last()
        val live = requireNotNull(rows.first().terminalMonitor())
        val host = OpenUiHostCalls()
        val backend = RecordingHostBackend()
        var confirmations = 0
        suspend fun invoke(card: ChatBubble, op: String, params: String): Result<String> {
            val state = AppUiState(socketState = SocketState.Connected, bubbles = listOf(card))
            val call = OpenUiHostCall(requireNotNull(card.openUi).nodes.single(), op, params, { _, _ ->
                confirmations++
                true
            }) {}
            return host.execute(state, card, call, { state }, { backend })
        }
        val target = """{"task_id":"$id"}"""
        assertTrue(invoke(restored, "terminal.tasks.output", target).isSuccess)
        assertTrue(invoke(restored, "terminalKill", target).isFailure)
        assertTrue(invoke(live, "terminalKill", """{"task_id":"another"}""").isFailure)
        assertTrue(invoke(live, "terminal.tasks.output", """{"task_id":"$id","session_id":"other"}""").isFailure)
        assertEquals(0, confirmations)
        assertEquals(listOf("terminal.tasks.output"), backend.calls.map { it.first })
        assertTrue(invoke(live, "terminalKill", target).isSuccess)
        assertEquals(1, confirmations)
        assertEquals(listOf("terminal.tasks.output", "terminalKill"), backend.calls.map { it.first })
    }


    @Test fun failedCapabilityDoesNotBecomeSuccessfulOrSpawnAMonitor() {
        val text = "Tool not loaded in this request. Use capability_find and the appropriate loader first."
        assertEquals(false, history(text).single().toolSuccess)
        assertEquals(false, history("Error: $text").single().toolSuccess)
        assertEquals(true, history("quoted message: $text").single().toolSuccess)
    }
}
