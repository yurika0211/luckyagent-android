package com.luckyagent.android.data.settings

import org.junit.Assert.assertEquals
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

    private fun key(value: ClientSettings) = sessionDraftStorageKey(value, trial = true)

    @Test fun nativeKeepsLegacyDraftsButTrialCannotReadThem() {
        val legacy = sessionDraftStorageKey(settings, trial = false)
        assertEquals("session_drafts", legacy)
        assertNotEquals(legacy, key(settings))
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
