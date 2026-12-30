package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.theme.FONT_FAMILY_MONO
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PreferencesPageTest {
    private val pc = RuntimeEndpoint("id", "PC", "https://pc.local/private", "secret", "wss://pc.local/hidden")
    private val settings = ClientSettings(
        runtimeEndpoints = listOf(pc),
        standaloneApiBase = "https://user:pass@model.local:9090/private?token=secret",
        standaloneApiKey = "secret",
        avatarFile = "private-avatar",
        chatBackgroundFile = "private-background",
    )

    @Test fun privateFieldsAndRawErrorsStayNative() {
        val snapshot = preferencesSnapshot(
            AppUiState(settings = settings, healthText = "secret", standaloneNotice = "secret"),
        )
        assertEquals("model.local:9090", snapshot["modelHost"])
        assertEquals(true, snapshot["hasResponse"])
        val standalone = AppUiState(settings = settings.copy(connectionMode = "standalone"), healthText = "secret")
        assertEquals(false, preferencesSnapshot(standalone)["hasResponse"])
        for (term in listOf("private", "secret", "hidden", "user:pass")) {
            assertFalse(snapshot.toString().contains(term))
        }
    }

    @Test fun endpointFormRequiresKnownTargetAndPreservesCredentials() {
        val edit = """{"id":"id","name":"Office","bearer":false}"""
        assertEquals(pc.copy(name = "Office", useBearer = false), settings.endpointEdit(edit, false))
        assertNull(settings.endpointEdit(edit, true))
        assertNull(settings.endpointEdit(edit.replace(":\"id\"", ":\"gone\""), false))
        assertNull(settings.endpointEdit("{}", false))
    }

    @Test fun actionsRejectOutOfRangeAndUnrecognizedInput() {
        assertNull(settings.preferenceChange("fontPercent", "136"))
        assertNull(settings.preferenceChange("composer", "-1"))
        assertNull(settings.preferenceChange("notifyChat", "1"))
        assertNull(settings.preferenceChange("wifiOnly", "true"))
        assertNull(settings.preferenceChange("apiKey", "x"))
        assertEquals(1.35f, settings.preferenceChange("fontPercent", "135")?.fontScale)
        assertEquals(false, settings.preferenceChange("notifyCron", "false")?.notifyOnCron)
        assertEquals("android-main", settings.preferenceChange("session", " ")?.sessionId)
    }

    @Test fun fontSnapshotReportsLocalizedLabels() {
        assertEquals("温润文楷", preferencesSnapshot(AppUiState(settings = ClientSettings()))["font"])
        assertEquals(
            "典雅衬线",
            preferencesSnapshot(AppUiState(settings = settings.copy(fontFamily = FONT_FAMILY_SERIF)))["font"],
        )
        assertEquals(
            "现代无衬线",
            preferencesSnapshot(AppUiState(settings = settings.copy(fontFamily = FONT_FAMILY_SANS)))["font"],
        )
    }

    @Test fun fontPreferenceChangeAcceptsSupportedOptionsAndRejectsUnsupported() {
        assertEquals(FONT_FAMILY_WENKAI, settings.preferenceChange("font", FONT_FAMILY_WENKAI)?.fontFamily)
        assertEquals(FONT_FAMILY_SERIF, settings.preferenceChange("font", FONT_FAMILY_SERIF)?.fontFamily)
        assertEquals(FONT_FAMILY_SANS, settings.preferenceChange("font", FONT_FAMILY_SANS)?.fontFamily)
        assertNull(settings.preferenceChange("font", FONT_FAMILY_MONO))
        assertNull(settings.preferenceChange("font", "comic-sans"))
    }
}
