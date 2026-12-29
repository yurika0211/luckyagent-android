package com.luckyagent.android.ui.components

import android.content.Context
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.mergePatch
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.screens.BubbleRow
import com.luckyagent.android.ui.screens.bubbleSurfaceActive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Device observations under the real chat visibility gate. Never keep a reference to an old WebView. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class OpenUiRetentionBenchmarkTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private lateinit var root: View
    private lateinit var session: OpenUiSession
    private val submissions = CopyOnWriteArrayList<String>()
    private var maxParked = 0
    // Count actual constructor/destroy calls, independently of parent visibility and LRU size.
    private var created = 0
    private var destroyed = 0
    private val live get() = created - destroyed
    private var maxSettled = 0
    private var peakLive = 0
    private fun trackedPage(context: Context): WebView = object : WebView(context) {
        private var retired = false
        init {
            created++
            peakLive = maxOf(peakLive, live)
        }
        override fun destroy() {
            check(!retired)
            retired = true
            super.destroy()
            destroyed++
        }
    }

    private val viewsSeen = mutableSetOf<Int>()
    private val documentsSeen = mutableSetOf<String>()
    private val elapsed = mutableListOf<Long>()

    private fun history() = List(144) { index ->
        ChatBubble(
            id = "message-$index", role = "assistant", content = "History row $index",
            openUi = if (index % 12 == 0) card(index) else null,
        )
    }

    private fun showChat(rows: () -> List<ChatBubble>, sessionId: () -> String = { "retention" }) {
        compose.setContent {
            MaterialTheme {
                val bubbles = rows()
                val id = sessionId()
                val current = rememberOpenUiSession(
                    sessionId = id, connection = 1L, bubbles = bubbles, createPage = ::trackedPage,
                )
                SideEffect { session = current }
                val state = rememberLazyListState(initialFirstVisibleItemIndex = 6)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(360.dp).testTag("history"),
                    state = state,
                ) {
                    items(bubbles.size, key = { bubbles[it].id }) { index ->
                        val bubble = bubbles[index]
                        Box(Modifier.heightIn(min = if (bubble.openUi != null) 360.dp else 96.dp)) {
                            BubbleRow(
                                bubble = bubble, surfaceActive = bubbleSurfaceActive(state, bubble.id),
                                avatarFile = "", bubbleOpacity = 100, imageHeaders = emptyMap(),
                                imageBaseUrl = "", onDownload = {}, onQuote = {}, onCopy = {},
                                showAvatar = false, deliverySession = id, openUiSession = current,
                                openUiVisible = { state.layoutInfo.visibleItemsInfo.any { it.key == bubble.id } },
                                onOpenUiStructuredAction = { submissions.add(it.actionId) },
                                onOpenUiInvoke = { /* deliberately leave an RPC pending until disposal */ },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        root = compose.activity.window.decorView
    }

    private fun leaveCard() {
        compose.onNodeWithTag("history").performScrollToIndex(6)
        compose.waitUntil(5_000) { attached().isEmpty() }
        compose.runOnIdle { assertEquals("A hidden page escaped the pool", session.parkedCount, live) }
    }

    @Test
    fun revisitRenderedCardsInLongChat() {
        val rows = history()
        showChat({ rows })
        val window = compose.activity.window
        val frames = mutableListOf<Long>()
        var dropped = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, missing ->
            frames.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
            dropped += missing
        }
        compose.runOnIdle {
            window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        }
        try {
            val startPss = Debug.getPss()
            val cold = visit(0)
            assertEquals("true", js(EDIT))
            awaitEdited()
            val coldPss = Debug.getPss()
            val warm = List(3) {
                // Exercise chat touch routing and force full disposal even after a short fling.
                compose.onNodeWithTag("history").performTouchInput { swipeUp(durationMillis = 320) }
                compose.waitForIdle()
                leaveCard()
                visit(0)
            }
            val warmPss = Debug.getPss()
            val warmViews = viewsSeen.size
            val warmDocuments = documentsSeen.size
            var peakPss = maxOf(startPss, coldPss, warmPss)
            for (index in 12 until rows.size step 12) {
                val fresh = visit(index)
                assertTrue("Another message inherited the edit", !fresh.getBoolean("edited"))
                // Each directly jumped row must already be retired, even if LazyColumn
                // keeps the deactivated slot around for reuse.
                compose.runOnIdle {
                    assertEquals(minOf(index / 12, OpenUiSession.MAX_PARKED), session.parkedCount)
                }
                peakPss = maxOf(peakPss, Debug.getPss())
            }
            val restoreStart = SystemClock.elapsedRealtime()
            val afterPressure = visit(0)
            val restoreMs = awaitEdited() - restoreStart
            val endPss = Debug.getPss()
            peakPss = maxOf(peakPss, endPss)
            val sorted = compose.runOnIdle { frames.sorted() }
            assertTrue("No window frame durations recorded", sorted.isNotEmpty())
            val p95 = sorted[(sorted.size * 95 - 1) / 100] / 1_000_000.0
            Log.i(TAG, "rows=${rows.size} coldMs=${elapsed.first()} warmMs=${elapsed.slice(1..3)} " +
                "warmViews=$warmViews warmDocuments=$warmDocuments warmEdits=${warm.count { it.getBoolean("edited") }} " +
                "sameHeap=${warm.count { it.optBoolean("heap") }} " +
                "pressureReturnMs=${elapsed.last()} pressureEditedMs=$restoreMs maxParked=$maxParked " +
                "created=$created destroyed=$destroyed maxSettled=$maxSettled peakLive=$peakLive " +
                "viewsSeen=${viewsSeen.size} documentsSeen=${documentsSeen.size} " +
                "appPssKiB(start/cold/warm/peakSample/end)=$startPss/$coldPss/$warmPss/$peakPss/$endPss " +
                "frames=${sorted.size} droppedReports=$dropped p95FrameMs=$p95")
            assertTrue(!cold.getBoolean("edited"))
            assertEquals(1, warmViews)
            assertEquals(1, warmDocuments)
            assertTrue(warm.all { it.getBoolean("edited") && it.getBoolean("heap") })
            assertTrue(maxParked in 1..OpenUiSession.MAX_PARKED)
            // One card fits here. A jump may create the incoming page before retiring the old one.
            assertTrue(maxSettled <= OpenUiSession.MAX_PARKED + 1)
            assertTrue(peakLive <= OpenUiSession.MAX_PARKED + 2)
            assertTrue("Expected cold recovery after eviction", !afterPressure.getBoolean("heap"))
            assertTrue("Evicted page is still running", afterPressure.getString("boot") != cold.getString("boot"))
        } finally {
            compose.runOnIdle { window.removeOnFrameMetricsAvailableListener(listener) }
        }
    }

    @Test
    fun parkedWidgetReceivesLatestPatchOnceAndCannotOutliveItsSessionOrMessage() {
        var rows by mutableStateOf(history())
        var sessionId by mutableStateOf("session-a")
        showChat({ rows }, { sessionId })
        val original = visit(0)
        assertEquals("true", js("window.ticks=0; window.clock=setInterval(()=>window.ticks++,20); true"))
        compose.waitUntil(5_000) { (js("window.ticks")?.toIntOrNull() ?: 0) > 0 }
        compose.waitUntil(5_000) { js("window.LuckyOpenUi.canSendAction()") == "true" }
        assertEquals("true", js("window.LuckyOpenUi.sendAction({widget_id:'card',action_id:'choose',label:'Pick'})"))
        compose.waitUntil(5_000) { submissions.size == 1 }
        assertEquals("true", js("""
            window.invoking=true;
            window.LuckyOpenUi.invoke('terminalKill',{task_id:'mock'}).catch(()=>{window.invoking=false});
            true
        """.trimIndent()))
        leaveCard()
        val first = rows.first()
        val originalTree = checkNotNull(first.openUi)
        val parked = compose.runOnIdle {
            val address = OpenUiAddress(first.id, originalTree.treeId, "card")
            checkNotNull(session.entry(address, originalTree.nodes.single()).parked)
        }
        assertEquals("false", evaluate(parked, "window.LuckyOpenUi.canSendAction()"))
        assertEquals("false", evaluate(parked, "window.invoking"))
        val frozen = evaluate(parked, "window.ticks")
        SystemClock.sleep(160)
        assertEquals(frozen, evaluate(parked, "window.ticks"))

        fun update(version: Int, streaming: Boolean) {
            val first = rows.first()
            val tree = checkNotNull(first.openUi)
            val node = OpenUiNode(id = "card", props = buildJsonObject {
                put("data_patch", buildJsonObject { put("revision", version) })
            })
            val next = tree.mergePatch(OpenUiDelta(
                tree.treeId, if (streaming) "streaming" else "complete", listOf(node), patch = true,
            ))
            compose.runOnIdle { rows = listOf(first.copy(streaming = streaming, openUi = next)) + rows.drop(1) }
            compose.waitForIdle()
            assertTrue(attached().isEmpty())
        }

        update(1, streaming = true)
        update(2, streaming = false)
        val patched = visit(0)
        compose.waitUntil(5_000) { js("window.revisions") == "[2]" }
        assertEquals(original.getString("boot"), patched.getString("boot"))
        compose.waitUntil(5_000) { js("window.ticks") != frozen }
        js("clearInterval(window.clock)")
        assertEquals("false", js("window.LuckyOpenUi.sendAction({widget_id:'card',action_id:'auto'})"))
        // A new physical tap can unlock the current binding. Programmatic JS clicks cannot.
        val target = attached().single()
        compose.runOnIdle {
            val xy = IntArray(2)
            target.getLocationInWindow(xy)
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                    xy[0] + 8f, xy[1] + target.height - 8f, 0)
                compose.activity.dispatchTouchEvent(event)
                event.recycle()
            }
        }
        compose.waitUntil(5_000) { js("window.LuckyOpenUi.canSendAction()") == "true" }
        leaveCard()
        visit(0)
        assertEquals("[2]", js("window.revisions"))
        assertEquals("true", js(EDIT))
        leaveCard()
        val previous = session
        compose.runOnIdle { sessionId = "session-b" }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, previous.parkedCount)
            assertEquals(0, live)
        }
        val switched = visit(0)
        assertTrue(switched.getString("boot") != original.getString("boot"))
        assertTrue(!switched.getBoolean("edited"))
        assertEquals("true", js(EDIT))
        leaveCard()
        val beforeDelete = rows
        compose.runOnIdle { rows = rows.drop(1) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(0, session.parkedCount)
            assertEquals(0, live)
            rows = beforeDelete
        }
        val recreated = visit(0)
        assertTrue(recreated.getString("boot") != switched.getString("boot"))
        assertTrue(!recreated.getBoolean("edited"))
        assertEquals("true", js(EDIT))
        leaveCard()
        compose.runOnIdle {
            session.trim()
            assertEquals(0, session.parkedCount)
            assertEquals(0, live)
        }
        val trimmed = visit(0)
        assertTrue(trimmed.getString("boot") != recreated.getString("boot"))
        awaitEdited()
        assertEquals("false", js("window.LuckyOpenUi.sendAction({widget_id:'card',action_id:'replay'})"))
        assertEquals(listOf("choose"), submissions.toList())
    }

    @Test
    fun excessOffscreenTimersReleaseOnlyTheirPageAndRestoreWithoutReplaying() {
        val rows = history()
        showChat({ rows })
        val before = visit(0)
        assertEquals("true", js(EDIT))
        awaitEdited()
        leaveCard()
        val tree = checkNotNull(rows.first().openUi)
        val entry = compose.runOnIdle {
            session.entry(OpenUiAddress(rows.first().id, tree.treeId, "card"), tree.nodes.single())
        }
        compose.waitUntil(5_000) { compose.runOnIdle { entry.snapshot != null } }
        val page = compose.runOnIdle { checkNotNull(entry.parked) }
        assertEquals("true", evaluate(page, """
            window.LuckyOpenUiBridge.discardParked("old-ticket");
            window.ran=0;
            for (let i=0; i<256; i++) {
                setTimeout(() => {
                    window.ran++;
                    window.LuckyOpenUi.sendAction({widget_id:'card',action_id:'delayed'});
                }, 0);
            }
            true
        """.trimIndent()))
        compose.waitUntil(15_000) { compose.runOnIdle { live == 0 } }
        compose.runOnIdle {
            assertEquals(0, session.parkedCount)
            assertTrue(entry.snapshot != null)
        }
        val restored = visit(0)
        assertTrue(restored.getString("boot") != before.getString("boot"))
        awaitEdited()
        assertEquals("false", js("window.LuckyOpenUi.canSendAction()"))
        assertEquals("true", js("typeof window.ran === 'undefined'"))
        assertTrue(submissions.isEmpty())
    }

    @Test
    fun parkedTimersDrainAcrossTurnsWithoutReplayingCancelledOrAutomaticActions() {
        val rows = history()
        showChat({ rows })
        val original = visit(0)
        leaveCard()
        val tree = checkNotNull(rows.first().openUi)
        val entry = compose.runOnIdle {
            session.entry(OpenUiAddress(rows.first().id, tree.treeId, "card"), tree.nodes.single())
        }
        val parked = compose.runOnIdle { checkNotNull(entry.parked) }
        assertEquals("true", evaluate(parked, """
            window.ran=[]; window.firstTurn=-1;
            window.ids=Array.from({length:12}, (_,n) => setTimeout(i=>{
                window.ran.push(i);
                if (i===0) {
                    Promise.resolve().then(()=>window.firstTurn=window.ran.length);
                    clearTimeout(window.ids[9]);
                    window.LuckyOpenUi.sendAction({widget_id:'card',action_id:'delayed'});
                }
            },0,n));
            clearInterval(window.ids[1]);
            true
        """.trimIndent()))
        SystemClock.sleep(350)
        assertEquals("[]", evaluate(parked, "window.ran"))
        val returned = visit(0)
        assertEquals(original.getString("boot"), returned.getString("boot"))
        compose.waitUntil(5_000) { js("window.ran.length") == "10" }
        assertEquals("[0,2,3,4,5,6,7,8,10,11]", js("window.ran"))
        assertTrue(js("window.firstTurn")!!.toInt() in 1..4)
        leaveCard()
        val oldTicket = compose.runOnIdle { entry.generation - 1 }
        evaluate(parked, "window.LuckyOpenUiBridge.discardParked('$oldTicket')")
        assertEquals(original.getString("boot"), visit(0).getString("boot"))
        assertEquals("10", js("window.ran.length"))
        assertTrue(submissions.isEmpty())
    }

    // Includes Compose scroll/settle and the first successful DOM query, not just JS execution.
    private fun visit(index: Int): JSONObject {
        val start = SystemClock.elapsedRealtime()
        compose.onNodeWithTag("history").performScrollToIndex(index)
        var result: JSONObject? = null
        compose.waitUntil(15_000) {
            result = snapshot()
            result?.optInt("row", -1) == index
        }
        val ms = SystemClock.elapsedRealtime() - start
        elapsed.add(ms)
        val document = checkNotNull(result)
        val instance = System.identityHashCode(attached().single())
        viewsSeen.add(instance)
        documentsSeen.add(document.getString("boot"))
        val parked = compose.runOnIdle {
            maxSettled = maxOf(maxSettled, live)
            assertEquals("Unaccounted page at row $index, created=$created destroyed=$destroyed",
                session.parkedCount + 1, live)
            session.parkedCount
        }
        maxParked = maxOf(maxParked, parked)
        Log.i(TAG, "row=$index readyMs=$ms view=$instance parked=$parked live=$live peak=$peakLive dom=$document")
        return document
    }

    private fun attached(): List<WebView> {
        val views = mutableListOf<WebView>()
        instrumentation.runOnMainSync {
            fun scan(view: View) {
                if (view is WebView) views.add(view)
                else if (view is ViewGroup) repeat(view.childCount) { scan(view.getChildAt(it)) }
            }
            scan(root)
        }
        return views
    }

    private fun js(script: String): String? {
        val view = attached().singleOrNull() ?: return null
        return evaluate(view, script)
    }

    private fun evaluate(view: WebView, script: String): String? {
        val latch = CountDownLatch(1)
        var value: String? = null
        instrumentation.runOnMainSync {
            view.evaluateJavascript(script) {
                value = it
                latch.countDown()
            }
        }
        return if (latch.await(2, TimeUnit.SECONDS)) value else null
    }

    private fun awaitEdited(): Long {
        var last: JSONObject? = null
        try {
            compose.waitUntil(5_000) {
                last = snapshot()
                last?.optBoolean("edited") == true
            }
            return SystemClock.elapsedRealtime()
        } finally {
            Log.i(TAG, "editCheck=$last")
        }
    }

    private fun snapshot(): JSONObject? =
        js(SNAPSHOT)?.takeIf { it.startsWith("{") }?.let { JSONObject(it) }

    private fun card(index: Int): OpenUiDelta {
        val html = """
            <input id="entry"><input id="check" type="checkbox">
            <select id="choice"><option>A</option><option>B</option></select>
            <details id="fold"><summary>Details</summary>Reopen me</details>
            <div id="panel" style="height:30px;overflow:auto"><div style="height:240px">Row $index</div></div>
            <script>
              window.retentionRow=$index;
              window.retentionBoot=String(performance.timeOrigin)+'/'+Math.random();
              window.revisions=[];
              window.LuckyOpenUi.onDataPatch(patch => window.revisions.push(patch.revision));
            </script>
        """.trimIndent()
        val node = OpenUiNode("card", "WebWidget", props = buildJsonObject {
            put("html", html)
            put("allow_actions", true)
        })
        return OpenUiDelta("tree-$index", "complete", listOf(node))
    }

    private companion object {
        const val TAG = "OpenUiRetention"
        const val EDIT = """
            (() => {
                const el = id => document.getElementById(id);
                el('entry').value='edited';
                el('check').click();
                el('choice').selectedIndex=1;
                el('fold').open=true;
                el('panel').scrollTop=71;
                window.transientOnly=true;
                el('entry').dispatchEvent(new Event('input',{bubbles:true}));
                el('choice').dispatchEvent(new Event('change',{bubbles:true}));
                return true;
            })()
        """
        const val SNAPSHOT = """
            (() => {
                if (!window.retentionBoot || document.readyState!=='complete') return null;
                const el = id => document.getElementById(id);
                return {row:window.retentionRow, boot:window.retentionBoot, heap:!!window.transientOnly,
                    text:el('entry').value==='edited',checked:el('check').checked,
                    selected:el('choice').selectedIndex,open:el('fold').open,top:el('panel').scrollTop,
                    edited:el('entry').value==='edited' && el('check').checked &&
                        el('choice').selectedIndex===1 && el('fold').open && el('panel').scrollTop>60};
            })()
        """
    }
}
