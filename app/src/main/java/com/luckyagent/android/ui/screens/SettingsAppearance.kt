package com.luckyagent.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luckyagent.android.data.settings.V5Wallpaper
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.rememberAppearanceImageRequest
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import com.luckyagent.android.ui.theme.cloverFontFamilyLabel
import com.luckyagent.android.ui.theme.cloverProseFontFamily
import com.luckyagent.android.ui.theme.cloverProseTypography
import com.luckyagent.android.ui.theme.cloverTypography
import com.luckyagent.android.ui.theme.cloverUiFontFamily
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
    Global("全局不透明度", null),
    Composer("输入条", PreviewScene.Chat),
    Bubble("消息气泡", PreviewScene.Chat),
    Chrome("顶栏", PreviewScene.Deck),
    Card("卡片", PreviewScene.Deck),
    Drawer("侧栏", PreviewScene.Drawer),
    Recap("回顾", PreviewScene.Review);

    fun read(s: ClientSettings): Int = when (this) {
        Dim -> s.chatBackgroundDim
        Scale -> (s.fontScale * 100).roundToInt()
        Global -> AppearanceField.entries.filter { it.scene != null }.map { it.read(s) }.average().roundToInt()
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
            Global -> AppearanceField.entries.filter { it.scene != null }.fold(s) { settings, component ->
                component.applyTo(settings, value)
            }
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
internal fun SettingsChoices(labels: List<String>, selected: Int, enabled: Boolean = true, choose: (Int) -> Unit) {
    val colors = CloverTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceAlt.copy(alpha = .96f), RoundedCornerShape(11.dp))
            .padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (active) colors.textSecondary.copy(alpha = .16f) else Color.Transparent)
                    .selectable(selected = active, enabled = enabled, role = Role.RadioButton) { if (!active) choose(index) }
                    .heightIn(min = 44.dp).padding(horizontal = 1.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    color = if (active) colors.text else colors.textSecondary,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsAppearanceCard(
    state: AppUiState, vm: AppViewModel, insets: PaddingValues,
    components: Boolean, onComponents: () -> Unit,
) {
    val colors = CloverTheme.colors
    val mainScroll = rememberScrollState()
    val componentScroll = rememberScrollState()
    val controlScroll = if (components) componentScroll else mainScroll
    val source = state.settings
    val wallpaper = rememberAppearanceImageRequest(source.chatBackgroundFile, false, source.chatBackgroundVersion)
    var scene by rememberSaveable { mutableStateOf(PreviewScene.Chat) }
    var drag by remember(components) { mutableStateOf<Pair<AppearanceField, Int>?>(null) }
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
        val mixed = field == AppearanceField.Global && AppearanceField.entries.any {
            it.scene != null && it.read(current) != percent
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(field.label, style = MaterialTheme.typography.bodyMedium)
            Text(if (mixed) "分别设置" else "$percent%", color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = percent.toFloat(),
            valueRange = field.range.first.toFloat()..field.range.last.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = field.label },
            interactionSource = remember(field) { MutableInteractionSource() },
            thumb = {
                Box(Modifier.size(20.dp).background(colors.surface, CircleShape)
                    .border(1.dp, colors.textSecondary, CircleShape))
            },
            track = {
                val fraction = (percent - field.range.first).toFloat() / (field.range.last - field.range.first)
                Box(Modifier.fillMaxWidth().height(5.dp).background(colors.border, CircleShape)) {
                    Box(Modifier.fillMaxWidth(fraction).height(5.dp).background(colors.textSecondary, CircleShape))
                }
            },
            onValueChange = { raw ->
                field.scene?.let { scene = it }
                drag = field to raw.roundToInt()
            },
            onValueChangeFinished = {
                val change = drag
                if (change?.first == field) {
                    val value = change.second
                    drag = null
                    if (field == AppearanceField.Global || field.read(source) != value) vm.updateSettings { field.applyTo(it, value) }
                }
            },
        )
    }
    @Composable
    fun Controls() {
        if (components) {
            SettingsGroup {
                Text("0 全透明，100 不透明。顶栏和卡片在设置背景后生效。",
                    style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                AppearanceField.entries.forEach { field -> if (field.scene != null) SliderRow(field) }
            }
            return
        }
        SettingsGroup(compact = true) {
            NotificationToggle(
                title = "显示任务状态", body = "在聊天中显示进展和异常。审批提醒始终保留。",
                checked = source.showSessionCard,
                onChecked = { show -> vm.updateSettings { it.copy(showSessionCard = show) } },
            )
        }
        val links = ButtonDefaults.textButtonColors(contentColor = colors.text)
        SettingsGroup {
            val presets = V5Wallpaper.entries
            val selected = if (source.chatBackgroundFile.isBlank()) 0
                else presets.indexOfFirst { it.key == source.chatBackgroundPreset }.let { if (it < 0) -1 else it + 1 }
            SettingsChoices(listOf("纯色") + presets.map { it.label }, selected, enabled = !state.appearanceBusy) { index ->
                if (index == 0) vm.setChatBackground(null) else vm.setChatBackground(presets[index - 1])
            }
            TextButton(
                enabled = !state.appearanceBusy, colors = links,
                onClick = { backgroundPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            ) {
                Icon(Icons.Outlined.Image, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (selected == -1) "更换本地图片" else "选择本地图片")
            }
            if (source.chatBackgroundFile.isNotBlank()) SliderRow(AppearanceField.Dim)
            SliderRow(AppearanceField.Global)
            SettingsLink("组件透明度", Icons.Outlined.Tune, "输入条、气泡、顶栏、卡片、侧栏与回顾",
                onClick = onComponents)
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
            val scaleField = AppearanceField.Scale
            val percent = scaleField.read(current)
            var picked by remember { androidx.compose.runtime.mutableIntStateOf(percent) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(scaleField.label, style = MaterialTheme.typography.bodyMedium)
                Text("$percent%", style = MaterialTheme.typography.bodySmall)
            }
            Slider(
                value = percent.toFloat(),
                valueRange = scaleField.range.first.toFloat()..scaleField.range.last.toFloat(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = scaleField.label },
                onValueChange = { raw ->
                    picked = raw.roundToInt()
                    drag = scaleField to picked
                },
                onValueChangeFinished = remember(vm) { {
                    val value = picked
                    drag = null
                    vm.updateSettings { scaleField.applyTo(it, value) }
                } },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsAvatar(current, Modifier.size(32.dp))
                TextButton(
                    enabled = !state.appearanceBusy, colors = links,
                    onClick = {
                        scene = PreviewScene.Avatar
                        avatarPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    },
                ) { Text("选择头像") }
                if (source.avatarFile.isNotBlank()) {
                    TextButton(enabled = !state.appearanceBusy, colors = links,
                        onClick = { vm.setAvatar(null) }) { Text("恢复默认") }
                }
            }
            Text("图片仅保存在本机", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            state.snackbarMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
    @Composable
    fun Preview() {
        AppearanceScene(current, scene, wallpaper)
        Spacer(Modifier.height(5.dp))
        SettingsChoices(PreviewScene.entries.map { it.label }, scene.ordinal) { scene = PreviewScene.entries[it] }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
        when {
            maxWidth >= 580.dp -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Preview() }
                Column(Modifier.weight(1f).verticalScroll(controlScroll), verticalArrangement = Arrangement.spacedBy(8.dp)) { Controls() }
            }
            maxHeight < 410.dp -> Column(Modifier.verticalScroll(controlScroll)) {
                Preview()
                Controls()
            }
            else -> Column {
                Preview()
                Column(Modifier.weight(1f).verticalScroll(controlScroll), verticalArrangement = Arrangement.spacedBy(8.dp)) { Controls() }
            }
        }
    }
}

@Composable
internal fun AppearanceScene(s: ClientSettings, scene: PreviewScene, wallpaper: ImageRequest?) {
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(12.dp)
    // Dragging changes only the preview until the slider commits. Resolve the same
    // typefaces and sizes as the chat instead of scaling a 12sp thumbnail.
    val typography = remember(s.fontFamily, s.fontScale) {
        cloverTypography(s.fontScale, cloverUiFontFamily(s.fontFamily))
    }
    val body = remember(s.fontFamily, s.fontScale) {
        cloverProseTypography(s.fontScale, cloverProseFontFamily(s.fontFamily)).body
    }
    val previewType = typography.bodySmall
    @Composable
    fun Caption(label: String, modifier: Modifier = Modifier, lines: Int = 1, style: TextStyle = previewType) {
        Text(label, modifier, color = colors.text, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
    val edge = colors.text.copy(alpha = .09f)
    @Composable
    fun MiniIcon(icon: ImageVector) {
        Icon(icon, null, Modifier.size(15.dp), tint = colors.textSecondary)
    }
    @Composable
    fun InputBar() {
        Row(
            Modifier.fillMaxWidth().background(colors.surface.copy(alpha = s.composerOpacity / 100f), CircleShape)
                .border(.5.dp, edge, CircleShape).padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            MiniIcon(Icons.Outlined.Add)
            Caption("问 LuckyAgent", Modifier.weight(1f), style = typography.bodyLarge)
            Box(Modifier.size(13.dp).border(2.dp, colors.borderStrong, CircleShape))
            Icon(Icons.AutoMirrored.Outlined.Send, null, modifier = Modifier.size(19.dp)
                .background(colors.text, CircleShape).padding(4.dp), tint = colors.surface)
        }
    }
    @Composable
    fun Review(expanded: Boolean) {
        Column(
            Modifier.fillMaxWidth().background(colors.surface.copy(alpha = s.recapOpacity / 100f), shape)
                .border(.5.dp, edge, shape).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniIcon(Icons.Outlined.Description)
                Caption("回顾", Modifier.weight(1f), style = typography.labelMedium)
                MiniIcon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown)
            }
            if (expanded) Caption("从北岸灯塔出发，途经松林湾，上午抵达白沙滩。", lines = 4)
        }
    }
    @Composable
    fun Bubble(text: String, modifier: Modifier) {
        Caption(text, modifier.background(colors.userBubble.copy(alpha = s.bubbleOpacity / 100f), shape)
            .border(.5.dp, edge, shape).padding(horizontal = 8.dp, vertical = 4.dp), lines = 2, style = if (scene == PreviewScene.Deck) previewType else body)
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 194.dp, max = 232.dp).clip(shape)
            .background(colors.surfaceMuted).border(.5.dp, edge, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (wallpaper != null) {
            AsyncImage(wallpaper, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = s.chatBackgroundDim / 100f)))
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (scene) {
                PreviewScene.Chat, PreviewScene.Drawer -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MiniIcon(Icons.Outlined.Menu)
                        MiniIcon(Icons.Outlined.MoreVert)
                    }
                    if (s.showSessionCard) {
                        Text("任务异常", style = previewType, color = colors.warning)
                    }
                    Bubble("上午几点出发？", Modifier.align(Alignment.End))
                    Caption("八点半在北岸灯塔集合。", lines = 3, style = body)
                    Review(false)
                    InputBar()
                }
                PreviewScene.Deck -> {
                    Row(
                        Modifier.fillMaxWidth().background(colors.surface.copy(alpha = s.chromeOpacity / 100f), shape)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        MiniIcon(Icons.AutoMirrored.Outlined.ArrowBack)
                        Caption("会话", Modifier.weight(1f))
                        MiniIcon(Icons.Outlined.Add)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        MiniIcon(Icons.Outlined.History)
                        Caption("历史会话")
                        Spacer(Modifier.width(7.dp))
                        MiniIcon(Icons.Outlined.Folder)
                        Caption("项目")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("主会话" to "周六出发", "环岛骑行" to "松林湾补水").forEachIndexed { index, (title, text) ->
                            Column(
                                Modifier.weight(1f).background(colors.surface.copy(alpha = s.cardOpacity / 100f), shape)
                                    .border(.5.dp, edge, shape).padding(7.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Caption(title, Modifier.weight(1f))
                                    MiniIcon(if (index == 0) Icons.Outlined.PushPin else Icons.Outlined.Close)
                                }
                                Caption(text)
                                Bubble(if (index == 0) "几点出发？" else "在哪补水？", Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                PreviewScene.Avatar -> {
                    SettingsAvatar(s, Modifier.size(72.dp).align(Alignment.CenterHorizontally))
                    Column(Modifier.align(Alignment.CenterHorizontally)
                        .background(colors.surface.copy(alpha = s.cardOpacity / 100f), shape).padding(7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Caption("LuckyAgent")
                        Caption(if (s.avatarFile.isBlank()) "默认头像" else "自选头像")
                    }
                }
                PreviewScene.Review -> {
                    Caption("八点半在北岸灯塔集合。", lines = 3, style = body)
                    Review(true)
                    InputBar()
                }
            }
        }
        if (scene == PreviewScene.Drawer) {
            Box(Modifier.matchParentSize().background(colors.text.copy(alpha = .13f))) {
                Column(
                    Modifier.fillMaxWidth(.88f).fillMaxHeight().background(colors.surface.copy(alpha = s.drawerOpacity / 100f), shape)
                        .border(.5.dp, edge, shape).verticalScroll(rememberScrollState()).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Caption("LuckyAgent", Modifier.padding(bottom = 4.dp))
                    listOf(
                        "聊天" to Icons.Outlined.ChatBubbleOutline,
                        "项目" to Icons.Outlined.Folder,
                        "技能" to Icons.AutoMirrored.Outlined.MenuBook,
                        "基础设置" to Icons.Outlined.Tune,
                    ).forEachIndexed { index, (label, icon) ->
                        Row(
                            Modifier.fillMaxWidth().background(
                                if (index == 0) colors.textSecondary.copy(alpha = .16f) else Color.Transparent, shape,
                            ).padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MiniIcon(icon)
                            Caption(label, style = typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}
