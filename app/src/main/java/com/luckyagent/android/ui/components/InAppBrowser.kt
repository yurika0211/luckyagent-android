package com.luckyagent.android.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

internal var chatLinkOpener: ((String) -> Unit)? = null

fun inAppBrowserUrl(raw: String?): String? = raw?.trim()?.takeIf { chatHttps(it) != null }

internal fun typedBrowserUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    return inAppBrowserUrl(if ("://" !in value) "https://$value" else value)
}

// The browser owns navigation, site credentials and playback. The chat never
// injects the OpenUI host, HTTP authentication headers or its cookie store.
internal fun openSystemBrowser(context: Context, url: String): Boolean {
    val uri = Uri.parse(chatHttps(url)?.toString() ?: return false)
    val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
    tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { tab.launchUrl(context, uri) }.isSuccess) return true
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

@Composable
fun InAppBrowser(url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(url) {
        if (!openSystemBrowser(context, url)) {
            Toast.makeText(context, "无法打开此链接", Toast.LENGTH_SHORT).show()
        }
        onClose()
    }
}
