package com.luckyagent.android.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cable
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.rememberAppearanceImageRequest
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.components.socketStateLive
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
    BackHandler(enabled = page != SettingsPage.Home) { page = page.parent }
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
    val appearance = page == SettingsPage.Appearance || page == SettingsPage.Opacity
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader(
            eyebrow = "",
            title = page.title,
            onBack = if (page == SettingsPage.Home) onBack else ({ select(page.parent) }),
            actions = {
                if (appearance) {
                    Text("实时预览", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(end = 12.dp))
                }
            },
        )
        // Keep the selected preview and scroll position while editing individual fields.
        key(if (appearance) SettingsPage.Appearance else page) {
            val insets = rememberScreenContentPadding(horizontal = if (appearance) 10.dp else 14.dp)
            if (appearance) {
                SettingsAppearanceCard(state, vm, insets, page == SettingsPage.Opacity) { select(SettingsPage.Opacity) }
            } else {
                Column(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(insets),
                    verticalArrangement = Arrangement.spacedBy(if (LocalHasWallpaper.current) 10.dp else 6.dp),
                ) {
                    when (page) {
                        SettingsPage.Home -> SettingsIndex(state, select) {
                            vm.navigate(AppDestination.RuntimeConfig)
                        }
                        SettingsPage.Connection -> {
                            StandaloneConnectionCard(s, vm, state.standaloneNotice)
                            if (s.connectionMode != "standalone") {
                                SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                                SettingsGroup(compact = true) {
                                    SettingsLink("会话与检查", Icons.Outlined.MonitorHeart, "会话 ID、检查服务与重新连接") {
                                        select(SettingsPage.Session)
                                    }
                                    SettingsDivider()
                                    SettingsLink("渠道管理", Icons.Outlined.Hub) { vm.navigate(AppDestination.Gateways) }
                                }
                            }
                        }
                        SettingsPage.Session -> {
                            SettingsSessionCard(s, vm)
                            SettingsLiveCard(state, vm)
                        }
                        SettingsPage.Notifications -> SettingsNotificationsCard(state, vm)
                        SettingsPage.Diagnostics -> SettingsPerformanceDiagnosticsCard(state, vm)
                        SettingsPage.About -> {
                            SettingsUpdateCard(state, vm)
                            SettingsAboutCard()
                        }
                        SettingsPage.Appearance, SettingsPage.Opacity -> Unit
                    }
                }
            }
        }
    }
}

private enum class SettingsPage(val title: String) {
    Home("基础设置"), Connection("连接与渠道"), Appearance("外观"),
    Notifications("通知"), Diagnostics("性能诊断"), About("关于与更新"),
    Session("会话与检查"), Opacity("组件透明度");

