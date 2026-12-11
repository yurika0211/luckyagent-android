package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.theme.CloverTheme
import org.junit.Rule
import org.junit.Test

class CurrentRoundPaneTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun openTurnKeepsALongReasoningBodyInsideThePane() {
        val body = (1..40).joinToString("\n") { "思考第 $it 行，这段文字应该留在固定高度里面" }
        val older = ChatBubble(id = "old", role = "reasoning", content = "更早一轮", reasoningHasContent = true, reasoningRound = 1)
        val current = ChatBubble(id = "now", role = "reasoning", content = body, reasoningHasContent = true, reasoningRound = 2, streaming = true)
        rule.setContent {
            CloverTheme {
                Column(Modifier.fillMaxSize()) {
                    ProcessTimeline(
                        steps = listOf(older, current),
                        isResponding = true,
                        showCurrentRound = true,
                        imageHeaders = emptyMap(),
                        imageBaseUrl = "",
                        onDownload = {},
                        onQuote = {},
                        onCopy = {},
                        onOpenThinking = {},
                    )
                }
            }
        }
        val pane = rule.onNodeWithTag("current-round-pane").getUnclippedBoundsInRoot()
        val height = pane.bottom - pane.top
        check(height <= 160.dp) { "pane height $height" }
        rule.onNodeWithText("思考第", substring = true).assertExists()
        rule.onNodeWithTag("current-round-pane").performTouchInput { swipeUp() }
        rule.onNodeWithText("40", substring = true).assertExists()
        rule.onNodeWithText("更早一轮").assertDoesNotExist()
    }
}
