package com.luckyagent.android.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.R
import com.luckyagent.android.data.api.GatewayStatus
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.tabularDigits

internal data class GatewayOption(
    val name: String,
    val label: String,
    val description: String,
    val configHint: String,
    val needsToken: Boolean = false,
)

internal val gatewayOptions = listOf(
    GatewayOption(
        name = "telegram",
        label = "Telegram",
        description = "Telegram 机器人",
        configHint = "可在此填入令牌，或读取电脑端已有配置。",
        needsToken = true,
    ),
    GatewayOption("qqofficial", "QQ 官方", "QQ 官方机器人", "使用电脑端的 msg_gateway.qqofficial.* 配置。"),
    GatewayOption("napcat", "NapCat", "OneBot v11 反向 WebSocket", "使用电脑端的 msg_gateway.napcat.* 配置。"),
    GatewayOption("feishu", "飞书", "飞书机器人", "使用电脑端的 msg_gateway.feishu.* 配置。"),
    GatewayOption("weixin", "微信", "微信 iLink 机器人", "使用电脑端的 msg_gateway.weixin.* 配置。"),
    GatewayOption("openclawweixin", "OpenClaw 微信", "OpenClaw 账号", "使用电脑端的 OpenClaw 账号状态。"),
)

@Composable
fun GatewaysScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    var activeName by remember(state.taskConnection) { mutableStateOf<String?>(null) }
    val optionByName = gatewayOptions.associateBy { it.name }
    val configuredCards = state.gateways.map { gateway ->
        val key = gateway.name.trim().lowercase()
        val option = optionByName[key] ?: GatewayOption(
            name = gateway.name,
            label = gateway.name,
            description = "电脑端渠道",
            configHint = "由已连接电脑的配置文件管理。",
            needsToken = key == "telegram",
        )
        option to gateway
    }
    val configuredNames = state.gateways.map { it.name.trim().lowercase() }.toSet()
    val templateCards = gatewayOptions
        .filter { it.name !in configuredNames }
        .map { option -> option to GatewayStatus(name = option.name, platform = option.name) }

    val alpha = effectiveCardAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.card)
    Column(Modifier.fillMaxSize().background(CloverTheme.colors.bg.copy(alpha = alpha))) {
        ScreenHeader(
            eyebrow = "消息渠道",
            title = appDestinationTitle(AppDestination.Gateways),
            actions = {
                IconButton(onClick = vm::refreshGateways, enabled = !state.gatewaysLoading && state.gatewayAction == null) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        val horizontalInsets = LocalContentHorizontalInsets.current
        if (state.gatewaysLoading) {
            Text("正在读取渠道", color = colors.textSecondary, modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp))
        }
        state.gatewaysError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }
        if (state.gatewayAction != null) {
            Text("正在处理", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp))
        }
        state.gatewayActionError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }
        when {
            !state.gatewaysLoaded && state.gatewaysLoading && state.gateways.isEmpty() -> {
                Column(
                    Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets).navigationBarsPadding().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = colors.accent)
                    Text(
                        "正在获取已配置的渠道…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
            !state.gatewaysLoaded && state.gatewaysError != null && state.gateways.isEmpty() -> {
                LoadFailedState("渠道", vm::refreshGateways, Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding())
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 420.dp),
                    contentPadding = rememberScreenContentPadding(horizontal = 16.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (configuredCards.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                                Text("已配置 · ${configuredCards.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                Text("${configuredCards.count { it.second.running }} 个运行中",
                                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                        items(configuredCards, key = { (_, gw) -> "configured-${gw.name}" }) { (option, gateway) ->
                            GatewayListRow(option, gateway) { activeName = gateway.name }
                        }
                    }
                    if (templateCards.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("可添加 · ${templateCards.size}", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                        }
                        items(templateCards, key = { (option, _) -> "template-${option.name}" }) { (option, _) ->
                            GatewayListRow(option, null) { activeName = option.name }
                        }
                    }
                }
            }
        }
    }

    activeName?.let { name ->
        val pair = configuredCards.firstOrNull { it.second.name == name }
        val option = pair?.first ?: optionByName[name] ?: return@let
        val gateway = pair?.second
        GatewayManagement(
            option = option, gateway = gateway,
            busy = state.gatewayAction != null || state.gatewaysLoading || !state.gatewaysLoaded || state.gatewaysError != null,
            onDismiss = { activeName = null },
            onStart = { token ->
                activeName = null
                vm.startGateway(option.name, token.takeIf { option.needsToken && it.isNotBlank() })
            },
            onStop = {
                activeName = null
                vm.stopGateway(gateway?.name?.ifBlank { option.name } ?: option.name)
            },
        )
    }
}

