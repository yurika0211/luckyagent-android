package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.components.StartupPhase
import com.luckyagent.android.ui.components.StartupReconcileBar
import com.luckyagent.android.ui.components.StartupWait
import com.luckyagent.android.ui.theme.CloverTheme

@Composable
fun FirstConnectionScreen(
    state: AppUiState,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
    onSubmit: (String, String) -> Unit,
    onRetry: () -> Unit,
    onUseStandalone: () -> Unit,
    onTryFlutter: (() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    var manual by rememberSaveable { mutableStateOf(state.settings.apiKey.isNotBlank()) }
    var address by rememberSaveable(state.settings.apiBase) {
        mutableStateOf(state.settings.apiBase.takeUnless { it.isBlank() }.orEmpty())
    }
    var key by rememberSaveable { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val probing = state.computerLink == ComputerLink.Checking
    val failed = state.computerLink == ComputerLink.Failed
    // A cold start with a saved address and key is reconnecting, not first setup.
    // Show the wait instead of flashing the form until the check finishes. Once the
    // form has been on screen (failure, timeout, or a fresh setup), keep it.
    var formShown by rememberSaveable { mutableStateOf(false) }
    val saved = state.settings.apiBase.isNotBlank() && state.settings.apiKey.isNotBlank()
    val reconnecting = !formShown && saved &&
        (state.computerLink == ComputerLink.Unknown || probing)
    var retries by rememberSaveable { mutableIntStateOf(0) }
    // Once the wait offers a way out, a retry must not hide it for another 8 seconds.
    var waitOfferShown by rememberSaveable { mutableStateOf(false) }
    if (reconnecting) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            // The phase does not change on retry, so the key restarts the wait timer.
            key(retries) {
                StartupWait(
                    phase = StartupPhase.Connecting,
                    next = StartupPhase.SessionsNext,
                    onWaitLimitReached = { waitOfferShown = true },
                )
            }
            if (waitOfferShown) {
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { retries++; onRetry() }) { Text("重试") }
                        TextButton(onClick = { formShown = true }) { Text("改地址或扫码") }
                    }
                    onTryFlutter?.let { TextButton(onClick = it) { Text("试用 Flutter 连接引导") } }
                }
            }
        }
        return
    }
    LaunchedEffect(Unit) { formShown = true }
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("连接电脑", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "先扫电脑上的配对码，或填写地址和密钥。连上之后才能发消息。",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onScan, enabled = !probing, modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                Text("扫码")
            }
        }
        TextButton(onClick = onPickQrImage, enabled = !probing, modifier = Modifier.fillMaxWidth()) {
            Text("从相册选择配对码")
        }
        if (!manual) {
            TextButton(onClick = { manual = true }, enabled = !probing, modifier = Modifier.fillMaxWidth()) {
                Text("手动填写")
            }
        } else {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("电脑地址") },
                placeholder = { Text("http://192.168.x.x:9090", fontFamily = FontFamily.Monospace) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                singleLine = true,
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("连接密钥") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showKey) "隐藏密钥" else "显示密钥",
                        )
                    }
                },
            )
            Button(
                onClick = { onSubmit(address, key) },
                enabled = !probing && address.isNotBlank() && key.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("连接") }
        }
        if (probing) {
            StartupReconcileBar(StartupPhase.Connecting)
        }
        if (failed) {
            Text(
                state.connectionNotice ?: "没能连上这台电脑。可以重试、改地址或重新扫码。",
                color = colors.danger,
                style = MaterialTheme.typography.bodyMedium,
            )
            state.healthText?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onRetry, enabled = !probing) { Text("重试") }
            TextButton(onClick = { manual = true }, enabled = !probing) { Text("改地址") }
            TextButton(onClick = onScan, enabled = !probing) { Text("重新扫码") }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onUseStandalone, enabled = !probing) { Text("不用电脑，直接问模型") }
        onTryFlutter?.let { TextButton(onClick = it) { Text("试用 Flutter 连接引导") } }
    }
}
