package com.luckyagent.android.ui.components

import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.ChatBubble
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiSessionTest {
    private val session = OpenUiSession()
    private val address = OpenUiAddress("row", "tree", "widget")
    private fun widget(html: String = "<input>", version: Int = 1, patch: Int = 0) =
        OpenUiNode("widget", "WebWidget", props = buildJsonObject {
            put("html", html)
            put("version", version)
            put("data_patch", patch)
        })

    @Test fun patchesKeepTheLiveDocumentButReplacementOrPolicyChangesCannotInheritIt() {
        val first = session.entry(address, widget()).also(session::register)
        assertSame(first, session.entry(address, widget(patch = 2)))
        listOf(
            widget(html = "<select>"), widget(version = 2), widget().copy(policy = "readonly"),
            widget().copy(type = "Html"), widget().copy(id = "new"),
        ).forEach { assertNotSame(first, session.entry(address, it)) }
        assertNotSame(first, session.entry(address.copy(message = "other"), widget()))
        assertNotSame(first, session.entry(address.copy(tree = "other"), widget()))
        assertNotSame(first, OpenUiSession().entry(address, widget()))
        assertFalse(widget().copy(type = "Chart").samePresentation(widget(patch = 1).copy(type = "Chart")))
    }

    @Test fun removingTheLastPatchRequiresANewDocumentEvenWhenTheFirstFrameHadNone() {
        val bare = OpenUiNode("widget", "WebWidget", props = buildJsonObject {
            put("html", "<input>")
            put("version", 1)
        })
        val entry = session.entry(address, bare).also(session::register)
        val patched = OpenUiDelta("tree", "complete", listOf(widget(patch = 2)))
        session.reconcile(listOf(ChatBubble("row", "assistant", "", openUi = patched)))
        assertSame(entry, session.entry(address, widget(patch = 2)))
        assertNotSame(entry, session.entry(address, bare))
    }

    @Test fun anInterruptedLoadOrEvictionCannotReenableAutomaticCalls() {
        assertTrue(session.firstLoad(address))
        assertFalse(session.firstLoad(address))
        repeat(OpenUiSession.MAX_ENTRIES) { session.firstLoad(address.copy(message = "row-$it")) }
        assertFalse(session.firstLoad(address))
        assertFalse(session.firstLoad(address.copy(message = "new")))
    }

    @Test fun deletionAndBoundedEvictionRetireSnapshotsAndWidgetKeys() {
        val row = ChatBubble("row", "assistant", "", openUi = OpenUiDelta("tree", "complete", listOf(widget())))
        val first = session.entry(address, widget()).also(session::register)
        first.snapshot = "[]"
        session.reconcile(listOf(row))
        assertSame(first, session.entry(address, widget()))
        session.reconcile(emptyList())
        assertNull(first.snapshot)
        val next = session.entry(address, widget()).also(session::register)
        assertTrue(first.storageKey != next.storageKey)
        repeat(OpenUiSession.MAX_ENTRIES) { i ->
            session.register(session.entry(address.copy(message = "row-$i"), widget()))
        }
        assertNotSame(next, session.entry(address, widget()))
    }

    @Test fun retiredJsRouteCannotSubmitOrInvokeAgainstAReusedRow() {
        var writes = 0
        var invokes = 0
        val route = InlinePageBridge()
        val bridge = LuckyOpenUiBridge(
            "tree", "widget", readState = { "state" }, writeState = { writes++; true },
            canSendActionCheck = { true }, onAction = { writes++; true },
            isMainThread = { true }, onInvoke = { _, _, _ -> invokes++ },
        )
        route.current = bridge
        assertTrue(route.canSendAction())
        assertEquals("state", route.restoreState())
        route.detach()
        assertFalse(bridge.canSendAction())
        assertFalse(route.saveState("{}"))
        assertFalse(route.sendAction("{}"))
        route.invoke("1", "listFiles", "{}")
        assertEquals(0, invokes)
        assertEquals(0, writes)
        assertEquals("", route.restoreState())
    }
}
