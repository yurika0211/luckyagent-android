package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.settings.ClientSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceFieldTest {
    @Test
    fun previewLinksEachSliderToItsOwnComponent() {
        val settings = ClientSettings(
            composerOpacity = 31, bubbleOpacity = 32, chromeOpacity = 33,
            cardOpacity = 34, drawerOpacity = 35, recapOpacity = 36,
        )
        val expected = listOf(
            Triple(AppearanceField.Composer, PreviewScene.Chat, settings.copy(composerOpacity = 0)),
            Triple(AppearanceField.Bubble, PreviewScene.Chat, settings.copy(bubbleOpacity = 0)),
            Triple(AppearanceField.Chrome, PreviewScene.Deck, settings.copy(chromeOpacity = 0)),
            Triple(AppearanceField.Card, PreviewScene.Deck, settings.copy(cardOpacity = 0)),
            Triple(AppearanceField.Drawer, PreviewScene.Drawer, settings.copy(drawerOpacity = 0)),
            Triple(AppearanceField.Recap, PreviewScene.Review, settings.copy(recapOpacity = 0)),
        )
        expected.forEachIndexed { index, (field, scene, transparent) ->
            assertEquals(scene, field.scene)
            assertEquals(31 + index, field.read(settings))
            assertEquals(transparent, field.applyTo(settings, -5))
            assertEquals(100, field.read(field.applyTo(settings, 120)))
        }
    }

    @Test
    fun applyingSliderToNewSnapshotPreservesConcurrentConnectionAndPickerChanges() {
        val latest = ClientSettings(sessionId = "other", avatarVersion = 10L, chatBackgroundVersion = 28L)
        assertEquals(latest.copy(chatBackgroundDim = 70), AppearanceField.Dim.applyTo(latest, 90))
        assertEquals(latest.copy(fontScale = .85f), AppearanceField.Scale.applyTo(latest, 70))
        assertEquals(latest.copy(fontScale = 1.35f), AppearanceField.Scale.applyTo(latest, 136))
        for (percent in 85..135) {
            assertEquals(percent, AppearanceField.Scale.read(AppearanceField.Scale.applyTo(latest, percent)))
        }
    }
}
