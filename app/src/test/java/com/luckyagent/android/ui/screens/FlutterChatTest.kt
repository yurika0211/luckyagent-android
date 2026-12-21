package com.luckyagent.android.ui.screens

import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import org.junit.Assert.*
import org.junit.Test

class FlutterChatTest {
    @Test fun acceptOnlyFreshInputButAllowIdenticalSubmissions() {
        val input = ChatInput()
        assertEquals("same", input.accept("2\nsame"))
        assertNull(input.accept("2\nsame"))
        assertNull(input.accept("1\nlate"))
        assertNull(input.accept("invalid"))
        assertEquals("same", input.accept("3\nsame"))
        assertEquals("a\nb", input.accept("4\na\nb"))
        assertEquals("", input.accept("5\n"))
    }

    @Test fun changingSessionConnectionOrScreenInvalidatesInput() {
        val start = AppUiState(destination = AppDestination.Chat)
        assertTrue(start.copy(isResponding = true).matchesChat(start))
        assertFalse(start.copy(taskConnection = 1).matchesChat(start))
        assertFalse(start.copy(settings = start.settings.copy(sessionId = "other")).matchesChat(start))
        assertFalse(start.copy(settings = start.settings.copy(apiKey = "other")).matchesChat(start))
        assertFalse(start.copy(destination = AppDestination.Tasks).matchesChat(start))
    }
}
