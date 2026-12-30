package com.luckyagent.android.ui.components

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenUiSvgRetentionInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun findPage(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findPage(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    @Test
    fun inlineSvgReusesCompletedPageAndRecoversVerticalOffsetAfterTrim() {
        val node = OpenUiNode(id = "drawing", type = "Svg", props = buildJsonObject {
            put("markup", """<svg viewBox="0 0 100 1400"><rect width="100" height="1400" fill="blue"/></svg>""")
        })
        val tree = OpenUiDelta("figures", state = "complete", nodes = listOf(node))
        val bubble = ChatBubble("row", "assistant", "", openUi = tree)
        val rows = listOf(bubble)
        val address = OpenUiAddress(bubble.id, tree.treeId, node.id)
        var showing by mutableStateOf(true)
        lateinit var session: OpenUiSession
        compose.setContent {
            CloverTheme {
                session = rememberOpenUiSession("session", 1L, rows)
                if (showing) {
                    OpenUiTree(tree, interactive = false, session = session, messageId = bubble.id)
                }
            }
        }
        val root = compose.activity.window.decorView
        fun awaitPage(offset: Int): WebView {
            compose.waitUntil(15_000) {
                compose.runOnIdle {
                    val page = findPage(root)
                    page != null && session.entry(address, node).loaded &&
                        page.canScrollVertically(1) && page.scrollY == offset
                }
            }
            return compose.runOnIdle { requireNotNull(findPage(root)) }
        }

        val first = awaitPage(0)
        compose.runOnIdle {
            assertFalse(first.settings.javaScriptEnabled)
            first.scrollTo(0, 120)
        }
        awaitPage(120)
        compose.runOnIdle { showing = false }
        compose.runOnIdle {
            assertNull(first.parent)
            assertSame(first, session.entry(address, node).parked)
            assertEquals(1, session.parkedCount)
            showing = true
        }
        assertSame(first, awaitPage(120))
        compose.runOnIdle { showing = false }
        compose.runOnIdle {
            session.trim()
            assertEquals(0, session.parkedCount)
            showing = true
        }
        assertNotSame(first, awaitPage(120))
    }
}
