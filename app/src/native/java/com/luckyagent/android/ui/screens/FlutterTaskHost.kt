package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Only the opt-in build can produce Flutter snapshots.
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun FlutterTaskHost(
    snapshot: Map<String, Any>,
    onOpenResult: () -> Unit,
    onFallback: () -> Unit,
    modifier: Modifier,
    overlayBackEnabled: Boolean = true,
    onAction: (String, String) -> Unit = { _, _ -> },
) = Unit