private fun gatewayLabel(gateway: GatewayStatus) = when {
    !gateway.error.isNullOrBlank() -> "异常"
    gateway.connected == true -> "已连接"
    gateway.running -> "运行中"
    else -> "已停止"
}

@Composable
private fun GatewayListRow(option: GatewayOption, gateway: GatewayStatus?, show: () -> Unit) {
    val colors = CloverTheme.colors
    val logo = when (option.name) {
        "telegram" -> R.drawable.ic_gateway_telegram
        "qqofficial" -> R.drawable.ic_gateway_qq
        "napcat" -> R.drawable.ic_gateway_napcat
        "feishu" -> R.drawable.ic_gateway_feishu
        "weixin" -> R.drawable.ic_gateway_weixin
        "openclawweixin" -> R.drawable.ic_gateway_openclaw
        else -> null
    }
    val action = if (gateway == null) "配置" else "管理"
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = show).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (logo != null) {
            Image(
                painter = painterResource(logo),
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(36.dp).padding(3.dp), tint = colors.textSecondary)
        }
        Column(Modifier.weight(1f)) {
            Text(option.label, style = MaterialTheme.typography.bodyLarge, color = colors.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val status = when {
                gateway != null -> gatewayLabel(gateway)
                option.needsToken -> "机器人令牌或电脑配置"
                else -> "需在电脑端配置"
            }
            Text(status, color = when {
                !gateway?.error.isNullOrBlank() -> colors.danger
                gateway?.running == true -> colors.success
                else -> colors.textSecondary
            }, style = MaterialTheme.typography.bodySmall)
        }
        Text(action, color = colors.text, style = MaterialTheme.typography.labelLarge)
    }
    HorizontalDivider(color = colors.border)
}

@Composable
private fun GatewayManagement(
    option: GatewayOption,
    gateway: GatewayStatus?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onStart: (String) -> Unit,
    onStop: () -> Unit,
) {
    val colors = CloverTheme.colors
    // A missing row is not proof that the computer has no stored configuration.
    // The management API supports start/stop only; never probe by starting.
    var computerReady by remember(option.name, gateway != null) { mutableStateOf(false) }
    var token by remember(option.name) { mutableStateOf("") }
    var visible by remember(option.name) { mutableStateOf(false) }
    val running = gateway?.running == true
    val needsConfirmation = gateway == null && token.isBlank()
    val canStart = !busy && (!needsConfirmation || computerReady)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text(option.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(listOfNotNull(option.description, gateway?.let(::gatewayLabel)).joinToString(" · "))
                gateway?.stats?.let { stats ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("发出", stats.messagesSent?.toString() ?: "—")
                        Stat("收到", stats.messagesReceived?.toString() ?: "—")
                        Stat("失败", stats.errors?.toString() ?: "—")
                    }
                }
                gateway?.error?.takeIf { it.isNotBlank() }?.let { Text(it, color = colors.danger) }
                Text(option.configHint, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                if (option.needsToken && !running) {
                    OutlinedTextField(
                        value = token, onValueChange = { token = it },
                        label = { Text("机器人令牌") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { visible = !visible }) {
                                Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (visible) "隐藏令牌" else "显示令牌")
                            }
                        },
                    )
                    Text("令牌仅发送给已连接的电脑，手机不保存。", style = MaterialTheme.typography.bodySmall)
                }
                if (needsConfirmation) {
                    Row(Modifier.toggleable(computerReady, role = Role.Checkbox) { computerReady = it }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(checked = computerReady, onCheckedChange = null)
                        Text("已在电脑端配置", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            when {
                running -> OutlinedButton(onClick = onStop, enabled = !busy) { Text("停止") }
                !needsConfirmation || computerReady -> Button(onClick = { onStart(token.trim()) }, enabled = canStart) { Text("启动") }
                else -> Unit
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun Stat(label: String, value: String) {
    val colors = CloverTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.titleSmall.tabularDigits(), color = colors.text)
    }
}
