package com.luckyagent.android.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.SpeakerPhone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.voice.CallAudio
import com.luckyagent.android.voice.CallState
import com.luckyagent.android.voice.VoiceCall
import kotlinx.coroutines.launch

@Composable
internal fun VoiceCallDialog(state: AppUiState, vm: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val foreground by lifecycle.currentStateFlow.collectAsState()
    val scope = rememberCoroutineScope()
    var call by remember { mutableStateOf<VoiceCall?>(null) }
    var awaitingPermission by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var dialRequested by remember { mutableStateOf(false) }

    fun hangUp() {
        awaitingPermission = false
        dialRequested = false
        call?.close()
        onDismiss()
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) hangUp()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            call?.close()
            if (call != null && vm.chatCurrent(state)) {
                vm.loadHistory(forceSync = true)
                vm.refreshApprovals()
            }
        }
    }

    fun hasMic() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (awaitingPermission) {
            awaitingPermission = false
            denied = !granted
            dialRequested = granted
        }
    }
    // Permission results can arrive before ON_RESUME. A stopped or replaced chat drops the request.
    LaunchedEffect(dialRequested, foreground) {
        if (!dialRequested || lifecycle.currentState != Lifecycle.State.RESUMED) return@LaunchedEffect
        dialRequested = false
        if (!vm.chatCurrent(state) || vm.chatPickerRequests.microphoneOrigin != null) {
            hangUp()
            return@LaunchedEffect
        }
        if (!hasMic()) {
            denied = true
            return@LaunchedEffect
        }
        call?.close()
        val next = VoiceCall(CallAudio(context), state.settings) {
            scope.launch { if (vm.chatCurrent(state)) vm.refreshApprovals() }
        }
        call = next
        next.connect()
    }

    val session = state.settings.sessionId.ifBlank { "android-main" }
    val current = call?.let { key(it) { it.state.collectAsState().value } }
    VoiceCallPanel(
        title = state.sessions.firstOrNull { it.id == session }?.title?.takeIf { it.isNotBlank() } ?: session,
        call = current,
        waiting = awaitingPermission || dialRequested,
        denied = denied,
        approvals = state.pendingApprovals.filter { it.sessionId.isNullOrBlank() || it.sessionId == session },
        approvalError = state.approvalsError,
        onDecision = { request, decision, input ->
            if (vm.chatCurrent(state)) vm.resolveApproval(request, decision, input)
        },
        onDial = {
            val latest = call?.state?.value
            if (!awaitingPermission && !dialRequested && latest?.active != true && latest?.connecting != true) {
                denied = false
                if (hasMic()) dialRequested = true else {
                    awaitingPermission = true
                    requestMic.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        onMute = { call?.mute(it) },
        onSpeaker = { call?.speaker(it) },
        onInterrupt = { call?.interrupt() },
        onHangUp = ::hangUp,
    )
}

@Composable
internal fun VoiceCallPanel(
    title: String,
    call: CallState?,
    waiting: Boolean,
    denied: Boolean,
    approvals: List<PendingApproval>,
    approvalError: String?,
    onDecision: (PendingApproval, String, String) -> Unit,
    onDial: () -> Unit,
    onMute: (Boolean) -> Unit,
    onSpeaker: (Boolean) -> Unit,
    onInterrupt: () -> Unit,
    onHangUp: () -> Unit,
) {
    val colors = CloverTheme.colors
    val type = MaterialTheme.typography
    Dialog(
        onDismissRequest = onHangUp,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(14.dp).heightIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            contentColor = colors.text,
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (waiting || call?.connecting == true) {
                            CircularProgressIndicator(Modifier.size(44.dp).padding(6.dp), strokeWidth = 3.dp)
                        } else {
                            Icon(Icons.Outlined.Call, null, tint = colors.accent,
                                modifier = Modifier.size(44.dp).background(colors.accentSoft, CircleShape).padding(10.dp))
                        }
                        Column {
                            Text("语音通话", style = type.titleLarge)
                            Text(title, style = type.bodySmall, color = colors.textSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (call != null) {
                        Text(call.status, style = type.titleMedium, color = colors.accent)
                        call.error?.let { Text(it, color = colors.danger, style = type.bodyMedium) }
                    }
                    if (call?.active == true) {
                        Text(
                            when {
                                call.muted -> "静音中，麦克风仍在采集，声音不会发送。"
                                !call.aec -> "未检测到回声消除，建议使用耳机。"
                                else -> "可以随时开口打断回复。"
                            },
                            color = colors.textSecondary, style = type.bodyMedium,
                        )
                        if (approvals.isNotEmpty()) ApprovalCards(approvals, onDecision)
                        if (approvalError != null) {
                            Text("审批暂时无法同步，请在聊天页查看。", style = type.bodySmall, color = colors.danger)
                        }
                        Caption("我", call.transcript)
                        Caption("LuckyAgent", call.reply)
                    } else if (call?.connecting != true) {
                        Text("拨打后会持续采集麦克风声音，语音和回复将交由服务器配置的语音服务处理。转写结果会保存到当前会话。", style = type.bodyMedium)
                        Text("回复播放时也能说话。切到后台会自动挂断。", style = type.bodySmall, color = colors.textSecondary)
                        if (denied) {
                            Text("需要麦克风权限才能通话。若系统不再询问，请在应用设置中允许使用麦克风。", style = type.bodyMedium, color = colors.danger)
                        }
                    }
                }
                if (call?.active == true) {
                    Row(Modifier.fillMaxWidth()) {
                        CallControl(if (call.muted) "开麦" else "静音",
                            if (call.muted) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                            selected = call.muted) { onMute(!call.muted) }
                        CallControl(if (call.speaker) "关免提" else "免提", Icons.Outlined.SpeakerPhone,
                            selected = call.speaker) { onSpeaker(!call.speaker) }
                        CallControl("打断", Icons.Outlined.FrontHand, onClick = onInterrupt)
                        CallControl("挂断", Icons.Outlined.CallEnd, danger = true, onClick = onHangUp)
                    }
                } else if (call?.connecting == true) {
                    Button(onClick = onHangUp, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onDanger)) {
                        Text("挂断")
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                        TextButton(onClick = onHangUp) { Text("取消") }
                        Button(onClick = onDial, enabled = !waiting) {
                            Text(if (call == null) "拨打" else "重新拨打")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Caption(label: String, text: String) {
    if (text.isBlank()) return
    val colors = CloverTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surfaceAlt, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.accent)
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        Text(text, modifier = Modifier.heightIn(max = 128.dp).verticalScroll(scroll), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RowScope.CallControl(
    label: String,
    icon: ImageVector,
    selected: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = CloverTheme.colors
    val background = when {
        danger -> colors.danger
        selected -> colors.accent
        else -> colors.surfaceAlt
    }
    val tint = when {
        danger -> colors.onDanger
        selected -> colors.onAccent
        else -> colors.text
    }
    Column(
        Modifier.weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, modifier = Modifier.size(44.dp).background(background, CircleShape).padding(10.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
