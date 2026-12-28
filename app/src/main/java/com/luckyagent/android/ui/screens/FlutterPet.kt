package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyagent.android.data.api.WsEvent
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Each source is valid only for the socket upgrade under which it was observed.
// In particular, neither a warm task cache nor a reconnect notice is a live turn.
internal data class PetEvidence(
    val approvals: String? = null,
    val tasks: String? = null,
    val background: String? = null,
    val turn: PetTurn? = null,
    val lastTask: String? = null,
    val lastBackground: String? = null,
) {
    // A historical completion on the first poll is not a result of the current visit.
    // Remember only work actually seen in progress on this connection.
    fun observeWork(epoch: String, kind: WorkCardKind, cards: List<WorkCard>): PetEvidence {
        val board = kind == WorkCardKind.Background
        val prior = if (board) lastBackground.takeIf { background == epoch } else lastTask.takeIf { tasks == epoch }
        val active = cards.firstOrNull { it.petPhase() == "waiting" }
            ?: cards.firstOrNull { it.petPhase() == "running" }
            ?: cards.firstOrNull { it.petPhase() == "review" }
        val route = active?.route() ?: prior?.takeIf { key ->
            cards.any { it.route() == key && (it.petPhase() == "done" || it.petPhase() == "failed") }
        }
        val retained = turn?.takeUnless { active != null && it.eventId.isNotEmpty() }
        return if (board) copy(background = epoch, lastBackground = route, turn = retained)
            else copy(tasks = epoch, lastTask = route, turn = retained)
    }
}

internal data class PetTurn(val epoch: String, val id: String, val phase: String, val eventId: String = "")

// Called only after the host replay gate. Do not inherit the transcript recovery
// heuristic that can settle a visible turn even for an unknown or missing id.
internal fun petTurn(event: WsEvent, epoch: String, session: String, foreground: String?): PetTurn? {
    val env = event.envelope
    if (foreground.isNullOrBlank() || session != event.sessionId ||
        (!env.sessionId.isNullOrBlank() && session != env.sessionId) ||
        (env.parentId?.takeIf { it.isNotBlank() } ?: env.runId) != foreground
    ) return null
    val body = env.data as? JsonObject
    fun field(name: String) = (body?.get(name) as? JsonPrimitive)?.content?.trim()?.lowercase()
    val state = field("state") ?: field("status")
    val failed = when (val error = body?.get("error")) {
        null, JsonNull -> false
        is JsonPrimitive -> error.content.isNotBlank() && error.content != "false"
        else -> true
    }
    val phase = when (env.type) {
        "stream_end", "assistant_message", "final", "done", "chat_done" -> when {
            state == "cancelled" || state == "canceled" || field("cancelled") == "true" -> "idle"
            !env.error.isNullOrBlank() || state == "failed" || state == "error" ||
                field("success") == "false" || failed -> "failed"
            state == "waiting_input" || state == "waiting_approval" -> "waiting"
            else -> "done"
        }
        "error" -> "failed"
        "cancel", "cancelled" -> "idle"
        "tool", "tool_call", "tool_result", "stream_chunk", "assistant_delta", "delta", "chunk",
        "running", "reasoning" -> "running"
        "ui_delta", "status", "info" -> when (state) {
            "waiting_input", "waiting_approval" -> "waiting"
            "running", "thinking", "executing", "in_progress", "in-progress" -> "running"
            "review", "reviewing" -> "review"
            else -> return null // idle, connected and intermediate UI completion do not prove success
        }
        else -> return null
    }
    val terminal = phase == "done" || phase == "failed"
    val eventId = if (terminal) {
        env.eventId?.takeIf(String::isNotBlank) ?: env.id?.takeIf(String::isNotBlank) ?: "$foreground:$phase"
    } else ""
    return PetTurn(epoch, foreground, phase, eventId)
}

private fun WorkCard.petPhase() = when (status.lowercase()) {
    "blocked", "waiting", "waiting_input", "waiting_approval" -> "waiting"
    "running", "in_progress", "in-progress", "executing" -> "running"
    "review", "reviewing" -> "review"
    "completed", "succeeded", "done" -> "done"
    "failed", "error", "timeout" -> "failed"
    else -> "idle"
}

private fun WorkCard.route() = if (kind == WorkCardKind.Task) "task:$id" else "background:$id"

internal data class PetRuntime(val epoch: String?, val request: String?)

internal fun AppUiState.petCards(evidence: PetEvidence, epoch: String?): List<WorkCard> {
    if (epoch == null) return emptyList()
    return workCardsForSession(
        if (evidence.tasks == epoch) tasks else emptyList(),
        if (evidence.background == epoch) backgroundTasks else emptyList(),
        settings.sessionId,
    ).filter { it.id.isNotBlank() && it.id !in dismissedWorkCardIds &&
        !hiddenSessionCard(hiddenSessionCards, settings.sessionId,
            if (it.kind == WorkCardKind.Task) SessionCardKind.Task else SessionCardKind.Background, it.id)
    }
}

