package com.luckyagent.android.ui.screens

import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.util.DateSeparatorRow
import com.luckyagent.android.ui.util.MessageRow
import com.luckyagent.android.ui.util.ScrollAnchor
import com.luckyagent.android.ui.util.UnreadSeparatorRow
import org.junit.Assert.*
import org.junit.Test

class ConversationNavigationTest {
    @Test fun closingDoesNotLosePositionAndNeverEntersWorker() {
        val tabs = ConversationTabs()
        listOf("main", "side", "worker", "latest", "side").forEach(tabs::visit)
        val position = ScrollAnchor(messageId = "first", index = 5, offset = 26, followLatest = false)
        tabs.save("latest", position)
        assertEquals("latest", tabs.close("main", "main", "latest"))
        assertEquals("side", tabs.close("latest", "main", "latest", setOf("worker")))
        assertEquals(listOf("main", "side", "worker"), tabs.visible("main", "side"))
        tabs.visit("latest")
        assertEquals(position, tabs.anchor("latest"))
        assertEquals(1, tabs.visible("main", "latest").count { it == "latest" })
    }

    @Test fun tabsNeverCrossEndpointsOrModes() {
        val owner = TabOwner()
        val original = owner.forConnection(1, "gateway")
        original.visit("side")
        assertSame(original, owner.forConnection(1, "gateway"))
        assertTrue(owner.forConnection(2, "gateway").visible(null, "").isEmpty())
        owner.forConnection(2, "gateway").visit("other")
        assertTrue(owner.forConnection(2, "standalone").visible(null, "").isEmpty())
    }

    private fun user(key: String, ordinal: Int) = ChatTimelineItem.Message(
        ChatBubble(key, "user", "same text", serverOrdinal = ordinal), key
    )

    @Test fun partialRoundsAndRepeatedBoundaryUsePaintedRowPositions() {
        val leading = ChatTimelineItem.Message(ChatBubble("tail", "assistant", "prior answer"), "tail")
        val actions = ChatTimelineItem.Process(listOf(ChatBubble("x", "tool", "result")), "actions")
        val page = listOf(leading, user("a", 40), actions, user("a-copy", 40), user("b", 43))
        val rows = listOf(DateSeparatorRow("d","today"), MessageRow("tail"),
            UnreadSeparatorRow("u", 3, "a"), MessageRow("a"), MessageRow("actions"),
            MessageRow("a-copy"), MessageRow("b"))
        val turns = loadedTurns(page, rows)
        assertEquals(listOf(TurnAnchor("server:40", "a", 3), TurnAnchor("server:43", "b", 6)), turns)
        assertEquals(0, turns.turnAt(5))
        assertEquals(1, turns.turnAt(6))
        assertEquals(1, turns.turnAt(7))
        assertTrue(loadedTurns(listOf(leading, actions), rows).isEmpty())
    }

    @Test fun streamingAndPaginationRetainSelectionByIdentity() {
        val pending = ChatTimelineItem.Message(ChatBubble("pending", "user", "same text", outboundId = "n"), "pending")
        val tail = ChatTimelineItem.Message(ChatBubble("t", "assistant", "a", streaming = true), "t")
        val initial = listOf(user("a", 11), pending, tail)
        val old = loadedTurns(initial, initial.map { MessageRow(it.key) })
        val next = listOf(user("older", 2), initial.first(), pending, tail.copy(bubble = tail.bubble.copy(content = "abc")))
        val now = loadedTurns(next, next.map { MessageRow(it.key) })
        assertEquals(old.map { it.id }, now.drop(1).map { it.id })
        assertEquals(2, now.single { it.id == "outbox:n" }.row)
    }
}
