package com.luckyagent.android.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cable
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.luckyagent.android.data.notification.ChatNotificationHelper
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.UpdatePhase
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.rememberAppearanceImageRequest
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.cloverFontFamilyLabel
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: AppUiState,
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onScan: () -> Unit = {},
    onPickQrImage: () -> Unit = {},
) {
    val s = state.settings
    var page by rememberSaveable { mutableStateOf(SettingsPage.Home) }
    val returnHome = { page = SettingsPage.Home }
    BackHandler(enabled = page != SettingsPage.Home, onBack = returnHome)
    val background = rememberAppearanceImageRequest(s.chatBackgroundFile, crossfade = false, version = s.chatBackgroundVersion)
    CompositionLocalProvider(LocalHasWallpaper provides (background != null)) {
        SettingsContent(state, vm, page, { page = it }, onBack, onScan, onPickQrImage)
    }
}

@Composable
private fun SettingsContent(
    state: AppUiState,
    vm: AppViewModel,
    page: SettingsPage,
    select: (SettingsPage) -> Unit,
    onBack: (() -> Unit)?,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
) {
    val s = state.settings
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader(
            eyebrow = "",
            title = page.title,
            onBack = if (page == SettingsPage.Home) onBack else ({ select(SettingsPage.Home) }),
        )
        key(page) {
            val insets = rememberScreenContentPadding(horizontal = 14.dp)
            if (page == SettingsPage.Appearance) {
                SettingsAppearanceCard(state, vm, insets)
            } else {
                Column(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(insets),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                        SettingsPage.Home -> SettingsIndex(state, select) {
                            vm.navigate(AppDestination.RuntimeConfig)
                        }
                        SettingsPage.Connection -> {
                            StandaloneConnectionCard(s, vm, state.standaloneNotice)
                            if (s.connectionMode != "standalone") {
                                SettingsGroup {
                                    SettingsLink("渠道管理", Icons.Outlined.Hub) { vm.navigate(AppDestination.Gateways) }
                                }
                                SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                                SettingsSessionCard(s, vm)
                                SettingsLiveCard(state, vm)
                            }
                        }
                        SettingsPage.Notifications -> SettingsNotificationsCard(state, vm)
                        SettingsPage.Diagnostics -> SettingsPerformanceDiagnosticsCard(state, vm)
                        SettingsPage.About -> {
                            SettingsUpdateCard(state, vm)
                            SettingsAboutCard()
                        }
                        SettingsPage.Appearance -> Unit
                    }
                }
            }
        }
    }
}

private enum class SettingsPage(val title: String) {
    Home("基础设置"), Connection("连接与渠道"), Appearance("外观"),
    Notifications("通知"), Diagnostics("性能诊断"), About("关于与更新"),
}

