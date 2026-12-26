package com.luckyagent.android.ui.screens

import org.junit.Assert.*
import org.junit.Test

class ChatWireSnapshotTest {
    private val first = mapOf("key" to "a", "body" to "same")
    private val last = mapOf("key" to "b", "body" to "reply", "guard" to "one")
    private val history = mapOf("rows" to listOf(first, last), "loading" to false)
    private val image = byteArrayOf(1, 2)
    private val base = mapOf(
        "page" to "chat", "history" to history, "thumbnails" to mapOf("img" to image),
        "text" to "", "ack" to 0,
    )

    @Test fun noDeltaForFirstFrameOrOtherPages() {
        assertSame(base, chatWireSnapshot(base, null, 0))
        assertSame(base, chatWireSnapshot(base, base, 0))
        val other = base + ("page" to "sessions")
        assertSame(other, chatWireSnapshot(other, base, 1))
        assertSame(base, chatWireSnapshot(base, other, 1))
    }

    @Test fun editsKeepAckAndDropOnlyUnchangedSections() {
        val edit = base + mapOf("text" to "草稿", "ack" to 9)
        val wire = chatWireSnapshot(edit, base, 4)
        assertEquals(mapOf("page" to "chat", "chatBaseVersion" to 4, "text" to "草稿", "ack" to 9), wire)
        assertEquals(history, base["history"])
    }

    @Test fun changingGuardOrMetadataDoesNotReuseStaleValues() {
        val row = last + ("guard" to "two")
        val update = base + ("history" to mapOf("rows" to listOf(first, row), "loading" to true))
        val wire = chatWireSnapshot(update, base, 7)
        assertEquals(mapOf("rows" to listOf(0, row), "loading" to true), wire["history"])
    }

    @Test fun thumbnailReplacementAndRemovalAreExplicit() {
        for (next in listOf(mapOf("img" to image.copyOf()), emptyMap())) {
            val wire = chatWireSnapshot(base + ("thumbnails" to next), base, 3)
            assertSame(next, wire["thumbnails"])
        }
    }

    @Test fun reorderAndEmptyWindowReplaceMembership() {
        val update = base + ("history" to mapOf("rows" to listOf(last, first)))
        assertEquals(mapOf("rows" to listOf(1, 0)), chatWireSnapshot(update, base, 5)["history"])
        val clear = base + ("history" to mapOf("rows" to emptyList<Any>()))
        assertEquals(clear["history"], chatWireSnapshot(clear, base, 6)["history"])
    }

    @Test fun movingWindowOnlyEncodesNewOrChangedRows() {
        val added = mapOf("key" to "c", "body" to "new")
        val update = base + ("history" to mapOf("rows" to listOf(last, added)))
        assertEquals(mapOf("rows" to listOf(1, added)), chatWireSnapshot(update, base, 2)["history"])
    }
}
