package com.luckyagent.android.ui

import com.luckyagent.android.data.settings.ClientSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerExpansionTest {
    private val origin = AppUiState(
        settings = ClientSettings(apiBase = "https://a.example", apiKey = "mock", sessionId = "first"),
        composer = "相同文字",
        taskConnection = 5,
    )

    @Test fun anIdenticalDraftDoesNotMakeADifferentSessionCurrent() {
        val second = origin.settings.copy(sessionId = "second")
        assertFalse(origin.acceptsComposerExpansion(origin, second))
        assertFalse(origin.copy(settings = second).acceptsComposerExpansion(origin, second))
    }

    @Test fun changedGenerationOrCredentialsInvalidatesExpansion() {
        assertTrue(origin.acceptsComposerExpansion(origin, origin.settings))
        assertFalse(origin.copy(taskConnection = 6).acceptsComposerExpansion(origin, origin.settings))
        assertFalse(origin.acceptsComposerExpansion(origin, origin.settings.copy(apiKey = "replacement")))
        assertFalse(origin.acceptsComposerExpansion(origin, origin.settings.copy(activeRuntimeEndpointId = "other")))
    }

    @Test fun standaloneDoesNotExpandThroughTheSavedComputer() {
        val settings = origin.settings.copy(connectionMode = "standalone")
        val standalone = origin.copy(settings = settings)
        assertFalse(standalone.acceptsComposerExpansion(standalone, settings))
    }
}
