package com.luckyagent.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.RuntimeCommand
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme

@Composable
fun SlashCommandPopup(
    commands: List<RuntimeCommand>,
    selectedIndex: Int,
    onSelect: (RuntimeCommand) -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    if (commands.isEmpty() && !loading && error == null) return
    val colors = CloverTheme.colors
    val haptics = rememberCloverHaptics()
    val listState = rememberLazyListState()

    LaunchedEffect(selectedIndex, commands.size) {
        if (selectedIndex in commands.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CloverRadii.Card),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border),
        shadowElevation = 4.dp,
    ) {
        when {
            commands.isEmpty() && loading -> {
                SlashPopupLoadingRow(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            commands.isEmpty() && error != null -> {
                SlashPopupErrorRow(
                    error = error,
                    onRetry = onRetry,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                )
            }
            else -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        contentPadding = PaddingValues(CloverRadii.CardInnerPadding),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(
                            items = commands,
                            key = { index, cmd -> "${index}_${cmd.name}" },
                        ) { index, cmd ->
                            val isSelected = index == selectedIndex
                            val rowShape = RoundedCornerShape(CloverRadii.Nested)
                            val commandName = "/${cmd.name.trimStart('/')}"
                            val usageText = cmd.usage.trim()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clip(rowShape)
                                    .background(if (isSelected) colors.accentSoft else Color.Transparent)
                                    .clickable {
                                        haptics.tick()
                                        onSelect(cmd)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = commandName,
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.accent,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    if (usageText.isNotEmpty() && usageText != commandName) {
                                        Text(
                                            text = usageText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = colors.textTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (cmd.description.isNotBlank()) {
                                    Text(
                                        text = cmd.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (loading || error != null) {
                        HorizontalDivider(color = colors.border.copy(alpha = 0.6f))
                        if (loading) {
                            SlashPopupLoadingRow(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        } else if (error != null) {
                            SlashPopupErrorRow(
                                error = error,
                                onRetry = onRetry,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlashPopupLoadingRow(modifier: Modifier = Modifier) {
    val colors = CloverTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = colors.accent,
        )
        Text(
            text = "正在加载命令…",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SlashPopupErrorRow(
    error: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = colors.danger,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) {
            TextButton(onClick = onRetry) {
                Text("重试", color = colors.accent)
            }
        }
    }
}