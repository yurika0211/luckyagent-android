package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.ChatBubble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryTest {
    @Test fun repeatedTextStaysDistinctAndStreamUsesStableKey() {
        val first = ChatBubble("a", "user", "same")
        val live = ChatBubble("reply", "assistant", "partial", streaming = true)
        val state = AppUiState(bubbles = listOf(first, first.copy(id = "b"), live))
        val rows = chatHistorySnapshot(state)["rows"] as List<*>
        assertEquals(3, rows.size)
        assertEquals(3, rows.map { (it as Map<*, *>)["key"] }.distinct().size)
        val changed = chatHistorySnapshot(state.copy(
            bubbles = state.bubbles.dropLast(1) + live.copy(content = "partial answer"),
        ))["rows"] as List<*>
        assertEquals((rows.last() as Map<*, *>)["key"], (changed.last() as Map<*, *>)["key"])
    }

    @Test fun capKeepsLatestAndDoesNotExportPrivateProcessData() {
        val state = AppUiState(bubbles = List(180) { ChatBubble("m$it", "user", "previous") } +
            ChatBubble("process", "reasoning", "private") + ChatBubble("last", "assistant", "a".repeat(32000)))
        val data = chatHistorySnapshot(state)
        val rows = data["rows"] as List<*>
        assertTrue(rows.size <= 160)
        assertEquals(true, data["clipped"])
        assertFalse(rows.toString().contains("private"))
        val last = rows.last() as Map<*, *>
        assertEquals("last", last["id"])
        assertEquals(true, last["native"])
    }

    @Test fun loadedAndPlaceholderCardsHaveDifferentActions() {
        val task = TaskSummary(
            id = "task", description = "work", source = "agent", mode = "single", status = "running",
            progress = .42, executionSessionId = "private-session",
        )
        val state = AppUiState(
            settings = ClientSettings(sessionId = "current", showSessionCard = true),
            focusedWorkCardId = task.id,
        )
        val loading = chatHistorySnapshot(state)["work"] as Map<*, *>
        assertEquals(false, loading["cancel"])
        val active = chatHistorySnapshot(state.copy(tasks = listOf(task)))["work"] as Map<*, *>
        assertEquals(true, active["cancel"])
        assertEquals(.42, active["progress"])
        assertFalse(active.toString().contains("private-session"))
        assertEquals(4, (chatHistorySnapshot(state)["panel"] as List<*>).size)
    }
}
