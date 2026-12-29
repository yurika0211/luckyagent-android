package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.SessionToolTrace
import com.luckyagent.android.data.api.ToolTraceRecord
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.TrajectoryFilter
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolTrajectoryTest {
    private val queued = Json.decodeFromString<ToolTraceRecord>(
        """{"run_id":"r","id":"a","name":"Read","status":"tool_schema_queued","success":false,"result":"kept"}""",
    )
    private val success = queued.copy(id = "b", status = "ok", success = true)
    private val failure = success.copy(id = "c", status = "error", success = false, error = "tool_schema_queued")

    @Test fun treatsQueuedAsNeutralInFiltersCountsAndDetails() {
        val trace = SessionToolTrace(
            sessionId = "s", tools = listOf(queued, success, failure, success.copy(id = "d", status = "pending")),
        )
        val rows = trace.trajectoryRows()
        assertEquals("本次未执行 · 后续调用成功", rows.first().neutralLabel)
        assertEquals("kept", rows.first().record.result)
        assertEquals(false, rows.first().record.success)
        assertNull(rows.first().ok)
        assertEquals(4, rows.count { it.matches(TrajectoryFilter.All) })
        assertEquals(success, rows.single { it.matches(TrajectoryFilter.Success) }.record)
        assertEquals(failure, rows.single { it.matches(TrajectoryFilter.Failure) }.record)
        val state = AppUiState(
            destination = AppDestination.Trajectory,
            settings = ClientSettings(sessionId = "s"),
            trajectory = trace,
        )
        assertTrue(state.requiresNativeWorkspace())
        assertNull(state.workspaceSnapshot())
        val view = insightSnapshot(state)
        assertEquals(1, view["success"])
        assertEquals(1, view["failure"])
        assertEquals(4, view["total"])
        assertFalse(state.copy(trajectory = trace.copy(tools = listOf(success, failure))).requiresNativeWorkspace())
    }

    @Test fun neverConfirmsWithoutExplicitLaterEvidence() {
        for (other in listOf(
            failure, success.copy(status = null), success.copy(success = null), success.copy(success = false),
            success.copy(status = "pending"), success.copy(runId = "other"), success.copy(id = null),
            success.copy(id = "a"), success.copy(name = "read"), success.copy(runId = null),
        )) {
            val rows = SessionToolTrace(tools = listOf(queued, other)).trajectoryRows()
            assertEquals("准备工具 · 本次未执行", rows.first().neutralLabel)
            assertEquals(2, rows.map { it.key }.distinct().size)
        }
        val rows = SessionToolTrace(tools = listOf(success, queued)).trajectoryRows()
        assertEquals("准备工具 · 本次未执行", rows.last().neutralLabel)
    }

    @Test fun legacyDefaultIsDisplayOnlyAndDoesNotCountAsFollowUp() {
        val legacy = ToolTraceRecord(id = "b", name = "Read", runId = "r")
        val rows = SessionToolTrace(tools = listOf(queued, legacy)).trajectoryRows()
        assertEquals("准备工具 · 本次未执行", rows.first().neutralLabel)
        assertEquals(true, rows.last().ok)
        val mixed = SessionToolTrace(tools = listOf(queued, success.copy(id = "a"), success)).trajectoryRows()
        assertEquals("本次未执行 · 后续调用成功", mixed.first().neutralLabel)
    }
}
