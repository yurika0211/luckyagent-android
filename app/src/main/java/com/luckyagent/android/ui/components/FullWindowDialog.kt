package com.luckyagent.android.ui.components

import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Compose 1.7 measures non-default-width dialogs against the display, even when
 * Android gives the dialog a shorter frame. Keep platform measurement and let
 * the window fill the available space so bottom controls remain reachable. */
@Composable
internal fun FullWindowDialog(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = true,
            dismissOnClickOutside = dismissOnClickOutside,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        SideEffect {
            val layout = window.attributes
            if (layout.width != MATCH_PARENT || layout.height != MATCH_PARENT) {
                window.setLayout(MATCH_PARENT, MATCH_PARENT)
            }
        }
        content()
    }
}