@Composable
private fun SettingsIndex(
    state: AppUiState,
    select: (SettingsPage) -> Unit,
    onConfig: () -> Unit,
) {
    val s = state.settings
    val palette = CloverTheme.colors
    val standalone = s.connectionMode == "standalone"
    val active = s.runtimeEndpoints.firstOrNull { it.id == s.activeRuntimeEndpointId }
    val label = if (standalone) "独立聊天" else active?.name?.takeIf(String::isNotBlank) ?: "电脑连接"
    val status = if (standalone) s.standaloneModel.ifBlank { "自动选择模型" }
        else socketStateLabel(state.socketState, addressMissing = s.apiBase.isBlank())
    val count = listOf(s.notifyOnChatCompleted, s.notifyOnCron, s.notifyOnSubagent, s.notifyOnBackground).count { it }
    SettingsGroup {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsAvatar(s, Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    status,
                    color = if (!standalone && connectionNeedsAction(state.socketState, s.apiBase.isBlank()))
                        palette.danger else palette.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SettingsLink(SettingsPage.Connection.title, Icons.Outlined.Cable) { select(SettingsPage.Connection) }
        if (!standalone) SettingsLink("服务器配置", Icons.Outlined.Tune, onClick = onConfig)
    }
    SettingsGroup {
        SettingsLink(SettingsPage.Appearance.title, Icons.Outlined.Palette,
            "${cloverFontFamilyLabel(s.fontFamily)} · ${(s.fontScale * 100).roundToInt()}%") { select(SettingsPage.Appearance) }
        SettingsLink(SettingsPage.Notifications.title, Icons.Outlined.Notifications, "已开启 ${count} 项提醒") {
            select(SettingsPage.Notifications)
        }
    }
    SettingsGroup {
        SettingsLink(SettingsPage.Diagnostics.title, Icons.Outlined.Speed,
            if (state.performanceDiagnosticsActive) "正在采集" else "未采集") { select(SettingsPage.Diagnostics) }
        SettingsLink(SettingsPage.About.title, Icons.Outlined.Info, state.update.currentVersion) { select(SettingsPage.About) }
    }
}

@Composable
private fun SettingsLink(label: String, icon: ImageVector, note: String? = null, onClick: () -> Unit) {
    val palette = CloverTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = palette.text, modifier = Modifier.size(21.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = palette.textTertiary)
    }
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    val palette = CloverTheme.colors
    val hasWallpaper = LocalHasWallpaper.current
    val opacity = effectiveCardAlpha(hasWallpaper, LocalSurfaceOpacity.current.card)
    Surface(
        shape = RoundedCornerShape(15.dp),
        color = (if (hasWallpaper) palette.surface else palette.surfaceAlt).copy(alpha = opacity),
        contentColor = palette.text,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun StandaloneConnectionCard(
    settings: ClientSettings,
    vm: AppViewModel,
    standaloneNotice: String? = null,
) {
    var apiBase by rememberSaveable(settings.standaloneApiBase) { mutableStateOf(settings.standaloneApiBase) }
    var apiKey by rememberSaveable(settings.standaloneApiKey) { mutableStateOf(settings.standaloneApiKey) }
    var model by rememberSaveable(settings.standaloneModel) { mutableStateOf(settings.standaloneModel) }
    val standalone = settings.connectionMode == "standalone"
    SettingsGroup {
        SettingsChoices(listOf("电脑", "独立聊天"), if (standalone) 1 else 0) { mode ->
            if (mode == 0) vm.useRuntimeConnection() else vm.useStandaloneConnection()
        }
        if (!standalone) return@SettingsGroup
        OutlinedTextField(apiBase, { apiBase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型 URL") }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true)
        OutlinedTextField(apiKey, { apiKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型 Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        OutlinedTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型名") }, placeholder = { Text("留空时使用网关返回的第一个模型") }, singleLine = true)
        Button(
            onClick = { vm.saveStandaloneSettings(apiBase, apiKey, model) },
            enabled = apiBase.isNotBlank() && apiKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存并检查") }
        standaloneNotice?.let { Text(it, color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
internal fun SettingsNotificationsCard(state: AppUiState, vm: AppViewModel) {
    val context = LocalContext.current
    val permissionMissing = android.os.Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
    SettingsGroup {
        if (state.settings.connectionMode == "runtime") {
            Text("主会话回访", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val modes = listOf("quiet", "brief", "off")
            SettingsChoices(listOf("仅进展", "简短问候", "关闭"), modes.indexOf(state.settings.mainReturnMode)) { selected ->
                vm.updateSettings { it.copy(mainReturnMode = modes[selected]) }
            }
            if (state.settings.mainReturnMode != "off") {
                NotificationToggle(
                    title = "降低回访频率",
                    body = "每天最多显示一次。",
                    checked = state.settings.mainReturnLowFrequency,
                    onChecked = { enabled -> vm.updateSettings { it.copy(mainReturnLowFrequency = enabled) } },
                )
            }
        }
        Text("通知", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        NotificationToggle(
            title = "对话完成",
            body = "一轮对话出最终结果时通知。正在看这个会话的聊天页时不发。",
            checked = state.settings.notifyOnChatCompleted,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnChatCompleted = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        NotificationToggle(
            title = "定时消息",
            body = "定时任务完成或失败时提醒一次，需开启系统通知和定时渠道。",
            checked = state.settings.notifyOnCron,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnCron = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        if (state.settings.notifyOnCron) {
            val capability by produceState<ChatNotificationHelper.CronNotificationCapability?>(
                initialValue = null,
                state.settings.notifyOnCron,
                context,
            ) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ChatNotificationHelper(context).cronNotificationCapability()
                }
            }
            capability?.let { cap ->
                Text(
                    "系统通知 ${if (cap.notificationsEnabled) "已开启" else "已关闭"} · 定时渠道 ${if (cap.channelEnabled) "已开启" else "已关闭"}",
                    color = CloverTheme.colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        NotificationToggle(
            title = "子代理",
            body = "子任务完成、失败或卡住时通知。正在看该任务时不发。",
            checked = state.settings.notifyOnSubagent,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnSubagent = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        NotificationToggle(
            title = "后台任务",
            body = "后台任务和自主任务完成、失败或卡住时通知。正在看后台页时不发。",
            checked = state.settings.notifyOnBackground,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnBackground = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        NotificationToggle(
            title = "连进度一起通知",
            body = "进度静默更新，完成、失败和卡住时仍有提示音。",
            checked = state.settings.notifyOnProgress,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnProgress = enabled) }
            },
        )
        if (permissionMissing) {
            Text("尚未开启 Android 通知权限。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = {
                    if (context is Activity) ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
                },
            ) { Text("允许通知") }
        }
    }
}

@Composable
private fun SettingsPerformanceDiagnosticsCard(state: AppUiState, vm: AppViewModel) {
    val enabled = state.settings.performanceDiagnosticsEnabled
    SettingsGroup {
        Text("性能诊断", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "只在开启并手动开始采集时记录接口、滚动和 Markdown 数据。每 15 分钟批量上传到当前 LuckyAgent。",
            color = CloverTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        NotificationToggle(
            title = "允许性能诊断上传",
            body = "关闭时不采集、不落盘、不上传。",
            checked = enabled,
            onChecked = { allow -> vm.updateSettings { it.copy(performanceDiagnosticsEnabled = allow) } },
        )
        if (enabled) {
            NotificationToggle(
                title = "仅 Wi-Fi",
                body = "开启后不使用移动数据上传。",
                checked = state.settings.performanceDiagnosticsWifiOnly,
                onChecked = { wifi -> vm.updateSettings { it.copy(performanceDiagnosticsWifiOnly = wifi) } },
            )
            Button(
                onClick = if (state.performanceDiagnosticsActive) vm::stopPerformanceDiagnostics else vm::startPerformanceDiagnostics,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(if (state.performanceDiagnosticsActive) "停止诊断采集" else "开始诊断采集")
            }
        }
    }
}

@Composable
private fun NotificationToggle(
    title: String,
    body: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(body, color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.semantics { contentDescription = title })
    }
}

private fun requestNoticePermission(context: android.content.Context, enabled: Boolean) {
    if (enabled && android.os.Build.VERSION.SDK_INT >= 33 && context is Activity) {
        ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsUpdateCard(state: AppUiState, vm: AppViewModel) {
    val palette = CloverTheme.colors
    val update = state.update
    SettingsGroup {
        Text("应用更新", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("当前版本 ${update.currentVersion}", color = palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        val status = when (update.phase) {
            UpdatePhase.Idle -> "从 GitHub 发布页检查新版安装包。"
            UpdatePhase.Checking -> "正在检查更新…"
            UpdatePhase.UpToDate -> "当前已是最新版本。"
            UpdatePhase.Available -> "发现新版本 ${update.latest?.release?.tagName.orEmpty()}"
            UpdatePhase.Downloading -> "正在下载安装包…"
            UpdatePhase.ReadyToInstall -> "安装包已下载，点按「安装」继续。"
            UpdatePhase.Error -> update.error ?: "检查更新失败。"
        }
        Text(status, color = if (update.phase == UpdatePhase.Error) MaterialTheme.colorScheme.error else palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        if (update.phase == UpdatePhase.Downloading) {
            androidx.compose.material3.LinearProgressIndicator(progress = { (update.downloadProgress ?: 0).coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
            Text("${update.downloadProgress ?: 0}%", color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
        }
        update.installBlockReason?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        update.latest?.release?.body?.trim()?.takeIf { it.isNotBlank() }?.let { body ->
            Text(body.replace(Regex("\\s+"), " ").take(180), color = palette.textTertiary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (update.phase) {
                UpdatePhase.Available -> {
                    Button(onClick = vm::downloadUpdate, enabled = com.luckyagent.android.BuildConfig.BUILD_TYPE == "release") { Text("下载安装包") }
                    TextButton(onClick = vm::openReleasePage) { Text("查看发布页") }
                }
                UpdatePhase.Downloading -> TextButton(onClick = vm::cancelUpdateDownload) { Text("取消") }
                UpdatePhase.Checking -> OutlinedButton(onClick = {}, enabled = false) { Text("Checking…") }
                UpdatePhase.ReadyToInstall -> Button(onClick = vm::installUpdate, enabled = update.installBlockReason == null) { Text("安装") }
                else -> Button(onClick = vm::checkForUpdates) { Text("检查更新") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsEndpointCard(
    s: ClientSettings,
    vm: AppViewModel,
    onScan: () -> Unit,
    onPickQrImage: () -> Unit,
) {
    val palette = CloverTheme.colors
    var editing by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    var deleting by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    SettingsGroup {
        Text("电脑连接", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    onScan()
                },
            ) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("扫码")
            }
            TextButton(onClick = onPickQrImage) { Text("相册") }
            OutlinedButton(
                onClick = {
                    editing = RuntimeEndpoint(id = UUID.randomUUID().toString(), name = "", apiBase = "")
                },
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("添加")
            }
        }
        Text(
            "扫描电脑上 lh qr 生成的二维码。临时密钥默认 24 小时有效，服务重启后失效。",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        s.runtimeEndpoints.forEach { endpoint ->
            val active = endpoint.id == s.activeRuntimeEndpointId
            Column(
                Modifier.fillMaxWidth()
                    .background(if (active) palette.accentSoft else palette.surface, RoundedCornerShape(CloverRadii.Nested))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(endpoint.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                DetailDisclosure("完整地址", endpoint.apiBase, previewLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        val auth = when {
                            s.apiKey.isBlank() -> "没有密钥"
                            s.useBearer -> "Bearer"
                            else -> "X-API-Key"
                        }
                        Text("当前使用 · $auth", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = palette.text)
                    } else {
                        TextButton(onClick = { vm.activateRuntimeEndpoint(endpoint.id) }) { Text("切换") }
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(onClick = { editing = endpoint }) {
                        Icon(Icons.Outlined.Edit, contentDescription = "编辑连接", tint = palette.textSecondary)
                    }
                    if (s.runtimeEndpoints.size > 1) {
                        IconButton(onClick = { deleting = endpoint }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除连接", tint = palette.textTertiary)
                        }
                    }
                }
            }
        }
    }
    editing?.let { endpoint ->
        RuntimeEndpointDialog(
            endpoint = endpoint,
            onDismiss = { editing = null },
            onSave = { updated -> vm.saveRuntimeEndpoint(updated); editing = null },
        )
    }
    deleting?.let { endpoint ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除连接？") },
            text = { Text("将从此设备移除「${endpoint.name}」。") },
            confirmButton = {
                TextButton(onClick = { vm.deleteRuntimeEndpoint(endpoint.id); deleting = null }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun SettingsSessionCard(s: ClientSettings, vm: AppViewModel) {
    val context = LocalContext.current
    SettingsGroup {
        Text("会话", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "从当前连接的电脑加载此会话的消息。",
            color = CloverTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                SettingsField("会话 ID", s.sessionId, { v -> vm.updateSettings { it.copy(sessionId = v) } })
            }
            TextButton(
                onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("luckyagent-session-id", s.sessionId))
                },
                enabled = s.sessionId.isNotBlank(),
            ) { Text("复制") }
        }
    }
}

@Composable
internal fun RuntimeEndpointDialog(
    endpoint: RuntimeEndpoint,
    onDismiss: () -> Unit,
    onSave: (RuntimeEndpoint) -> Unit,
) {
    var name by remember(endpoint.id) { mutableStateOf(endpoint.name) }
    var apiBase by remember(endpoint.id) { mutableStateOf(endpoint.apiBase) }
    var apiKey by remember(endpoint.id) { mutableStateOf(endpoint.apiKey) }
    var wsUrl by remember(endpoint.id) { mutableStateOf(endpoint.wsUrl) }
    var useBearer by remember(endpoint.id) { mutableStateOf(endpoint.useBearer) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (endpoint.name.isBlank()) "添加电脑连接" else "编辑电脑连接") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), label = { Text("名称") }, singleLine = true)
                OutlinedTextField(apiBase, { apiBase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API 地址") }, placeholder = { Text("http://192.168.x.x:18789") }, singleLine = true)
                OutlinedTextField(
                    apiKey,
                    { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API 令牌或密钥") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(wsUrl, { wsUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("WebSocket 地址（可选）") }, placeholder = { Text("根据 API 地址自动生成") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("使用 Bearer 认证", style = MaterialTheme.typography.bodyMedium)
                        Text("关闭后使用 X-API-Key", color = CloverTheme.colors.textTertiary, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = useBearer, onCheckedChange = { useBearer = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(endpoint.copy(name = name, apiBase = apiBase, apiKey = apiKey, wsUrl = wsUrl, useBearer = useBearer))
            }, enabled = apiBase.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun SettingsField(label: String, value: String, onValueChange: (String) -> Unit, placeholder: String = "") {
    val palette = CloverTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (focused) palette.accent else palette.textTertiary)
        Box(Modifier.fillMaxWidth().height(38.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = palette.textTertiary, style = MaterialTheme.typography.bodyMedium)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                interactionSource = interaction,
                cursorBrush = SolidColor(palette.accent),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(Modifier.fillMaxWidth().height(if (focused) 2.dp else 1.dp).background(if (focused) palette.accent else palette.border, RoundedCornerShape(2.dp)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsLiveCard(state: AppUiState, vm: AppViewModel) {
    SettingsGroup {
        Text("连接检查", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::probeHealth) {
                Icon(Icons.Outlined.HealthAndSafety, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("检查服务")
            }
            OutlinedButton(onClick = { vm.connectSocket(force = true) }) {
                Icon(Icons.Outlined.Cable, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("重新连接")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MetaChip(socketStateLabel(state.socketState, responding = state.isResponding, addressMissing = state.settings.apiBase.isBlank()))
        }
        if (connectionNeedsAction(state.socketState, state.settings.apiBase.isBlank())) {
            Text(connectionFailureLine(state.settings.apiBase.isBlank()), color = CloverTheme.colors.danger, style = MaterialTheme.typography.bodySmall)
        }
        state.healthText?.let { DetailDisclosure("服务响应", it, json = true, previewLines = 1) }
        activityStatusLine(state.activityLine)?.let { Text(it, color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun SettingsAboutCard() {
    SettingsGroup {
        Text("关于这个客户端", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "LuckyAgent Android 是已连接电脑的远程界面。聊天、轨迹、渠道、技能和记忆都通过这台电脑的接口读写。手机里没有嵌入运行时。",
            color = CloverTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "渠道的启动和停止在网关页。其他服务配置仍由已连接的电脑管理。",
            color = CloverTheme.colors.textTertiary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
