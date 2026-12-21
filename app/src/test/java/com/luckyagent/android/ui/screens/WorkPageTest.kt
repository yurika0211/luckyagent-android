package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.AutonomyDashboardResponse
import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.AutonomyWorker
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.BackgroundFilter
import com.luckyagent.android.ui.TaskFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkPageTest {
    @Test fun pollingDoesNotInvalidateVisibleCards() {
        val tasks = AppUiState(
            destination = AppDestination.Tasks, tasks = listOf(TaskSummary(
                id = "active", status = "running", source = "server", mode = "agent", description = "Build",
            )),
        )
        assertEquals(workSnapshot(tasks), workSnapshot(tasks.copy(tasksLoading = true)))
        val board = AppUiState(destination = AppDestination.Background, backgroundDashboard = AutonomyDashboardResponse())
        assertEquals(workSnapshot(board), workSnapshot(board.copy(backgroundLoading = true)))
    }

    @Test fun filteredRunningTaskRetainsProgressWithoutExposingSession() {
        val task = TaskSummary(
            id = "a", source = "server", mode = "agent", status = "running", description = "Build",
            executionSessionId = "private-session", progress = .4,
        )
        val snapshot = workSnapshot(AppUiState(
            destination = AppDestination.Tasks, taskFilter = TaskFilter.Active, taskQuery = "build",
            tasks = listOf(task, task.copy(id = "b", status = "completed"), task.copy(id = "c", description = "Review")),
        ))
        val row = (snapshot["rows"] as List<*>).single() as Map<*, *>
        assertEquals("a", row["id"])
        assertEquals(.4, row["progress"])
        assertEquals(true, row["session"])
        assertFalse(snapshot.toString().contains("private-session"))
    }

    @Test fun boardRetainsMissingWorkerAndHistoricalAssignmentForVisibleTasksOnly() {
        val tasks = listOf(
            AutonomyTaskSummary(id = "a", state = "ready"),
            AutonomyTaskSummary(id = "b", state = "done", assignedTo = "offline"),
        )
        val snapshot = workSnapshot(AppUiState(
            destination = AppDestination.Background, backgroundFilter = BackgroundFilter.Done, backgroundTasks = tasks,
            backgroundDashboard = AutonomyDashboardResponse(
                workers = listOf(AutonomyWorker(id = "busy", currentTaskId = "b", sessionId = "hidden-session")),
            ),
        ))
        val edges = snapshot["edges"] as List<*>
        assertEquals(listOf("worker:offline", "task:b", true), edges.last())
        assertEquals(1, (snapshot["rows"] as List<*>).size)
        assertFalse(snapshot.toString().contains("task:a"))
        assertFalse(snapshot.toString().contains("hidden-session"))
    }
}
