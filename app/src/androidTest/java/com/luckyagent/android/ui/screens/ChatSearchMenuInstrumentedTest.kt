package com.luckyagent.android.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.api.ModelRef
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer
import com.luckyagent.android.ui.theme.CloverTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatSearchMenuInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchOpensFromMoreAndReturnsToTheCompactTopBarAfterClosing() {
        var searching by mutableStateOf(false)
        var query by mutableStateOf("")
        val steps = mutableListOf<Int>()
        compose.setContent {
            CloverTheme {
                ChatTopBar(
                    state = AppUiState(),
                    onMenu = {},
                    showMenu = false,
                    onNewSession = {},
                    onOpenSettings = {},
                    onOpenModel = {},
                    onOpenCanvas = {},
                    onConnect = {},
                    searching = searching,
                    searchQuery = query,
                    onSearchQuery = { query = it },
                    onOpenSearch = { searching = true },
                    onCloseSearch = { searching = false },
                    onSearchStep = { steps += it },
                )
            }
        }

        compose.onNodeWithText("搜索此会话").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("搜索此会话").assertIsDisplayed().performClick()

        compose.onNodeWithText("打开网页").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText("搜索此会话")).assertIsDisplayed().performTextInput("needle")
        compose.onNodeWithText("搜索此会话").assertDoesNotExist()
        compose.onNodeWithText("上一条").performClick()
        compose.onNodeWithText("下一条").performClick()
        compose.runOnIdle {
            assertEquals("needle", query)
            assertEquals(listOf(-1, 1), steps)
        }
        compose.onNodeWithContentDescription("关闭搜索").performClick()

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("搜索此会话").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("搜索此会话").assertIsDisplayed()
    }

    @Test fun addingSearchPreservesTheExistingMenuActions() {
        var selected = ""
        compose.setContent {
            CloverTheme {
                CompositionLocalProvider(LocalOpenNavigationDrawer provides { selected = "这台电脑" }) {
                    ChatTopBar(
                        state = AppUiState(),
                        onMenu = { selected = "会话列表" },
                        showMenu = false,
                        onNewSession = { selected = "新建会话" },
                        onOpenSettings = { selected = "设置" },
                        onOpenModel = {},
                        onOpenCanvas = { selected = "多 agent 画布" },
                        onConnect = {},
                        onReconnect = { selected = "重新连接" },
                    )
                }
            }
        }

        listOf("这台电脑", "设置", "重新连接", "多 agent 画布").forEach { label ->
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("搜索此会话").assertIsDisplayed()
            compose.onNodeWithText("打开网页").assertIsDisplayed()
            compose.onNodeWithText("会话列表").assertDoesNotExist()
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(label, selected) }
            compose.onNodeWithText("搜索此会话").assertDoesNotExist()
        }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("新建会话").performClick()
        compose.runOnIdle { assertEquals("新建会话", selected) }
    }

    @Test fun openPageRejectsAnAddressThatIsNotAWebPage() {
        val tabs = com.luckyagent.android.ui.components.BrowserTabs()
        compose.setContent {
            CloverTheme {
                com.luckyagent.android.ui.components.BrowserWorkspace(tabs, visible = true)
                ChatTopBar(
                    onOpenBrowser = tabs::create,
                    state = AppUiState(),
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

        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("打开网页").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("javascript:alert(1)")
        compose.onNodeWithContentDescription("打开").performClick()
        compose.onNodeWithText("请输入公开的 HTTP 或 HTTPS 网址").assertIsDisplayed()
        compose.onNodeWithText("打开网页").assertIsDisplayed()
    }

    @Test fun quickPickerDistinguishesChatOnlyFromNonChatModels() {
        var models by mutableStateOf(listOf(ModelRef(id = "DemoChat", kind = "chat", current = true)))
        compose.setContent {
            CloverTheme {
                ModelSwitchSheet(
                    state = AppUiState(models = models, modelsLoaded = true),
                    onDismiss = {}, onRetry = {}, onRetryEffort = {},
                    onSetEffort = {}, onSelect = {}, quick = true,
                )
            }
        }
        compose.onNodeWithText("DemoChat").assertIsDisplayed()
        compose.onNodeWithText("暂无可用模型").assertDoesNotExist()
        compose.onNodeWithText("暂无可用对话模型").assertDoesNotExist()
        compose.runOnIdle { models = listOf(ModelRef(id = "DemoVision", kind = "vision")) }
        compose.onNodeWithText("暂无可用对话模型").assertIsDisplayed()
        compose.onNodeWithText("DemoVision").assertDoesNotExist()
        compose.runOnIdle { models = emptyList() }
        compose.onNodeWithText("服务器未返回可用模型").assertIsDisplayed()
        compose.onNodeWithText("暂无可用对话模型").assertDoesNotExist()
    }
}
