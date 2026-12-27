package com.luckyagent.android.ui.components

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.webkit.WebView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.luckyagent.android.data.AppContainer
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.AppViewModelFactory
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.screens.BubbleRow
import com.luckyagent.android.ui.screens.FlutterChatMediaViewer
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class OpenUiDiffInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var chat: LazyListState
    private var activeGesture: Gesture? = null
    private val diffSource = "diff --git a/sample.kt b/sample.kt\n@@ -1 +1 @@\n-\told  value\n+\tval item = " +
        "longIdentifier".repeat(16) + "\n"

    @After
    fun cancelUnfinishedGesture() {
        activeGesture?.end(MotionEvent.ACTION_CANCEL)
    }

    @Test
    fun inlineNestedDiffFollowsHorizontalDiagonalDrag() {
        showChat()
        toggleWrap()
        val view = webView() ?: error("Missing WebView")
        assertEquals(false, compose.runOnIdle { view.canScrollHorizontally(1) })
        assertEquals(false, compose.runOnIdle { view.isVerticalScrollBarEnabled })
        assertTrue(number("diff.scrollWidth - diff.clientWidth") > 200)

        val area = webArea("diff")
        val chatBefore = chatPosition()
        val gesture = Gesture(area.x(0.78f), area.y(0.58f))
        gesture.move(-area.width * 0.23f, -area.height * 0.16f)
        val halfway = number("diff.scrollLeft")
        gesture.move(-area.width * 0.56f, -area.height * 0.44f)
        val beforeUp = number("diff.scrollLeft")
        gesture.end()
        val chatAfter = chatPosition()
        println("inline horizontal scrollLeft halfway=$halfway, beforeUp=$beforeUp, chat=$chatBefore -> $chatAfter")
        assertTrue("The nested scroller must move during the drag", halfway > 10)
        assertTrue("The nested scroller stopped before the finger lifted", beforeUp > halfway + 20)
        assertEquals("The chat parent moved during a horizontal drag", chatBefore, chatAfter)
    }

    @Test
    fun inlineEdgesReverseInOneGestureAndCancelReleasesVerticalChat() {
        showChat()
        toggleWrap()
        val area = webArea("diff")
        val chatBefore = chatPosition()
        assertEquals("\"contain\"", javascript("getComputedStyle(diff).overscrollBehaviorX"))
        val leftEdge = Gesture(area.x(0.48f), area.y(0.58f))
        leftEdge.move(area.width * 0.20f, 0f)
        assertEquals(0, number("diff.scrollLeft"))
        leftEdge.move(-area.width * 0.24f, 0f)
        val afterLeftReverse = number("diff.scrollLeft")
        leftEdge.end()
        assertTrue("Reversing at the left edge should move the DOM: $afterLeftReverse", afterLeftReverse > 30)

        val maxScroll = number("diff.scrollWidth - diff.clientWidth")
        javascript("diff.scrollLeft = diff.scrollWidth")
        val rightEdge = Gesture(area.x(0.52f), area.y(0.58f))
        rightEdge.move(-area.width * 0.20f, 0f)
        assertEquals(maxScroll, number("diff.scrollLeft"))
        rightEdge.move(area.width * 0.24f, 0f)
        val atCancel = number("diff.scrollLeft")
        rightEdge.end(MotionEvent.ACTION_CANCEL)
        assertTrue("Reversing at the right edge should move the DOM: $atCancel / $maxScroll", atCancel < maxScroll - 30)
        assertEquals(chatBefore, chatPosition())

        val vertical = Gesture(area.x(0.55f), area.y(0.72f))
        vertical.move(0f, -area.height * 0.65f)
        vertical.end()
        assertTrue("The chat must scroll on a fresh vertical gesture after cancellation", chatPosition() != chatBefore)
        assertEquals(atCancel, number("diff.scrollLeft"))
    }

    @Test
    fun verticalDiagonalScrollsChatAfterHorizontalFingerUp() {
        showChat()
        toggleWrap()
        val area = webArea("diff")
        val before = chatPosition()
        val horizontal = Gesture(area.x(0.73f), area.y(0.76f))
        horizontal.move(-area.width * 0.48f, 0f)
        horizontal.end()
        val position = number("diff.scrollLeft")
        assertTrue(position > 30)
        assertEquals(before, chatPosition())

        val diagonal = Gesture(area.x(0.63f), area.y(0.79f))
        diagonal.move(-area.width * 0.16f, -area.height * 0.72f)
        diagonal.end()
        assertTrue("The vertically dominant diagonal belongs to chat", chatPosition() != before)
        assertEquals(position, number("diff.scrollLeft"))
    }

    @Test
    fun defaultWrapKeepsDiffTextAndUnrelatedPreAndFullscreenCanScrollBothAxes() {
        showChat()
        val inlineSelection = assertWrapped()
        assertEquals("\"pre\"", javascript("getComputedStyle(document.querySelector('#unrelated')).whiteSpace"))
        toggleWrap()
        assertTrue(number("diff.scrollWidth - diff.clientWidth") > 200)
        assertEquals(inlineSelection, diffSelection())
        toggleWrap()
        assertEquals(inlineSelection, assertWrapped())

        val closePreview = openFullscreenPreview()
        val fullscreenSelection = assertWrapped()
        toggleWrap()
        assertTrue(number("diff.scrollWidth - diff.clientWidth") > 200)
        val area = webArea("diff")
        val horizontal = Gesture(area.x(0.82f), area.y(0.62f))
        horizontal.move(-area.width * 0.54f, -area.height * 0.25f)
        compose.waitUntil(5_000) { number("diff.scrollLeft") > 40 }
        println("fullscreen diff scrollLeft beforeUp=${number("diff.scrollLeft")}")
        horizontal.end()
        assertEquals(fullscreenSelection, diffSelection())

        val vertical = Gesture(area.x(0.6f), area.y(0.8f))
        vertical.move(0f, -area.height * 0.75f)
        vertical.end()
        compose.waitUntil(5_000) { number("window.scrollY") > 20 }
        closePreview.performClick()
        compose.waitUntil(15_000) {
            !closePreview.isDisplayed() && javascript("!!document.querySelector('[data-lucky-diff-toggle]')") == "true"
        }
        assertWrapped()
    }

    @Test
    fun flutterPlatformPreviewUsesTheSameNestedScrollerAndYieldsVertically() {
        val bubble = fixtureBubble()
        val container = AppContainer(instrumentation.targetContext)
        compose.setContent {
            val vm: AppViewModel = viewModel(factory = AppViewModelFactory(container))
            CloverTheme {
                FlutterChatMediaViewer(
                    state = AppUiState(bubbles = listOf(bubble)),
                    vm = vm,
                    kind = "historyMedia",
                    id = bubble.id,
                    nodeIndex = 0,
                    onDismiss = {},
                )
            }
        }
        awaitDiff()
        assertWrapped()
        toggleWrap()
        val area = webArea("diff")
        val horizontal = Gesture(area.x(0.76f), area.y(0.7f))
        horizontal.move(-area.width * 0.53f, -area.height * 0.42f)
        assertTrue(number("diff.scrollLeft") > 35)
        horizontal.end()
        assertEquals(area.top, webArea("diff").top)

        val vertical = Gesture(area.x(0.6f), area.y(0.75f))
        vertical.move(0f, -area.height * 0.65f)
        vertical.end()
        assertTrue(webArea("diff").top < area.top - 10)
        assertEquals(0, number("window.scrollY"))
    }

    @Test
    fun coloredNestedRowsFillLightChatAndFullscreen() {
        verifyColoredRows(nested = true, darkTheme = false)
    }

    @Test
    fun coloredDirectRowsFillDarkChatAndFullscreen() {
        verifyColoredRows(nested = false, darkTheme = true)
    }

    private fun verifyColoredRows(nested: Boolean, darkTheme: Boolean) {
        showChat(fixtureBubble(coloredDiffHtml(nested, darkTheme)), darkTheme)
        checkColoredLayout(nested, darkTheme, "inline")
        openFullscreenPreview()
        checkColoredLayout(nested, darkTheme, "fullscreen")
    }

    private fun checkColoredLayout(nested: Boolean, darkTheme: Boolean, location: String) {
        val pre = "pre[data-lucky-diff]"
        val source = "document.querySelector('$pre').textContent"
        val scheme = if (darkTheme) "dark" else "light"
        assertEquals("\"$scheme\"", javascript("getComputedStyle(document.documentElement).colorScheme"))
        val originalText = requireNotNull(javascript(source))
        val selected = selectionText(pre)
        val red = if (darkTheme) "rgb(68, 35, 38)" else "rgb(255, 235, 233)"
        val green = if (darkTheme) "rgb(25, 59, 35)" else "rgb(218, 251, 225)"
        val expectedColors = listOf(red, green, if (nested) green else red)

        for ((pass, original) in listOf(false, true, false).withIndex()) {
            val result = requireNotNull(javascript("""
                (() => {
                    const client = diff.clientWidth, content = diff.scrollWidth;
                    const left = diff.getBoundingClientRect().left + diff.clientLeft;
                    function measure(offset) {
                        diff.scrollLeft = offset;
                        return {
                            scrollLeft: Math.round(diff.scrollLeft),
                            rows: Array.from(diff.querySelectorAll('.diff-row'), (row) => {
                                const rect = row.getBoundingClientRect();
                                return {
                                    width: Math.round(rect.width),
                                    height: Math.round(rect.height),
                                    leftGap: Math.round(rect.left - left),
                                    rightGap: Math.round(left + client - rect.right),
                                    color: getComputedStyle(row).backgroundColor,
                                };
                            }),
                        };
                    }
                    const start = measure(0), end = measure(content);
                    diff.scrollLeft = 0;
                    return {client, content, start, end};
                })()
            """.trimIndent()))
            println("OpenUI diff $location $scheme original=$original $result")
            val metrics = Json.parseToJsonElement(result).jsonObject
            val clientWidth = metrics.getValue("client").jsonPrimitive.int
            val contentWidth = metrics.getValue("content").jsonPrimitive.int
            if (original) {
                assertTrue("Original lines must be horizontally scrollable", contentWidth - clientWidth > 200)
            } else {
                assertEquals("Wrapped lines must fit the viewport", clientWidth, contentWidth)
            }
            val start = metrics.getValue("start").jsonObject
            val end = metrics.getValue("end").jsonObject
            assertEquals(0, start.getValue("scrollLeft").jsonPrimitive.int)
            assertEquals(contentWidth - clientWidth, end.getValue("scrollLeft").jsonPrimitive.int)
            for ((edge, gap) in listOf(start to "leftGap", end to "rightGap")) {
                val rows = edge.getValue("rows").jsonArray.map { it.jsonObject }
                assertEquals(expectedColors, rows.map { it.getValue("color").jsonPrimitive.content })
                rows.forEach { row ->
                    assertTrue("Row background must fill $contentWidth CSS px: $row",
                        abs(row.getValue("width").jsonPrimitive.int - contentWidth) <= 1)
                    assertTrue("Row background must reach the viewport edge: $row",
                        abs(row.getValue(gap).jsonPrimitive.int) <= 1)
                }
                val shortHeight = rows.first().getValue("height").jsonPrimitive.int
                val longHeight = rows.last().getValue("height").jsonPrimitive.int
                if (original) assertEquals(shortHeight, longHeight) else assertTrue(longHeight > shortHeight)
            }
            assertEquals(originalText, javascript(source))
            assertEquals(selected, selectionText(pre))
            if (pass < 2) toggleWrap()
        }
    }

    private fun coloredDiffHtml(nested: Boolean, darkTheme: Boolean): String {
        val longRowClass = if (nested) "added" else "deleted"
        val longRowSign = if (nested) "+" else "-"
        val rows = """
            <span class="diff-row deleted">-    old value</span>
            <span class="diff-row added">+    new value</span>
            <span class="diff-row $longRowClass">$longRowSign    val item = ${"longIdentifier".repeat(18)}</span>
        """.trimIndent()
        val markup = if (nested) {
            """<div id="diff"><pre data-lucky-diff><code class="language-diff">$rows</code></pre></div>"""
        } else {
            """<pre id="diff" data-lucky-diff>$rows</pre>"""
        }
        val removed = if (darkTheme) "#442326" else "#ffebe9"
        val added = if (darkTheme) "#193b23" else "#dafbe1"
        val width = if (nested) "width: 100%; box-sizing: border-box;" else "width: auto; box-sizing: content-box;"
        return """
            <style>
                #diff { margin: 24px 0 0; width: 100%; overflow-x: auto; }
                #diff, #diff pre { padding: 0; border: 0; font: 13px/22px monospace; }
                #diff pre { margin: 0; overflow: visible; }
                .diff-row { display: block; padding-inline: 8px; $width }
                .diff-row.deleted { background: $removed; }
                .diff-row.added { background: $added; }
            </style>
            $markup
            <div style="height: 400px">End of the widget</div>
            <script>const diff = document.getElementById('diff');</script>
        """.trimIndent()
    }

    private fun openFullscreenPreview(): SemanticsNodeInteraction {
        val inlineView = requireNotNull(webView())
        compose.onNodeWithContentDescription("全屏查看").performClick()
        val closePreview = compose.onNodeWithContentDescription("关闭 HTML 预览")
        compose.waitUntil(15_000) {
            closePreview.isDisplayed() && webView()?.let { it !== inlineView } == true &&
                javascript("window.scrollY === 0 && !!document.querySelector('[data-lucky-diff-toggle]')") == "true"
        }
        return closePreview
    }

    private fun toggleWrap() {
        val original = "document.documentElement.hasAttribute('data-lucky-diff-original')"
        val expected = (javascript(original) != "true").toString()
        val toggle = webArea("document.querySelector('[data-lucky-diff-toggle]')")
        Gesture(toggle.x(0.5f), toggle.y(0.5f)).end()
        compose.waitUntil(5_000) { javascript(original) == expected }
    }

    private fun assertWrapped(): String {
        assertEquals("\"pre-wrap\"", javascript("getComputedStyle(document.getElementById('code')).whiteSpace"))
        assertEquals(0, number("diff.scrollWidth - diff.clientWidth"))
        return diffSelection()
    }

    private fun diffSelection(): String {
        val source = requireNotNull(javascript("document.querySelector('#code code').textContent"))
        assertEquals(diffSource, Json.parseToJsonElement(source).jsonPrimitive.content)
        val selectedText = selectionText("#code code")
        // Chromium can omit the terminal newline from a rendered selection.
        assertEquals(diffSource.removeSuffix("\n"), selectedText.removeSuffix("\n"))
        return selectedText
    }

    private fun selectionText(selector: String): String {
        val selected = requireNotNull(javascript("""
            (() => {
                const selection = window.getSelection();
                selection.selectAllChildren(document.querySelector('$selector'));
                const text = selection.toString();
                selection.removeAllRanges();
                return text;
            })()
        """.trimIndent()))
        return Json.parseToJsonElement(selected).jsonPrimitive.content
    }

    private fun fixtureBubble(html: String? = null): ChatBubble {
        val node = OpenUiNode(
            id = "nested-diff", type = "WebWidget", props = buildJsonObject {
                put("html", html ?: """
                    <style>
                        #diff { margin: 32px 0 0; overflow-x: auto; max-width: 100%; background: #edf4e9; }
                        #code { margin: 0; padding: 8px; overflow: visible; font-size: 13px; line-height: 24px; }
                        #unrelated { white-space: pre; font-size: 13px; }
                    </style>
                    <div id="diff"><pre id="code" data-lucky-diff><code>$diffSource</code></pre></div>
                    <pre id="unrelated">preformatted  widget</pre>
                    <div style="height: 1150px">End of the widget</div>
                    <script>const diff = document.getElementById('diff');</script>
                """.trimIndent())
            },
        )
        return ChatBubble("diff-341", "assistant", "", openUi = OpenUiDelta("diff-341", "complete", listOf(node)))
    }

    private fun showChat(bubble: ChatBubble = fixtureBubble(), darkTheme: Boolean? = null) {
        compose.setContent {
            CloverTheme(darkTheme = darkTheme ?: isSystemInDarkTheme()) {
                Surface(Modifier.fillMaxSize()) {
                    chat = rememberLazyListState()
                    LazyColumn(
                        Modifier.fillMaxSize().safeDrawingPadding(),
                        state = chat,
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        item {
                            BubbleRow(
                                bubble = bubble,
                                avatarFile = "",
                                bubbleOpacity = 100,
                                imageHeaders = emptyMap(),
                                imageBaseUrl = "",
                                onDownload = {},
                                onQuote = {},
                                onCopy = {},
                            )
                        }
                        items(25) { Text("Later chat message $it", Modifier.height(64.dp)) }
                    }
                }
            }
        }
        awaitDiff()
    }

    private fun awaitDiff() {
        compose.waitUntil(15_000) {
            webView()?.let { view -> compose.runOnIdle { view.height > 320 } } == true &&
                javascript("typeof diff === 'object' && !!document.querySelector('[data-lucky-diff-toggle]')") == "true"
        }
    }

    private fun chatPosition(): Pair<Int, Int> = compose.runOnIdle {
        chat.firstVisibleItemIndex to chat.firstVisibleItemScrollOffset
    }

    private fun number(expression: String): Int = requireNotNull(javascript(expression)).toDouble().roundToInt()

    private data class Area(val left: Float, val top: Float, val width: Float, val height: Float) {
        fun x(fraction: Float): Float = left + width * fraction
        fun y(fraction: Float): Float = top + height * fraction
    }

    private fun webArea(element: String): Area {
        val view = webView() ?: error("Missing WebView")
        val origin = IntArray(2)
        val width = compose.runOnIdle {
            view.getLocationOnScreen(origin)
            view.width
        }
        val rect = requireNotNull(javascript("""
            (() => { const r = ($element).getBoundingClientRect(); return [r.left, r.top, r.width, r.height, innerWidth]; })()
        """.trimIndent()))
        val (left, top, rectWidth, height, windowWidth) = Json.parseToJsonElement(rect).jsonArray.map {
            it.jsonPrimitive.content.toFloat()
        }
        val scale = width / windowWidth
        return Area(origin[0] + left * scale, origin[1] + top * scale, rectWidth * scale, height * scale)
    }

    private inner class Gesture(private val startX: Float, private val startY: Float) {
        private val downTime = SystemClock.uptimeMillis()
        private var dx = 0f
        private var dy = 0f

        init {
            inject(MotionEvent.ACTION_DOWN)
            activeGesture = this
        }

        fun move(toX: Float, toY: Float) {
            val fromX = dx
            val fromY = dy
            for (step in 1..8) {
                SystemClock.sleep(24)
                dx = fromX + (toX - fromX) * step / 8
                dy = fromY + (toY - fromY) * step / 8
                inject(MotionEvent.ACTION_MOVE)
            }
        }

        fun end(action: Int = MotionEvent.ACTION_UP) {
            SystemClock.sleep(120)
            inject(action)
            activeGesture = null
        }

        private fun inject(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, startX + dx, startY + dy, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(
                    "Unable to inject ${MotionEvent.actionToString(action)} at ${event.x},${event.y}",
                    instrumentation.uiAutomation.injectInputEvent(event, true),
                )
            } finally {
                event.recycle()
            }
        }
    }

    private fun webView(): WebView? {
        var result: WebView? = null
        instrumentation.runOnMainSync {
            fun find(view: View): WebView? = when (view) {
                is WebView -> view.takeIf { it.isShown }
                is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
                else -> null
            }
            result = WindowInspector.getGlobalWindowViews().asReversed().firstNotNullOfOrNull { find(it) }
        }
        return result
    }

    private fun javascript(script: String): String? {
        val view = webView() ?: return null
        val latch = CountDownLatch(1)
        var result: String? = null
        instrumentation.runOnMainSync {
            view.evaluateJavascript(script) {
                result = it
                latch.countDown()
            }
        }
        assertTrue("WebView JavaScript callback timed out", latch.await(5, TimeUnit.SECONDS))
        return result
    }
}
