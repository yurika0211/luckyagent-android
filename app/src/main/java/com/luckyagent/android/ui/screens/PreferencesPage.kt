package com.luckyagent.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import java.net.URI
import java.util.UUID

// URLs may include credentials in user info, paths or query parameters.
private fun endpointHost(address: String): String = runCatching {
    val uri = URI(address)
    val host = uri.host ?: return ""
    if (uri.port < 0) host else "$host:${uri.port}"
}.getOrDefault("")

internal fun preferencesSnapshot(state: AppUiState): Map<String, Any> {
    val s = state.settings
    val missing = s.apiBase.isBlank()
    return mapOf(
        "page" to "settings",
        "connection" to connectionStatusLabel(state.socketState, state.isResponding, missing),
        "warning" to if (connectionNeedsAction(state.socketState, missing)) connectionFailureLine(missing) else "",
        "standalone" to (s.connectionMode == "standalone"),
        "auth" to when {
            s.apiKey.isBlank() -> "没有密钥"
            s.useBearer -> "Bearer"
            else -> "X-API-Key"
        },
        "endpoints" to s.runtimeEndpoints.map {
            mapOf(
                "id" to it.id,
                "name" to it.name,
                "host" to endpointHost(it.apiBase),
                "active" to (it.id == s.activeRuntimeEndpointId),
            )
        },
        "session" to s.sessionId,
        "font" to if (s.fontFamily == "serif") "典雅衬线" else "现代无衬线",
        "fontPercent" to (s.fontScale * 100).toInt(),
        "notifications" to listOf(
            s.notifyOnChatCompleted, s.notifyOnCron, s.notifyOnSubagent, s.notifyOnBackground, s.notifyOnProgress,
        ).count { it },
        "diagnostics" to s.performanceDiagnosticsEnabled,
        "wifiOnly" to s.performanceDiagnosticsWifiOnly,
        "collecting" to state.performanceDiagnosticsActive,
        "currentVersion" to state.update.currentVersion,
        "updatePhase" to state.update.phase.name,
        "progress" to (state.update.downloadProgress ?: 0),
    )
}

@Composable
internal fun rememberPreferencesAction(
    state: AppUiState,
    vm: AppViewModel,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
): (String, String) -> Unit {
    val context = LocalContext.current
    val settings = state.settings
    var panel by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    var deleting by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    val close = { panel = "" }

    editing?.let { endpoint ->
        RuntimeEndpointDialog(endpoint, onDismiss = { editing = null }) {
            vm.saveRuntimeEndpoint(it)
            editing = null
        }
    }
    deleting?.let { endpoint ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除连接？") },
            text = { Text("从本机移除“${endpoint.name}”。") },
            confirmButton = {
                TextButton(onClick = {
                    if (settings.runtimeEndpoints.size > 1 && endpoint in settings.runtimeEndpoints) {
                        vm.deleteRuntimeEndpoint(endpoint.id)
                    }
                    deleting = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
    if (panel == "session") {
        var draft by remember(settings.sessionId) { mutableStateOf(settings.sessionId) }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("切换会话") },
            text = {
                OutlinedTextField(draft, { draft = it }, label = { Text("会话 ID") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateSettings { it.copy(sessionId = draft.trim()) }
                    close()
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = close) { Text("取消") } },
        )
    } else if (panel.isNotEmpty()) {
        // Reuse Android controls for permission requests, pickers, sensitive fields and APK installation.
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                modifier = Modifier.padding(12.dp).fillMaxWidth().heightIn(max = 720.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Column {
                    TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) { Text("完成") }
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        when (panel) {
                            "standalone" -> StandaloneConnectionCard(settings, vm)
                            "appearance" -> SettingsAppearanceCard(state, vm)
                            "notifications" -> SettingsNotificationsCard(state, vm)
                            "live" -> SettingsLiveCard(state, vm)
                            "update" -> SettingsUpdateCard(state, vm)
                        }
                    }
                }
            }
        }
    }

    return action@{ name, value ->
        if (panel.isNotEmpty() || editing != null || deleting != null) return@action
        when (name) {
            "standalone", "appearance", "notifications", "live", "update", "session" -> panel = name
            "probe" -> {
                vm.probeHealth()
                panel = "live"
            }
            "reconnect" -> vm.connectSocket(force = true)
            "copySession" -> if (settings.sessionId.isNotBlank()) {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("luckyagent-session-id", settings.sessionId))
            }
            "scan" -> onScan()
            "pickQr" -> onPickQrImage()
            "add" -> editing = RuntimeEndpoint(id = UUID.randomUUID().toString(), name = "", apiBase = "")
            "edit", "switch", "delete" -> {
                val endpoint = settings.runtimeEndpoints.firstOrNull { it.id == value } ?: return@action
                when (name) {
                    "edit" -> editing = endpoint
                    "switch" -> if (value != settings.activeRuntimeEndpointId) vm.activateRuntimeEndpoint(value)
                    "delete" -> if (settings.runtimeEndpoints.size > 1) deleting = endpoint
                }
            }
            "diagnostics", "wifiOnly", "collecting" -> {
                val enabled = value.toBooleanStrictOrNull() ?: return@action
                when (name) {
                    "diagnostics" -> vm.updateSettings { it.copy(performanceDiagnosticsEnabled = enabled) }
                    "wifiOnly" -> if (settings.performanceDiagnosticsEnabled) {
                        vm.updateSettings { it.copy(performanceDiagnosticsWifiOnly = enabled) }
                    }
                    "collecting" -> if (settings.performanceDiagnosticsEnabled && state.performanceDiagnosticsActive != enabled) {
                        if (enabled) vm.startPerformanceDiagnostics() else vm.stopPerformanceDiagnostics()
                    }
                }
            }
        }
    }
}
