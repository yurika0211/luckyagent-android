package com.luckyagent.android.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.luckyagent.android.data.openui.OpenUiTableSortMode
import java.lang.ref.WeakReference

internal val LocalOpenUiNativeState = staticCompositionLocalOf<OpenUiNativeState?> { null }

/**
 * Presentation only, owned by a single version of a node in the chat session.
 * Keep prompts, requests, action results and callbacks in their live owners.
 */
internal class OpenUiNativeState {
    val expanded = mutableStateOf(false)
    val openDetails = mutableStateOf(emptySet<Int>())
    val selectedPoint = mutableStateOf<Int?>(null)
    val sortColumn = mutableStateOf(-1)
    val sortMode = mutableStateOf(OpenUiTableSortMode.None)
    val tableScroll by lazy { ScrollState(0) }

    // The parsed Jsoup tree can be much larger than its markup. Never pin it.
    var svg: WeakReference<SvgDocument>? = null

    private var chart: Chart? = null

    fun chart(kind: String, window: Float): Chart =
        chart ?: Chart(kind, window).also { chart = it }

    class Chart(kind: String, initialWindow: Float) {
        val chosenKind = mutableStateOf(kind)
        val window = mutableStateOf(initialWindow)
        val brushOrigin = mutableStateOf<Int?>(null)
        val hidden = mutableStateOf(emptySet<Int>())
        val readout = mutableStateOf<String?>(null)
        val hit = mutableStateOf<Pair<Int, Int>?>(null)
    }
}

@Composable
internal fun rememberOpenUiNativeState(nodeId: String): OpenUiNativeState =
    LocalOpenUiNativeState.current ?: remember(nodeId) { OpenUiNativeState() }
