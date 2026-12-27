package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.openui.htmlSource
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
        assertEquals(rows.first().terminalMonitor(), card)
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

    @Test fun failedCapabilityDoesNotBecomeSuccessfulOrSpawnAMonitor() {
        val text = "Tool not loaded in this request. Use capability_find and the appropriate loader first."
        assertEquals(false, history(text).single().toolSuccess)
        assertEquals(false, history("Error: $text").single().toolSuccess)
        assertEquals(true, history("quoted message: $text").single().toolSuccess)
    }
}
