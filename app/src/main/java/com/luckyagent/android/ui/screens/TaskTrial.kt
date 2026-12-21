package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.TaskSummary
import com.luckyagent.android.data.api.executionSession

internal fun TaskSummary.isTrialRoot(id: String): Boolean =
    this.id == id && id.isNotBlank() && parentId.isNullOrBlank() &&
        origin == TaskOrigin.Unified && status == "completed" && childCount == 0 &&
        "planner" !in metadata && "planner_trace" !in metadata

/** Null locks this visit to Compose. Only presentation fields cross the engine boundary. */
internal fun TaskDetail.trialSnapshot(id: String): Map<String, Any>? {
    val task = root.summary
    if (origin != TaskOrigin.Unified || !task.isTrialRoot(id) || root.children.isNotEmpty() ||
        messages.isNotEmpty() || blackboard.isNotEmpty() || plannerTrace != null ||
        task.progress !in 0.0..1.0 || events.size > 100 ||
        minOf(task.runningChildren, task.completedChildren, task.failedChildren) < 0
    ) return null

    val fields = mapOf(
        "title" to task.description,
        "id" to id,
        "status" to friendlyTaskStatus(task.status),
        "mode" to friendlyTaskMode(task.mode),
        "source" to friendlyTaskSource(task.source),
        "role" to task.role?.takeIf { it.isNotBlank() }?.let(::friendlyTaskRole).orEmpty(),
        "action" to task.status.taskReadableAction(task),
        "input" to task.input.orEmpty(),
        "result" to (result ?: task.result).orEmpty(),
        "error" to task.error.orEmpty(),
    )
    var remaining = 64 * 1024L - fields.values.sumOf { it.length.toLong() }
    if (remaining < 0) return null
    val timeline = events.map { event ->
        if (event.childId != null || (event.taskId.isNotBlank() && event.taskId != id) ||
            !event.error.isNullOrBlank() || event.evidence.isNotEmpty() ||
            event.files.isNotEmpty() || event.tests.isNotEmpty()
        ) return null
        val status = event.status?.takeIf { it.isNotBlank() }?.let { " · " + friendlyTaskStatus(it) }.orEmpty()
        val row = mapOf(
            "title" to friendlyEventType(event.type) + status,
            "body" to event.message.orEmpty(),
            "time" to formatTaskTime(event.time),
        )
        remaining -= row.values.sumOf { it.length.toLong() }
        if (remaining < 0) return null
        row
    }
    return fields + mapOf(
        "progress" to task.progress,
        "running" to task.runningChildren,
        "done" to task.completedChildren,
        "failed" to task.failedChildren,
        "canOpen" to (task.executionSession() != null),
        "events" to timeline,
    )
}
