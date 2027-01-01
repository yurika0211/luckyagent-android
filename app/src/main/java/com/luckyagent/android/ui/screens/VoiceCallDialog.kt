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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luckyagent.android.ui.components.FullWindowDialog
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.voice.CallAudio
import com.luckyagent.android.voice.CallState
import com.luckyagent.android.voice.VoiceCall
import com.luckyagent.android.voice.formatCallDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun VoiceCallDialog(
    state: AppUiState,
    vm: AppViewModel,
    minimized: Boolean,
    onMinimizedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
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
        minimized = minimized,
        onMinimize = { onMinimizedChange(true) },
        onRestore = { onMinimizedChange(false) },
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
    minimized: Boolean = false,
    onMinimize: () -> Unit = {},
    onRestore: () -> Unit = {},
) {
    val colors = CloverTheme.colors
    val type = MaterialTheme.typography
    val ongoing = call != null && (call.active || call.connecting)
    val compact = LocalConfiguration.current.screenHeightDp <= 470

    // The call and permission launcher are owned by VoiceCallDialog, above this branch.
    // Removing the modal window must never dispose the microphone or redial.
    if (minimized && call != null) {
        Surface(color = colors.surface, contentColor = colors.text) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "返回通话", onClick = onRestore)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (call.active && call.muted) Icons.Outlined.MicOff else Icons.Outlined.Call, null,
                        modifier = Modifier.size(18.dp), tint = colors.accent)
                    Text(
                        when {
                            !call.active -> call.status
                            approvals.isNotEmpty() -> "通话待审批"
                            call.muted -> "已静音"
                            else -> "通话中"
                        },
                        style = type.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    CallDuration(call)
                }
                if (ongoing) {
                    IconButton(onClick = onHangUp) {
                        Icon(Icons.Outlined.CallEnd, "挂断", tint = colors.danger)
                    }
                } else {
                    TextButton(onClick = onHangUp) { Text("关闭") }
                }
            }
        }
        return
    }

    FullWindowDialog(onDismissRequest = onHangUp, dismissOnClickOutside = false) {
        Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.text) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = if (ongoing) onMinimize else onHangUp) {
                        if (ongoing) Icon(Icons.Outlined.KeyboardArrowDown, "缩小通话")
                        else Icon(Icons.Outlined.Close, "关闭")
                    }
                    if (ongoing) Spacer(Modifier.weight(1f)) else {
                        Text("语音通话", style = type.labelLarge, color = colors.textSecondary,
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (call?.active == true) {
                        TextButton(onClick = onInterrupt, colors = ButtonDefaults.textButtonColors(contentColor = colors.textSecondary)) {
                            Icon(Icons.Outlined.FrontHand, null, modifier = Modifier.size(18.dp))
                            Text("打断", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
                Column(
                    Modifier.weight(1f).widthIn(max = 520.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp)
                        .padding(top = if (compact) 0.dp else if (ongoing) 52.dp else 16.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(title, style = type.headlineMedium, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (waiting || call?.connecting == true) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    if (call != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(call.status, style = type.bodyMedium, color = colors.textSecondary,
                                modifier = Modifier.weight(1f, fill = false))
                            CallDuration(call)
                        }
                        call.error?.let { Text(it, color = colors.danger, style = type.bodyMedium) }
                    }
                    if (call?.active == true) {
                        if (call.muted || !call.aec) {
                            Text(
                                if (call.muted) "静音中，麦克风仍在采集，声音不会发送。" else "未检测到回声消除，建议使用耳机。",
                                color = colors.textSecondary, style = type.bodySmall, textAlign = TextAlign.Center,
                            )
                        }
                        if (approvals.isNotEmpty()) ApprovalCards(approvals, onDecision)
                        if (approvalError != null) {
                            Text("审批暂时无法同步，请在聊天页查看。", style = type.bodySmall, color = colors.danger)
                        }
                        Caption("我", call.transcript)
                        Caption("LuckyAgent", call.reply)
                    } else if (call?.connecting != true) {
                        if (denied) {
                            Text("需要麦克风权限才能通话。若系统不再询问，请在应用设置中允许使用麦克风。", style = type.bodyMedium, color = colors.danger)
                        }
                        Text("拨打后会持续采集麦克风声音，语音和回复将交由服务器配置的语音服务处理。转写结果会保存到当前会话。", style = type.bodyMedium)
                        Text("缩小后通话继续，离开当前会话或切到后台会自动挂断。", style = type.bodySmall, color = colors.textSecondary)
                    }
                }
                Row(
                    Modifier.widthIn(max = 420.dp).fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else if (ongoing) 22.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (call?.active == true) {
                        CallControl(if (call.speaker) "关免提" else "免提", Icons.Outlined.VolumeUp,
                            selected = call.speaker) { onSpeaker(!call.speaker) }
                        CallControl("挂断", Icons.Outlined.CallEnd, danger = true, onClick = onHangUp)
                        CallControl(if (call.muted) "开麦" else "静音",
                            if (call.muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            selected = call.muted) { onMute(!call.muted) }
                    } else if (call?.connecting == true) {
                        CallControl("挂断", Icons.Outlined.CallEnd, danger = true, onClick = onHangUp)
                    } else {
                        TextButton(onClick = onHangUp, modifier = Modifier.weight(1f)) { Text("取消") }
                        Button(onClick = onDial, enabled = !waiting, modifier = Modifier.weight(1f)) {
                            Text(if (call == null) "拨打" else "重新拨打")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallDuration(call: CallState) {
    val start = call.connectedAtNanos ?: return
    var elapsed by remember(start) { mutableStateOf(System.nanoTime() - start) }
    LaunchedEffect(start) {
        while (true) {
            val now = System.nanoTime() - start
            elapsed = now
            delay(1_000L - (now / 1_000_000L) % 1_000L)
        }
    }
    Text(
        formatCallDuration(elapsed), maxLines = 1, color = CloverTheme.colors.text,
        style = MaterialTheme.typography.labelLarge,
    )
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
    val isSelected = selected
    val compact = LocalConfiguration.current.screenHeightDp <= 470
    val background = when {
        danger -> colors.danger
        selected -> colors.text
        else -> colors.surfaceAlt
    }
    val tint = when {
        danger -> colors.onDanger
        selected -> colors.surface
        else -> colors.text
    }
    Column(
        Modifier.weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .semantics { if (!danger) this.selected = isSelected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, modifier = Modifier.size(if (compact) 48.dp else 64.dp)
            .background(background, CircleShape).padding(if (compact) 11.dp else 18.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