private fun AppUiState.petCard(evidence: PetEvidence, epoch: String?): WorkCard? {
    val cards = petCards(evidence, epoch)
    val focused = cards.firstOrNull { it.id == focusedWorkCardId &&
        (it.kind == WorkCardKind.Background) == focusedWorkCardBackground }
    return cards.firstOrNull { it.petPhase() == "waiting" }
        ?: focused?.takeIf { it.petPhase() == "running" }
        ?: cards.firstOrNull { it.petPhase() == "running" }
        ?: cards.firstOrNull { it.petPhase() == "review" }
        ?: cards.filter { it.route() == evidence.lastTask || it.route() == evidence.lastBackground }
            .maxByOrNull { it.updatedAt }
}

internal fun AppUiState.petSnapshot(
    runtime: PetRuntime,
    evidence: PetEvidence,
    visible: Boolean,
    approvalToken: String? = null,
    card: WorkCard? = petCard(evidence, runtime.epoch),
): Map<String, Any> {
    val local = settings.connectionMode == "standalone"
    val session = if (local) settings.standaloneSessionId else settings.sessionId.ifBlank { "android-main" }
    val epoch = runtime.epoch
    val connected = local || epoch != null && (epoch == evidence.approvals || epoch == evidence.tasks ||
        epoch == evidence.background || epoch == evidence.turn?.epoch)
    val approvals = if (local || epoch == null || evidence.approvals != epoch) 0
        else pendingApprovals.count { it.sessionId == session && it.id.isNotBlank() }
    val turn = evidence.turn?.takeIf { it.epoch == epoch &&
        (it.id == runtime.request || runtime.request == null && it.eventId.isNotEmpty()) }

    val cardPhase = card?.petPhase()
    val chat = destination == AppDestination.Chat
    val phase = when {
        !connected -> "offline"
        local -> if (isResponding) "running" else "idle"
        approvals > 0 || turn?.phase == "waiting" || cardPhase == "waiting" -> "waiting"
        turn?.phase == "running" || cardPhase == "running" -> "running"
        turn?.phase == "review" || cardPhase == "review" -> "review"
        else -> turn?.phase ?: cardPhase ?: "idle"
    }
    val useTurn = turn != null && (turn.phase == phase || approvals > 0 && turn.eventId.isEmpty())
    val target = when {
        !connected || local -> ""
        approvals > 0 -> if (chat && approvalToken == null) "" else "approvals"
        card != null && (cardPhase == "running" || cardPhase == "review" || cardPhase == "waiting") -> card.route()
        useTurn -> if (chat) "tasks" else "chat"
        card != null -> card.route()
        chat -> "tasks"
        else -> ""
    }
    val id = when {
        useTurn -> "run:${turn?.id}"
        card != null && (approvals == 0 || cardPhase == "waiting" || cardPhase == "running" || cardPhase == "review") ->
            card.route()
        else -> ""
    }
    return buildMap {
        put("connectionKey", "$taskConnection:${epoch.orEmpty()}")
        put("sessionId", session)
        put("activeTaskId", id)
        put("phase", phase)
        put("eventId", when {
            phase != "done" && phase != "failed" -> ""
            useTurn -> turn?.eventId.orEmpty()
            else -> "$id:$phase:${card?.updatedAt}"
        })
        put("connected", connected)
        put("pendingApprovalCount", approvals)
        put("visible", visible)
        put("target", target)
        if (approvals > 0 && approvalToken != null) put("approvalToken", approvalToken)
    }
}

@Composable
internal fun rememberPetSnapshot(
    state: AppUiState,
    vm: AppViewModel,
    visible: Boolean,
    approvalToken: String? = null,
): Map<String, Any> {
    val evidence by vm.petEvidence.collectAsStateWithLifecycle()
    val runtime = vm.petRuntime(state)
    val card = remember(
        state.tasks, state.backgroundTasks, state.settings.sessionId, state.dismissedWorkCardIds,
        state.hiddenSessionCards, state.focusedWorkCardId, state.focusedWorkCardBackground,
        evidence.tasks, evidence.background, evidence.lastTask, evidence.lastBackground, runtime.epoch,
    ) { state.petCard(evidence, runtime.epoch) }
    return state.petSnapshot(runtime, evidence, visible, approvalToken, card)
}

// Resolve every tap against current state. A gesture can only navigate, never
// authorize, retry, cancel or submit. In chat, Dart focuses the existing approval.
internal fun AppViewModel.openPetTarget(rendered: Map<String, Any>, value: String) {
    if (value.isEmpty() || rendered["visible"] != true || rendered["target"] != value) return
    val current = ui.value
    val fresh = current.petSnapshot(petRuntime(current), petEvidence.value, true)
    if (fresh["connectionKey"] != rendered["connectionKey"] || fresh["sessionId"] != rendered["sessionId"] ||
        fresh["target"] != value || fresh["activeTaskId"] != rendered["activeTaskId"]) return
    when (value.substringBefore(':')) {
        "tasks" -> navigate(AppDestination.Tasks)
        "chat", "approvals" -> if (current.destination == AppDestination.Tasks) navigate(AppDestination.Chat)
        "task" -> {
            selectTask(value.substringAfter(':'))
            navigate(AppDestination.Tasks)
        }
        "background" -> {
            selectBackgroundTask(value.substringAfter(':'))
            navigate(AppDestination.Background)
        }
    }
}
