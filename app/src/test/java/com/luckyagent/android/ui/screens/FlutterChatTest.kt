package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.PendingMedia
import com.luckyagent.android.ui.util.HoldTalkPhase
import org.junit.Assert.*
import org.junit.Test

class FlutterChatTest {
    @Test fun navigateLoadedHistoryAcrossBoundedPagesAndAnchorSearch() {
        val bubbles = (0 until 340).map { ChatBubble("message-$it", "user", "Text $it") }
        val state = AppUiState(bubbles = bubbles)
        fun ids(snapshot: Map<String, Any>) = (snapshot["rows"] as List<*>).map { (it as Map<*, *>)["id"] }
        val latest = chatHistorySnapshot(state)
        assertEquals(160, ids(latest).size)
        assertEquals("message-339", ids(latest).last())
        val older = chatHistorySnapshot(state, before = latest["olderKey"] as String)
        assertEquals("message-179", ids(older).last())
        assertEquals(true, older["newer"])
        val searchAnchor = searchableTimelineRows(buildTimeline(bubbles))[4].id
        assertEquals("message-4", ids(chatHistorySnapshot(state, anchor = searchAnchor)).last())
    }

    @Test fun completeTextPagesPreserveUnicodeAndOriginalOrder() {
        val text = "a".repeat(12 * 1024 - 1) + "🙂 and the end"
        val pageOne = chatDetailText(text, 0)
        val pageTwo = chatDetailText(text, 1)
        assertEquals(2, pageOne["pages"])
        assertEquals(text, (pageOne["body"] as String) + (pageTwo["body"] as String))
        assertTrue((pageTwo["body"] as String).startsWith("🙂"))
    }

    @Test fun holdGestureUsesAndroidThresholdsForCancelAndLock() {
        assertEquals(HoldTalkPhase.Holding, FlutterVoiceGesture.from("0,0")?.phase)
        assertEquals(HoldTalkPhase.CancelArmed, FlutterVoiceGesture.from("-73,-3")?.phase)
        assertEquals(HoldTalkPhase.Locking, FlutterVoiceGesture.from("0,-100")?.phase)
        assertEquals(1f, FlutterVoiceGesture.from("0,-100")?.progress)
        assertNull(FlutterVoiceGesture.from("NaN,0"))
    }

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
