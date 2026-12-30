package com.luckyagent.android.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.luckyagent.android.ui.NavigationGuard
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.api.executionSession
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.traceAttempt
import com.luckyagent.android.ui.traceSuccess
import com.luckyagent.android.ui.components.LocalPageSwitch
import com.luckyagent.android.ui.components.ScreenHeader

// TasksScreen owns its detail visit, including the Compose fallback.
// Do not replace a config editor while it owns an unsaved draft.
internal fun AppUiState.requiresNativeWorkspace(): Boolean = when (destination) {
    // The optional legacy renderer supports only a binary success/failure flag.
    AppDestination.Trajectory -> trajectory?.tools?.any { it.traceAttempt().traceSuccess == null } == true
    AppDestination.Tasks -> selectedTaskId != null
    AppDestination.Background -> selectedBackgroundTask != null && backgroundDetailSnapshot(this) == null
    AppDestination.RuntimeConfig -> runtimeConfigSaving || runtimeConfigDraft != runtimeConfig?.config
    else -> false
}

internal fun AppUiState.workspaceSnapshot(): Map<String, Any>? = when (destination) {
    AppDestination.Tasks -> if (selectedTaskId == null) workSnapshot(this) else null
    AppDestination.Background -> if (selectedBackgroundTask == null) workSnapshot(this) else backgroundDetailSnapshot(this)
    AppDestination.Memory, AppDestination.Trajectory -> if (requiresNativeWorkspace()) null else insightSnapshot(this)
    AppDestination.Settings -> preferencesSnapshot(this)
    AppDestination.RuntimeConfig -> if (requiresNativeWorkspace()) null else editorSnapshot(this)
    AppDestination.Cron, AppDestination.Gateways, AppDestination.Skills, AppDestination.Plugins ->
        if (requiresNativeWorkspace()) null else managementSnapshot(this)
    AppDestination.Chat -> null
}

