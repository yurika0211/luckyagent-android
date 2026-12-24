package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.GatewayStatus
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CardTitleRow
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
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
    var telegramDialogOpen by rememberSaveable { mutableStateOf(false) }
    var telegramToken by rememberSaveable { mutableStateOf("") }
    var telegramTokenVisible by rememberSaveable { mutableStateOf(false) }
    var telegramSubmitted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.gatewayAction, state.gatewayActionError) {
        if (telegramSubmitted && state.gatewayAction == null) {
            telegramSubmitted = false
            if (state.gatewayActionError == null) {
                telegramToken = ""
                telegramTokenVisible = false
            }
        }
    }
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

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            eyebrow = "消息渠道",
            title = appDestinationTitle(AppDestination.Gateways),
            subtitle = "在已连接的电脑上启动或停止渠道",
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
        state.gatewayActionError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }
        Text(
            "启动使用电脑上已有的配置。Telegram 可以在这里填令牌；缺配置时会说明要去电脑上补哪一项。",
            color = colors.textTertiary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 4.dp),
        )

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
                    contentPadding = rememberScreenContentPadding(horizontal = 16.dp, top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (configuredCards.isEmpty() && state.gatewaysLoaded) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyGatewayStateCard(vm)
                        }
                    } else if (configuredCards.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "已配置渠道（${configuredCards.size}）",
                                style = MaterialTheme.typography.labelLarge.tabularDigits(),
                                color = colors.textTertiary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(configuredCards, key = { (_, gw) -> "configured-${gw.name}" }) { (option, gateway) ->
                            GatewayCard(
                                option = option,
                                gateway = gateway,
                                actionInFlight = state.gatewayAction == gateway.name.trim().lowercase(),
                                anyActionInFlight = state.gatewayAction != null || state.gatewaysLoading,
                                statusKnown = state.gatewaysLoaded,
                                onStart = {
                                    if (option.needsToken) {
                                        telegramDialogOpen = true
                                    } else {
                                        vm.startGateway(option.name)
                                    }
                                },
                                onStop = { vm.stopGateway(gateway.name.ifBlank { option.name }) },
                            )
                        }
                    }

                    if (templateCards.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "可选渠道模板",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textTertiary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = if (configuredCards.isNotEmpty()) 6.dp else 0.dp),
                            )
                        }
                        items(templateCards, key = { (option, _) -> "template-${option.name}" }) { (option, gateway) ->
                            GatewayCard(
                                option = option,
                                gateway = gateway,
                                actionInFlight = state.gatewayAction == option.name,
                                anyActionInFlight = state.gatewayAction != null || state.gatewaysLoading,
                                statusKnown = state.gatewaysLoaded,
                                isTemplate = true,
                                onStart = {
                                    if (option.needsToken) {
                                        telegramDialogOpen = true
                                    } else {
                                        vm.startGateway(option.name)
                                    }
                                },
                                onStop = { vm.stopGateway(option.name) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (telegramDialogOpen) {
        AlertDialog(
            onDismissRequest = {
                if (state.gatewayAction == null) {
                    telegramDialogOpen = false
                }
            },
            shape = RoundedCornerShape(CloverRadii.Sheet),
            title = { Text("启动 Telegram") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "可以填一个机器人令牌，只发给已连接的电脑，手机不保存。不填就用电脑上已有的配置。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = telegramToken,
                        onValueChange = { telegramToken = it },
                        label = { Text("机器人令牌") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (telegramTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { telegramTokenVisible = !telegramTokenVisible }) {
                                Icon(
                                    imageVector = if (telegramTokenVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (telegramTokenVisible) "隐藏令牌" else "显示令牌",
                                )
                            }
                        },
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        telegramSubmitted = true
                        vm.startGateway("telegram", telegramToken.trim())
                        telegramDialogOpen = false
                        telegramTokenVisible = false
                    },
                    enabled = state.gatewayAction == null,
                ) { Text("启动") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        telegramDialogOpen = false
                        telegramSubmitted = false
                        telegramToken = ""
                        telegramTokenVisible = false
                    },
                    enabled = state.gatewayAction == null,
                ) { Text("取消") }
            },
        )
    }
}

@Composable
private fun EmptyGatewayStateCard(vm: AppViewModel) {
    val colors = CloverTheme.colors
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.LinkOff, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text("暂无已配置渠道", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text("可从下方模板直接启动，或在电脑端补全配置后刷新。", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = vm::refreshGateways) { Text("刷新") }
            TextButton(onClick = { vm.navigate(com.luckyagent.android.ui.AppDestination.Settings) }) { Text("打开设置") }
        }
    }
}

@Composable
private fun GatewayCard(
    option: GatewayOption,
    gateway: GatewayStatus,
    actionInFlight: Boolean,
    anyActionInFlight: Boolean,
    statusKnown: Boolean,
    isTemplate: Boolean = false,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = CloverTheme.colors
    CloverCard {
        CardTitleRow(
            title = option.label,
            subtitle = listOfNotNull(
                option.description,
                if (gateway.connected == true) "已接通" else null,
            ).joinToString(" · "),
            trailing = {
                // Until the host answers, a missing status is unknown, not stopped.
                when {
                    isTemplate -> StatusChip("unconfigured")
                    statusKnown -> StatusChip(if (gateway.running) "running" else "stopped")
                    else -> StatusChip("unknown")
                }
            },
        )
        Text(option.configHint, color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
        gateway.stats?.let { stats ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Stat("发出", stats.messagesSent?.toString() ?: "—")
                Stat("收到", stats.messagesReceived?.toString() ?: "—")
                Stat("失败", stats.errors?.toString() ?: "—")
            }
        }
        if (!gateway.error.isNullOrBlank()) {
            Text(gateway.error, color = colors.danger, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (actionInFlight) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
            }
            if (gateway.running) {
                OutlinedButton(onClick = onStop, enabled = statusKnown && !anyActionInFlight) {
                    Text("停止")
                }
            } else {
                Button(onClick = onStart, enabled = statusKnown && !anyActionInFlight) {
                    Text("启动")
                }
            }
            if (actionInFlight) {
                Text("正在处理", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    val colors = CloverTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.titleSmall.tabularDigits(), color = colors.text)
    }
}
