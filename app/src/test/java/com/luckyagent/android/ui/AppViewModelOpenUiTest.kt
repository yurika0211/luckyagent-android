package com.luckyagent.android.ui

import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.asOpenUiDelta
import com.luckyagent.android.data.openui.htmlDataPatch
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.data.openui.openUiNodeKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppViewModelOpenUiTest {
    @Test
    fun attachOpenUiDeltaToBubblesMergesPatchAndPreservesHtml() {
        val initial = """
            {
              "tree_id": "t_math",
              "state": "waiting_input",
              "nodes": [
                {
                  "id": "slider",
                  "type": "WebWidget",
                  "props": {
                    "html": "<div id='plot'>ok</div>",
                    "data_patch": { "a": 1 }
                  }
                }
              ]
            }
        """.trimIndent().let { Json.parseToJsonElement(it).asOpenUiDelta()!! }

        val bubbles = listOf(
            ChatBubble(id = "u1", role = "user", content = "画出二次函数"),
            ChatBubble(id = "a1", role = "assistant", content = "请调整滑块", openUi = initial),
        )

        val patch = OpenUiDelta(
            treeId = "t_math",
            state = "complete",
            patch = true,
            nodes = listOf(
                OpenUiNode(
                    id = "slider",
                    type = "WebWidget",
                    props = Json.parseToJsonElement("""{"data_patch":{"a":3}}""").jsonObject,
                ),
            ),
        )

        val updated = attachOpenUiDeltaToBubbles(bubbles, patch)
        assertNotNull(updated)
        val mergedTree = updated!!.last().openUi!!
        assertFalse(mergedTree.patch)
        assertEquals("complete", mergedTree.state)
        assertEquals("<div id='plot'>ok</div>", mergedTree.nodes.single().htmlSource())
        assertEquals("3", mergedTree.nodes.single().htmlDataPatch()?.jsonObject?.get("a")?.toString())
    }

    @Test
    fun widgetStateStoreEnforcesSessionScopeLruAndSizeCap() {
        val store = OpenUiWidgetStateStore(maxEntries = 64, maxEntryBytes = 64 * 1024)

        assertTrue(store.write("s1", "t1", "w1", """{"step":2}"""))
        assertEquals("""{"step":2}""", store.read("s1", "t1", "w1"))
        assertNull(store.read("s2", "t1", "w1"))

        val oversized = "\"${"x".repeat(65 * 1024)}\""
        assertFalse(store.write("s1", "t1", "too_big", oversized))
        assertNull(store.read("s1", "t1", "too_big"))

        for (i in 1..64) {
            assertTrue(store.write("s1", "t1", "w-$i", """{"i":$i}"""))
        }
        assertEquals(64, store.size())
        // w1 was evicted when 64 newer items were inserted
        assertNull(store.read("s1", "t1", "w1"))
        assertEquals("""{"i":64}""", store.read("s1", "t1", "w-64"))

        store.clearAll()
        assertEquals(0, store.size())
        assertNull(store.read("s1", "t1", "w-64"))
    }

    @Test
    fun endpointChangeSessionCreateAndSocketDisconnectClearInFlightAndStateStore() {
        val store = OpenUiWidgetStateStore()
        assertTrue(store.write("s1", "t1", "w1", """{"k":1}"""))
        val initialState = AppUiState(
            openUiSelection = mapOf(openUiNodeKey("t1", "act1") to "opt1"),
            openUiInFlightTreeIds = setOf("t1", "t2"),
            openUiChartErrors = mapOf(openUiNodeKey("t1", "chart1") to "err"),
            openUiChartError = "err",
            socketState = SocketState.Connected,
        )

        val afterEndpointReset = clearOpenUiOnEndpointChange(initialState, store)
        assertTrue(afterEndpointReset.openUiInFlightTreeIds.isEmpty())
        assertTrue(afterEndpointReset.openUiSelection.isEmpty())
        assertTrue(afterEndpointReset.openUiChartErrors.isEmpty())
        assertNull(afterEndpointReset.openUiChartError)
        assertEquals(0, store.size())
        assertNull(store.read("s1", "t1", "w1"))

        val afterSessionSwitch = clearOpenUiOnSessionSwitch(initialState)
        assertTrue(afterSessionSwitch.openUiInFlightTreeIds.isEmpty())
        assertTrue(afterSessionSwitch.openUiSelection.isEmpty())
        assertTrue(afterSessionSwitch.openUiChartErrors.isEmpty())
        assertNull(afterSessionSwitch.openUiChartError)

        val afterSessionCreate = clearOpenUiOnSessionCreate(initialState)
        assertTrue(afterSessionCreate.openUiInFlightTreeIds.isEmpty())
        assertTrue(afterSessionCreate.openUiSelection.isEmpty())
        assertTrue(afterSessionCreate.openUiChartErrors.isEmpty())
        assertNull(afterSessionCreate.openUiChartError)

        // Connected / Running preserve in-flight trees; Reconnecting / Error / Closed / Idle clear them
        assertEquals(setOf("t1", "t2"), applySocketStateToUi(initialState, SocketState.Running).openUiInFlightTreeIds)
        listOf(SocketState.Reconnecting, SocketState.Error, SocketState.Closed, SocketState.Idle).forEach { down ->
            val updated = applySocketStateToUi(initialState, down)
            assertEquals(down, updated.socketState)
            assertTrue("Expected in-flight trees cleared on $down", updated.openUiInFlightTreeIds.isEmpty())
        }
    }

    @Test
    fun attachOpenUiDeltaSearchesOnlyAfterLastUserAndDoesNotOverwriteCompletedDistinctTree() {
        val completedT1 = OpenUiDelta(
            treeId = "t1",
            state = "complete",
            nodes = listOf(OpenUiNode(id = "n1", type = "Table")),
        )
        val t2 = OpenUiDelta(
            treeId = "t2",
            state = "waiting_input",
            nodes = listOf(OpenUiNode(id = "n2", type = "Markdown")),
        )

        // New user turn with no assistant bubble yet must return null instead of overwriting u1/a1
        val nextTurnNoReply = listOf(
            ChatBubble(id = "u1", role = "user", content = "q1"),
            ChatBubble(id = "a1", role = "assistant", content = "a1", openUi = completedT1),
            ChatBubble(id = "u2", role = "user", content = "q2"),
        )
        assertNull(attachOpenUiDeltaToBubbles(nextTurnNoReply, t2))

        // Completed distinct treeId in the same turn must not be overwritten by non-patch delta
        val sameTurnCompleted = listOf(
            ChatBubble(id = "u1", role = "user", content = "q1"),
            ChatBubble(id = "a1", role = "assistant", content = "a1", openUi = completedT1),
        )
        assertNull(attachOpenUiDeltaToBubbles(sameTurnCompleted, t2))

        // patch == true still matches by treeId even across turns
        val patchT1 = OpenUiDelta(
            treeId = "t1",
            state = "complete",
            patch = true,
            nodes = listOf(OpenUiNode(id = "n1", type = "Table")),
        )
        val patched = attachOpenUiDeltaToBubbles(nextTurnNoReply, patchT1)
        assertNotNull(patched)
        assertEquals("t1", patched!![1].openUi?.treeId)
    }
}
