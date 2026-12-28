package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.AutonomyTaskSummary
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.WsEnvelope
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class FlutterPetTest {
    private val chat = AppUiState(settings = ClientSettings(sessionId = "s", apiKey = "never-export"))
    private val runtime = PetRuntime("socket/1", null)
    private val fresh = PetEvidence(approvals = "socket/1", tasks = "socket/1", background = "socket/1")
    private fun task(status: String, id: String = "t", session: String = "s") =
        TaskSummary(id, sessionId = session, source = "test", mode = "test", status = status, description = "private")

    private fun frame(type: String, state: String = "", request: String? = "r", session: String = "s") =
        WsEvent("socket", session, WsEnvelope(type = type, parentId = request, eventId = "event",
            data = buildJsonObject { put("state", state) }))

    @Test fun acceptsOnlyExplicitForegroundEvidence() {
        fun phase(event: WsEvent) = petTurn(event, "socket/1", "s", "r")?.phase
        assertEquals("running", phase(frame("tool_call")))
        assertEquals("running", phase(frame("assistant_delta")))
        assertEquals("waiting", phase(frame("ui_delta", "waiting_input")))
        assertEquals("review", phase(frame("status", "reviewing")))
        assertEquals("done", phase(frame("final")))
        assertEquals("done", phase(frame("stream_end")))
        assertEquals("idle", phase(frame("stream_end", "cancelled")))
        assertEquals("failed", phase(frame("stream_end", "failed")))
        val end = frame("stream_end")
        assertEquals("failed", phase(end.copy(envelope = end.envelope.copy(error = "failure"))))
        assertEquals("failed", phase(frame("error")))
        assertEquals("idle", phase(frame("cancelled")))
        assertNull(phase(frame("status", "idle")))
        assertNull(phase(frame("status", "connected")))
        assertNull(phase(frame("ui_delta", "completed")))
        assertNull(phase(frame("done", request = null)))
        assertNull(phase(frame("done", request = "old")))
        assertNull(phase(frame("error", session = "another")))
        assertNull(phase(frame("done").copy(envelope = WsEnvelope("done", parentId = "r", sessionId = "other"))))
    }

    @Test fun stableRunAcrossWaitingAndTerminalWithNoDecisionOrSecret() {
        val waiting = chat.copy(pendingApprovals = listOf(
            PendingApproval("p", "other", sessionId = "other"),
            PendingApproval("p", "ours", sessionId = "s", reason = "private"),
        ))
        val bridge = FlutterApprovals(waiting.pendingApprovals)
        val token = bridge.tokenFor("s")
        assertEquals("ours", bridge.current(requireNotNull(token), waiting.pendingApprovals)?.id)
        assertNull(bridge.tokenFor("unknown"))
        val running = fresh.copy(turn = PetTurn("socket/1", "r", "running"))
        val current = runtime.copy(request = "r")
        val run = chat.petSnapshot(current, running, true)
        val wait = waiting.petSnapshot(current, running, true, token)
        assertEquals("running", run["phase"])
        assertEquals("waiting", wait["phase"])
        assertEquals("approvals", wait["target"])
        assertEquals(token, wait["approvalToken"])
        assertEquals(1, wait["pendingApprovalCount"])
        assertFalse(wait.toString().contains("private"))
        assertFalse(wait.toString().contains("never-export"))
        val ended = fresh.copy(turn = petTurn(frame("done"), "socket/1", "s", "r"))
        val done = chat.petSnapshot(runtime, ended, true)
        assertEquals("done", done["phase"])
        assertEquals("event", done["eventId"])
        assertEquals(run["activeTaskId"], wait["activeTaskId"])
        assertEquals(wait["activeTaskId"], done["activeTaskId"])
        assertEquals(done, chat.petSnapshot(runtime, ended, true))
        assertEquals("idle", chat.petSnapshot(runtime.copy(request = "second"), ended, true)["phase"])
    }

    @Test fun disconnectAndReconnectInvalidateAllPreviousSources() {
        val state = chat.copy(
            tasks = listOf(task("running")),
            pendingApprovals = listOf(PendingApproval("p", "a", sessionId = "s")),
            isResponding = true,
        )
        val previous = fresh.copy(turn = PetTurn("socket/1", "r", "done", "event"))
        val offline = state.petSnapshot(PetRuntime(null, null), previous, true)
        assertEquals("offline", offline["phase"])
        assertEquals("", offline["target"])
        assertEquals("", offline["eventId"])
        val next = runtime.copy(epoch = "socket/2")
        val reconnect = state.petSnapshot(next, previous, true)
        assertEquals("offline", reconnect["phase"])
        assertEquals("", reconnect["activeTaskId"])
        assertEquals(0, reconnect["pendingApprovalCount"])
        assertEquals("", reconnect["eventId"])
        assertNotEquals(offline["connectionKey"], reconnect["connectionKey"])
        val resumed = state.petSnapshot(next, previous.copy(tasks = "socket/2"), false)
        assertEquals("running", resumed["phase"])
        assertEquals(false, resumed["visible"])
    }

    @Test fun taskSelectionStaysInThisSessionEvenWithPinnedWorkAndConcurrentTasks() {
        val tasks = chat.copy(
            destination = AppDestination.Tasks, focusedWorkCardId = "foreign",
            tasks = listOf(task("completed", "foreign", "other"), task("running"), task("review", "review")),
            pendingApprovals = listOf(PendingApproval("p", "ignored", sessionId = "other")),
        )
        val running = tasks.petSnapshot(runtime, fresh, true)
        assertEquals("running", running["phase"])
        assertEquals("task:t", running["target"])
        assertFalse(running.containsKey("approvalToken"))
        val needsInput = tasks.copy(tasks = tasks.tasks + task("blocked", "blocked"))
        val wait = needsInput.petSnapshot(runtime, fresh, true)
        assertEquals("waiting", wait["phase"])
        assertEquals("task:blocked", wait["target"])
        val withFailure = tasks.copy(tasks = listOf(task("failed")))
        assertEquals("idle", withFailure.petSnapshot(runtime, fresh, true)["phase"])
        val tracked = fresh.observeWork("socket/1", WorkCardKind.Task, tasks.petCards(fresh, "socket/1"))
        val settled = tracked.observeWork("socket/1", WorkCardKind.Task, withFailure.petCards(tracked, "socket/1"))
        val failed = withFailure.petSnapshot(runtime, settled, true)
        assertEquals("failed", failed["phase"])
        assertEquals(running["activeTaskId"], failed["activeTaskId"])
        assertEquals("idle", tasks.copy(tasks = listOf(task("cancelled"))).petSnapshot(runtime, fresh, true)["phase"])
        val board = tasks.copy(tasks = emptyList(), backgroundTasks = listOf(
            AutonomyTaskSummary(id = "b", parentSessionId = "s", state = "review"),
        )).petSnapshot(runtime, fresh, true)
        assertEquals("review", board["phase"])
        assertEquals("background:b", board["target"])
    }
}
