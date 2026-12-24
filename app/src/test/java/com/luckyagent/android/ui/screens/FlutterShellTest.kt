package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.navigationComputerHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FlutterShellTest {
    @Test fun onboardingNeverPublishesSecretsOrRawHealthDetails() {
        val state = AppUiState(
            computerLink = ComputerLink.Failed,
            settings = ClientSettings(
                apiBase = "https://person:secret@example.org:9090/api?password=private",
                apiKey = "secret-key",
            ),
            connectionNotice = "unexpected-private-url",
            healthText = "response-secret",
        )
        val snapshot = pairingSnapshot(state)
        assertEquals(true, snapshot["saved"])
        assertEquals(true, snapshot["failed"])
        assertEquals(false, snapshot["reconnecting"])
        assertFalse(snapshot.toString().contains("secret"))
        assertFalse(snapshot.toString().contains("private"))
        assertEquals("example.org:9090", navigationComputerHost(state.settings.apiBase))
    }

    @Test fun pairingDistinguishesFreshSetupFromSavedReconnection() {
        val initial = AppUiState(settings = ClientSettings(apiKey = ""))
        assertEquals(false, pairingSnapshot(initial)["reconnecting"])
        val saved = initial.copy(
            settings = initial.settings.copy(apiBase = "http://computer:9090", apiKey = "paired"),
            computerLink = ComputerLink.Checking,
        )
        assertEquals(true, pairingSnapshot(saved)["reconnecting"])
        assertEquals(true, pairingSnapshot(saved)["connecting"])
        assertEquals(false, pairingSnapshot(saved)["failed"])
    }
}
