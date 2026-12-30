package com.luckyagent.android.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.ButtonNavigationHost
import com.luckyagent.android.ui.NavigationPage
import com.luckyagent.android.ui.theme.CloverTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerNavigationInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var scroll: ScrollState
    private var active by mutableStateOf("main")

    private fun showChat() {
        val tabs = ConversationTabs().apply { visit("side") }
        compose.setContent {
            val state = AppUiState(
                settings = ClientSettings(sessionId = active, connectionMode = "runtime"),
                mainSessionId = "main",
                draftPreviews = mapOf("side" to "未发送"),
            )
            CloverTheme(fontScale = 1.35f) {
                ButtonNavigationHost(true, AppDestination.Chat, drawer = { close ->
                    NavigationPage(state, { close() }, close, null)
                }) {
                    var deck by remember { mutableStateOf(false) }
                    scroll = rememberScrollState()
                    Column(Modifier.widthIn(max = 320.dp).safeDrawingPadding()) {
                        ChatTopBar(
                            state = state, onMenu = { error("unexpected fallback") }, showMenu = true,
                            deckCount = 2, onDeck = { deck = true }, onNewSession = {},
                            onOpenSettings = {}, onOpenModel = {}, onOpenCanvas = {}, onConnect = {},
                        )
                        Box(Modifier.testTag("messages").fillMaxWidth().height(100.dp)) { Text(active) }
                        Row(Modifier.testTag("wide-tool").fillMaxWidth().horizontalScroll(scroll)) {
                            Spacer(Modifier.width(1000.dp).height(80.dp))
                        }
                    }
                    if (deck) SessionDeck(state, tabs, emptySet(), onOpen = { active = it; deck = false },
                        onHistory = {}, onCreate = {}, onDismiss = { deck = false })
                }
            }
        }
    }

    @Test fun bothDirectionsStayInChatAndChildKeepsItsGestureAndPosition() {
        showChat()
        val messages = compose.onNodeWithTag("messages")
        messages.performTouchInput { swipeRight() }
        compose.onNodeWithContentDescription("关闭导航").assertDoesNotExist()
        messages.performTouchInput { swipeLeft() }
        compose.onNodeWithText("历史会话").assertDoesNotExist()
        compose.onNodeWithTag("wide-tool").performTouchInput { swipeLeft() }
        val offset = compose.runOnIdle { scroll.value }
        assertTrue(offset > 0)
        compose.onNodeWithContentDescription("打开导航").performClick()
        compose.onNodeWithContentDescription("收起导航").assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("关闭导航").assertDoesNotExist()
        compose.runOnIdle { assertEquals(offset, scroll.value) }
        compose.onNodeWithContentDescription("打开导航").performClick()
        compose.onNodeWithContentDescription("关闭导航").assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithContentDescription("关闭导航").assertDoesNotExist()
        compose.onNodeWithText("main").assertIsDisplayed()
    }

    @Test fun explicitDeckActionSwitchesToSideConversation() {
        showChat()
        compose.onNodeWithContentDescription("打开导航").performClick()
        compose.onNodeWithContentDescription("关闭导航").performClick()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("会话总览").performClick()
        compose.onNodeWithText("历史会话").assertIsDisplayed()
        compose.onNodeWithText("草稿 · 未发送").performClick()
        compose.onNodeWithText("side").assertIsDisplayed()
        compose.runOnIdle { assertEquals("side", active) }
    }
}
