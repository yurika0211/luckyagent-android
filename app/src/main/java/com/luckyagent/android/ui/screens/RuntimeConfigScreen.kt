package com.luckyagent.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.RuntimeConfigSchemaField
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.NavigationGuard
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalPageSwitch
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.theme.CloverTheme

private class ConfirmConfigAction(val title: String, val action: String, val proceed: () -> Unit)

@Composable
internal fun RuntimeConfigScreen(
    state: AppUiState,
    vm: AppViewModel,
    onBack: () -> Unit,
    guard: NavigationGuard = remember { NavigationGuard() },
    visible: Boolean = true,
) {
    key(state.taskConnection, state.runtimeConfigEtag, state.configRevision) {
        ConfigEditor(state, vm, onBack, guard, visible)
    }
}

@Composable
private fun ConfigEditor(
    state: AppUiState,
    vm: AppViewModel,
    onBack: () -> Unit,
    guard: NavigationGuard,
    visible: Boolean,
) {
    val schema = state.runtimeConfigSchema
    val fields = remember(schema) { schema?.fields.orEmpty().distinctBy { it.path } }
    val originals = state.runtimeConfig?.config
    val draft = state.runtimeConfigDraft
    val busy = state.runtimeConfigLoading || state.runtimeConfigSaving
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val categories = remember(fields) { configCategories(fields) }
    var query by remember { mutableStateOf("") }
    var active by remember(categories) { mutableStateOf(categories.firstOrNull()) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    // Retain unfinished numeric/JSON input while navigating categories. Never put secrets in a Bundle.
    val editedText = remember { mutableStateMapOf<String, String>() }
    var invalid by remember { mutableStateOf(emptySet<String>()) }
    var clear by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf<ConfirmConfigAction?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf<ConfigEdits?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    val changed = remember(fields, originals, draft, invalid, clear) {
        fields.filter { it.path in clear || it.path in invalid || draft?.getPath(it.path) != originals?.getPath(it.path) }
    }
    val pending = changed.isNotEmpty()
    val result = state.runtimeConfigPreview?.takeIf { submitted != null && it.dryRun && !busy }
    val review = reviewing && result != null

    fun restore(field: RuntimeConfigSchemaField) {
        val path = field.path
        editedText.remove(path)
        clear -= path
        invalid -= path
        localError = null
        submitted = null
        vm.updateRuntimeConfigDraft(path, originals?.getPath(path))
    }

    fun edit(field: RuntimeConfigSchemaField, text: String) {
        if (busy || !vm.taskConnectionMatches(state)) return
        if (field.masked() && text.isBlank()) {
            restore(field)
            return
        }
        val path = field.path
        editedText[path] = text
        localError = null
        submitted = null
        val parsed = configValue(field.type, text)
        if (parsed == null) invalid += path else {
            invalid -= path
            vm.updateRuntimeConfigDraft(path, parsed)
        }
    }

    fun leave(next: () -> Unit) {
        if (pending) confirm = ConfirmConfigAction("放弃未保存的修改？", "放弃") {
            changed.forEach(::restore)
            next()
        } else next()
    }

    fun back() {
        when {
            review -> reviewing = false
            query.isNotEmpty() -> query = ""
            else -> leave(onBack)
        }
    }

    // Opening the drawer must not release this guard. Only the top screen handles system back.
    val intercept by rememberUpdatedState<(() -> Unit) -> Unit> { next -> leave(next) }
    DisposableEffect(guard) {
        val handler: (() -> Unit) -> Unit = { next -> intercept(next) }
        guard.intercept = handler
        onDispose { if (guard.intercept === handler) guard.intercept = null }
    }
    BackHandler(enabled = visible && (review || pending || query.isNotEmpty())) { back() }

    fun preview() {
        focus.clearFocus()
        if (busy || !vm.taskConnectionMatches(state) || schema == null || draft == null) return
        if (invalid.isNotEmpty()) {
            query = invalid.first()
            return
        }
        val edits = nativeConfigEdits(schema, changed, draft, clear)
        if (edits == null) {
            localError = "配置项类型或路径冲突，请检查后重试"
            return
        }
        submitted = edits
        reviewing = true
        vm.submitRuntimeConfig(dryRun = true, clearSecrets = edits.clear, edits = edits.patch)
    }

    val colors = CloverTheme.colors
    val alpha = effectiveCardAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.card)
    val titleSize = MaterialTheme.typography.titleMedium.fontSize
    val compact = LocalConfiguration.current.screenWidthDp.dp < with(LocalDensity.current) {
        titleSize.toDp() * 11f + 170.dp
    }
    Column(Modifier.fillMaxSize().background(colors.bg.copy(alpha = alpha))) {
        val switch = LocalPageSwitch.current
        CompositionLocalProvider(LocalPageSwitch provides if (pending || busy) null else switch) {
            ScreenHeader(
                eyebrow = "Runtime",
                title = if (review) "校验预览" else "服务器配置",
                onBack = { back() },
            ) {
                if (!review) {
                    IconButton(onClick = {
                        if (pending) confirm = ConfirmConfigAction("刷新并放弃未保存的修改？", "刷新") {
                            vm.loadRuntimeConfig(force = true)
                        } else vm.loadRuntimeConfig(force = true)
                    }, enabled = !busy) { Icon(Icons.Outlined.Refresh, "刷新", tint = colors.text) }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            val title = if (pending) "从文件重载并放弃未保存的修改？" else "从文件重载服务器配置？"
                            confirm = ConfirmConfigAction(title, "重载", vm::reloadRuntimeConfig)
                        },
                        modifier = Modifier.semantics { contentDescription = "从文件重载" },
                    ) { Text(if (compact) "重载" else "从文件重载", color = colors.text) }
                }
            }
        }
        Column(
            Modifier.weight(1f).windowInsetsPadding(LocalContentHorizontalInsets.current)
                .navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val error = localError ?: state.runtimeConfigError ?: if (submitted != null &&
                state.runtimeConfigPreview?.dryRun == false) "服务器未返回有效的校验预览" else null
            error?.let { Text(it, color = colors.danger, style = MaterialTheme.typography.bodySmall) }
            if (review && result != null) {
                ConfigReview(
                    result, schema, changed, clear, originals, draft, Modifier.weight(1f),
                    onRestore = { field ->
                        if (vm.taskConnectionMatches(state)) {
                            restore(field)
                            reviewing = false
                        }
                    },
                )
            } else {
                RuntimeSettingsPanel(
                    schema, draft, categories, active, query, expanded, editedText, invalid, clear,
                    enabled = !busy && draft != null, list = list, modifier = Modifier.weight(1f),
                    onQuery = { query = it },
                    onCategory = { focus.clearFocus(); active = it },
                    onEdit = ::edit,
                    onClear = { field ->
                        if (vm.taskConnectionMatches(state)) {
                            val marked = field.path in clear
                            restore(field)
                            if (!marked) clear += field.path
                        }
                    },
                )
                state.runtimeConfigPreview?.takeIf { !it.dryRun && it.persisted && !pending }?.let {
                    Text("已保存 · ${it.restartRequired.size} 项需重启", style = MaterialTheme.typography.bodySmall)
                }
            }
            ConfigFooter(
                review, changed.size, invalid.size, enabled = !busy && draft != null,
                onCancel = {
                    if (review) reviewing = false else {
                        confirm = ConfirmConfigAction("撤销全部修改？", "撤销全部") { changed.forEach(::restore) }
                    }
                },
                onSubmit = {
                    if (review) {
                        val edits = submitted
                        if (edits != null && vm.taskConnectionMatches(state)) {
                            reviewing = false
                            submitted = null
                            vm.submitRuntimeConfig(dryRun = false, clearSecrets = edits.clear, edits = edits.patch)
                        }
                    } else preview()
                },
            )
        }
    }
    confirm?.let { dialog ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(dialog.title) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (vm.taskConnectionMatches(state)) dialog.proceed()
                }) { Text(dialog.action) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}
