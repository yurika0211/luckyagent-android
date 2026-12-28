package com.luckyagent.android.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.theme.CloverColors
import com.luckyagent.android.ui.theme.CloverDarkColors
import com.luckyagent.android.ui.theme.CloverLightColors
import com.luckyagent.android.ui.theme.CloverTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeThemeInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun topBarRepaintsItsBackgroundAndIconWhenThemeChanges() {
        var dark by mutableStateOf(false)
        val state = AppUiState(settings = ClientSettings(chromeOpacity = 100))
        compose.setContent {
            CloverTheme(darkTheme = dark) {
                ChatTopBar(
                    state = state,
                    onMenu = {},
                    showMenu = false,
                    onNewSession = {},
                    onOpenSettings = {},
                    onOpenModel = {},
                    onOpenCanvas = {},
                    onConnect = {},
                )
            }
        }

        // Sample the real action button, avoiding assumptions about screen size or glyph positions.
        fun checkButton(colors: CloverColors) {
            val image = compose.onNodeWithContentDescription("更多").assertIsDisplayed().captureToImage().toPixelMap()
            fun Color.near(other: Color) =
                abs(red - other.red) < .04f && abs(green - other.green) < .04f && abs(blue - other.blue) < .04f
            var background = 0
            var ink = 0
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    val pixel = image[x, y]
                    if (pixel.near(colors.bg)) background++
                    if (pixel.near(colors.textSecondary)) ink++
                }
            }
            assertTrue("toolbar background should match the active theme", background > image.width * image.height / 2)
            assertTrue("overflow icon must remain visible", ink > 0)
        }
        checkButton(CloverLightColors)
        compose.runOnIdle { dark = true }
        checkButton(CloverDarkColors)
        compose.runOnIdle { dark = false }
        checkButton(CloverLightColors)
    }

    @Test
    fun editingTheConnectionSurvivesAThemeChange() {
        var dark by mutableStateOf(true)
        val endpoint = RuntimeEndpoint(id = "local", name = "原电脑", apiBase = "https://example.invalid")
        var saved: RuntimeEndpoint? = null
        compose.setContent {
            CloverTheme(darkTheme = dark) {
                RuntimeEndpointDialog(endpoint, onDismiss = {}, onSave = { saved = it })
            }
        }
        compose.onNodeWithText("编辑电脑连接").assertIsDisplayed()
        compose.onNodeWithText("原电脑").performTextReplacement("备用电脑")
        compose.runOnIdle { dark = false }
        compose.onNodeWithText("备用电脑").assertIsDisplayed()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle { assertEquals(endpoint.copy(name = "备用电脑"), saved) }
    }
}
