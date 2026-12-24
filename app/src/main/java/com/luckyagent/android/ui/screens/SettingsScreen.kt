package com.luckyagent.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.UUID
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.RuntimeEndpoint
import com.luckyagent.android.data.settings.normalizeFontFamily
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.UpdatePhase
import android.Manifest
import android.app.Activity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.luckyagent.android.data.notification.ChatNotificationHelper
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverSegmentedRow
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.cloverImageOutline
import com.luckyagent.android.ui.components.rememberAppearanceFile
import com.luckyagent.android.ui.components.rememberCloverHaptics
import com.luckyagent.android.ui.components.shouldTriggerSliderTick
import com.luckyagent.android.ui.components.sliderHapticBucket
import com.luckyagent.android.ui.components.socketStateLabel
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.normalizeThemeMode
import com.luckyagent.android.ui.theme.tabularDigits

@Composable
fun SettingsScreen(
    state: AppUiState,
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    onScan: () -> Unit = {},
    onPickQrImage: () -> Unit = {},
    navigationOpen: Boolean = false,
) {
    val s = state.settings
    val colors = CloverTheme.colors
    val useTwoColumns = LocalConfiguration.current.screenWidthDp >= 1000
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(showDetails) {
        if (!showDetails) backProgress = 0f
    }
    PredictiveBackHandler(enabled = showDetails && !navigationOpen) { progress ->
        try {
            progress.collect { event -> backProgress = event.progress }
            showDetails = false
        } finally {
            backProgress = 0f
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
            ScreenHeader(
                eyebrow = "连接与外观",
                title = appDestinationTitle(AppDestination.Settings),
                subtitle = "此设备的连接、外观与通知",
                onBack = if (showDetails) ({ showDetails = false }) else onBack,
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(LocalContentHorizontalInsets.current)
                    .graphicsLayer {
                        if (backProgress > 0f) {
                            val s = 1f - backProgress * 0.04f
                            scaleX = s
                            scaleY = s
                            translationX = backProgress * 20.dp.toPx()
                        }
                    },
            ) {
                if (!showDetails) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        SettingsConnectionSummary(s, state.socketState, onOpen = { showDetails = true })
                    }
                    Spacer(Modifier.navigationBarsPadding().height(24.dp))
                    return@Column
                }

                if (useTwoColumns) {
                    Row(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1.25f)) {
                            SettingsSectionTitle("连接")
                            StandaloneConnectionCard(state, s, vm)
                            Spacer(Modifier.height(12.dp))
                            SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                            Spacer(Modifier.height(12.dp))
                            SettingsSessionCard(s, vm, state.hiddenSessionCards.size)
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
                        StandaloneConnectionCard(state, s, vm)
                        SettingsEndpointCard(s, vm, onScan, onPickQrImage)
                        SettingsSessionCard(s, vm, state.hiddenSessionCards.size)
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
                Spacer(Modifier.navigationBarsPadding().height(24.dp))
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsConnectionSummary(
    settings: ClientSettings,
    socket: SocketState,
    onOpen: () -> Unit,
) {
    val colors = CloverTheme.colors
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
        Text("连接", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("地址、密钥和外观先收着。打开详细设置后再改。", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Text(host, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(url, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), maxLines = 2, overflow = TextOverflow.Ellipsis)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetaChip(settings.sessionId.ifBlank { "android-main" }.take(24))
            MetaChip(auth)
            MetaChip(link)
        }
        if (connectionNeedsAction(socket, settings.apiBase.isBlank())) {
            Text(connectionFailureLine(settings.apiBase.isBlank()), color = colors.danger, style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("打开详细设置") }
    }
}

@Composable
internal fun StandaloneConnectionCard(state: AppUiState, settings: ClientSettings, vm: AppViewModel) {
    val colors = CloverTheme.colors
    var apiBase by rememberSaveable(settings.standaloneApiBase) { mutableStateOf(settings.standaloneApiBase) }
    var apiKey by rememberSaveable(settings.standaloneApiKey) { mutableStateOf(settings.standaloneApiKey) }
    var model by rememberSaveable(settings.standaloneModel) { mutableStateOf(settings.standaloneModel) }
    var showApiKey by remember { mutableStateOf(false) }
    val standalone = settings.connectionMode == "standalone"
    CloverCard {
        Text("独立聊天", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("只填模型 Key 和 URL。电脑连接仍保留，两种模式互不覆盖。", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        CloverSegmentedRow(
            options = listOf("runtime" to "电脑", "standalone" to "独立"),
            selected = if (standalone) "standalone" else "runtime",
            onSelect = { mode ->
                if (mode == "standalone") vm.useStandaloneConnection() else vm.useRuntimeConnection()
            },
        )
        OutlinedTextField(apiBase, { apiBase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型 URL") }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true)
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("模型 Key") },
            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showApiKey = !showApiKey }) {
                    Icon(
                        if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showApiKey) "隐藏密钥" else "显示密钥",
                    )
                }
            },
            singleLine = true,
        )
        OutlinedTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型名") }, placeholder = { Text("留空时使用网关返回的第一个模型") }, singleLine = true)
        Button(
            onClick = { vm.saveStandaloneSettings(apiBase, apiKey, model) },
            enabled = apiBase.isNotBlank() && apiKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存并检查") }
        val notice = state.standaloneNotice
        notice?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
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

@Composable
internal fun SettingsAppearanceCard(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    val haptics = rememberCloverHaptics()
    val hasWallpaper = LocalHasWallpaper.current
    val s = state.settings
    val backgroundPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) vm.setChatBackground(uri) }
    val avatarPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) vm.setAvatar(uri) }
    val background = rememberAppearanceFile(s.chatBackgroundFile, s.chatBackgroundVersion) { ctx, name ->
        AppearanceStore.file(ctx, name).takeIf { it.exists() }
    }
    val avatar = rememberAppearanceFile(s.avatarFile, s.avatarVersion, AppearanceStore::resolveAvatarFile)
    CloverCard {
        Text("外观", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("只保存在这台手机上，不会上传。背景铺在每个页面后面。输入区只留中间那条。开始收集在加号菜单里；收集中的状态显示在输入框上方，可以查看、提交或放弃。", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Text("主题外观", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "默认跟随系统深浅色；也可以手动固定为浅色或深色。",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        CloverSegmentedRow(
            options = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色"),
            selected = normalizeThemeMode(s.themeMode),
            onSelect = vm::updateThemeMode,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppearancePreview(background, s.chatBackgroundVersion, avatar, s.avatarVersion)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (background != null) "聊天背景已设置" else "聊天背景使用默认背景", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                Text(if (avatar != null) "右上角使用自定义头像" else "右上角使用默认图标", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    backgroundPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !state.appearanceBusy,
            ) { Text(if (state.appearanceBusy) "处理中" else "选择背景") }
            if (background != null) TextButton(onClick = { vm.setChatBackground(null) }) { Text("恢复默认") }
        }
        if (background != null) {
            Text(
                "遮罩 ${s.chatBackgroundDim}%",
                color = colors.textTertiary,
                style = MaterialTheme.typography.labelSmall.tabularDigits(),
            )
            var dimBucket by remember {
                mutableIntStateOf(sliderHapticBucket(s.chatBackgroundDim.toFloat()))
            }
            androidx.compose.material3.Slider(
                value = s.chatBackgroundDim.toFloat(),
                onValueChange = { raw ->
                    val nextBucket = sliderHapticBucket(raw)
                    if (shouldTriggerSliderTick(dimBucket, nextBucket)) {
                        dimBucket = nextBucket
                        haptics.tick()
                    }
                    vm.setChatBackgroundDim(raw.toInt())
                },
                valueRange = 0f..70f,
            )
        }
        Text("组件透明度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            if (hasWallpaper) {
                "0 全透明，100 不透明。拖动后立刻生效。"
            } else {
                "当前未设背景，顶栏和卡片保持纯色纸面质感；设置背景后按以下透明度显示。"
            },
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        OpacitySlider("输入条", s.composerOpacity) { value -> vm.updateSettings { it.copy(composerOpacity = value) } }
        OpacitySlider("消息气泡", s.bubbleOpacity) { value -> vm.updateSettings { it.copy(bubbleOpacity = value) } }
        OpacitySlider("顶栏", s.chromeOpacity) { value -> vm.updateSettings { it.copy(chromeOpacity = value) } }
        OpacitySlider("卡片", s.cardOpacity) { value -> vm.updateSettings { it.copy(cardOpacity = value) } }
        OpacitySlider("侧栏", s.drawerOpacity) { value -> vm.updateSettings { it.copy(drawerOpacity = value) } }
        OpacitySlider("回顾", s.recapOpacity) { value -> vm.updateSettings { it.copy(recapOpacity = value) } }
        Text("阅读字体", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "使用 Android 内置字体，不联网下载。界面按钮保持无衬线体，正文可按习惯切换。",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        CloverSegmentedRow(
            options = listOf("serif" to "典雅衬线", "sans" to "现代无衬线", "mono" to "等宽代码"),
            selected = normalizeFontFamily(s.fontFamily),
            onSelect = { font -> vm.updateSettings { it.copy(fontFamily = font) } },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CloverRadii.Nested))
                .background(colors.surfaceAlt)
                .border(1.dp, colors.border.copy(alpha = 0.65f), RoundedCornerShape(CloverRadii.Nested))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "CHROME · 界面无衬线",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "正文阅读示例：山风穿过四叶草的叶脉，数字 0123456789 清晰落定。",
                    style = CloverTheme.prose.body.tabularDigits(),
                    color = colors.text,
                )
            }
        }
        Text(
            "字号 ${(s.fontScale * 100).toInt()}%",
            color = colors.textTertiary,
            style = MaterialTheme.typography.labelSmall.tabularDigits(),
        )
        var scaleBucket by remember {
            mutableIntStateOf(sliderHapticBucket(s.fontScale * 100f))
        }
        androidx.compose.material3.Slider(
            value = s.fontScale,
            onValueChange = { value ->
                val nextBucket = sliderHapticBucket(value * 100f)
                if (shouldTriggerSliderTick(scaleBucket, nextBucket)) {
                    scaleBucket = nextBucket
                    haptics.tick()
                }
                vm.updateSettings { it.copy(fontScale = value) }
            },
            valueRange = 0.85f..1.35f,
            steps = 0,
        )
        Text(
            "字号会同步应用到聊天正文、Markdown、代码说明和侧栏。",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    avatarPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                enabled = !state.appearanceBusy,
            ) { Text(if (state.appearanceBusy) "处理中" else "选择头像") }
            if (avatar != null) TextButton(onClick = { vm.setAvatar(null) }) { Text("恢复默认") }
        }
    }
}

