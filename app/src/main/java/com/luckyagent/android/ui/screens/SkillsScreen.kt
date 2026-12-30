package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.SkillSummary
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
    var selected by remember(state.taskConnection) { mutableStateOf<SkillSummary?>(null) }
    val filtered = remember(state.skills, state.skillsQuery) {
        val q = state.skillsQuery.trim().lowercase()
        if (q.isEmpty()) state.skills
        else state.skills.filter { skill ->
            listOfNotNull(
                skill.name,
                skill.description,
                skill.summary,
                skill.state,
                skill.author,
            ).any { it.lowercase().contains(q) } ||
                skill.aliases.any { it.lowercase().contains(q) } ||
                skill.tools.any { it.name.lowercase().contains(q) || (it.fullName?.lowercase()?.contains(q) == true) }
        }
    }

    val alpha = effectiveCardAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.card)
    Column(Modifier.fillMaxSize().background(CloverTheme.colors.bg.copy(alpha = alpha))) {
        ScreenHeader(
            eyebrow = "扩展能力",
            title = appDestinationTitle(AppDestination.Skills),
            actions = {
                Text("只读", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                IconButton(onClick = vm::refreshSkills, enabled = !state.skillsLoading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        val horizontalInsets = LocalContentHorizontalInsets.current
        if (state.skillsLoading) {
            Text("正在读取技能", color = colors.textSecondary, modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp))
        }
        state.skillsError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }

        CloverSearchField(
            query = state.skillsQuery,
            onQueryChange = vm::updateSkillsQuery,
            placeholder = "搜索技能、作者或工具",
            modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 8.dp),
        )

        when {
            !state.skillsLoading && state.skills.isEmpty() && state.skillsError == null -> {
                EmptyState(
                    title = "还没有技能",
                    body = "请在电脑端安装后刷新。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "刷新",
                    onAction = vm::refreshSkills,
                )
            }
            !state.skillsLoading && state.skillsError != null && state.skills.isEmpty() -> {
                LoadFailedState("技能", vm::refreshSkills, Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding())
            }
            !state.skillsLoading && filtered.isEmpty() -> {
                EmptyState(
                    title = "没有匹配的技能",
                    body = "没有技能匹配「${state.skillsQuery}」。换个关键词试试。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "清除搜索",
                    onAction = { vm.updateSkillsQuery("") },
                )
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 420.dp),
                    contentPadding = rememberScreenContentPadding(horizontal = 16.dp, top = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(filtered, key = { index, item -> "${index}_${item.name}" }) { _, skill ->
                        val status = skillStatus(skill)
                        Row(
                            Modifier.fillMaxWidth().clickable(onClickLabel = "查看技能详情") { selected = skill }
                                .heightIn(min = 64.dp).padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(skill.name.ifBlank { "未命名技能" }, style = MaterialTheme.typography.bodyLarge,
                                    color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val summary = skill.summary?.takeIf { it.isNotBlank() } ?: skill.description
                                if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall,
                                color = if (status == "异常") colors.danger else colors.textSecondary,
                                modifier = Modifier.widthIn(max = 88.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.textTertiary)
                        }
                        HorizontalDivider(color = colors.border)
                    }
                }
            }
        }
    }
    selected?.let { skill ->
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = colors.bg) {
            SkillDetails(skill, state.skillsDir)
        }
    }
}

private fun skillStatus(skill: SkillSummary): String = when {
    !skill.error.isNullOrBlank() || skill.unhealthyTools.isNotEmpty() -> "异常"
    skill.state.equals("disabled", true) -> "已停用"
    skill.available == false -> "不可用"
    skill.state.equals("enabled", true) -> "已启用"
    skill.state.equals("ready", true) -> "可用"
    else -> skill.state.orEmpty().ifBlank { if (skill.available == true) "可用" else "" }
}

@Composable
private fun SkillDetails(skill: SkillSummary, directory: String?) {
    val colors = CloverTheme.colors
    val clipboard = LocalClipboardManager.current
    val body = listOfNotNull(skill.summary, skill.description).filter { it.isNotBlank() }
        .distinctBy { it.trim() }.joinToString("\n\n")
    val tools = skill.tools.joinToString("\n") { tool ->
        buildString {
            append(tool.fullName ?: tool.name)
            if (tool.enabled == false) append(" · 已停用")
            if (tool.registered == false) append(" · 未注册")
        }
    }
    val status = skillStatus(skill)
    val metadata = listOfNotNull(
        skill.version?.takeIf(String::isNotBlank)?.let { "v$it" }, skill.author, status,
        skill.state?.takeIf { status == "异常" || status == "不可用" },
        "托管".takeIf { skill.managed == true }, skill.aliases.joinToString("、"),
    ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val title = skill.name.ifBlank { "未命名技能" }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("技能详情", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = {
            clipboard.setText(AnnotatedString(listOf(title, metadata, body, tools).filter { it.isNotBlank() }.joinToString("\n\n")))
        }) { Text("复制全文") }
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        if (!skill.error.isNullOrBlank()) Text(skill.error, color = colors.danger)
        if (skill.unhealthyTools.isNotEmpty()) Text("异常工具 ${skill.unhealthyTools.joinToString()}", color = colors.danger)
        if (body.isNotEmpty()) SelectionContainer { Text(body, color = colors.text) }
        HorizontalDivider(color = colors.border)
        Text("包含工具 · ${skill.toolCount ?: skill.tools.size}", style = MaterialTheme.typography.titleSmall)
        if (tools.isNotEmpty()) SelectionContainer { Text(tools, color = colors.textSecondary) }
        if (!directory.isNullOrBlank()) SelectionContainer {
            Text("目录 · $directory", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Text("安装和启停请在电脑端操作。", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}
