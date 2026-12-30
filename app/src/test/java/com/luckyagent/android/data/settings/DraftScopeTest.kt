package com.luckyagent.android.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DraftScopeTest {
    private val settings = ClientSettings(
        apiBase = "https://example.test",
        apiKey = "secret-credential",
        activeRuntimeEndpointId = "home",
        sessionId = "same-session",
    )

    private fun key(value: ClientSettings) = sessionDraftStorageKey(value)

    @Test fun segmentCannotBeRetriedOnAnotherConnectionOrSession() {
        val segment = com.luckyagent.android.ui.LuckyPendingSegment(
            id = "first", sessionId = settings.sessionId, owner = key(settings),
            preview = "preview", message = "text", error = "retry",
        )
        assertFalse(segment.belongsTo(settings.copy(apiBase = "https://other.test")))
        assertFalse(segment.belongsTo(settings.copy(apiKey = "different")))
        assertFalse(segment.belongsTo(settings.copy(sessionId = "other")))
        assertTrue(segment.belongsTo(settings.copy(fontScale = 1.5f)))
    }

    @Test fun allBuildsLeaveUnownedLegacyDraftsAlone() {
        assertNotEquals("session_drafts", key(settings))
        assertFalse(key(settings).contains(settings.apiKey))
        assertFalse(key(settings).contains(settings.apiBase))
    }

    @Test fun sameSessionAcrossComputersOrCredentialsUsesSeparateStorage() {
        val variants = listOf(
            settings,
            settings.copy(apiBase = "https://other.test"),
            settings.copy(apiKey = "next-credential"),
            settings.copy(activeRuntimeEndpointId = "office"),
            settings.copy(useBearer = !settings.useBearer),
            settings.copy(wsUrl = "wss://other.test/ws"),
            settings.copy(connectionMode = "standalone"),
            settings.copy(connectionMode = "standalone", standaloneApiKey = "other-key"),
            settings.copy(connectionMode = "standalone", standaloneApiBase = "https://model.test"),
        )
        assertEquals(variants.size, variants.map(::key).distinct().size)
    }

    @Test fun sameConnectionKeepsItsSessionMapAcrossAppearanceAndSessionChanges() {
        assertEquals(key(settings), key(settings.copy(fontScale = 1.5f, sessionId = "new-session")))
    }
}
