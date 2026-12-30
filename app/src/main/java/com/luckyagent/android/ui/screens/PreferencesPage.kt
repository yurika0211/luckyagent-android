package com.luckyagent.android.ui.screens

import android.app.Activity
import android.content.ClipboardManager
import android.content.ClipData
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.app.ActivityCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.notification.ChatNotificationHelper
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.UpdatePhase
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import com.luckyagent.android.ui.theme.cloverFontFamilyLabel
import java.net.URI
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.Serializable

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
                "bearer" to it.useBearer, "keySet" to it.apiKey.isNotBlank(),
                "active" to (it.id == s.activeRuntimeEndpointId),
            )
        },
        "session" to s.sessionId,
        "model" to s.standaloneModel,
        "hasResponse" to (s.connectionMode != "standalone" && !state.healthText.isNullOrBlank()),
        "modelHost" to endpointHost(s.standaloneApiBase),
        "modelKey" to s.standaloneApiKey.isNotBlank(),
        // Raw health responses and connection errors may echo private URLs and API keys.
        "health" to when (state.healthOk) {
            true -> "检查通过"
            false -> "检查失败，请核对网络、地址和密钥"
            null -> "暂无检查结果"
        },
        "background" to s.chatBackgroundFile.isNotBlank(),
        "avatar" to s.avatarFile.isNotBlank(),
        "busy" to state.appearanceBusy,
        "dim" to s.chatBackgroundDim,
        "composer" to s.composerOpacity,
        "bubble" to s.bubbleOpacity,
        "chrome" to s.chromeOpacity,
        "card" to s.cardOpacity,
        "drawer" to s.drawerOpacity,
        "recap" to s.recapOpacity,
        "notifyChat" to s.notifyOnChatCompleted,
        "notifyCron" to s.notifyOnCron,
        "notifySubagent" to s.notifyOnSubagent,
        "notifyBackground" to s.notifyOnBackground,
        "notifyProgress" to s.notifyOnProgress,
        "release" to state.update.latest?.release?.tagName.orEmpty(),
        "notes" to state.update.latest?.release?.body.orEmpty().trim().take(180),
        "downloadAllowed" to (BuildConfig.BUILD_TYPE == "release"),
        "installBlocked" to (state.update.installBlockReason != null),
        "font" to cloverFontFamilyLabel(s.fontFamily),
        "fontPercent" to kotlin.math.round(s.fontScale * 100).toInt(),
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

internal fun ClientSettings.preferenceChange(name: String, value: String): ClientSettings? {
    val flag = value.toBooleanStrictOrNull()
    val percent = value.toIntOrNull()?.takeIf { it in 0..100 }
    return when (name) {
        "session" -> copy(sessionId = value.trim().ifEmpty { "android-main" })
        "font" -> copy(
            fontFamily = value.takeIf {
                it == FONT_FAMILY_WENKAI || it == FONT_FAMILY_SERIF || it == FONT_FAMILY_SANS
            } ?: return null,
        )
        "fontPercent" -> copy(fontScale = (value.toIntOrNull()?.takeIf { it in 85..135 } ?: return null) / 100f)
        "composer" -> copy(composerOpacity = percent ?: return null)
        "bubble" -> copy(bubbleOpacity = percent ?: return null)
        "chrome" -> copy(chromeOpacity = percent ?: return null)
        "card" -> copy(cardOpacity = percent ?: return null)
        "drawer" -> copy(drawerOpacity = percent ?: return null)
        "recap" -> copy(recapOpacity = percent ?: return null)
        "notifyChat" -> copy(notifyOnChatCompleted = flag ?: return null)
        "notifyCron" -> copy(notifyOnCron = flag ?: return null)
        "notifySubagent" -> copy(notifyOnSubagent = flag ?: return null)
        "notifyBackground" -> copy(notifyOnBackground = flag ?: return null)
        "notifyProgress" -> copy(notifyOnProgress = flag ?: return null)
        "diagnostics" -> copy(performanceDiagnosticsEnabled = flag ?: return null)
        "wifiOnly" -> if (performanceDiagnosticsEnabled) copy(performanceDiagnosticsWifiOnly = flag ?: return null) else null
        else -> null
    }
}

