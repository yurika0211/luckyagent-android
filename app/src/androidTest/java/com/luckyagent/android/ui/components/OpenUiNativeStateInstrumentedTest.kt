package com.luckyagent.android.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenUiNativeStateInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    private fun node(type: String, props: String) =
        OpenUiNode(id = type, type = type, props = Json.parseToJsonElement(props).jsonObject)

    private fun card(detail: String) = ChatBubble(
        id = "first", role = "assistant", content = "",
        openUi = OpenUiDelta(
            treeId = "shared", state = "complete",
            nodes = listOf(
                node("List", """{"items":[{"label":"Notes","detail":"$detail"}]}"""),
                node("Table", """{"columns":["Total","Description","Region","Sales","Status","Current","Previous","Trend","Comment","Division","Branch","Location"],"rows":[["2"],["1"]]}"""),
                node("Chart", """{"kind":"bar","series":[{"name":"Income","values":[4,8]}]}"""),
            ),
        ),
    )

    @Test
    fun recycledRowsKeepLocalInteractionsWithoutLeakingToAnotherMessageOrSession() {
        var first by mutableStateOf(card("Detail"))
        val other = first.copy(id = "other")
        var sessionId by mutableStateOf("s1")
        var disposals = 0
        compose.setContent {
            CloverTheme {
                val session = rememberOpenUiSession(sessionId = sessionId, connection = 1L, bubbles = listOf(first, other))
                LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().testTag("timeline")) {
                    item(key = first.id) {
                        DisposableEffect(Unit) { onDispose { disposals++ } }
                        OpenUiTree(first.openUi!!, interactive = true, session = session, messageId = first.id)
                    }
                    items(40) { Spacer(Modifier.height(120.dp)) }
                    item(key = other.id) {
                        OpenUiTree(other.openUi!!, interactive = true, session = session, messageId = other.id)
                    }
                    items(10) { Spacer(Modifier.height(120.dp)) }
                }
            }
        }
        val list = compose.onNodeWithTag("timeline")
        val table = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        fun scrollX() = table.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        fun expectFresh() {
            compose.onNodeWithText("Total").assertIsDisplayed()
            compose.onNodeWithText("Detail").assertDoesNotExist()
            compose.onNodeWithText("没有可显示的数据").assertDoesNotExist()
            assertEquals(0f, scrollX(), 0.5f)
        }

        compose.onNodeWithText("Notes").performClick()
        compose.onNodeWithText("Total").performClick()
        compose.onNodeWithText("Total ↑").assertIsDisplayed()
        compose.onNodeWithText("Income").performClick()
        compose.onNodeWithText("没有可显示的数据").assertIsDisplayed()
        table.performTouchInput { swipeLeft() }
        compose.waitForIdle()
        val offset = scrollX()
        assertTrue(offset > 0f)
        repeat(3) {
            list.performScrollToIndex(41)
            expectFresh()
            list.performScrollToIndex(0)
            compose.onNodeWithText("Detail").assertIsDisplayed()
            compose.onNodeWithText("Total ↑").assertExists()
            compose.onNodeWithText("没有可显示的数据").assertIsDisplayed()
            assertEquals(offset, scrollX(), 1f)
        }
        compose.runOnIdle { assertTrue(disposals >= 3) }

        // A changed node cannot inherit the old detail selection.
        list.performScrollToIndex(41)
        compose.runOnIdle { first = card("Replaced") }
        list.performScrollToIndex(0)
        compose.onNodeWithText("Replaced").assertDoesNotExist()
        compose.onNodeWithText("Notes").performClick()
        compose.onNodeWithText("Replaced").assertIsDisplayed()
        compose.runOnIdle { sessionId = "s2" }
        compose.onNodeWithText("Replaced").assertDoesNotExist()
        expectFresh()
    }
}
