package com.luckyagent.android.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.LocalPageSwitch
import com.luckyagent.android.ui.components.ScreenHeader

internal fun AppUiState.workspaceSnapshot(): Map<String, Any>? = when (destination) {
    AppDestination.Tasks -> if (selectedTaskId == null) workSnapshot(this) else null
    AppDestination.Background -> if (selectedBackgroundTask == null) workSnapshot(this) else null
    AppDestination.Memory, AppDestination.Trajectory -> insightSnapshot(this)
    AppDestination.Settings -> preferencesSnapshot(this)
    else -> null
}

@Composable
internal fun WorkspaceScreen(
    state: AppUiState,
    vm: AppViewModel,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
) {
    val destination = state.destination
    val back = { vm.navigate(AppDestination.Chat) }
    @Composable fun Native() {
        when (destination) {
            AppDestination.Tasks -> TasksScreen(state, vm)
            AppDestination.Background -> BackgroundScreen(state, vm)
            AppDestination.Memory -> MemoryScreen(state, vm)
            AppDestination.Trajectory -> TrajectoryScreen(state, vm)
            AppDestination.Settings -> SettingsScreen(state, vm, back, onScan, onPickQrImage)
            else -> Unit
        }
    }
    if (!BuildConfig.FLUTTER_TASK_DETAIL ||
        (destination == AppDestination.Tasks && state.selectedTaskId != null) ||
        (destination == AppDestination.Background && state.selectedBackgroundTask != null)
    ) {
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
    if (!enabled) {
        val switch: @Composable () -> Unit = {
            TextButton(onClick = { setTrial(true) }) { Text("试用 Flutter") }
        }
        CompositionLocalProvider(LocalPageSwitch provides switch) { Native() }
        return
    }

    val snapshot = state.workspaceSnapshot() ?: return
    key(destination, state.taskConnection, state.settings.sessionId) {
        val settingsAction = if (destination == AppDestination.Settings) {
            rememberPreferencesAction(state, vm, onScan, onPickQrImage)
        } else null
        val (title, refresh) = when (destination) {
            AppDestination.Tasks -> "任务" to vm::refreshTasks
            AppDestination.Background -> "多 agent 画布" to vm::refreshBackground
            AppDestination.Memory -> "记忆" to vm::refreshMemory
            AppDestination.Trajectory -> "本轮轨迹" to vm::refreshTrajectory
            else -> "基础设置" to null
        }
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("", title, onBack = back, actions = {
                TextButton(onClick = { setTrial(false) }) { Text("切回原版") }
                if (refresh != null) IconButton(onClick = refresh) { Icon(Icons.Outlined.Refresh, "刷新") }
            })
            FlutterTaskHost(
                snapshot = snapshot,
                onOpenResult = {},
                onFallback = {
                    setTrial(false)
                    Toast.makeText(context, "打开失败，已切回原版", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f).fillMaxSize(),
                onAction = action@{ name, value ->
                    val current = vm.ui.value
                    if (!enabled || current.destination != destination ||
                        current.taskConnection != state.taskConnection ||
                        current.settings.sessionId != state.settings.sessionId ||
                        current.workspaceSnapshot() != snapshot
                    ) return@action
                    when (destination) {
                        AppDestination.Tasks, AppDestination.Background -> handleWorkAction(current, vm, name, value)
                        AppDestination.Memory, AppDestination.Trajectory -> handleInsightAction(current, vm, name, value)
                        AppDestination.Settings -> settingsAction?.invoke(name, value)
                        else -> Unit
                    }
                },
            )
        }
    }
}
