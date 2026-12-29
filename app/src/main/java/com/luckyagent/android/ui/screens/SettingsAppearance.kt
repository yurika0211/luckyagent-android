package com.luckyagent.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.effectiveChromeAlpha
import com.luckyagent.android.ui.components.rememberAppearanceImageRequest
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import com.luckyagent.android.ui.theme.cloverFontFamilyLabel
import com.luckyagent.android.ui.theme.normalizeFontFamily
import kotlin.math.roundToInt

internal enum class PreviewScene(val label: String) {
    Chat("聊天"), Deck("总览"), Avatar("头像"), Drawer("侧栏"), Review("回顾")
}

// Commit only the edited field against the latest repository snapshot.
internal enum class AppearanceField(
    val label: String,
    val scene: PreviewScene?,
    val range: IntRange = 0..100,
) {
    Dim("背景遮罩", null, 0..70),
    Scale("字号", null, 85..135),
    Composer("输入条", PreviewScene.Chat),
    Bubble("消息气泡", PreviewScene.Chat),
    Chrome("顶栏", PreviewScene.Deck),
    Card("卡片", PreviewScene.Deck),
    Drawer("侧栏", PreviewScene.Drawer),
    Recap("回顾", PreviewScene.Review);

    fun read(s: ClientSettings): Int = when (this) {
        Dim -> s.chatBackgroundDim
        Scale -> (s.fontScale * 100).roundToInt()
        Composer -> s.composerOpacity
        Bubble -> s.bubbleOpacity
        Chrome -> s.chromeOpacity
        Card -> s.cardOpacity
        Drawer -> s.drawerOpacity
        Recap -> s.recapOpacity
    }.coerceIn(range)

    fun applyTo(s: ClientSettings, raw: Int): ClientSettings {
        val value = raw.coerceIn(range)
        return when (this) {
            Dim -> s.copy(chatBackgroundDim = value)
            Scale -> s.copy(fontScale = value / 100f)
            Composer -> s.copy(composerOpacity = value)
            Bubble -> s.copy(bubbleOpacity = value)
            Chrome -> s.copy(chromeOpacity = value)
            Card -> s.copy(cardOpacity = value)
            Drawer -> s.copy(drawerOpacity = value)
            Recap -> s.copy(recapOpacity = value)
        }
    }
}

@Composable
internal fun SettingsChoices(labels: List<String>, selected: Int, choose: (Int) -> Unit) {
    val colors = CloverTheme.colors
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (active) colors.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
                    .selectable(selected = active, role = Role.RadioButton) { if (!active) choose(index) }
                    .heightIn(min = 48.dp).padding(horizontal = 1.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = colors.text)
                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.text,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun SettingsAvatar(s: ClientSettings, modifier: Modifier) {
    val request = rememberAppearanceImageRequest(s.avatarFile, crossfade = false, version = s.avatarVersion)
    if (request == null) {
        Icon(Icons.Outlined.AccountCircle, null, modifier, tint = CloverTheme.colors.textSecondary)
    } else {
        AsyncImage(request, contentDescription = "头像", modifier = modifier.clip(CircleShape), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun SettingsAppearanceCard(state: AppUiState, vm: AppViewModel, insets: PaddingValues) {
    val source = state.settings
    val wallpaper = rememberAppearanceImageRequest(source.chatBackgroundFile, false, source.chatBackgroundVersion)
    var scene by rememberSaveable { mutableStateOf(PreviewScene.Chat) }
    var drag by remember { mutableStateOf<Pair<AppearanceField, Int>?>(null) }
    val current = drag?.let { (field, n) -> field.applyTo(source, n) } ?: source
    val backgroundPicker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) vm.setChatBackground(uri)
    }
    val avatarPicker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) vm.setAvatar(uri)
    }
    @Composable
    fun SliderRow(field: AppearanceField) {
        val percent = field.read(current)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(field.label, style = MaterialTheme.typography.bodyMedium)
            Text("$percent%", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = percent.toFloat(),
            valueRange = field.range.first.toFloat()..field.range.last.toFloat(),
            modifier = Modifier.semantics { contentDescription = field.label },
            onValueChange = { raw ->
                field.scene?.let { scene = it }
                drag = field to raw.roundToInt()
            },
            onValueChangeFinished = {
                val change = drag
                if (change?.first == field) {
                    val value = change.second
                    drag = null
                    if (field.read(source) != value) vm.updateSettings { field.applyTo(it, value) }
                }
            },
        )
    }
    @Composable
    fun Controls() {
        SettingsGroup {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    enabled = !state.appearanceBusy,
                    onClick = { backgroundPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                ) { Text("选择背景") }
                if (source.chatBackgroundFile.isNotBlank()) {
                    TextButton(enabled = !state.appearanceBusy, onClick = { vm.setChatBackground(null) }) { Text("恢复默认") }
                }
            }
            if (source.chatBackgroundFile.isNotBlank()) SliderRow(AppearanceField.Dim)
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsAvatar(current, Modifier.size(32.dp))
                TextButton(
                    enabled = !state.appearanceBusy,
                    onClick = {
                        scene = PreviewScene.Avatar
                        avatarPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    },
                ) { Text("选择头像") }
                if (source.avatarFile.isNotBlank()) {
                    TextButton(enabled = !state.appearanceBusy, onClick = { vm.setAvatar(null) }) { Text("恢复默认") }
                }
            }
            Text("图片仅保存在本机", style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary)
            state.snackbarMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        SettingsGroup {
            val modes = listOf("system", "light", "dark")
            SettingsChoices(listOf("跟随系统", "浅色", "深色"), modes.indexOf(source.themeMode)) { mode ->
                vm.updateSettings { it.copy(themeMode = modes[mode]) }
            }
            val fonts = listOf(FONT_FAMILY_WENKAI, FONT_FAMILY_SERIF, FONT_FAMILY_SANS)
            SettingsChoices(fonts.map(::cloverFontFamilyLabel), fonts.indexOf(normalizeFontFamily(source.fontFamily))) { index ->
                vm.updateSettings { it.copy(fontFamily = fonts[index]) }
            }
            SliderRow(AppearanceField.Scale)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("显示会话卡片", Modifier.weight(1f))
                Switch(checked = source.showSessionCard, onCheckedChange = { show ->
                    vm.updateSettings { it.copy(showSessionCard = show) }
                }, modifier = Modifier.semantics { contentDescription = "显示会话卡片" })
            }
        }
        SettingsGroup {
            Text("组件透明度", style = MaterialTheme.typography.titleMedium)
            Text("0 全透明，100 不透明。顶栏和卡片在设置背景后生效。", style = MaterialTheme.typography.bodySmall)
            AppearanceField.entries.forEach { field -> if (field.scene != null) SliderRow(field) }
        }
    }
    @Composable
    fun Preview() {
        AppearanceScene(current, scene, wallpaper)
        SettingsChoices(PreviewScene.entries.map { it.label }, scene.ordinal) { scene = PreviewScene.entries[it] }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
        when {
            maxWidth >= 580.dp -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Preview() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { Controls() }
            }
            maxHeight < 410.dp -> Column(Modifier.verticalScroll(rememberScrollState())) {
                Preview()
                Controls()
            }
            else -> Column {
                Preview()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { Controls() }
            }
        }
    }
}

