package com.luckyagent.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.luckyagent.android.ui.components.FullWindowDialog
import com.luckyagent.android.ui.components.LocalOpenNavigationDrawer

internal fun navigationDrawerWidth(width: Dp): Dp =
    minOf(337.dp, width * .88f, (width - 48.dp).coerceAtLeast(width / 2f))

/**
 * Neither the drawer nor history needs to own a horizontal gesture. A modal window
 * keeps the current destination composed, so editor, list and WebView state stay put.
 */
@Composable
internal fun ButtonNavigationHost(
    enabled: Boolean,
    destination: AppDestination,
    drawer: @Composable (close: () -> Unit) -> Unit,
    content: @Composable (showing: Boolean) -> Unit,
) {
    var showing by remember(enabled, destination) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val open: (() -> Unit)? = if (enabled) {
        {
            focus.clearFocus()
            keyboard?.hide()
            showing = true
        }
    } else null

    CompositionLocalProvider(LocalOpenNavigationDrawer provides open) {
        content(showing)
    }
    if (showing) {
        val close = { showing = false }
        FullWindowDialog(onDismissRequest = close) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val progress = remember { Animatable(0f) }
                LaunchedEffect(Unit) { progress.animateTo(1f, tween(170)) }
                val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
                val panelWidth = navigationDrawerWidth(maxWidth)
                Row(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.width(panelWidth).fillMaxHeight()
                            .graphicsLayer {
                                translationX = direction * size.width * (1f - progress.value)
                            }
                            .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                            .semantics { paneTitle = "导航菜单" },
                    ) {
                        drawer(close)
                    }
                    // The platform dialog provides the scrim. Only the exposed area
                    // dismisses it, so taps between menu items never reach the chat.
                    Spacer(
                        Modifier.weight(1f).fillMaxHeight()
                            .semantics { contentDescription = "收起导航" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = close,
                            ),
                    )
                }
            }
        }
    }
}