@Composable
private fun OpacitySlider(label: String, value: Int, onChange: (Int) -> Unit) {
    val haptics = rememberCloverHaptics()
    var lastBucket by remember { mutableIntStateOf(sliderHapticBucket(value.toFloat())) }
    Text(
        "$label $value%",
        color = CloverTheme.colors.textTertiary,
        style = MaterialTheme.typography.labelSmall.tabularDigits(),
    )
    androidx.compose.material3.Slider(
        value = value.toFloat(),
        onValueChange = { raw ->
            val nextBucket = sliderHapticBucket(raw)
            if (shouldTriggerSliderTick(lastBucket, nextBucket)) {
                lastBucket = nextBucket
                haptics.tick()
            }
            onChange(raw.toInt().coerceIn(0, 100))
        },
        valueRange = 0f..100f,
    )
}

@Composable
private fun AppearancePreview(
    background: java.io.File?,
    backgroundVersion: Long,
    avatar: java.io.File?,
    avatarVersion: Long,
) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val previewShape = RoundedCornerShape(CloverRadii.Nested)
    Box(
        Modifier
            .size(72.dp)
            .clip(previewShape)
            .background(colors.surfaceAlt)
            .cloverImageOutline(previewShape),
        contentAlignment = Alignment.TopEnd,
    ) {
        if (background != null) {
            coil.compose.AsyncImage(
                model = AppearanceStore.imageRequest(context, background, backgroundVersion),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .padding(6.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(colors.bg)
                .cloverImageOutline(CircleShape),
        ) {
            if (avatar != null) {
                coil.compose.AsyncImage(
                    model = AppearanceStore.imageRequest(context, avatar, avatarVersion),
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
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val permissionMissing = android.os.Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
    CloverCard {
        Text("通知", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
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
            val capability = ChatNotificationHelper(context).cronNotificationCapability()
            Text(
                "推送：开。系统通知权限：${if (capability.notificationsEnabled) "开" else "关"}。定时渠道：${if (capability.channelEnabled) "开" else "关"}。",
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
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
            Text("Android 系统通知权限未开启。", color = colors.danger, style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = {
                    if (context is Activity) ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
                },
            ) { Text("去授权") }
        }
    }
}

@Composable
private fun SettingsPerformanceDiagnosticsCard(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    val enabled = state.settings.performanceDiagnosticsEnabled
    CloverCard {
        Text("性能诊断", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "只在开启并手动开始采集时记录接口、滚动和 Markdown 数据。每 15 分钟批量上传到当前 LuckyAgent。",
            color = colors.textSecondary,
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
    val colors = CloverTheme.colors
    val haptics = rememberCloverHaptics()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.text)
            Text(body, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.toggle(it)
                onChecked(it)
            },
        )
    }
}

private fun requestNoticePermission(context: android.content.Context, enabled: Boolean) {
    if (enabled && android.os.Build.VERSION.SDK_INT >= 33 && context is Activity) {
        ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
    }
}

@Composable
internal fun SettingsUpdateCard(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    val update = state.update
    CloverCard {
        Text("应用更新", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("当前版本 ${update.currentVersion}", color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium.tabularDigits())
        val status = when (update.phase) {
            UpdatePhase.Idle -> "可从 GitHub Releases 检查是否有新版本 APK。"
            UpdatePhase.Checking -> "正在检查 GitHub Releases…"
            UpdatePhase.UpToDate -> "已是最新版本。"
            UpdatePhase.Available -> "发现新版本：${update.latest?.release?.tagName.orEmpty()}"
            UpdatePhase.Downloading -> "正在下载 APK…"
            UpdatePhase.ReadyToInstall -> "APK 已下载完成，点击“安装”继续。"
            UpdatePhase.Error -> update.error ?: "检查更新失败。"
        }
        Text(status, color = if (update.phase == UpdatePhase.Error) colors.danger else colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        if (update.phase == UpdatePhase.Downloading) {
            androidx.compose.material3.LinearProgressIndicator(progress = { (update.downloadProgress ?: 0).coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
            Text("${update.downloadProgress ?: 0}%", color = colors.textTertiary, style = MaterialTheme.typography.labelSmall.tabularDigits())
        }
        update.installBlockReason?.let { Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall) }
        update.latest?.release?.body?.trim()?.takeIf { it.isNotBlank() }?.let { body ->
            Text(body.replace(Regex("\\s+"), " ").take(180), color = colors.textTertiary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (update.phase) {
                UpdatePhase.Available -> {
                    Button(onClick = vm::downloadUpdate, enabled = com.luckyagent.android.BuildConfig.BUILD_TYPE == "release") { Text("下载 APK") }
                    TextButton(onClick = vm::openReleasePage) { Text("查看发行页") }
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
    val colors = CloverTheme.colors
    var editing by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    var deleting by remember { mutableStateOf<RuntimeEndpoint?>(null) }
    CloverCard {
        Text("连接节点", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text("管理电脑端地址并切换当前使用的节点", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onScan) {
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
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        s.runtimeEndpoints.forEach { endpoint ->
            val active = endpoint.id == s.activeRuntimeEndpointId
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) colors.accentSoft else colors.surfaceAlt)
                    .border(
                        1.dp,
                        if (active) colors.accent.copy(alpha = 0.35f) else colors.border,
                        RoundedCornerShape(14.dp),
                    )
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        endpointDisplayName(endpoint.name),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    DetailDisclosure("完整地址", endpoint.apiBase, previewLines = 2, monospace = true)
                    if (active) StatusChip("connected", "当前使用")
                }
                if (!active) {
                    TextButton(onClick = { vm.activateRuntimeEndpoint(endpoint.id) }) { Text("切换") }
                }
                IconButton(onClick = { editing = endpoint }) {
                    Icon(Icons.Outlined.Edit, contentDescription = "编辑节点", tint = colors.textSecondary)
                }
                if (s.runtimeEndpoints.size > 1) {
                    IconButton(onClick = { deleting = endpoint }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除节点", tint = colors.textTertiary)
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
            title = { Text("删除此节点？") },
            text = { Text("将从本设备移除 ${endpointDisplayName(endpoint.name)}。") },
            confirmButton = {
                TextButton(onClick = { vm.deleteRuntimeEndpoint(endpoint.id); deleting = null }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun SettingsSessionCard(s: ClientSettings, vm: AppViewModel, hiddenCardsCount: Int) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    CloverCard {
        Text("当前会话", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "将从当前连接节点加载该会话的消息记录。",
            color = colors.textSecondary,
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
        if (hiddenCardsCount > 0) {
            OutlinedButton(
                onClick = vm::restoreHiddenSessionCards,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("恢复已隐藏卡片（$hiddenCardsCount）", style = MaterialTheme.typography.labelLarge.tabularDigits())
            }
        }
    }
}

@Composable
internal fun RuntimeEndpointDialog(
    endpoint: RuntimeEndpoint,
    onDismiss: () -> Unit,
    onSave: (RuntimeEndpoint) -> Unit,
) {
    val colors = CloverTheme.colors
    val haptics = rememberCloverHaptics()
    var name by remember(endpoint.id) { mutableStateOf(endpoint.name) }
    var apiBase by remember(endpoint.id) { mutableStateOf(endpoint.apiBase) }
    var apiKey by remember(endpoint.id) { mutableStateOf(endpoint.apiKey) }
    var wsUrl by remember(endpoint.id) { mutableStateOf(endpoint.wsUrl) }
    var useBearer by remember(endpoint.id) { mutableStateOf(endpoint.useBearer) }
    var showApiKey by remember(endpoint.id) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (endpoint.name.isBlank()) "添加连接节点" else "编辑连接节点") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), label = { Text("名称") }, singleLine = true)
                OutlinedTextField(apiBase, { apiBase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("服务地址") }, placeholder = { Text("http://192.168.x.x:18789") }, singleLine = true)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API 令牌 / 密钥") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showApiKey) "隐藏密钥" else "显示密钥",
                            )
                        }
                    },
                )
                OutlinedTextField(wsUrl, { wsUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("WebSocket 地址（可选）") }, placeholder = { Text("默认根据服务地址自动推导") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("使用 Bearer 鉴权", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                        Text("关闭时改用 X-API-Key 请求头", color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = useBearer,
                        onCheckedChange = {
                            haptics.toggle(it)
                            useBearer = it
                        },
                    )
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
    val colors = CloverTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (focused) colors.accent else colors.textTertiary)
        Box(Modifier.fillMaxWidth().height(38.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = colors.textTertiary, style = MaterialTheme.typography.bodyMedium)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                interactionSource = interaction,
                cursorBrush = SolidColor(colors.accent),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text, fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(Modifier.fillMaxWidth().height(if (focused) 2.dp else 1.dp).background(if (focused) colors.accent else colors.border, RoundedCornerShape(2.dp)))
    }
}

@Composable
internal fun SettingsLiveCard(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    CloverCard {
        Text("连接检查", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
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
            Text(connectionFailureLine(state.settings.apiBase.isBlank()), color = colors.danger, style = MaterialTheme.typography.bodySmall)
        }
        state.healthText?.let { DetailDisclosure("服务响应", it, json = true, previewLines = 1) }
        activityStatusLine(state.activityLine)?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun SettingsAboutCard() {
    val colors = CloverTheme.colors
    CloverCard {
        Text("关于这个客户端", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "LuckyAgent Android 是已连接电脑的远程界面。聊天、轨迹、渠道、技能和记忆都通过这台电脑的接口读写。手机里没有嵌入运行时。",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "渠道的启动和停止在渠道页。其他服务配置仍由已连接的电脑管理。",
            color = colors.textTertiary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun endpointDisplayName(name: String): String = when {
    name.isBlank() -> "未命名节点"
    name.equals("Default", ignoreCase = true) -> "默认节点"
    else -> name
}
