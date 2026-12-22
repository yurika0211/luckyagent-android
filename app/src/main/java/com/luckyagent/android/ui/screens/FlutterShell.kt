package com.luckyagent.android.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.components.StartupWaitLimitMs

internal class ShellTrial(context: Context) {
    private val prefs = context.getSharedPreferences("m1_flutter", Context.MODE_PRIVATE)
    var pairing by mutableStateOf(BuildConfig.FLUTTER_TASK_DETAIL && prefs.getBoolean("shell_pairing", false))
        private set
    var navigation by mutableStateOf(BuildConfig.FLUTTER_TASK_DETAIL && prefs.getBoolean("shell_navigation", false))
        private set

    fun updatePairing(enabled: Boolean) {
        if (!BuildConfig.FLUTTER_TASK_DETAIL) return
        pairing = enabled
        prefs.edit().putBoolean("shell_pairing", enabled).apply()
    }

    fun updateNavigation(enabled: Boolean) {
        if (!BuildConfig.FLUTTER_TASK_DETAIL) return
        navigation = enabled
        prefs.edit().putBoolean("shell_navigation", enabled).apply()
    }
}

internal fun pairingSnapshot(state: AppUiState): Map<String, Any> {
    val saved = state.settings.apiBase.isNotBlank() && state.settings.apiKey.isNotBlank()
    val connecting = state.computerLink == ComputerLink.Checking
    val failed = state.computerLink == ComputerLink.Failed || state.healthOk == false
    // Raw connection diagnostics and submitted URL fields may contain credentials.
    val message = state.connectionNotice?.takeIf { it in safePairingNotices }.orEmpty()
    return mapOf(
        "page" to "pairing",
        "saved" to saved,
        "connecting" to connecting,
        "reconnecting" to (saved && (state.computerLink == ComputerLink.Unknown || connecting)),
        "failed" to failed,
        "notice" to (message.ifBlank {
            if (failed && !connecting) "连接未完成。请检查电脑地址和密钥，或重新扫码。" else ""
        }),
        "waitMillis" to StartupWaitLimitMs,
    )
}

private val safePairingNotices = setOf(
    "这张图里没有二维码",
    "这不是 LuckyAgent 配对码",
    "先填写电脑地址和密钥。",
    "地址需要以 http:// 或 https:// 开头，并填写密钥。",
    connectionFailureMessage(null),
    connectionFailureMessage(IllegalStateException("401")),
)

@Composable
internal fun FlutterPairing(
    state: AppUiState,
    trial: ShellTrial,
    current: () -> AppUiState,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
    onSubmit: (String, String) -> Unit,
    onRetry: () -> Unit,
    onUseStandalone: () -> Unit,
) {
    key(state.taskConnection) {
        val context = LocalContext.current
        var editing by remember { mutableStateOf(false) }
        fun active(latest: AppUiState): Boolean =
            trial.pairing && latest.taskConnection == state.taskConnection &&
                needsConnectionSetup(latest.settings, latest.computerLink)
        FlutterTaskHost(
            snapshot = pairingSnapshot(state),
            modifier = Modifier.fillMaxSize(),
            onOpenResult = {},
            onFallback = {
                trial.updatePairing(false)
                android.widget.Toast.makeText(context, "连接引导已切回原版", android.widget.Toast.LENGTH_SHORT).show()
            },
            onAction = action@{ name, _ ->
                val latest = current()
                if (!active(latest)) return@action
                val connecting = latest.computerLink == ComputerLink.Checking
                when (name) {
                    "native" -> trial.updatePairing(false)
                    "pairingRetry" -> onRetry()
                    "pairingScan" -> if (!connecting) onScan()
                    "pairingGallery" -> if (!connecting) onPickQrImage()
                    "pairingManual" -> if (!connecting) editing = true
                    "pairingStandalone" -> if (!connecting) onUseStandalone()
                }
            },
        )
        if (editing) {
            PairingCredentials(
                initialAddress = state.settings.apiBase,
                dismiss = { editing = false },
                confirm = { address, secret ->
                    editing = false
                    val latest = current()
                    if (active(latest) && latest.computerLink != ComputerLink.Checking) onSubmit(address, secret)
                },
            )
        }
    }
}

@Composable
private fun PairingCredentials(
    initialAddress: String,
    dismiss: () -> Unit,
    confirm: (String, String) -> Unit,
) {
    var address by remember { mutableStateOf(initialAddress) }
    var secret by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("手动填写") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    address, { address = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("电脑地址") },
                    placeholder = { Text("http://192.168.x.x:9090") },
                    singleLine = true,
                )
                OutlinedTextField(
                    secret, { secret = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("连接密钥") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = address.isNotBlank() && secret.isNotBlank(),
                onClick = { confirm(address, secret) },
            ) { Text("连接") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}
