package com.luckyagent.android.ui

import com.luckyagent.android.data.api.TaskDetail
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.screens.trialSnapshot

internal fun ClientSettings.sameTaskConnection(other: ClientSettings): Boolean =
    apiBase == other.apiBase && apiKey == other.apiKey && useBearer == other.useBearer &&
        connectionMode == other.connectionMode && activeRuntimeEndpointId == other.activeRuntimeEndpointId

internal fun AppUiState.withoutBackgroundTask() = copy(
    selectedBackgroundTaskId = null,
    selectedBackgroundTask = null,
    backgroundDetailLoading = false,
    backgroundDetailError = null,
)

internal fun AppUiState.resetTaskConnection() = withoutTask().withoutBackgroundTask().copy(
    taskConnection = taskConnection + 1,
    // Management rows are actionable by ID. The same ID may exist on another computer.
    cronJobs = emptyList(), cronLoading = false, cronCount = 0, cronRunning = false, cronError = null,
    cronHistoryTaskId = null, cronHistory = emptyList(), cronHistoryLoading = false, cronHistoryError = null,
    cronExecutionId = null, cronExecution = null, cronExecutionLoading = false, cronExecutionError = null,
    cronPopup = null,
    gateways = emptyList(), gatewaysLoaded = false, gatewaysLoading = false, gatewaysJson = null,
    gatewayAction = null, gatewayActionError = null, gatewaysError = null,
    skills = emptyList(), skillsLoading = false, skillsError = null, skillsDir = null, skillsJson = null,
    pluginManager = PluginManagerUiState(),
    runtimeConfig = null, runtimeConfigSchema = null, runtimeConfigDraft = null,
    runtimeConfigEtag = null, runtimeConfigLoading = false, runtimeConfigSaving = false,
    runtimeConfigPreview = null, runtimeConfigError = null, configRevision = configRevision + 1,
    tasks = emptyList(),
    tasksLoading = false,
    tasksError = null,
    backgroundDashboard = null,
    backgroundTasks = emptyList(),
    backgroundLoading = false,
    backgroundError = null,
    memoryStats = null,
    memoryEntries = emptyList(),
    memoryGraphNodes = emptyList(),
    memoryGraphEdges = emptyList(),
    memoryGraphSummary = null,
    memoryLiveTraces = emptyList(),
    memoryTrace = null,
    memoryTraceLoading = false,
    memoryTraceError = null,
    memoryLoading = false,
    memoryError = null,
    memoryQuery = "project",
    memoryTraceQuery = "",
    trajectory = null,
    trajectoryJson = null,
    trajectoryLoading = false,
    trajectoryError = null,
    focusedWorkCardId = null,
    focusedWorkCardBackground = false,
)

internal fun AppUiState.awaitingTaskListForSelection() =
    taskDetailLoading && tasksLoading && selectedTaskId != null && tasks.none { it.id == selectedTaskId }

internal fun AppUiState.withoutTask() = copy(
    taskVisit = taskVisit + 1,
    selectedTaskId = null,
    selectedTask = null,
    taskDetailLoading = false,
    taskDetailError = null,
    taskDetailCancelling = false,
    taskTrialAllowed = false,
    taskTrialSnapshot = null,
)

internal fun AppUiState.acceptsTaskResponse(start: AppUiState) =
    taskConnection == start.taskConnection && selectedTaskId == start.selectedTaskId &&
        taskVisit == start.taskVisit && taskRequest == start.taskRequest

internal fun AppUiState.finishTaskLoad(
    start: AppUiState,
    detail: TaskDetail?,
    error: String?,
    eligible: Boolean = false,
    partial: Boolean = false,
): AppUiState {
    if (!acceptsTaskResponse(start)) return this
    val failure = when {
        error != null -> error
        partial && (selectedTask != null || taskTrialAllowed) -> "部分任务内容读取失败，请刷新重试。"
        else -> null
    }
    val snapshot = if (taskTrialAllowed && eligible && failure == null) {
        detail?.trialSnapshot(selectedTaskId.orEmpty())
    } else null
    return copy(
        selectedTask = if (failure != null && selectedTask != null) selectedTask else detail,
        taskDetailLoading = false,
        taskDetailError = failure,
        taskTrialAllowed = snapshot != null,
        taskTrialSnapshot = snapshot,
    )
}
