package com.luckyagent.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.components.LocalContentHorizontalInsets
import com.luckyagent.android.ui.components.LocalHasWallpaper
import com.luckyagent.android.ui.components.LocalPageSwitch
import com.luckyagent.android.ui.components.LocalSurfaceOpacity
import com.luckyagent.android.ui.components.ScreenHeader
import com.luckyagent.android.ui.components.effectiveCardAlpha
import com.luckyagent.android.ui.theme.CloverTheme

@Composable
fun RuntimeConfigScreen(state: AppUiState, vm: AppViewModel, onBack: () -> Unit) {
    val alpha = effectiveCardAlpha(LocalHasWallpaper.current, LocalSurfaceOpacity.current.card)
    Column(Modifier.fillMaxSize().background(CloverTheme.colors.bg.copy(alpha = alpha))) {
        // Invalid numeric input and pending secret clears only exist in Compose.
        val editing = remember(state.taskConnection, state.runtimeConfigEtag, state.configRevision) { mutableStateOf(false) }
        val switch = LocalPageSwitch.current
        CompositionLocalProvider(LocalPageSwitch provides if (editing.value) null else switch) {
            ScreenHeader(
                eyebrow = "Runtime",
                title = "服务器配置",
                onBack = onBack,
            )
        }
        Column(
            Modifier
                .weight(1f)
                .windowInsetsPadding(LocalContentHorizontalInsets.current)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            key(state.taskConnection, state.runtimeConfigEtag, state.configRevision) {
                RuntimeSettingsPanel(state, vm) { editing.value = true }
            }
        }
    }
}
