package com.luckyagent.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cable
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.UUID
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.UpdatePhase
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.luckyagent.android.data.notification.ChatNotificationHelper
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import com.luckyagent.android.ui.theme.normalizeFontFamily

@Composable
fun SettingsScreen(
    state: AppUiState,
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onScan: () -> Unit = {},
    onPickQrImage: () -> Unit = {},
) {
    val s = state.settings
    val useTwoColumns = LocalConfiguration.current.screenWidthDp >= 1000
    var showDetails by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showDetails) { showDetails = false }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader(
            eyebrow = "设备连接",
            title = "基础设置",
            subtitle = "此设备的连接、外观与通知",
            onBack = onBack,
        )

        if (!showDetails) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsConnectionSummary(s, state.socketState, onOpen = { showDetails = true })
            }
            Spacer(Modifier.height(24.dp))
            return@Column
        }

        if (useTwoColumns) {
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1.25f)) {
                    SettingsSectionTitle("连接")
                    StandaloneConnectionCard(s, vm, state.standaloneNotice)
                    Spacer(Modifier.height(12.dp))
                    SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                    Spacer(Modifier.height(12.dp))
                    SettingsSessionCard(s, vm)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsSectionTitle("状态与外观")
                    SettingsLiveCard(state, vm)
                    SettingsAppearanceCard(state, vm)
                    SettingsSectionTitle("通知与版本")
                    SettingsNotificationsCard(state, vm)
                    SettingsPerformanceDiagnosticsCard(state, vm)
                    SettingsUpdateCard(state, vm)
                    SettingsAboutCard()
                }
            }
        } else {
            Column(
                Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsSectionTitle("连接")
                StandaloneConnectionCard(s, vm, state.standaloneNotice)
                SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                SettingsSessionCard(s, vm)
                SettingsSectionTitle("状态与外观")
                SettingsLiveCard(state, vm)
                SettingsAppearanceCard(state, vm)
                SettingsSectionTitle("通知与版本")
                SettingsNotificationsCard(state, vm)
                SettingsPerformanceDiagnosticsCard(state, vm)
                SettingsUpdateCard(state, vm)
                SettingsAboutCard()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsConnectionSummary(
    settings: ClientSettings,
    socket: SocketState,
    onOpen: () -> Unit,
) {
    val palette = CloverTheme.colors
    val endpoint = settings.runtimeEndpoints.firstOrNull { it.id == settings.activeRuntimeEndpointId }
        ?: settings.runtimeEndpoints.firstOrNull()
    val host = endpoint?.name?.ifBlank { null } ?: "默认"
    val url = endpoint?.apiBase?.ifBlank { null } ?: settings.apiBase.ifBlank { "未设置服务地址" }
    val auth = when {
        settings.apiKey.isBlank() -> "没有密钥"
        settings.useBearer -> "Bearer"
        else -> "X-API-Key"
    }
    val link = socketStateLabel(socket, addressMissing = settings.apiBase.isBlank())
    CloverCard {
        Text("连接", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("地址、密钥和外观先收着。打开详细设置后再改。", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        Text(host, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(url, color = palette.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetaChip(settings.sessionId.ifBlank { "android-main" }.take(24))
            MetaChip(auth)
            MetaChip(link)
        }
        if (connectionNeedsAction(socket, settings.apiBase.isBlank())) {
            Text(connectionFailureLine(settings.apiBase.isBlank()), color = palette.danger, style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("打开详细设置") }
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
    CloverCard {
        Text("独立聊天", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("只填模型 Key 和 URL。电脑连接仍保留，两种模式互不覆盖。", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::useRuntimeConnection, enabled = standalone) { Text("电脑") }
            Button(onClick = vm::useStandaloneConnection, enabled = !standalone) { Text("独立") }
        }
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
private fun SettingsSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = CloverTheme.colors.textTertiary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsAppearanceCard(state: AppUiState, vm: AppViewModel) {
    val palette = CloverTheme.colors
    val s = state.settings
    val context = LocalContext.current
    val backgroundPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) vm.setChatBackground(uri) }
    val avatarPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) vm.setAvatar(uri) }
    val backgroundModel = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(s.chatBackgroundFile, crossfade = false, version = s.chatBackgroundVersion)
    val avatarModel = com.luckyagent.android.ui.components.rememberAppearanceImageRequest(s.avatarFile, crossfade = false, version = s.avatarVersion)
    CloverCard {
        Text("外观", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("只保存在这台手机上，不会上传。背景铺在每个页面后面。输入区只留中间那条。开始收集在加号菜单里；收集中的状态显示在输入框上方，可以查看、提交或放弃。", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        state.snackbarMessage?.let { message ->
            Text(message, color = if (message.contains("没能")) palette.danger else palette.text, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppearancePreview(backgroundModel, avatarModel)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (backgroundModel != null) "聊天背景已设置" else "聊天背景使用默认浅色", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Text(if (avatarModel != null) "右上角使用自定义头像" else "右上角使用默认图标", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    backgroundPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !state.appearanceBusy,
            ) { Text(if (state.appearanceBusy) "处理中" else "选择背景") }
            if (backgroundModel != null) TextButton(onClick = { vm.setChatBackground(null) }) { Text("恢复默认") }
        }
        if (backgroundModel != null) {
            Text("遮罩 ${s.chatBackgroundDim}", color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
            androidx.compose.material3.Slider(
                value = s.chatBackgroundDim.toFloat(),
                onValueChange = { vm.setChatBackgroundDim(it.toInt()) },
                valueRange = 0f..70f,
            )
        }
        Text("组件透明度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("0 全透明，100 不透明。拖动后立刻生效。", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        OpacitySlider("输入条", s.composerOpacity) { value -> vm.updateSettings { it.copy(composerOpacity = value) } }
        OpacitySlider("消息气泡", s.bubbleOpacity) { value -> vm.updateSettings { it.copy(bubbleOpacity = value) } }
        OpacitySlider("顶栏", s.chromeOpacity) { value -> vm.updateSettings { it.copy(chromeOpacity = value) } }
        OpacitySlider("卡片", s.cardOpacity) { value -> vm.updateSettings { it.copy(cardOpacity = value) } }
        OpacitySlider("侧栏", s.drawerOpacity) { value -> vm.updateSettings { it.copy(drawerOpacity = value) } }
        OpacitySlider("回顾", s.recapOpacity) { value -> vm.updateSettings { it.copy(recapOpacity = value) } }
        Text("字体风格", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "内置温润文楷字体（开源文楷衍生子集），离线即用、不联网下载。温润文楷兼顾界面与长文阅读，也可切换系统衬线或无衬线字体。",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        val activeFontFamily = normalizeFontFamily(s.fontFamily)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                FONT_FAMILY_WENKAI to "温润文楷",
                FONT_FAMILY_SERIF to "典雅衬线",
                FONT_FAMILY_SANS to "现代无衬线",
            ).forEach { (optionId, label) ->
                if (activeFontFamily == optionId) {
                    Button(onClick = {}) { Text(label) }
                } else {
                    OutlinedButton(onClick = { vm.updateSettings { it.copy(fontFamily = optionId) } }) {
                        Text(label)
                    }
                }
            }
        }
        Text("字号 ${(s.fontScale * 100).toInt()}%", color = palette.textTertiary, style = MaterialTheme.typography.labelSmall)
        androidx.compose.material3.Slider(
            value = s.fontScale,
            onValueChange = { value -> vm.updateSettings { it.copy(fontScale = value) } },
            valueRange = 0.85f..1.35f,
            steps = 0,
        )
        Text(
            "字号会同步应用到聊天正文、Markdown、代码说明和侧栏。",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    avatarPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !state.appearanceBusy,
            ) { Text(if (state.appearanceBusy) "处理中" else "选择头像") }
            if (avatarModel != null) TextButton(onClick = { vm.setAvatar(null) }) { Text("恢复默认") }
        }
    }
}

@Composable
private fun OpacitySlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Text("$label $value", color = CloverTheme.colors.textTertiary, style = MaterialTheme.typography.labelSmall)
    androidx.compose.material3.Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toInt().coerceIn(0, 100)) },
        valueRange = 0f..100f,
    )
}

@Composable
private fun AppearancePreview(backgroundModel: coil.request.ImageRequest?, avatarModel: coil.request.ImageRequest?) {
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(CloverRadii.Nested)).background(CloverTheme.colors.bg),
        contentAlignment = Alignment.TopEnd,
    ) {
        if (backgroundModel != null) {
            coil.compose.AsyncImage(
                model = backgroundModel,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.padding(6.dp).size(22.dp).clip(CircleShape).background(CloverTheme.colors.bg)) {
            if (avatarModel != null) {
                coil.compose.AsyncImage(
                    model = avatarModel,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
internal fun SettingsNotificationsCard(state: AppUiState, vm: AppViewModel) {
    val context = LocalContext.current
    val permissionMissing = android.os.Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
    CloverCard {
        if (state.settings.connectionMode == "runtime") {
            Text("主会话回访", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((mode, label) in listOf("quiet" to "仅进展", "brief" to "简短问候", "off" to "关闭")) {
                    FilterChip(
                        selected = state.settings.mainReturnMode == mode,
                        onClick = { vm.updateSettings { it.copy(mainReturnMode = mode) } },
                        label = { Text(label) },
                    )
                }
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
            body = "定时任务这次跑完或失败时通知一次。同一次执行只弹一次。这是普通提醒，不是全屏闹钟。系统通知权限和这条渠道要分开开着，才会弹出。",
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
                    "推送：开。系统通知权限：${if (cap.notificationsEnabled) "开" else "关"}。定时渠道：${if (cap.channelEnabled) "开" else "关"}。",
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
            body = "默认关。打开后，进行中的变化只更新一条不响的通知。完成、失败和卡住仍会响。",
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
    CloverCard {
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
            onChecked = { vm.updateSettings { it.copy(performanceDiagnosticsEnabled = it.performanceDiagnosticsEnabled.not()) } },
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
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private fun requestNoticePermission(context: android.content.Context, enabled: Boolean) {
    if (enabled && android.os.Build.VERSION.SDK_INT >= 33 && context is Activity) {
        ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
    }
}

@Composable
internal fun SettingsUpdateCard(state: AppUiState, vm: AppViewModel) {
    val palette = CloverTheme.colors
    val update = state.update
    CloverCard {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    CloverCard {
        Text("电脑连接", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("管理电脑并切换当前连接", color = palette.textSecondary, style = MaterialTheme.typography.bodySmall)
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
            "扫电脑上 lh qr 打出的码，会写入局域网地址和临时 key。这把 key 默认 24 小时，API 重启后立即失效。",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        s.runtimeEndpoints.forEach { endpoint ->
            val active = endpoint.id == s.activeRuntimeEndpointId
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (active) palette.accent.copy(alpha = .08f) else palette.bg, RoundedCornerShape(CloverRadii.Nested))
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(endpoint.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    DetailDisclosure("完整地址", endpoint.apiBase, previewLines = 2)
                    if (active) Text("当前使用", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                }
                if (!active) {
                    TextButton(onClick = { vm.activateRuntimeEndpoint(endpoint.id) }) { Text("切换") }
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
    CloverCard {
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

@Composable
internal fun SettingsLiveCard(state: AppUiState, vm: AppViewModel) {
    CloverCard {
        Text("连接检查", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    CloverCard {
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