@Composable
private fun AppearanceScene(s: ClientSettings, scene: PreviewScene, wallpaper: ImageRequest?) {
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val previewType = MaterialTheme.typography.bodySmall.copy(
        fontSize = (12 * s.fontScale).sp,
        lineHeight = (17 * s.fontScale).sp,
    )
    @Composable
    fun Caption(label: String, modifier: Modifier = Modifier, lines: Int = 1) {
        Text(label, modifier, color = colors.text, style = previewType, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
    @Composable
    fun InputBar() {
        Row(
            Modifier.fillMaxWidth().background(colors.surface.copy(alpha = s.composerOpacity / 100f), shape)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = colors.text)
            Caption("问 LuckyAgent", Modifier.padding(start = 5.dp))
        }
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 230.dp).clip(shape).background(colors.surfaceMuted),
        contentAlignment = Alignment.Center,
    ) {
        if (wallpaper != null) {
            AsyncImage(wallpaper, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = s.chatBackgroundDim / 100f)))
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (scene) {
                PreviewScene.Chat -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Icon(Icons.Outlined.Menu, null, Modifier.size(20.dp), tint = colors.text)
                        Icon(Icons.Outlined.MoreVert, null, Modifier.size(20.dp), tint = colors.text)
                    }
                    Caption(
                        "上午几点出发？",
                        Modifier.align(Alignment.End).background(colors.userBubble.copy(alpha = s.bubbleOpacity / 100f), shape)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Caption("八点半在北岸灯塔集合。")
                    InputBar()
                }
                PreviewScene.Deck -> {
                    val background = wallpaper != null
                    Caption("会话", Modifier.fillMaxWidth().background(
                        colors.surface.copy(alpha = effectiveChromeAlpha(background, s.chromeOpacity / 100f)), shape,
                    ).padding(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("主会话" to "周六出发", "环岛骑行" to "松林湾补水").forEach { (title, text) ->
                            Column(
                                Modifier.weight(1f).background(
                                    colors.surface.copy(alpha = effectiveCardAlpha(background, s.cardOpacity / 100f)), shape,
                                ).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Caption(title)
                                Caption(text)
                            }
                        }
                    }
                }
                PreviewScene.Avatar -> SettingsAvatar(s, Modifier.size(96.dp).align(Alignment.CenterHorizontally))
                PreviewScene.Drawer -> Column(
                    Modifier.fillMaxWidth(.70f).background(colors.surfaceAlt.copy(alpha = s.drawerOpacity / 100f), shape).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Caption("LuckyAgent")
                    Caption("聊天", Modifier.fillMaxWidth().background(colors.accentSoft, shape).padding(horizontal = 8.dp, vertical = 4.dp))
                    Caption("技能")
                    Caption("基础设置")
                }
                PreviewScene.Review -> {
                    Column(
                        Modifier.fillMaxWidth().background(colors.surface.copy(alpha = s.recapOpacity / 100f), shape).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Caption("回顾")
                        Caption("从北岸灯塔出发，途经松林湾，上午抵达白沙滩。", lines = 3)
                    }
                    InputBar()
                }
            }
        }
    }
}