@Serializable
internal data class EndpointEdit(val id: String, val name: String, val bearer: Boolean)

internal fun ClientSettings.endpointEdit(value: String, adding: Boolean): RuntimeEndpoint? {
    val edit = runCatching { Json.decodeFromString<EndpointEdit>(value) }.getOrNull() ?: return null
    val original = if (adding && edit.id.isEmpty()) {
        RuntimeEndpoint(UUID.randomUUID().toString(), "", "")
    } else if (!adding && edit.id.isNotBlank()) {
        runtimeEndpoints.singleOrNull { it.id == edit.id } ?: return null
    } else return null
    return original.copy(name = edit.name, useBearer = edit.bearer)
}

@Composable
private fun CredentialDialog(
    endpoint: RuntimeEndpoint,
    model: Boolean,
    dismiss: () -> Unit,
    save: (RuntimeEndpoint) -> Unit,
) {
    var base by remember { mutableStateOf(endpoint.apiBase) }
    var token by remember { mutableStateOf(endpoint.apiKey) }
    var socket by remember { mutableStateOf(endpoint.wsUrl) }
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (model) "独立模型" else endpoint.name.ifBlank { "电脑连接" }) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(base, { base = it }, label = { Text(if (model) "模型 URL" else "API 地址") }, singleLine = true)
                OutlinedTextField(
                    token, { token = it }, label = { Text("API 密钥") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (!model) OutlinedTextField(socket, { socket = it }, label = { Text("WebSocket 地址（选填）") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = base.isNotBlank() && (!model || token.isNotBlank()),
                onClick = { save(endpoint.copy(apiBase = base.trim(), apiKey = token.trim(), wsUrl = socket.trim())) },
            ) { Text(if (model) "保存并检查" else "保存连接") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

@Composable
private fun LocalPreview(name: String, state: AppUiState, close: () -> Unit) {
    val context = LocalContext.current
    val settings = state.settings
    val title = when (name) {
        "response" -> "服务响应原文"
        "notificationStatus" -> "定时通知状态"
        else -> "背景与头像"
    }
    AlertDialog(
        onDismissRequest = close,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                when (name) {
                    "response" -> Text(state.healthText.orEmpty())
                    "notificationStatus" -> {
                        val capability = ChatNotificationHelper(context).cronNotificationCapability()
                        fun status(enabled: Boolean) = if (enabled) "开" else "关"
                        Text("定时消息：${status(settings.notifyOnCron)}")
                        Text("系统通知权限：${status(capability.notificationsEnabled)}")
                        Text("定时渠道：${status(capability.channelEnabled)}")
                    }
                    "preview" -> {
                        for ((fileName, selected, label) in listOf(
                            Triple(AppearanceStore.BACKGROUND_FILE, settings.chatBackgroundFile, "聊天背景"),
                            Triple(AppearanceStore.AVATAR_FILE, settings.avatarFile, "头像"),
                        )) {
                            val file = AppearanceStore.file(context, fileName)
                            if (selected == fileName && file.isFile) {
                                Text(label)
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(file)
                                        .memoryCacheKey(file.absolutePath + file.lastModified()).build(),
                                    contentDescription = label,
                                    modifier = Modifier.size(if (fileName == AppearanceStore.AVATAR_FILE) 64.dp else 144.dp),
                                    contentScale = ContentScale.Crop,
                                )
                            } else Text("${label}使用默认设置")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("完成") } },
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
    val update = state.update
    val background = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { vm.setChatBackground(it) } }
    val avatar = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { vm.setAvatar(it) } }
    fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 33 && context is Activity) {
            ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }
    var editing by remember(settings) { mutableStateOf<RuntimeEndpoint?>(null) }
    var preview by remember(settings) { mutableStateOf("") }
    if (preview.isNotEmpty()) LocalPreview(preview, state) { preview = "" }
    editing?.let { endpoint ->
        val model = endpoint.id.isEmpty()
        CredentialDialog(endpoint, model, { editing = null }) { saved ->
            val current = vm.ui.value
            if (current.destination == state.destination && current.settings == settings && editing == endpoint) {
                if (model) vm.saveStandaloneSettings(saved.apiBase, saved.apiKey, saved.name)
                else vm.saveRuntimeEndpoint(saved)
            }
            editing = null
        }
    }

    return action@{ name, value ->
        if (preview.isNotEmpty() || editing != null || vm.ui.value.settings != settings) return@action
        when (name) {
            "modelCredentials" -> editing = RuntimeEndpoint("", value, settings.standaloneApiBase, settings.standaloneApiKey)
            "saveModel" -> if (settings.standaloneApiBase.isNotBlank() && settings.standaloneApiKey.isNotBlank()) {
                vm.saveStandaloneSettings(settings.standaloneApiBase, settings.standaloneApiKey, value)
            }
            "runtime" -> if (settings.connectionMode == "standalone") vm.useRuntimeConnection()
            "standalone" -> if (settings.connectionMode != "standalone") vm.useStandaloneConnection()
            "preview", "notificationStatus" -> preview = name
            "response" -> if (settings.connectionMode != "standalone" && !state.healthText.isNullOrBlank()) preview = name
            "probe" -> if (settings.connectionMode != "standalone") vm.probeHealth()
            "reconnect" -> if (settings.connectionMode != "standalone") vm.connectSocket(force = true)
            "copySession" -> if (settings.sessionId.isNotBlank()) {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("luckyagent-session-id", settings.sessionId))
            }
            "scan" -> onScan()
            "pickQr" -> onPickQrImage()
            "add", "edit" -> editing = settings.endpointEdit(value, adding = name == "add")
            "saveEndpoint" -> settings.endpointEdit(value, adding = false)?.let(vm::saveRuntimeEndpoint)
            "switch", "delete" -> {
                if (settings.runtimeEndpoints.singleOrNull { it.id == value } == null) return@action
                if (name == "switch" && value != settings.activeRuntimeEndpointId) vm.activateRuntimeEndpoint(value)
                if (name == "delete" && settings.runtimeEndpoints.size > 1) vm.deleteRuntimeEndpoint(value)
            }
            "collecting" -> {
                val enabled = value.toBooleanStrictOrNull() ?: return@action
                if (settings.performanceDiagnosticsEnabled && state.performanceDiagnosticsActive != enabled) {
                    if (enabled) vm.startPerformanceDiagnostics() else vm.stopPerformanceDiagnostics()
                }
            }
            "permission" -> requestPermission()
            "pickBackground", "pickAvatar" -> if (!state.appearanceBusy) {
                val picker = if (name == "pickBackground") background else avatar
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            }
            "clearBackground" -> if (!state.appearanceBusy && settings.chatBackgroundFile.isNotBlank()) vm.setChatBackground(null)
            "clearAvatar" -> if (!state.appearanceBusy && settings.avatarFile.isNotBlank()) vm.setAvatar(null)
            "dim" -> if (settings.chatBackgroundFile.isNotBlank()) {
                value.toIntOrNull()?.takeIf { it in 0..70 }?.let(vm::setChatBackgroundDim)
            }
            "checkUpdate" -> if (update.phase in listOf(UpdatePhase.Idle, UpdatePhase.UpToDate, UpdatePhase.Error)) vm.checkForUpdates()
            "download" -> if (update.phase == UpdatePhase.Available && BuildConfig.BUILD_TYPE == "release") vm.downloadUpdate()
            "openRelease" -> if (update.phase == UpdatePhase.Available) vm.openReleasePage()
            "cancelDownload" -> if (update.phase == UpdatePhase.Downloading) vm.cancelUpdateDownload()
            "install" -> if (update.phase == UpdatePhase.ReadyToInstall && update.installBlockReason == null) vm.installUpdate()
            else -> {
                if (settings.preferenceChange(name, value) == null) return@action
                vm.updateSettings { it.preferenceChange(name, value) ?: it }
                if (name.startsWith("notify") && name != "notifyProgress" && value == "true") requestPermission()
            }
        }
    }
}
