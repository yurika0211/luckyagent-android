package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.MemoryEntry
import com.luckyagent.android.data.api.MemoryGraphEdge
import com.luckyagent.android.data.api.MemorySearchTrace
import com.luckyagent.android.data.api.MemoryTraceHop
import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.api.ToolTraceRecord
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class InsightPageTest {
    private val record = ToolTraceRecord(name = "search", arguments = "demo")
    private val state = AppUiState(
        destination = AppDestination.Trajectory,
        settings = ClientSettings(sessionId = "s"),
        trajectory = SessionToolTrace(
            sessionId = "s",
            tools = listOf(ToolTraceRecord(id = "x"), record),
            offset = 10,
        ),
        hiddenSessionCards = setOf(sessionCardKey("s", SessionCardKind.Trace, "x")),
    )

    @Test fun preservesOriginalOffsetAfterFilteringHiddenCalls() {
        val data = insightSnapshot(state)
        assertEquals(2, data["total"])
        val row = (data["records"] as List<*>).single() as Map<*, *>
        assertEquals(traceRecordKey(record, 1, 10), row["key"])
    }

    @Test fun ignoresRecordsOutsideCurrentSession() {
        for (id in listOf("", "other")) {
            val changed = state.copy(settings = state.settings.copy(sessionId = id))
            assertFalse(insightSnapshot(changed).containsKey("records"))
        }
    }

    @Test fun memoryVisibilityIsScopedBySessionAndKindAndKeepsGraphIndependent() {
        val memory = state.copy(
            destination = AppDestination.Memory,
            memoryEntries = listOf(MemoryEntry(id = "x")),
            memoryGraphEdges = listOf(MemoryGraphEdge("x", "y")),
            memoryTrace = MemorySearchTrace(hops = listOf(MemoryTraceHop(depth = 2, fromId = "x", toId = "y"))),
        )
        val data = insightSnapshot(memory)
        assertEquals(1, (data["entries"] as List<*>).size)
        val hidden = memory.copy(hiddenSessionCards = setOf(sessionCardKey("s", SessionCardKind.Memory, "x")))
        val filtered = insightSnapshot(hidden)
        assertEquals(emptyList<Any>(), filtered["entries"])
        assertEquals(listOf(listOf("x", "y")), filtered["edges"])
        val trace = filtered["trace"] as Map<*, *>
        assertEquals(2, ((trace["hops"] as List<*>).single() as Map<*, *>)["depth"])
        assertEquals(data["entries"], insightSnapshot(hidden.copy(settings = ClientSettings(sessionId = "other")))["entries"])
    }
}
