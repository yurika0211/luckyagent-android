package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.resetTaskConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceScreenTest {
    @Test fun credentialsAndPrivateUrlComponentsStayNative() {
        val endpoint = RuntimeEndpoint("id", "pc", "https://user:pass@example.org:9090/path?token=other", "third")
        val state = AppUiState(
            destination = AppDestination.Settings,
            settings = ClientSettings(apiKey = "secret", standaloneApiKey = "second", runtimeEndpoints = listOf(endpoint)),
        )
        val exported = state.workspaceSnapshot().toString()
        assertTrue(exported.contains("example.org:9090"))
        for (term in listOf("secret", "second", "third", "user:pass", "/path", "token=other")) {
            assertFalse(exported.contains(term))
        }
    }

    @Test fun taskDetailAndChatRemainOnExistingRoutes() {
        assertNull(AppUiState(destination = AppDestination.Chat).workspaceSnapshot())
        assertNull(AppUiState(destination = AppDestination.Tasks, selectedTaskId = "detail").workspaceSnapshot())
    }

    @Test fun switchingComputersClearsPendingWorkAndPrivateData() {
        val old = AppUiState(
            selectedBackgroundTaskId = "same", backgroundDetailLoading = true,
            trajectory = SessionToolTrace(sessionId = "same"), trajectoryJson = "old",
            memoryQuery = "private", memoryGraphSummary = "old", memoryTraceLoading = true,
        )
        val next = old.resetTaskConnection()
        assertEquals(old.taskConnection + 1, next.taskConnection)
        assertNull(next.trajectory)
        assertNull(next.trajectoryJson)
        assertNull(next.selectedBackgroundTaskId)
        assertNull(next.memoryGraphSummary)
        assertEquals("project", next.memoryQuery)
        assertFalse(next.memoryTraceLoading)
        assertFalse(next.backgroundDetailLoading)
    }
}
