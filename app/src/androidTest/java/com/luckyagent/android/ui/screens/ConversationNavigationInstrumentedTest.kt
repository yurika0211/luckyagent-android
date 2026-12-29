package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.theme.CloverTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationNavigationInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun closeTabDoesNotDeleteDraftOrExposeWorker() {
        val tabs = ConversationTabs().apply { visit("worker"); visit("side") }
        val state = AppUiState(
            settings = ClientSettings(sessionId = "main", connectionMode = "runtime"),
            mainSessionId = "main",
            draftPreviews = mapOf("side" to "unsent"),
        )
        var history = 0
        compose.setContent {
            CloverTheme {
                SessionDeck(state, tabs, setOf("worker"), onOpen = { error("unexpected activation") },
                    onHistory = { history++ }, onCreate = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("worker").assertDoesNotExist()
        compose.onNodeWithContentDescription("固定主会话").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭标签 side").performClick()
        compose.onNodeWithText("草稿 · unsent").assertDoesNotExist()
        compose.runOnIdle { tabs.visit("side") }
        compose.onNodeWithText("草稿 · unsent").assertIsDisplayed()
        compose.onNodeWithText("历史会话与项目").performClick()
        compose.runOnIdle { assertEquals(1, history) }
    }

    @Test fun scalePreservesPickedIdentityWhenEarlierPageArrives() {
        val a = TurnAnchor("a", "user1", 1)
        val b = TurnAnchor("b", "user2", 4)
        var turns by mutableStateOf(listOf(a, b))
        val jumped = mutableListOf<TurnAnchor>()
        compose.setContent {
            CloverTheme {
                TurnScale(turns, rememberLazyListState(), { jumped.add(it) }, Modifier.size(240.dp))
            }
        }
        compose.onNodeWithContentDescription("第 2 轮").assertHeightIsAtLeast(44.dp).performClick()
        compose.runOnIdle {
            assertEquals(listOf(b), jumped)
            turns = listOf(TurnAnchor("prev", "u", 0), a.copy(row = 3), b.copy(row = 6))
        }
        compose.onNodeWithContentDescription("第 3 轮").assertIsSelected()
        compose.onNodeWithContentDescription("第 2 轮").assertIsNotSelected().performClick()
        compose.runOnIdle { assertEquals(a.copy(row = 3), jumped.last()) }
    }
}
