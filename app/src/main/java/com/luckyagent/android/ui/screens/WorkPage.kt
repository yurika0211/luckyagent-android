package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.TaskOrigin
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.BackgroundFilter
import com.luckyagent.android.ui.TaskFilter
import com.luckyagent.android.ui.graph.backgroundStatusLabel
import com.luckyagent.android.ui.graph.buildBackgroundBoardGraph

internal fun workSnapshot(state: AppUiState): Map<String, Any> {
    if (state.destination == AppDestination.Tasks) {
        return mapOf(
            "page" to "tasks",
            "query" to state.taskQuery,
            "filter" to state.taskFilter.name,
            "error" to state.tasksError.orEmpty(),
            "loading" to (state.tasksLoading && state.tasks.isEmpty()),
            "empty" to state.tasks.isEmpty(),
            "rows" to visibleTasks(state).map { task ->
                mapOf(
                    "id" to task.id,
                    "title" to task.description.ifBlank { task.id },
                    "status" to friendlyTaskStatus(task.status),
                    "group" to when {
                        task.status.taskNeedsAttention() -> "需要处理"
                        task.status.taskIsActive() -> "进行中"
                        else -> "最近任务"
                    },
                    "completed" to task.status.equals("completed", true),
                    "progress" to task.progress.coerceIn(0.0, 1.0),
                    "session" to (task.executionSession() != null),
                    "meta" to listOfNotNull(
                        friendlyTaskMode(task.mode), friendlyTaskSource(task.source),
                        task.role?.let(::friendlyTaskRole), "legacy".takeIf { task.origin == TaskOrigin.Legacy },
                    ).filter(String::isNotBlank).joinToString(" · "),
                    "note" to task.status.taskReadableAction(task),
                    "metrics" to buildList {
                        if (task.childCount > 0) add("步骤 ${task.completedChildren}/${task.childCount}")
                        if (task.failedChildren > 0) add("失败 ${task.failedChildren}")
                        add(formatTaskTime(task.lastActivityAt))
                    }.joinToString(" · "),
                )
            },
        )
    }
    val dashboard = state.backgroundDashboard
    val tasks = visibleBackgroundTasks(state)
    val graph = buildBackgroundBoardGraph(dashboard, tasks)
    return mapOf(
        "page" to "background",
        "query" to state.backgroundQuery,
        "filter" to state.backgroundFilter.name,
        "error" to listOfNotNull(state.backgroundError, state.backgroundDetailError).joinToString("\n"),
        "loading" to (state.backgroundLoading && dashboard == null && state.backgroundTasks.isEmpty()),
        "opening" to state.backgroundDetailLoading,
        "empty" to state.backgroundTasks.isEmpty(),
        "stopped" to (dashboard?.started == false),
        "pool" to dashboard?.run {
            "Worker ${pool.workerCount} · 忙碌 ${pool.busyWorkers} · 空闲 ${pool.idleWorkers}\n最近心跳 ${formatTaskTime(lastHeartbeat)}"
        }.orEmpty(),
        "heartbeat" to dashboard?.heartbeatEvents.orEmpty().takeLast(3).asReversed().map {
            listOf(
                "${it.mode} · ${formatTaskTime(it.timestamp)}",
                "领取 ${it.tasksPulled} · 完成 ${it.tasksDone} · 失败 ${it.tasksFailed}",
            ).plus(it.actions).joinToString("\n")
        },
        "nodes" to graph.nodes.map { node ->
            mapOf(
                "id" to node.id, "kind" to node.kind.name, "title" to node.title,
                "status" to backgroundStatusLabel(node.status), "subtitle" to node.subtitle,
                "x" to node.position.x.toDouble(), "y" to node.position.y.toDouble(),
                "w" to node.width.toDouble(), "h" to node.height.toDouble(),
                "worker" to node.workerId.orEmpty(),
                "count" to node.worker?.taskCount,
                "current" to node.worker?.currentTaskId.orEmpty(),
                "session" to !node.worker?.sessionId.isNullOrBlank(),
                "task" to node.task?.id,
            )
        },
        "edges" to graph.edges.map { listOf(it.from, it.to, it.historical) },
        "rows" to tasks.map { task ->
            mapOf(
                "id" to task.id,
                "title" to task.title.ifBlank { task.id },
                "status" to backgroundStatusLabel(task.state),
                "session" to (task.executionSession() != null),
                "meta" to listOfNotNull(task.priority.ifBlank { "normal" }, task.assignedTo, task.tags.firstOrNull())
                    .joinToString(" · "),
                "note" to task.blockReason.orEmpty(),
                "description" to task.description,
                "preview" to task.resultPreview.orEmpty(),
                "metrics" to buildList {
                    add("尝试 ${task.attempts}")
                    if (task.retries > 0) add("重试 ${task.retries}")
                    if (task.checkpointPresent) add("已保存检查点")
                    add(formatTaskTime(task.lastActivityAt))
                }.joinToString(" · "),
            )
        },
    )
}

