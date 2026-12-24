package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.selectSessionFrom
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

    @Test fun validateSessionEditsAgainstLiveRows() {
        val row = RuntimeSession("id", title = "旧", project = "组")
        val rows = listOf(row)
        val rename = """{"target":"id","text":" 新 ","original":"旧"}"""
        assertEquals(DrawerEdit.Rename("id", "新"), drawerEdit("rename", rename, rows))
        assertEquals(null, drawerEdit("rename", rename, rows + row))
        assertEquals(null, drawerEdit("delete", rename, emptyList()))
        assertEquals(null, drawerEdit("delete", rename, listOf(row.copy(title = "改变"))))
        assertEquals(null, drawerEdit("rename", "{}", rows))
        for (invalid in listOf(" ", " id", "id ", ".", "..")) {
            assertEquals(null, listOf(RuntimeSession(invalid)).uniqueDrawerSession(invalid))
        }
        val project = """{"target":"id","text":"","original":"组"}"""
        assertEquals(DrawerEdit.Project("id", ""), drawerEdit("project", project, rows))
        assertEquals(null, drawerEdit("project", project, listOf(row.copy(agentRole = "worker"))))
        val create = """{"target":"project:组","text":" 新 ","original":"组"}"""
        assertEquals(DrawerEdit.Create("新", "组"), drawerEdit("create", create, rows))
        assertEquals(null, drawerEdit("create", create, emptyList()))
        val pin = """{"target":"id","text":"","original":"false"}"""
        assertEquals(DrawerEdit.Pin("id", true), drawerEdit("pin", pin, rows))
        assertEquals(null, drawerEdit("pin", pin, listOf(row.copy(pinned = true))))
    }

    @Test fun staleCreationOrDeletionCannotOverwriteSelectedSessionAfterConnectionChange() {
        val a = ClientSettings(apiBase = "https://a", apiKey = "a", sessionId = "same")
        val b = a.copy(apiKey = "b")
        val origin = AppUiState(settings = a, taskConnection = 1)
        for (id in listOf("created", "")) {
            assertEquals(a.copy(sessionId = id), a.selectSessionFrom(origin, origin, id))
            assertEquals(b, b.selectSessionFrom(origin, origin, id))
            assertEquals(a, a.selectSessionFrom(origin, origin.copy(taskConnection = 3), id))
        }
    }
}
