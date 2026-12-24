package com.luckyagent.android.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

private val prettyDisclosureJson = Json { prettyPrint = true }

internal val LocalPageSwitch = compositionLocalOf<(@Composable () -> Unit)?> { null }
val LocalOpenNavigationDrawer = compositionLocalOf<(() -> Unit)?> { null }

data class SurfaceOpacity(
    val chrome: Float = 0.62f,
    val card: Float = 0.82f,
    val drawer: Float = 0.90f,
)

val LocalSurfaceOpacity = compositionLocalOf { SurfaceOpacity() }
val LocalHasWallpaper = compositionLocalOf { false }
val LocalContentHorizontalInsets = compositionLocalOf { WindowInsets(0, 0, 0, 0) }

@Composable
fun rememberBottomBarContentPadding(extraBottom: Dp = 16.dp): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + extraBottom

@Composable
fun rememberScreenContentPadding(
    horizontal: Dp = 16.dp,
    top: Dp = 8.dp,
    extraBottom: Dp = 16.dp,
    applyHorizontalInsets: Boolean = true,
): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    val horizontalInsets = if (applyHorizontalInsets) {
        LocalContentHorizontalInsets.current.asPaddingValues()
    } else {
        PaddingValues(0.dp)
    }
    return PaddingValues(
        start = horizontal + horizontalInsets.calculateStartPadding(layoutDirection),
        end = horizontal + horizontalInsets.calculateEndPadding(layoutDirection),
        top = top,
        bottom = rememberBottomBarContentPadding(extraBottom),
    )
}

/**
 * Shared top bar for every non-chat page: [nav or back] title/subtitle [actions].
 * The leading button is always on the left so it sits where the chat page's menu sits.
 * [eyebrow] is kept for call-site compatibility but no longer rendered.
 */
@Composable
fun ScreenHeader(
    @Suppress("UNUSED_PARAMETER") eyebrow: String,
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val openNavigation = LocalOpenNavigationDrawer.current
    val colors = CloverTheme.colors
    val chromeAlpha = effectiveChromeAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.chrome)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface.copy(alpha = chromeAlpha),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top).union(LocalContentHorizontalInsets.current),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    onBack != null -> IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = colors.text)
                    }
                    openNavigation != null -> IconButton(onClick = openNavigation) {
                        Icon(Icons.Outlined.Menu, contentDescription = "打开导航", tint = colors.textSecondary)
                    }
                    else -> Spacer(Modifier.width(12.dp))
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LocalPageSwitch.current?.invoke()
                    actions()
                }
            }
            HorizontalDivider(color = colors.border.copy(alpha = .55f))
        }
    }
}

/**
 * Standard list card. Pass [onClick] instead of Modifier.clickable so the ripple
 * follows the rounded shape.
 */
@Composable
fun CloverCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    val hasWallpaper = LocalHasWallpaper.current
    val shape = RoundedCornerShape(CloverRadii.Card)
    val baseColor = if (selected) colors.userBubble else colors.surface
    val color = baseColor.copy(alpha = effectiveCardAlpha(hasWallpaper, LocalSurfaceOpacity.current.card))
    val border = BorderStroke(
        width = 1.dp,
        color = if (selected) colors.accent else colors.border.copy(alpha = .55f),
    )
    val sheenModifier = Modifier.cloverTopSheen(shape, isDark, hasWallpaper)
    val body: @Composable () -> Unit = {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .cloverPressScale(interactionSource = interactionSource)
                .then(sheenModifier),
            shape = shape,
            color = color,
            border = border,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .then(sheenModifier),
            shape = shape,
            color = color,
            border = border,
            content = body,
        )
    }
}

