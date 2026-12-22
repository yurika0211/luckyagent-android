package com.luckyagent.android.ui

import com.luckyagent.android.data.api.AgentMessage
import com.luckyagent.android.data.api.BlackboardEntry
import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskEvent
import com.luckyagent.android.data.api.TaskNode
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.ui.screens.findDetailNode
import com.luckyagent.android.ui.screens.trialSnapshot
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TaskVisitTest {
    private val summary = TaskSummary(
        id = "a", source = "tool", mode = "single", status = "completed", description = "Title",
        executionSessionId = "private-session", role = "worker-task", input = "Input",
        result = "Result", progress = 1.0, metadata = mapOf("extra" to "private-metadata"),
    )
    private val event = TaskEvent(type = "task.started", message = "Started")
    private val detail = TaskDetail(TaskNode(summary), events = listOf(event), result = "Result")
    private val start = AppUiState(selectedTaskId = "a", taskTrialAllowed = true, taskDetailLoading = true)

    @Test fun snapshotHasOnlyDisplayFieldsAndNoExecutionTarget() {
        val snapshot = requireNotNull(detail.trialSnapshot("a"))
        assertEquals("taskDetail", snapshot["page"])
        assertEquals(false, snapshot["canCancel"])
        assertEquals(true, snapshot["canOpen"])
        assertEquals("Result", snapshot["result"])
        assertEquals("Started", ((snapshot["events"] as List<*>).single() as Map<*, *>)["body"])
        assertFalse(snapshot.toString().contains("private-"))
    }

    @Test fun projectsRunningTreeAndCollaborationWithoutExportingExecutionSessions() {
        val grandchild = TaskNode(summary.copy(id = "nested", parentId = "child"))
        val child = TaskNode(summary.copy(id = "child", parentId = "a"), listOf(grandchild))
        val active = detail.copy(
            root = TaskNode(summary.copy(status = "running", mode = "pipeline"), listOf(child)),
            plannerTrace = JsonObject(emptyMap()),
            blackboard = listOf(BlackboardEntry(key = "status", value = "board note")),
            messages = listOf(AgentMessage(type = "task_assign", from = "planner", to = "worker")),
            events = listOf(event.copy(childId = "child", files = listOf("file"))),
        )
        val snapshot = requireNotNull(active.trialSnapshot("a"))
        assertEquals(true, snapshot["canCancel"])
        assertEquals(true, snapshot["sequential"])
        assertEquals(grandchild, active.root.findDetailNode("0/0"))
        assertNull(active.root.findDetailNode("0/9"))
        assertNull(active.root.findDetailNode("0/../0"))
        listOf("board note", "planner", "file", "nested").forEach {
            assertEquals(true, snapshot.toString().contains(it))
        }
        assertFalse(snapshot.toString().contains("private-"))

        val legacy = TaskNode(summary.copy(origin = TaskOrigin.Legacy, parentId = "root"))
        val legacyDetail = TaskDetail(legacy, origin = TaskOrigin.Legacy)
        assertEquals(true, legacyDetail.trialSnapshot("a")?.get("legacy"))
    }

    @Test fun excludesWrongTaskAndOversizeOrMalformedDetails() {
        listOf(
            summary.copy(id = "b"), summary.copy(origin = TaskOrigin.Legacy),
            summary.copy(progress = Double.NaN), summary.copy(input = "x".repeat(65536)),
        ).forEach { assertNull(detail.copy(root = TaskNode(it)).trialSnapshot("a")) }
        listOf(
            detail.copy(origin = TaskOrigin.Legacy),
            detail.copy(events = listOf(event.copy(taskId = "wrong"))),
            detail.copy(events = List(101) { event }),
        ).forEach { assertNull(it.trialSnapshot("a")) }
    }

    @Test fun ignoresResponsesAfterReentryConnectionChangeOrNewerRequest() {
        listOf(
            start.withoutTask().copy(selectedTaskId = "a"), start.copy(taskConnection = 1),
            start.copy(selectedTaskId = "b"), start.copy(taskRequest = 2),
        ).forEach { assertSame(it, it.finishTaskLoad(start, detail, null, true)) }
        assertFalse(start.settings.sameTaskConnection(start.settings.copy(apiKey = "another-account")))
    }

    @Test fun changingComputerClearsNotificationFocusAndTaskSelection() {
        val before = start.copy(tasks = listOf(summary), focusedWorkCardId = "a", focusedWorkCardBackground = true)
        val after = before.resetTaskConnection()
        assertNull(after.focusedWorkCardId)
        assertFalse(after.focusedWorkCardBackground)
        assertNull(after.selectedTaskId)
        assertEquals(emptyList<TaskSummary>(), after.tasks)
        assertFalse(after.acceptsTaskResponse(before))
    }

    @Test fun pollWaitsForColdSelectionToResolveLegacyOrigin() {
        val loading = start.copy(tasksLoading = true)
        assertEquals(true, loading.awaitingTaskListForSelection())
        assertFalse(loading.copy(tasks = listOf(summary.copy(origin = TaskOrigin.Legacy))).awaitingTaskListForSelection())
        assertFalse(loading.withoutTask().awaitingTaskListForSelection())
        assertFalse(start.awaitingTaskListForSelection())
    }

    @Test fun consecutivePartialRefreshesPreserveLastCompleteDetailAfterFallback() {
        var state = start.finishTaskLoad(start, detail, null, true)
        repeat(2) {
            state = state.finishTaskLoad(state, detail.copy(result = null), null, eligible = true, partial = true)
            assertSame(detail, state.selectedTask)
            assertNotNull(state.taskDetailError)
            assertNull(state.taskTrialSnapshot)
        }
        val updated = detail.copy(result = "Updated")
        val recovered = state.finishTaskLoad(state, updated, null, true)
        assertSame(updated, recovered.selectedTask)
        assertNull(recovered.taskDetailError)
        assertNull(recovered.taskTrialSnapshot)
    }

    @Test fun failedRefreshPreservesPriorDetailAndDisablesTrialUntilReentry() {
        val loaded = start.finishTaskLoad(start, detail, null, true)
        assertNotNull(loaded.taskTrialSnapshot)
        val failed = loaded.finishTaskLoad(loaded, detail.copy(result = null), "error", true)
        assertSame(detail, failed.selectedTask)
        assertEquals("error", failed.taskDetailError)
        assertNull(failed.taskTrialSnapshot)
        assertNull(failed.finishTaskLoad(failed, detail, null, true).taskTrialSnapshot)
    }

    @Test fun disabledOrIneligibleVisitCannotEnterTrialOnRefresh() {
        val native = start.copy(taskTrialAllowed = false)
        assertNull(native.finishTaskLoad(start, detail, null, true).taskTrialSnapshot)
        val oversized = detail.copy(root = TaskNode(summary.copy(input = "x".repeat(65536))))
        val ineligible = start.finishTaskLoad(start, oversized, null, true)
        assertNull(ineligible.finishTaskLoad(ineligible, detail, null, true).taskTrialSnapshot)
    }
}
