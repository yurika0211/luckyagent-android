package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChatSessionsTest {
    @Test fun groupsPreserveDraftUnreadAndWorkingStateWithoutSendingSettings() {
        val state = AppUiState(
            settings = ClientSettings(apiKey = "secret", sessionId = "a"),
            sessions = listOf(
                RuntimeSession("a", title = "同名", pinned = true, messageCount = 3),
                RuntimeSession("b", title = "同名", project = "项目", recap = "old", messageCount = 1),
            ),
            workingSessionIds = setOf("a"),
            draftPreviews = mapOf("b" to "草稿"),
        )
        val groups = sessionDrawerGroups(state)
        assertEquals(listOf("fixed:pinned", "project:项目"), groups.map { it["key"] })
        assertEquals(listOf(false, true), groups.map { it["canCreate"] })
        val rows = groups.map { (it["rows"] as List<*>).single() as Map<*, *> }
        assertEquals(listOf("a", "b"), rows.map { it["id"] })
        assertEquals(listOf(false, true), rows.map { it["unread"] })
        assertEquals(true, rows.first()["working"])
        assertEquals(true, rows.first()["selected"])
        assertEquals("草稿", rows.last()["summary"])
        assertFalse(groups.toString().contains("secret"))
    }
}
