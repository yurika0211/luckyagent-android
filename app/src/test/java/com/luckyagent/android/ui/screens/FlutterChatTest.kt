package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.PendingMedia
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

    @Test fun sendUsesExactlyTheDisplayedReadyAttachmentBatch() {
        val photo = PendingMedia("one", "content://private", "photo.jpg", "image/jpeg", MediaAttachment())
        val file = PendingMedia("two", "content://private", "report.txt", "text/plain", MediaAttachment())
        val state = AppUiState(pendingMedia = listOf(photo, file))
        val action = "sendMedia:one.0,two.0:"
        assertTrue(state.acceptsFlutterSend(action))
        assertFalse(state.acceptsFlutterSend("send:"))
        assertFalse(state.acceptsFlutterSend("sendMedia:two.0,one.0:"))
        assertFalse(state.copy(pendingMedia = listOf(photo)).acceptsFlutterSend(action))
        assertFalse(state.copy(pendingMedia = listOf(photo, file.copy(descriptor = null))).acceptsFlutterSend(action))
        assertFalse(state.copy(pendingMedia = listOf(photo, file.copy(uploadGeneration = 1))).acceptsFlutterSend(action))
        assertFalse(photo.flutterSnapshot().containsValue(photo.uri))
        assertEquals("附件未上传，请重试", photo.copy(error = "raw response data").flutterSnapshot()["error"])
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
