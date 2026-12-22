package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.api.TaskNode
import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.data.api.isTerminalTaskStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private const val maxDetailText = 64 * 1024
private const val maxDetailRows = 250
private const val maxTreeDepth = 12

/** Resolve an action against the current native tree without exporting execution sessions. */
internal fun TaskNode.findDetailNode(path: String): TaskNode? {
    if (path.isEmpty() || path.length > maxTreeDepth * 4) return null
    var node = this
    for (segment in path.split('/')) {
        if (segment.any { it !in '0'..'9' }) return null
        val index = segment.toIntOrNull() ?: return null
        node = node.children.getOrNull(index) ?: return null
    }
    return node
}

/** Null keeps malformed or oversized task details in Compose. */
internal fun TaskDetail.trialSnapshot(id: String): Map<String, Any>? {
    val task = root.summary
    if (id.isBlank() || task.id != id || task.origin != origin || task.progress !in 0.0..1.0 ||
        minOf(task.runningChildren, task.completedChildren, task.failedChildren) < 0 ||
        events.size > 100 || events.size.toLong() + blackboard.size + messages.size > maxDetailRows
    ) return null

    var rows = events.size + blackboard.size + messages.size
    fun nodeFields(node: TaskNode, path: String, depth: Int): Map<String, Any>? {
        val child = node.summary
        if (++rows > maxDetailRows || depth > maxTreeDepth ||
            child.id.isBlank() || child.progress !in 0.0..1.0
        ) return null
        val children = node.children.mapIndexed { index, descendant ->
            nodeFields(descendant, "$path/$index", depth + 1) ?: return null
        }
        return mapOf(
            "key" to path,
            "id" to child.id,
            "title" to child.description.ifBlank { child.id },
            "agent" to child.metadata["agent_id"].orEmpty(),
            "status" to friendlyTaskStatus(child.status),
            "source" to friendlyTaskSource(child.source),
            "active" to child.status.taskIsActive(),
            "attention" to child.status.taskNeedsAttention(),
            "progress" to child.progress,
            "result" to child.result.orEmpty(),
            "error" to child.error.orEmpty(),
            "canOpen" to (child.executionSession() != null),
            "children" to children,
        )
    }

    val children = root.children.mapIndexed { index, node ->
        nodeFields(node, index.toString(), 1) ?: return null
    }
    val traceText = task.metadata["planner_trace"]
    val trace = plannerTrace as? JsonObject
        ?: traceText?.takeIf { it.length <= maxDetailText }
            ?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    val planner = if (plannerTrace != null || traceText != null || "planner" in task.metadata) {
        val selected = trace?.get("mode")?.let(::jsonLabel) ?: task.metadata["planned_mode"] ?: task.mode
        val candidates = trace?.get("candidates") as? JsonArray
        if ((candidates?.size ?: 0) > maxDetailRows - rows) return null
        mapOf(
            "selected" to friendlyTaskMode(selected),
            "basis" to trace?.get("decision_basis")?.let(::jsonLabel).orEmpty(),
            "candidates" to candidates.orEmpty().mapNotNull { item ->
                val candidate = item as? JsonObject ?: return@mapNotNull null
                val mode = candidate["mode"]?.let(::jsonLabel).orEmpty()
                mapOf(
                    "mode" to friendlyTaskMode(mode),
                    "selected" to (mode == selected),
                    "weight" to candidate["decision_weight"]?.let(::jsonLabel).orEmpty(),
                    "q" to candidate["mdp_q_value"]?.let(::jsonLabel).orEmpty(),
                )
            },
            "inputs" to ((trace?.get("mdp") as? JsonObject)?.get("state") as? JsonObject)
                ?.entries?.joinToString("\n") { (key, value) -> "${key.replace('_', ' ')}: ${jsonLabel(value)}" }.orEmpty(),
            "full" to (traceText ?: plannerTrace?.let(::jsonLabel)
                ?: task.metadata.filterKeys { it.startsWith("planner") || it.startsWith("mdp") }
                    .entries.joinToString("\n")),
        )
    } else emptyMap()

    val snapshot = mapOf(
        "page" to "taskDetail",
        "title" to task.description.ifBlank { id },
        "id" to id,
        "status" to friendlyTaskStatus(task.status),
        "mode" to friendlyTaskMode(task.mode),
        "sequential" to task.mode.equals("pipeline", ignoreCase = true),
        "source" to friendlyTaskSource(task.source),
        "role" to task.role?.takeIf { it.isNotBlank() }?.let(::friendlyTaskRole).orEmpty(),
        "action" to task.status.taskReadableAction(task),
        "input" to task.input.orEmpty(),
        "result" to (result ?: task.result).orEmpty(),
        "error" to task.error.orEmpty(),
        "progress" to task.progress,
        "running" to task.runningChildren,
        "done" to task.completedChildren,
        "failed" to task.failedChildren,
        "canOpen" to (task.executionSession() != null),
        "canCancel" to !task.status.isTerminalTaskStatus(),
        "legacy" to (origin == TaskOrigin.Legacy),
        "children" to children,
        "planner" to planner,
        "blackboard" to blackboard.map { entry ->
            mapOf("title" to entry.key, "meta" to entry.author.orEmpty(), "body" to entry.value)
        },
        "messages" to messages.map { message ->
            val round = message.payload["round"]?.let(::jsonLabel)
            val title = listOfNotNull(
                friendlyAgentMessageType(message.type), round?.let { "第 $it 轮" },
            ).joinToString(" · ")
            mapOf(
                "title" to title,
                "meta" to listOf(message.from, message.to).filter(String::isNotBlank).joinToString(" → "),
                "body" to agentMessageSummary(message).orEmpty(),
                "time" to formatTaskTime(message.timestamp),
                "thread" to message.correlation,
            )
        },
        "events" to events.map { event ->
            if (event.childId == null && event.taskId.isNotBlank() && event.taskId != id) return null
            val status = event.status?.takeIf { it.isNotBlank() }?.let { " · " + friendlyTaskStatus(it) }.orEmpty()
            mapOf(
                "title" to friendlyEventType(event.type) + status,
                "body" to event.message.orEmpty(),
                "time" to formatTaskTime(event.time),
                "step" to event.childId.orEmpty(),
                "error" to event.error.orEmpty(),
                "evidence" to event.evidence.joinToString("\n"),
                "files" to event.files.joinToString("\n"),
                "tests" to event.tests.joinToString("\n"),
            )
        },
    )
    return snapshot.takeIf { snapshotTextLength(it) <= maxDetailText }
}

internal fun snapshotTextLength(value: Any?): Long = when (value) {
    is String -> value.length.toLong()
    is Map<*, *> -> value.entries.sumOf { snapshotTextLength(it.key) + snapshotTextLength(it.value) }
    is List<*> -> value.sumOf(::snapshotTextLength)
    else -> 0L
}
