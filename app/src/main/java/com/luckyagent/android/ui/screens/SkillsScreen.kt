package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.SkillSummary
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.CloverCard
import com.luckyagent.android.ui.components.CloverSearchField
import com.luckyagent.android.ui.components.DetailDisclosure
import com.luckyagent.android.ui.components.EmptyState
import com.luckyagent.android.ui.components.ErrorLine
import com.luckyagent.android.ui.components.LoadFailedState
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.MetaChip
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.StatusChip
import com.luckyagent.android.ui.components.WorkspaceSkeletonList
import com.luckyagent.android.ui.components.WorkspaceSkeletonStyle
import com.luckyagent.android.ui.components.rememberScreenContentPadding
import com.luckyagent.android.ui.theme.CloverTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SkillsScreen(state: AppUiState, vm: AppViewModel) {
    val colors = CloverTheme.colors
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

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            eyebrow = "扩展能力",
            title = appDestinationTitle(AppDestination.Skills),
            subtitle = state.skillsDir?.let { "目录 · $it" } ?: "已连接电脑上装好的技能",
            actions = {
                IconButton(onClick = vm::refreshSkills) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            },
        )

        val horizontalInsets = LocalContentHorizontalInsets.current
        if (state.skillsLoading && state.skills.isNotEmpty()) {
            Text("正在读取技能", color = colors.textSecondary, modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp))
        }
        state.skillsError?.let { ErrorLine(it, Modifier.windowInsetsPadding(horizontalInsets)) }

        Text(
            "手机只查看已装技能。安装和启停仍在电脑上完成。",
            color = colors.textTertiary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 4.dp),
        )

        CloverSearchField(
            query = state.skillsQuery,
            onQueryChange = vm::updateSkillsQuery,
            placeholder = "搜索技能或工具",
            modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(horizontal = 16.dp, vertical = 8.dp),
        )

        when {
            state.skillsLoading && state.skills.isEmpty() -> {
                WorkspaceSkeletonList(
                    style = WorkspaceSkeletonStyle.Card,
                    rows = 4,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.windowInsetsPadding(horizontalInsets),
                )
            }
            !state.skillsLoading && state.skills.isEmpty() && state.skillsError == null -> {
                EmptyState(
                    title = "还没有技能",
                    body = "连上电脑后重试这一条。技能从已连接的服务读出来。",
                    modifier = Modifier.windowInsetsPadding(horizontalInsets).padding(16.dp).navigationBarsPadding(),
                    actionLabel = "重试这一条",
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
                    contentPadding = rememberScreenContentPadding(horizontal = 16.dp, top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(filtered, key = { index, item -> "${index}_${item.name}" }) { _, skill ->
                        SkillCard(skill)
                    }
                }
            }
        }
    }
}

private fun skillIcon(skill: SkillSummary): androidx.compose.ui.graphics.vector.ImageVector {
    val hint = (skill.name + " " + (skill.description ?: "") + " " + skill.aliases.joinToString(" ") +
        " " + skill.tools.joinToString(" ") { it.name }).lowercase()
    return when {
        "memory" in hint || "vault" in hint || "recall" in hint -> Icons.Outlined.Memory
        "web" in hint || "search" in hint || "http" in hint || "network" in hint -> Icons.Outlined.Language
        "file" in hint || "filesystem" in hint || "read" in hint || "write" in hint || "folder" in hint -> Icons.Outlined.FolderOpen
        "shell" in hint || "bash" in hint || "exec" in hint || "terminal" in hint || "command" in hint -> Icons.Outlined.Terminal
        "code" in hint || "python" in hint || "javascript" in hint || "script" in hint -> Icons.Outlined.Code
        "agent" in hint || "think" in hint || "reason" in hint || "plan" in hint -> Icons.Outlined.Psychology
        else -> Icons.Outlined.Build
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillCard(skill: SkillSummary) {
    val colors = CloverTheme.colors
    CloverCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                skillIcon(skill),
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                skill.name.ifBlank { "未命名技能" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                modifier = Modifier.weight(1f),
            )
            skill.state?.takeIf { it.isNotBlank() }?.let { StatusChip(it) }
        }
        val blurb = skill.summary?.takeIf { it.isNotBlank() } ?: skill.description
        if (!blurb.isNullOrBlank()) {
            var expanded by remember(skill.name) { mutableStateOf(false) }
            var truncated by remember(skill.name, blurb) { mutableStateOf(false) }
            Text(
                blurb,
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result -> if (!expanded) truncated = result.hasVisualOverflow },
            )
            if (expanded || truncated) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text(if (expanded) "收起摘要" else "展开全文")
                }
            }
            val fullDesc = skill.description?.takeIf { it.isNotBlank() }
            if (fullDesc != null && fullDesc.trim() != blurb.trim()) {
                DetailDisclosure("完整说明", fullDesc)
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            skill.version?.takeIf { it.isNotBlank() }?.let { MetaChip("v$it") }
            skill.author?.takeIf { it.isNotBlank() }?.let { MetaChip(it) }
            val toolCount = skill.toolCount ?: skill.tools.size
            MetaChip("$toolCount 个工具")
            if (skill.managed == true) MetaChip("托管")
            if (skill.available == false) MetaChip("不可用")
            skill.aliases.take(4).forEach { MetaChip(it) }
        }
        if (skill.tools.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("包含工具", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                val toolText = skill.tools.joinToString("\n") { tool ->
                    buildString {
                        append(tool.fullName ?: tool.name)
                        if (tool.enabled == false) append(" · 已停用")
                        if (tool.registered == false) append(" · 未注册")
                    }
                }
                DetailDisclosure("工具列表（${skill.tools.size}）", toolText, previewLines = 4, monospace = true)
            }
        }
        if (skill.unhealthyTools.isNotEmpty()) {
            Text(
                "异常工具：${skill.unhealthyTools.joinToString()}",
                color = colors.danger,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!skill.error.isNullOrBlank()) {
            Text(skill.error, color = colors.danger, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