// Resolve all identifiers from current native state. Dart never supplies a target session.
internal fun handleWorkAction(state: AppUiState, vm: AppViewModel, name: String, value: String) {
    val background = state.destination == AppDestination.Background
    if (!background && state.destination != AppDestination.Tasks) return
    when (name) {
        "workQuery" -> if (background) vm.updateBackgroundQuery(value) else vm.updateTaskQuery(value)
        "workFilter" -> if (background) {
            BackgroundFilter.entries.firstOrNull { it.name == value }?.let(vm::setBackgroundFilter)
        } else {
            TaskFilter.entries.firstOrNull { it.name == value }?.let(vm::setTaskFilter)
        }
        "workChat" -> vm.navigate(AppDestination.Chat)
        "workSettings" -> if (background) vm.navigate(AppDestination.Settings)
        "workRetry" -> if (background) vm.refreshBackground() else vm.refreshTasks()
        "workerSession", "workerTask" -> if (background) {
            val worker = state.backgroundDashboard?.workers?.find { it.id == value } ?: return
            if (name == "workerSession") {
                worker.sessionId?.takeIf(String::isNotBlank)?.let(vm::openBackgroundSession)
            } else {
                worker.currentTaskId?.takeIf(String::isNotBlank)?.let { vm.selectBackgroundTask(it) }
            }
        }
        "workOpen", "workResult", "workHide" -> {
            if (value.isBlank()) return
            if (background) {
                val task = visibleBackgroundTasks(state).find { it.id == value } ?: return
                when (name) {
                    "workOpen" -> vm.selectBackgroundTask(value)
                    "workResult" -> task.executionSession()?.let(vm::openBackgroundSession)
                    "workHide" -> vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Background, value)
                }
            } else {
                val task = visibleTasks(state).find { it.id == value } ?: return
                when (name) {
                    "workOpen" -> vm.selectTask(value)
                    "workResult" -> task.executionSession()?.let { vm.openSession(it) }
                    "workHide" -> vm.hideSessionCard(state.settings.sessionId, SessionCardKind.Task, value)
                }
            }
        }
    }
}

internal fun AppUiState.backgroundMetadataDetail(): WorkspaceDetail? =
    selectedBackgroundTask?.task
        ?.takeIf { it.id == selectedBackgroundTaskId && it.metadata.isNotEmpty() }
        ?.let { WorkspaceDetail("元数据", it.metadata.toList()) }

internal fun backgroundDetailSnapshot(state: AppUiState): Map<String, Any>? {
    val task = state.selectedBackgroundTask?.task ?: return null
    if (task.id.isBlank() || task.id != state.selectedBackgroundTaskId ||
        task.operations.size > 100 || task.acceptanceCriteria.size > 100
    ) return null
    val snapshot = mapOf(
        "page" to "backgroundDetail",
        "id" to task.id,
        "title" to task.title.ifBlank { task.id },
        "status" to task.state.ifBlank { "未知" },
        "priority" to task.priority.ifBlank { "normal" },
        "worker" to task.assignedTo.orEmpty(),
        "verified" to task.verified,
        "attempts" to task.attempts,
        "retries" to task.retries,
        "continuations" to task.continuations,
        "description" to task.description,
        "result" to task.result.orEmpty(),
        "error" to task.error.orEmpty(),
        "block" to task.blockReason.orEmpty(),
        "verification" to task.verification.orEmpty(),
        "criteria" to task.acceptanceCriteria.joinToString("\n"),
        "canOpen" to (task.executionSession() != null),
        "session" to task.sessionId.orEmpty(),
        "metadata" to state.backgroundMetadataDetail()?.snapshot(state.settings).orEmpty(),
        "activity" to formatBackgroundTime(task.lastActivityAt),
        "checkpoint" to if (task.checkpointPresent) "已保存 · ${formatBackgroundTime(task.checkpointAt)}" else "没有检查点",
        "loading" to state.backgroundDetailLoading,
        "loadError" to state.backgroundDetailError.orEmpty(),
        "operations" to task.operations.map {
            mapOf(
                "id" to it.id,
                "name" to it.name.ifBlank { it.id },
                "status" to it.state.ifBlank { "未知" },
                "resolvedBy" to it.resolvedBy.orEmpty(),
            )
        },
    )
    return snapshot.takeIf { snapshotTextLength(it) <= 64 * 1024 }
}
