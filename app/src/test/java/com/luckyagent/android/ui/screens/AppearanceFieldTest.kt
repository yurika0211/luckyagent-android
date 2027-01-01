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

    @Test
    fun globalOpacityUpdatesOnlySixComponentsOnTheLatestConnection() {
        val initial = ClientSettings(
            apiBase = "https://first.example", sessionId = "first", activeRuntimeEndpointId = "first",
            composerOpacity = 10, bubbleOpacity = 20, chromeOpacity = 30,
            cardOpacity = 40, drawerOpacity = 50, recapOpacity = 60,
        )
        val field = AppearanceField.Global
        assertEquals(35, field.read(initial))
        val latest = initial.copy(
            apiBase = "https://second.example", sessionId = "second", activeRuntimeEndpointId = "second",
            connectionMode = "standalone", chatBackgroundDim = 53, fontScale = 1.35f,
            chatBackgroundFile = "wallpaper.jpg", chatBackgroundVersion = 28L, avatarVersion = 10L,
        )
        // A drag can finish after the connection, wallpaper and text size changed.
        for ((input, expected) in listOf(-1 to 0, 35 to 35, 73 to 73, 101 to 100)) {
            val committed = field.applyTo(latest, input)
            assertEquals(latest.copy(
                composerOpacity = expected, bubbleOpacity = expected, chromeOpacity = expected,
                cardOpacity = expected, drawerOpacity = expected, recapOpacity = expected,
            ), committed)
            assertEquals(expected, field.read(committed))
        }
    }

    @Test
    fun individualChangesAfterGlobalOpacityDoNotRewriteOtherComponents() {
        val all = AppearanceField.Global.applyTo(ClientSettings(), 48)
        val review = AppearanceField.Recap.applyTo(all, 0)
        assertEquals(all.copy(recapOpacity = 0), review)
        assertEquals(40, AppearanceField.Global.read(review))
        val masked = AppearanceField.Dim.applyTo(review, 70)
        val resized = AppearanceField.Scale.applyTo(masked, 85)
        assertEquals(review.copy(chatBackgroundDim = 70, fontScale = .85f), resized)
        assertEquals(40, AppearanceField.Global.read(resized))
    }
}