@Composable
internal fun WorkspaceScreen(
    guard: NavigationGuard,
    state: AppUiState,
    vm: AppViewModel,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
    visible: Boolean = true,
) {
    val destination = state.destination
    val back = { vm.navigate(AppDestination.Chat) }
    @Composable fun Native() {
        when (destination) {
            AppDestination.Cron -> CronScreen(state, vm)
            AppDestination.Gateways -> GatewaysScreen(state, vm)
            AppDestination.Plugins -> PluginsScreen(state, vm)
            AppDestination.Skills -> SkillsScreen(state, vm)
            AppDestination.RuntimeConfig -> RuntimeConfigScreen(state, vm, back, guard = guard, visible = visible)
            AppDestination.Tasks -> TasksScreen(state, vm)
            AppDestination.Background -> BackgroundScreen(state, vm)
            AppDestination.Memory -> MemoryScreen(state, vm)
            AppDestination.Trajectory -> TrajectoryScreen(state, vm)
            AppDestination.Settings -> SettingsScreen(state, vm, back, onScan, onPickQrImage)
            else -> Unit
        }
    }
    if (!BuildConfig.FLUTTER_TASK_DETAIL) {
        Native()
        return
    }

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("m1_flutter", Context.MODE_PRIVATE) }
    val flag = "workspace." + destination.name
    var enabled by remember(flag) { mutableStateOf(prefs.getBoolean(flag, false)) }
    fun setTrial(value: Boolean) {
        prefs.edit().putBoolean(flag, value).apply()
        enabled = value
    }
    val nativeOnly = state.requiresNativeWorkspace()
    if (!enabled || nativeOnly) {
        val switch: @Composable () -> Unit = {
            TextButton(onClick = { setTrial(true) }) { Text("试用 Flutter") }
        }
        // Keep the same composition when an edit changes nativeOnly.
        CompositionLocalProvider(LocalPageSwitch provides if (nativeOnly) null else switch) { Native() }
        return
    }

    val snapshot = state.workspaceSnapshot() ?: return
    val backgroundDetail = snapshot["page"] == "backgroundDetail"
    val cronExecution = destination == AppDestination.Cron && state.cronExecutionId != null
    key(destination, state.taskConnection, state.settings.sessionId, state.selectedBackgroundTaskId) {
        val settingsAction = if (destination == AppDestination.Settings) {
            rememberPreferencesAction(state, vm, onScan, onPickQrImage)
        } else null
        val config = if (destination == AppDestination.RuntimeConfig) {
            rememberConfigControls(state, vm, back, visible)
        } else null
        DisposableEffect(config) {
            guard.intercept = config?.leave
            onDispose { guard.intercept = null }
        }
        val management = if (destination in setOf(
                AppDestination.Cron, AppDestination.Gateways, AppDestination.Plugins, AppDestination.Skills,
            )
        ) rememberManagementControls(state, vm, snapshot) else null
        val inspection = management?.detail ?: config?.detail
        val view = if (inspection == null) snapshot else snapshot + ("inspection" to inspection)
        val backgroundOriginal = state.backgroundMetadataDetail().takeIf { backgroundDetail }
        var showMetadata by remember(backgroundOriginal) { mutableStateOf(false) }
        if (showMetadata && backgroundOriginal != null) {
            WorkspaceOriginalDialog(backgroundOriginal) { showMetadata = false }
        }
        fun handleBack() {
            when {
                config != null -> config.back()
                management?.detail != null -> management.close()
                backgroundDetail -> vm.clearSelectedBackgroundTask()
                cronExecution -> vm.closeCronExecution()
                destination == AppDestination.Cron && state.cronHistoryTaskId != null -> vm.closeCronTaskHistory()
                else -> back()
            }
        }
        BackHandler(enabled = visible && (management?.detail != null || cronExecution ||
            destination == AppDestination.Cron && state.cronHistoryTaskId != null)
        ) { handleBack() }
        val (title, refresh) = when (destination) {
            AppDestination.Tasks -> "任务" to vm::refreshTasks
            AppDestination.Background -> if (backgroundDetail) {
                "后台任务详情" to { state.selectedBackgroundTaskId?.let(vm::selectBackgroundTask); Unit }
            } else "多 agent 画布" to vm::refreshBackground
            AppDestination.Memory -> "记忆" to vm::refreshMemory
            AppDestination.Trajectory -> "本轮轨迹" to vm::refreshTrajectory
            AppDestination.Cron -> when {
                cronExecution -> "定时执行" to vm::refreshCronHistory
                state.cronHistoryTaskId != null -> "执行历史" to vm::refreshCronHistory
                else -> "定时" to vm::refreshCron
            }
            AppDestination.Gateways -> "渠道" to vm::refreshGateways
            AppDestination.Skills -> "技能" to vm::refreshSkills
            AppDestination.Plugins -> "插件" to vm::refreshPlugins
            AppDestination.RuntimeConfig -> "服务器配置" to null
            else -> "基础设置" to null
        }
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("", title, onBack = ::handleBack, actions = {
                TextButton(onClick = { if (config == null) setTrial(false) else config.leave { setTrial(false) } }) { Text("切回原版") }
                if (refresh != null) IconButton(
                    enabled = snapshot["page"] != "management" || snapshot["loading"] != true,
                    onClick = {
                        if (snapshot["page"] != "management" || (vm.taskConnectionMatches(state) &&
                                vm.ui.value.destination == destination && !vm.ui.value.requiresNativeWorkspace())) {
                            if (destination == AppDestination.Plugins) vm.clearPluginOperationError()
                            refresh()
                        }
                    },
                ) { Icon(Icons.Outlined.Refresh, "刷新") }
            })
            FlutterTaskHost(
                snapshot = view,
                onOpenResult = {},
                onFallback = {
                    setTrial(false)
                    Toast.makeText(context, "打开失败，已切回原版", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f).fillMaxSize(),
                overlayBackEnabled = visible,
                onAction = action@{ name, value ->
                    val current = vm.ui.value
                    if (!visible || !enabled || current.destination != destination ||
                        current.taskConnection != state.taskConnection ||
                        current.settings.sessionId != state.settings.sessionId ||
                        current.workspaceSnapshot() != snapshot
                    ) return@action
                    when (destination) {
                        AppDestination.Tasks, AppDestination.Background -> {
                            if (!vm.taskConnectionMatches(state)) return@action
                            if (backgroundDetail) {
                                if (value.isEmpty()) {
                                    when (name) {
                                        "backgroundResult" -> {
                                            current.selectedBackgroundTask?.task?.executionSession()?.let(vm::openBackgroundSession)
                                        }
                                        "backgroundMetadata" -> {
                                            if (backgroundOriginal?.snapshot(current.settings)?.get("protected") == true) {
                                                showMetadata = true
                                            }
                                        }
                                    }
                                }
                            } else handleWorkAction(current, vm, name, value)
                        }
                        AppDestination.Memory, AppDestination.Trajectory -> handleInsightAction(current, vm, name, value)
                        AppDestination.Settings -> settingsAction?.invoke(name, value)
                        AppDestination.RuntimeConfig -> config?.act?.invoke(name, value)
                        AppDestination.Chat -> Unit
                        else -> {
                            if (!vm.taskConnectionMatches(state)) return@action
                            if (name == "native") {
                                setTrial(false)
                                return@action
                            }
                            management?.act?.invoke(name, value)
                        }
                    }
                },
            )
        }
    }
}