    val parent: SettingsPage
        get() = when (this) {
            Session -> Connection
            Opacity -> Appearance
            else -> Home
        }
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
    val problem = !standalone && connectionNeedsAction(state.socketState, s.apiBase.isBlank())
    val wallpaper = LocalHasWallpaper.current
    val backdrop = when {
        wallpaper -> "自选背景"
        s.themeMode == "dark" -> "深色"
        s.themeMode == "light" -> "纯白"
        else -> "跟随系统"
    }
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val permissionMissing = remember(lifecycle, context) { missingNotificationPermission(context) }
    SettingsGroup(compact = true) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsAvatar(s, Modifier.size(44.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (!standalone && !problem && socketStateLive(state.socketState)) {
                        Box(Modifier.size(7.dp).background(palette.success, CircleShape))
                    }
                    Text(
                        if (standalone) status else "$status · 电脑连接",
                        color = if (problem) palette.danger else palette.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    SettingsGroup(compact = true) {
        SettingsLink(SettingsPage.Connection.title, Icons.Outlined.Link) { select(SettingsPage.Connection) }
        if (!standalone) {
            SettingsDivider()
            SettingsLink("服务器配置", Icons.Outlined.Tune, onClick = onConfig)
        }
        SettingsDivider()
        SettingsLink(SettingsPage.Appearance.title, Icons.Outlined.Palette,
            "${cloverFontFamilyLabel(s.fontFamily)} · ${(s.fontScale * 100).roundToInt()}% · $backdrop") {
            select(SettingsPage.Appearance)
        }
        SettingsDivider()
        val notice = when {
            permissionMissing -> "系统通知未允许"
            count == 0 -> "提醒已关闭"
            else -> "已开启 ${count} 项提醒"
        }
        SettingsLink(SettingsPage.Notifications.title, Icons.Outlined.Notifications, notice) { select(SettingsPage.Notifications) }
        SettingsDivider()
        SettingsLink(SettingsPage.Diagnostics.title, Icons.Outlined.MonitorHeart,
            trailing = if (state.performanceDiagnosticsActive) "采集中" else if (s.performanceDiagnosticsEnabled) "未采集" else "已关闭",
        ) { select(SettingsPage.Diagnostics) }
        SettingsDivider()
        SettingsLink(SettingsPage.About.title, Icons.Outlined.Info, trailing = state.update.currentVersion) { select(SettingsPage.About) }
        if (!wallpaper) SettingsDivider()
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(thickness = .5.dp, color = CloverTheme.colors.border)
}

@Composable
internal fun SettingsLink(
    label: String, icon: ImageVector, note: String? = null, trailing: String? = null, onClick: () -> Unit,
) {
    val palette = CloverTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (note == null) 54.dp else 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        if (!trailing.isNullOrBlank()) {
            Text(trailing, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary,
                modifier = Modifier.widthIn(max = 116.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = palette.textTertiary,
            modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SettingsGroup(compact: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val palette = CloverTheme.colors
    val wallpaper = LocalHasWallpaper.current
    val shape = RoundedCornerShape(15.dp)
    val opacity = effectiveCardAlpha(wallpaper, LocalSurfaceOpacity.current.card)
    val layer = if (wallpaper) Modifier.clip(shape).background(palette.surface.copy(alpha = opacity))
        .border(.5.dp, palette.text.copy(alpha = .08f), shape) else Modifier
    Column(
        Modifier.fillMaxWidth().then(layer)
            .padding(horizontal = if (wallpaper) 11.dp else 2.dp, vertical = if (compact) 0.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 6.dp),
        content = content,
    )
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
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val permissionMissing = remember(lifecycle, context) { missingNotificationPermission(context) }
    val capability by produceState<ChatNotificationHelper.CronNotificationCapability?>(null, context, lifecycle) {
        if (lifecycle == Lifecycle.State.RESUMED) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ChatNotificationHelper(context).cronNotificationCapability()
            }
        }
    }
    var details by rememberSaveable { mutableStateOf(false) }
    val status = buildString {
        append(if (permissionMissing) "通知未允许" else "通知已允许")
        capability?.let { append(if (it.channelEnabled) " · 定时消息渠道已开启" else " · 定时消息渠道已关闭") }
    }
    SettingsGroup(compact = true) {
        NotificationToggle(
            title = "对话完成",
            checked = state.settings.notifyOnChatCompleted,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnChatCompleted = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        SettingsDivider()
        NotificationToggle(
            title = "定时消息",
            checked = state.settings.notifyOnCron,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnCron = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        SettingsDivider()
        NotificationToggle(
            title = "子代理",
            checked = state.settings.notifyOnSubagent,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnSubagent = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        SettingsDivider()
        NotificationToggle(
            title = "后台任务",
            checked = state.settings.notifyOnBackground,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnBackground = enabled) }
                requestNoticePermission(context, enabled)
            },
        )
        SettingsDivider()
        NotificationToggle(
            title = "连进度一起通知",
            checked = state.settings.notifyOnProgress,
            onChecked = { enabled ->
                vm.updateSettings { it.copy(notifyOnProgress = enabled) }
            },
        )
        SettingsDivider()
        SettingsLink("系统权限与渠道", Icons.Outlined.Shield, status) { details = true }
        if (permissionMissing) {
            TextButton(onClick = { requestNoticePermission(context, true) }) { Text("允许通知") }
        }
        if (!LocalHasWallpaper.current) SettingsDivider()
    }
    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            title = { Text("系统权限与渠道") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(status)
                    Text("对话完成、子代理和后台任务在查看对应页面时不通知。定时任务完成或失败时提醒一次。")
                    Text("进度静默更新。任务完成、失败或卡住时，提醒方式取决于系统渠道设置。")
                }
            },
            confirmButton = { TextButton(onClick = { details = false }) { Text("知道了") } },
        )
    }
    if (state.settings.connectionMode == "runtime") {
        SettingsGroup {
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
    }
}

private fun missingNotificationPermission(context: android.content.Context): Boolean =
    android.os.Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED

@Composable
private fun SettingsPerformanceDiagnosticsCard(state: AppUiState, vm: AppViewModel) {
    val enabled = state.settings.performanceDiagnosticsEnabled
    val colors = CloverTheme.colors
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    SettingsGroup {
        NotificationToggle(
            title = "允许性能诊断上传",
            body = "关闭后停止采集、保存与上传。",
            checked = enabled,
            onChecked = { allow -> vm.updateSettings { it.copy(performanceDiagnosticsEnabled = allow) } },
        )
        if (enabled) {
            SettingsDivider()
            NotificationToggle(
                title = "仅 Wi-Fi", body = "避免使用移动数据上传。",
                checked = state.settings.performanceDiagnosticsWifiOnly,
                onChecked = { wifi -> vm.updateSettings { it.copy(performanceDiagnosticsWifiOnly = wifi) } },
            )
            Button(
                onClick = if (state.performanceDiagnosticsActive) vm::stopPerformanceDiagnostics else vm::startPerformanceDiagnostics,
                colors = ButtonDefaults.buttonColors(containerColor = colors.text, contentColor = colors.surface),
                shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            ) {
                Text(if (state.performanceDiagnosticsActive) "停止诊断采集" else "开始诊断采集")
            }
            Text(if (state.performanceDiagnosticsActive) "正在采集" else "尚未开始采集",
                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        SettingsLink("隐私说明", Icons.Outlined.Shield, "手动开始后，每 15 分钟上传到当前 LuckyAgent。") { showPrivacy = true }
    }
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("隐私说明") },
            text = { Text("仅在允许上传并手动开始后，记录接口、滚动和 Markdown 性能数据。每 15 分钟批量上传到当前 LuckyAgent。关闭授权后不再采集、保存或上传。") },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("知道了") } },
        )
    }
}

@Composable
internal fun NotificationToggle(
    title: String,
    body: String? = null,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    val colors = CloverTheme.colors
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChecked)
            .heightIn(min = 52.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (body != null) Text(body, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        // The full row is the switch target. The check also communicates state without color.
        Box(Modifier.size(44.dp, 26.dp).background(
            if (checked) colors.accent else colors.textSecondary.copy(alpha = .38f), CircleShape,
        ).padding(3.dp)) {
            Box(Modifier.align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .size(20.dp).background(if (checked) colors.onAccent else colors.surface, CircleShape))
            if (checked) Icon(Icons.Outlined.Check, null, Modifier.align(Alignment.CenterStart).size(15.dp), tint = colors.onAccent)
        }
    }
}

private fun requestNoticePermission(context: android.content.Context, enabled: Boolean) {
    if (enabled && context is Activity && missingNotificationPermission(context)) {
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
                UpdatePhase.Checking -> OutlinedButton(onClick = {}, enabled = false) { Text("检查中…") }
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
    var menu by remember { mutableStateOf<String?>(null) }
    var showAddress by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    val context = LocalContext.current
    SettingsGroup {
        if (s.runtimeEndpoints.isNotEmpty()) {
            Text("已保存的电脑", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        s.runtimeEndpoints.forEach { endpoint ->
            val active = endpoint.id == s.activeRuntimeEndpointId
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (active) Icon(Icons.Outlined.Check, null, Modifier.size(17.dp), tint = palette.success)
                        Text(endpoint.name.ifBlank { "电脑连接" }, style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(endpoint.apiBase, style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (active) {
                        val auth = when {
                            s.apiKey.isBlank() -> "没有密钥"
                            s.useBearer -> "Bearer"
                            else -> "X-API-Key"
                        }
                        Text("当前使用 · $auth", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                }
                if (!active) TextButton(onClick = { vm.activateRuntimeEndpoint(endpoint.id) }) { Text("切换") }
                Box {
                    IconButton(onClick = { menu = endpoint.id }) {
                        Icon(Icons.Outlined.MoreVert, "管理连接 ${endpoint.name}", tint = palette.textSecondary)
                    }
                    DropdownMenu(expanded = menu == endpoint.id, onDismissRequest = { menu = null }) {
                        DropdownMenuItem(text = { Text("查看完整地址") },
                            onClick = { menu = null; showAddress = endpoint })
                        DropdownMenuItem(text = { Text("复制地址") }, onClick = {
                            menu = null
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("luckyagent-endpoint", endpoint.apiBase))
                        })
                        DropdownMenuItem(text = { Text("编辑连接") }, onClick = { menu = null; editing = endpoint },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) })
                        if (s.runtimeEndpoints.size > 1) {
                            DropdownMenuItem(text = { Text("删除连接", color = palette.danger) },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = palette.danger) },
                                onClick = { menu = null; deleting = endpoint })
                        }
                    }
                }
            }
            SettingsDivider()
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EndpointAction("扫码", Icons.Outlined.QrCodeScanner, onScan)
            EndpointAction("相册", Icons.Outlined.PhotoLibrary, onPickQrImage)
            EndpointAction("添加", Icons.Outlined.Add) {
                editing = RuntimeEndpoint(id = UUID.randomUUID().toString(), name = "", apiBase = "")
            }
        }
        Text("扫描电脑上 lh qr 生成的二维码。临时密钥默认 24 小时有效，服务重启后失效。",
            color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
    showAddress?.let { endpoint ->
        AlertDialog(
            onDismissRequest = { showAddress = null },
            title = { Text("完整地址") },
            text = { SelectionContainer { Text(endpoint.apiBase, Modifier.verticalScroll(rememberScrollState())) } },
            confirmButton = { TextButton(onClick = { showAddress = null }) { Text("关闭") } },
        )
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
private fun EndpointAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = CloverTheme.colors.text)) {
        Icon(icon, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(5.dp))
        Text(label)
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
        Text(socketStateLabel(state.socketState, responding = state.isResponding, addressMissing = state.settings.apiBase.isBlank()),
            color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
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
            "LuckyAgent Android 可连接电脑，也可独立聊天。电脑模式下，运行时和工具由连接的电脑提供。",
            color = CloverTheme.colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "在「连接与渠道」中管理渠道，在「服务器配置」中调整电脑端设置。",
            color = CloverTheme.colors.textTertiary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