/** Title row used at the top of list cards: optional leading mark, title + subtitle, trailing status. */
@Composable
fun CardTitleRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    monospaceSubtitle: Boolean = false,
) {
    val colors = CloverTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = if (monospaceSubtitle) MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun MetaChip(text: String, modifier: Modifier = Modifier) {
    val colors = CloverTheme.colors
    Surface(
        modifier = modifier,
        color = colors.surfaceAlt.copy(alpha = 0.85f),
        shape = RoundedCornerShape(999.dp),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    centered: Boolean = false,
) {
    val colors = CloverTheme.colors
    val base = modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 24.dp)
    Column(
        modifier = if (centered) base.fillMaxSize() else base,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (centered) Spacer(Modifier.weight(1f))
        if (icon != null) {
            icon()
            Spacer(Modifier.size(8.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            textAlign = if (centered) TextAlign.Center else null,
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = if (centered) TextAlign.Center else null,
        )
        if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
        if (centered) Spacer(Modifier.weight(1f))
    }
}

/**
 * Replaces the empty state when the first read failed, so the page does not
 * claim there is nothing yet. The error text itself is shown by ErrorLine above.
 */
@Composable
fun LoadFailedState(what: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        title = "暂时无法读取$what",
        body = "检查电脑上的服务是否在运行，然后重试。具体错误见上方。",
        modifier = modifier,
        actionLabel = "重试",
        onAction = onRetry,
        centered = true,
    )
}

/** Collapsed by default; the full value remains selectable and copyable. */
@Composable
fun DetailDisclosure(
    label: String,
    value: String?,
    json: Boolean = false,
    previewLines: Int = 0,
    monospace: Boolean = false,
) {
    if (value.isNullOrBlank()) return
    val colors = CloverTheme.colors
    val formatted = remember(value, json) {
        if (json) runCatching {
            prettyDisclosureJson.encodeToString(JsonElement.serializer(), prettyDisclosureJson.parseToJsonElement(value))
        }.getOrDefault(value) else value
    }
    var expanded by remember(label, formatted) { mutableStateOf(false) }
    var copied by remember(label, formatted) { mutableStateOf(false) }
    var hasVisualOverflow by remember(label, formatted, previewLines) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    val clipboard = LocalClipboardManager.current
    val canToggle = expanded || previewLines <= 0 || hasVisualOverflow
    Column(Modifier.fillMaxWidth()) {
        if (!expanded && previewLines > 0) {
            SelectionContainer {
                Text(
                    formatted,
                    maxLines = previewLines,
                    overflow = TextOverflow.Ellipsis,
                    color = colors.textSecondary,
                    style = if (monospace || json) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyMedium,
                    onTextLayout = { result -> hasVisualOverflow = result.hasVisualOverflow },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (canToggle) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f)) {
                    Text(if (expanded) "收起$label" else "查看$label")
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(formatted))
                copied = true
            }) {
                Text(
                    if (copied) "已复制" else "复制",
                    color = if (copied) colors.accent else colors.textSecondary,
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SelectionContainer {
                Text(
                    formatted,
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.text,
                    style = if (json || monospace) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun HideSessionCardDialog(
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(CloverRadii.Sheet),
        title = { Text("从当前会话拿掉$name") },
        text = { Text("只从这台手机的当前会话拿掉。电脑上的记录还在。") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("隐藏") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun StatusChip(status: String, label: String = statusChipLabel(status)) {
    val colors = CloverTheme.colors
    val tone = statusChipTone(status, label)
    val (fg, bg) = when (tone) {
        StatusChipTone.Error -> colors.danger to colors.dangerSoft
        StatusChipTone.Warning -> colors.warning to colors.warningSoft
        StatusChipTone.Positive -> colors.success to colors.successSoft
        StatusChipTone.Neutral -> colors.textSecondary to colors.surfaceAlt
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(label, color = fg, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

enum class StatusChipTone { Error, Warning, Positive, Neutral }

/**
 * Color key for a chip. Callers may pass an English status or an already
 * translated label, so both are normalized before the color is chosen.
 */
fun statusChipTone(status: String, label: String = statusChipLabel(status)): StatusChipTone {
    val shown = label.trim()
    when (shown) {
        "失败", "需要处理" -> return StatusChipTone.Error
        "注意", "重试中", "超时", "已暂停", "待授权执行" -> return StatusChipTone.Warning
        "成功", "已完成", "进行中", "运行中", "忙碌", "已连接", "已启用", "已接通", "已信任执行", "当前使用" -> return StatusChipTone.Positive
        "已停止", "已停用", "已取消", "排队中", "空闲", "未配置", "提示词组件" -> return StatusChipTone.Neutral
    }
    return when (status.trim().lowercase()) {
        "failed", "failure", "error", "blocked" -> StatusChipTone.Error
        "retrying", "warning", "reconnecting", "timeout", "paused" -> StatusChipTone.Warning
        "connected", "success", "completed", "done", "running", "busy", "in_progress", "in-progress", "active", "enabled", "healthy" -> StatusChipTone.Positive
        else -> StatusChipTone.Neutral
    }
}

/** Chinese label for a status chip. Callers may already pass a Chinese sentence. */
fun statusChipLabel(status: String): String = when (status.trim().lowercase()) {
    "success", "completed", "done", "healthy", "succeeded" -> "已完成"
    "failure", "failed", "error" -> "失败"
    "running", "in_progress", "in-progress", "active" -> "进行中"
    "busy" -> "忙碌"
    "idle" -> "空闲"
    "pending", "queued", "ready" -> "排队中"
    "blocked", "waiting" -> "需要处理"
    "timeout" -> "超时"
    "paused" -> "已暂停"
    "cancelled", "canceled" -> "已取消"
    "connected" -> "已连接"
    "enabled" -> "已启用"
    "disabled" -> "已停用"
    "unconfigured" -> "未配置"
    "stopped", "已停止" -> "已停止"
    "retrying", "reconnecting" -> "重试中"
    "warning" -> "注意"
    "unknown", "" -> "未知"
    else -> status.trim().ifBlank { "未知" }
}

@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = CloverTheme.colors.danger,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** Human label for the socket state, shared by navigation, settings, and chat. */
fun socketStateLabel(
    state: com.luckyagent.android.data.api.SocketState,
    responding: Boolean = false,
    addressMissing: Boolean = false,
): String = com.luckyagent.android.ui.screens.connectionStatusLabel(state, responding, addressMissing)

fun socketStateLive(state: com.luckyagent.android.data.api.SocketState): Boolean =
    state == com.luckyagent.android.data.api.SocketState.Connected ||
        state == com.luckyagent.android.data.api.SocketState.Running

enum class WorkspaceSkeletonStyle {
    SessionRow,
    Card,
}

@Composable
fun CloverSkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(4.dp),
    shimmerShift: Float? = null,
) {
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    val baseColor = colors.border.copy(alpha = if (isDark) 0.55f else 0.65f)
    val highlightColor = if (isDark) {
        colors.borderStrong.copy(alpha = 0.42f)
    } else {
        colors.surface.copy(alpha = 0.72f)
    }
    val backgroundModifier = if (shimmerShift != null) {
        val x = shimmerShift * 600f - 150f
        Modifier.background(
            Brush.linearGradient(
                colors = listOf(baseColor, highlightColor, baseColor),
                start = Offset(x, 0f),
                end = Offset(x + 180f, 90f),
            ),
        )
    } else {
        Modifier.background(baseColor)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(backgroundModifier),
    )
}

@Composable
fun WorkspaceSkeletonList(
    modifier: Modifier = Modifier,
    rows: Int = 5,
    style: WorkspaceSkeletonStyle = WorkspaceSkeletonStyle.Card,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val motionReduced = remember(context) {
        startupMotionReduced(
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
        )
    }
    val shift by if (!motionReduced) {
        val transition = rememberInfiniteTransition(label = "workspace-skeleton")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1100), RepeatMode.Restart),
            label = "workspace-skeleton-shift",
        )
    } else {
        remember { mutableFloatStateOf(-1f) }
    }
    val activeShift = if (motionReduced) null else shift
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(if (style == WorkspaceSkeletonStyle.SessionRow) 6.dp else 10.dp),
    ) {
        repeat(rows.coerceAtLeast(1)) { index ->
            when (style) {
                WorkspaceSkeletonStyle.SessionRow -> {
                    val rowShape = RoundedCornerShape(CloverRadii.Nested)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(rowShape)
                            .background(colors.surface.copy(alpha = 0.72f))
                            .border(1.dp, colors.border.copy(alpha = 0.5f), rowShape)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CloverSkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.64f else 0.52f)
                                .height(13.dp),
                            shimmerShift = activeShift,
                        )
                        CloverSkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.40f else 0.48f)
                                .height(9.dp),
                            shimmerShift = activeShift,
                        )
                    }
                }
                WorkspaceSkeletonStyle.Card -> {
                    val cardShape = RoundedCornerShape(CloverRadii.Card)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(colors.surface.copy(alpha = 0.78f))
                            .border(1.dp, colors.border.copy(alpha = 0.55f), cardShape)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CloverSkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(if (index % 2 == 0) 0.55f else 0.45f)
                                    .height(14.dp),
                                shimmerShift = activeShift,
                            )
                            CloverSkeletonBlock(
                                modifier = Modifier
                                    .width(52.dp)
                                    .height(18.dp),
                                shape = RoundedCornerShape(999.dp),
                                shimmerShift = activeShift,
                            )
                        }
                        CloverSkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(0.84f)
                                .height(10.dp),
                            shimmerShift = activeShift,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CloverSkeletonBlock(
                                modifier = Modifier.width(56.dp).height(18.dp),
                                shape = RoundedCornerShape(999.dp),
                                shimmerShift = activeShift,
                            )
                            CloverSkeletonBlock(
                                modifier = Modifier.width(72.dp).height(18.dp),
                                shape = RoundedCornerShape(999.dp),
                                shimmerShift = activeShift,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Adaptive two-pane master-detail container. On wide screens ([useMasterDetail] = true),
 * horizontal insets are applied once on the outer [Row] while inner panes receive `false`
 * so insets are never double-padded.
 */
@Composable
fun <T> CloverMasterDetailLayout(
    selectedItem: T?,
    useMasterDetail: Boolean,
    modifier: Modifier = Modifier,
    masterWeight: Float = 0.42f,
    detailWeight: Float = 0.58f,
    emptyDetailTitle: String = "选择一项查看详情",
    emptyDetailBody: String = "在左侧列表中点选条目即可在此查看详细信息。",
    masterContent: @Composable (applyHorizontalInsets: Boolean) -> Unit,
    detailContent: @Composable (item: T, applyHorizontalInsets: Boolean) -> Unit,
) {
    if (!useMasterDetail) {
        Box(modifier.fillMaxSize()) {
            if (selectedItem == null) {
                masterContent(true)
            } else {
                detailContent(selectedItem, true)
            }
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalContentHorizontalInsets.current),
    ) {
        Box(
            modifier = Modifier
                .weight(masterWeight)
                .fillMaxHeight(),
        ) {
            masterContent(false)
        }
        VerticalDivider(color = CloverTheme.colors.border.copy(alpha = 0.55f))
        Box(
            modifier = Modifier
                .weight(detailWeight)
                .fillMaxHeight(),
        ) {
            if (selectedItem != null) {
                detailContent(selectedItem, false)
            } else {
                EmptyState(
                    title = emptyDetailTitle,
                    body = emptyDetailBody,
                    centered = true,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}
