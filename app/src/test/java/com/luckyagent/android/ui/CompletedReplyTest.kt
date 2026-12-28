package com.luckyagent.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedReplyTest {
    private val turn = CompletedReply("s", "b", "local-answer", 2)
    private val user = ChatBubble("b", "user", "same", outboundId = "b")
    private val answer = ChatBubble("local-answer", "assistant", "fresh")
    private val visible = listOf(user, answer)
    private val earlier = listOf(
        user.copy(id = "a", outboundId = "a", serverOrdinal = 0),
        answer.copy(id = "old", content = "old", serverOrdinal = 1),
    )

    @Test fun emptyOrStaleSnapshotCannotEraseTheTerminalReply() {
        assertEquals(visible, turn.missingRows("s", visible, emptyList()))
        assertEquals(visible, turn.missingRows("s", visible, earlier))
        val other = earlier + user.copy(id = "c", outboundId = "c", serverOrdinal = 2) +
            answer.copy(id = "unrelated", serverOrdinal = 3)
        assertEquals(visible, turn.missingRows("s", visible, other))
    }

    @Test fun userOnlyAndIntermediatePagesKeepOnlyTheUnconfirmedAnswer() {
        for (row in listOf(user, user.copy(id = "h-2", outboundId = null))) {
            val stored = earlier + row.copy(serverOrdinal = 2)
            val final = answer.copy(id = "h-3", serverOrdinal = 3)
            assertEquals(listOf(answer), turn.missingRows("s", visible, stored))
            assertEquals(listOf(answer), turn.missingRows("s", visible, stored + final.copy(isIntermediate = true)))
            assertTrue(turn.missingRows("s", visible, stored + final).isEmpty())
        }
    }

    @Test fun aDifferentSessionOrDismissedAnswerNeverResurrectsContent() {
        assertTrue(turn.missingRows("other", visible, emptyList()).isEmpty())
        assertTrue(turn.missingRows("s", listOf(user), emptyList()).isEmpty())
        assertEquals(listOf(answer), turn.missingRows("s", listOf(answer), earlier))
    }
}
