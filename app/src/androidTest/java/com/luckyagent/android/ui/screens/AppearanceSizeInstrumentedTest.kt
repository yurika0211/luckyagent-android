package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.components.MarkdownText
import com.luckyagent.android.ui.theme.CloverTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceSizeInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    private fun measuredSize(text: String): Float {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.fontSize.value
    }

    @Test fun movingToMaximumShowsActualMessageSizeBeforeAndAfterSave() {
        var draft by mutableStateOf(ClientSettings(fontScale = 1f))
        var saved by mutableStateOf(draft)
        compose.setContent {
            CloverTheme(fontScale = saved.fontScale, fontFamily = saved.fontFamily) {
                Column(Modifier.width(320.dp)) {
                    MarkdownText("实际正文", streaming = true)
                    AppearanceScene(draft, PreviewScene.Review, null)
                }
            }
        }
        val sample = "八点半在北岸灯塔集合。"
        assertEquals(measuredSize("实际正文"), measuredSize(sample), .01f)
        compose.runOnIdle { draft = AppearanceField.Scale.applyTo(draft, AppearanceField.Scale.range.last) }
        assertEquals(21.6f, measuredSize(sample), .01f)
        assertEquals(16.2f, measuredSize("从北岸灯塔出发，途经松林湾，上午抵达白沙滩。"), .01f)
        assertEquals(16f, measuredSize("实际正文"), .01f)
        compose.runOnIdle { saved = draft }
        assertEquals(measuredSize("实际正文"), measuredSize(sample), .01f)
    }
}
