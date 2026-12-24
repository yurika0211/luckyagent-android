package com.luckyagent.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.luckyagent.android.data.settings.AppearanceStore
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Shared search input field styled with [CloverTheme.colors] and built-in clear button.
 */
@Composable
fun CloverSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = Icons.Outlined.Search,
    imeAction: ImeAction = ImeAction.Search,
    onSearch: (() -> Unit)? = null,
    inputDescription: String? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceAlt)
            .border(1.dp, colors.border, shape)
            .heightIn(min = 44.dp)
            .padding(start = 12.dp, end = if (trailingContent == null && query.isEmpty()) 12.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = if (onSearch != null) KeyboardActions(onSearch = { onSearch() }) else KeyboardActions.Default,
                modifier = Modifier
                    .fillMaxWidth()
                    .let { m ->
                        if (inputDescription != null) m.semantics { contentDescription = inputDescription } else m
                    },
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "清除搜索",
                    tint = colors.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Shared segmented selection control replacing inverted enabled-toggle buttons.
 */
@Composable
fun <T> CloverSegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    horizontalScroll: Boolean = false,
) {
    val colors = CloverTheme.colors
    Surface(
        modifier = modifier.let { if (horizontalScroll) it else it.fillMaxWidth() },
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceAlt,
        border = BorderStroke(1.dp, colors.border),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(3.dp)
                .let { if (horizontalScroll) it.horizontalScroll(rememberScrollState()) else it.fillMaxWidth() },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = (if (horizontalScroll) Modifier else Modifier.weight(1f))
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSelected) colors.accent else Color.Transparent)
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(value) },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) colors.onAccent else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Resolves a local appearance file off the main thread when [fileName] or [version] changes.
 */
@Composable
internal fun rememberAppearanceFile(
    fileName: String,
    version: Long,
    resolver: (android.content.Context, String) -> File?,
): File? {
    val context = LocalContext.current
    val resolved by produceState<File?>(initialValue = null, key1 = fileName, key2 = version) {
        value = if (fileName.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { resolver(context, fileName) }
        }
    }
    return resolved
}

/**
 * Full-screen wallpaper and theme-matched dim scrim shared across the app chrome.
 */
@Composable
fun CloverWallpaperBackdrop(settings: ClientSettings) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val file = rememberAppearanceFile(settings.chatBackgroundFile, settings.chatBackgroundVersion) { ctx, name ->
        AppearanceStore.file(ctx, name).takeIf { it.exists() }
    }
    if (file == null) {
        Box(Modifier.fillMaxSize().background(colors.bg))
        return
    }
    AsyncImage(
        model = AppearanceStore.imageRequest(context, file, settings.chatBackgroundVersion),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg.copy(alpha = settings.chatBackgroundDim.coerceIn(0, 70) / 100f)),
    )
}

internal fun tableTotalWidthDp(widths: List<Dp>, dividerThickness: Dp = 1.dp): Dp =
    widths.fold(0.dp) { acc, width -> acc + width } + dividerThickness * (widths.size - 1).coerceAtLeast(0)

/**
 * Measures table cells without `IntrinsicSize.Min` so cells hosting subcomposition
 * (`InlineMathText` / `BoxWithConstraints`) never crash, while keeping vertical dividers
 * matched to the tallest cell in the row.
 */
@Composable
internal fun TableRowWithDividers(
    cellCount: Int,
    dividerColor: Color,
    modifier: Modifier = Modifier,
    dividerThickness: Dp = 1.dp,
    cell: @Composable (index: Int) -> Unit,
) {
    if (cellCount <= 0) return
    Layout(
        modifier = modifier,
        content = {
            for (index in 0 until cellCount) {
                if (index > 0) {
                    Box(Modifier.background(dividerColor))
                }
                cell(index)
            }
        },
    ) { measurables, constraints ->
        val dividerPx = dividerThickness.toPx().roundToInt().coerceAtLeast(1)
        val cellConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val cellPlaceables = ArrayList<androidx.compose.ui.layout.Placeable>(cellCount)
        val dividerMeasurables = ArrayList<androidx.compose.ui.layout.Measurable>((cellCount - 1).coerceAtLeast(0))
        measurables.forEachIndexed { i, measurable ->
            if (i % 2 == 0) {
                cellPlaceables += measurable.measure(cellConstraints)
            } else {
                dividerMeasurables += measurable
            }
        }
        val rowHeight = cellPlaceables.maxOfOrNull { it.height } ?: 0
        val dividerConstraints = Constraints.fixed(dividerPx, rowHeight.coerceAtLeast(0))
        val dividerPlaceables = dividerMeasurables.map { it.measure(dividerConstraints) }
        val totalWidth = cellPlaceables.sumOf { it.width } + dividerPlaceables.sumOf { it.width }
        layout(totalWidth, rowHeight) {
            var x = 0
            for (i in cellPlaceables.indices) {
                if (i > 0) {
                    val div = dividerPlaceables[i - 1]
                    div.placeRelative(x, 0)
                    x += div.width
                }
                val item = cellPlaceables[i]
                item.placeRelative(x, 0)
                x += item.width
            }
        }
    }
}
