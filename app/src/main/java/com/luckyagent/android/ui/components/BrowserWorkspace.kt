package com.luckyagent.android.ui.components

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.luckyagent.android.ui.theme.CloverTheme
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberBrowserTabs(connection: Long): BrowserTabs {
    val owner = viewModel<BrowserTabsOwner>()
    return remember(owner, connection) { owner.tabsFor(connection) }
}

@Composable
internal fun BrowserTabRows(tabs: BrowserTabs, onOpen: () -> Unit = {}) {
    val colors = CloverTheme.colors
    val inactive = tabs.items.filter { it !== tabs.selected }
    if (inactive.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        Text("网页", Modifier.padding(12.dp), color = colors.textSecondary, style = MaterialTheme.typography.labelLarge)
        inactive.forEach { page ->
            key(page.id) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                            val blank = tabs.selected?.takeIf { it.current == null && it.draft.isBlank() }
                            if (blank != null) tabs.close(blank.id)
                            tabs.open(page.id)
                            onOpen()
                        }.padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Language, null, tint = colors.textSecondary)
                        Text(page.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.text)
                    }
                    IconButton(onClick = { tabs.close(page.id) }) {
                        Icon(Icons.Outlined.Close, "关闭网页 " + page.title, tint = colors.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BrowserWorkspace(tabs: BrowserTabs, visible: Boolean) {
    if (!visible) {
        LaunchedEffect(tabs) { tabs.minimize() }
        return
    }
    val tab = tabs.selected ?: return
    key(tab.id) {
        Dialog(
            onDismissRequest = { if (tab.canGoBack) tab.back() else tabs.minimize() },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            BrowserPanel(tabs, tab)
        }
    }
}

private fun pickedDocument(resolver: ContentResolver, uri: Uri): BrowserEntry.Document? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    return BrowserEntry.Document.picked(uri.toString(), resolver.getType(uri), name)
}

@Composable
private fun BrowserPanel(tabs: BrowserTabs, tab: BrowserTab) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val revision = tab.revision
        scope.launch {
            val entry = withContext(Dispatchers.IO) {
                runCatching { pickedDocument(context.contentResolver, uri) }.getOrNull()
            }
            if (tabs.selected !== tab || revision != tab.revision) return@launch
            if (entry == null) tab.error = "请选择可读取的 HTML 文件" else tab.visit(entry)
        }
    }
    val submit: () -> Unit = {
        tab.submit()
        if (tab.error == null) focus.clearFocus()
    }
    Surface(Modifier.fillMaxSize(), color = colors.bg, contentColor = colors.text) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = tabs::minimize) {
                    Icon(Icons.Outlined.KeyboardArrowDown, "缩小网页")
                }
                Row(
                    Modifier.weight(1f).background(colors.text.copy(alpha = .06f), RoundedCornerShape(16.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = tab.draft,
                        onValueChange = { tab.draft = it; tab.error = null },
                        modifier = Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { submit() }),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (tab.draft.isEmpty()) {
                                    Text((tab.current as? BrowserEntry.Document)?.title ?: "输入网址",
                                        color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                inner()
                            }
                        },
                    )
                    IconButton(onClick = submit, enabled = tab.draft.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "打开")
                    }
                }
                IconButton(onClick = { tabs.close(tab.id) }) { Icon(Icons.Outlined.Close, "关闭网页") }
            }
            tab.error?.let { Text(it, color = colors.danger, modifier = Modifier.padding(horizontal = 16.dp)) }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val current = tab.current
                if (current == null) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Text("打开网页", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(12.dp))
                        Text("输入公开 HTTPS 网址，或从本机选择 HTML。", Modifier.padding(horizontal = 12.dp),
                            color = colors.textSecondary)
                        BrowserTabRows(tabs)
                    }
                } else key(tab.revision) {
                    BrowserPage(tab, current)
                }
            }
            HorizontalDivider(color = colors.border)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = tab::back, enabled = tab.canGoBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "网页后退")
                }
                IconButton(onClick = tab::forward, enabled = tab.canGoForward) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, "网页前进")
                }
                val web = tab.current as? BrowserEntry.Web
                if (web != null) IconButton(onClick = {
                    if (!openSystemBrowser(context, web.url)) tab.error = "没有可以打开网页的浏览器"
                }) { Icon(Icons.Outlined.OpenInBrowser, "在浏览器中打开完整网页") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    focus.clearFocus()
                    runCatching { document.launch(arrayOf("text/html")) }
                        .onFailure { tab.error = "未找到系统文件选择器" }
                }) {
                    Icon(Icons.Outlined.FolderOpen, null)
                    Text("本机 HTML", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BrowserPage(tab: BrowserTab, entry: BrowserEntry) {
    val resolver = LocalContext.current.contentResolver
    val colors = CloverTheme.colors
    var article by remember { mutableStateOf<BrowserArticle?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(entry) {
        try {
            article = withContext(Dispatchers.IO) {
                when (entry) {
                    is BrowserEntry.Web -> readBrowserArticle(entry)
                    is BrowserEntry.Document -> {
                        val data = resolver.openInputStream(Uri.parse(entry.uri))
                            ?.use { it.readHtmlLimited(HTML_DOCUMENT_LIMIT) } ?: throw IOException()
                        cleanBrowserArticle(String(data, Charsets.UTF_8))
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = if (entry is BrowserEntry.Web) "无法读取静态正文" else "请确认仍有文件访问权限，且文件不超过 2 MiB"
        }
    }
    val page = article
    val message = failure
    if (message != null || page == null) {
        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            if (message == null) CircularProgressIndicator()
            else Text(message + if (entry is BrowserEntry.Web) "。请点下方浏览器图标打开完整网页。" else "。")
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        val host = chatHttps(page.finalUrl)?.host ?: "本机 HTML"
        Text(
            host + " · 静态阅读", Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = colors.textSecondary, style = MaterialTheme.typography.labelSmall,
            overflow = TextOverflow.Ellipsis, maxLines = 1,
        )
        BrowserArticleView(page, tab, onFailure = { failure = it })
    }
}

// The holder belongs to Compose. Drop its child immediately on renderer loss so
// subsequent onRelease cannot call methods on a dead WebView or destroy it twice.
internal class BrowserReaderHost(context: Context) : FrameLayout(context) {
    fun attachReader(create: () -> WebView): WebView? {
        val reader = try {
            create()
        } catch (_: RuntimeException) {
            // Android wraps a missing or disabled WebView package in AndroidRuntimeException.
            return null
        } catch (_: LinkageError) {
            return null
        }
        addView(reader)
        return reader
    }

    fun releaseReader(rendererGone: Boolean) {
        val reader = getChildAt(0) as? WebView ?: return
        removeView(reader)
        if (!rendererGone) {
            reader.setOnScrollChangeListener(null)
            reader.webViewClient = WebViewClient()
            reader.stopLoading()
            reader.onPause()
        }
        reader.destroy()
    }
}

// Only a cleaned reader document reaches this view. It has no bridge and cannot
// fetch, upload, run scripts, access a provider, or handle a URL on its own.
@Composable
private fun BrowserArticleView(page: BrowserArticle, tab: BrowserTab, onFailure: (String) -> Unit) {
    val revision = tab.revision
    val scroll = remember { tab.scrollY }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            val host = BrowserReaderHost(context)
            val reader = host.attachReader { WebView(context) }
            if (reader == null) {
                onFailure("系统 WebView 不可用，请安装或启用后重试")
            } else reader.apply {
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    blockNetworkImage = true
                    domStorageEnabled = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setGeolocationEnabled(false)
                    setSupportMultipleWindows(false)
                }
                isSaveEnabled = false
                setDownloadListener { _, _, _, _, _ -> }
                setOnScrollChangeListener { _, _, y, _, _ ->
                    if (tab.revision == revision) tab.scrollY = y
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                        blockedHtmlResource()

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (request.isForMainFrame && request.hasGesture() && tab.revision == revision) {
                            chatHttps(request.url.toString())?.let { address ->
                                BrowserEntry.Web.parse(address.toString())?.let(tab::visit)
                            }
                        }
                        return true
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (view.parent === host && scroll > 0 && tab.revision == revision) view.scrollTo(0, scroll)
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        host.releaseReader(rendererGone = true)
                        onFailure("网页渲染进程已退出，请重新打开")
                        return true
                    }
                }
                val html = """
                    <!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
                    <meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';base-uri 'none';form-action 'none'">
                    <style>:root{color-scheme:light dark}body{margin:0 16px;line-height:1.65;overflow-wrap:anywhere}
                    h1{font-size:1.5em}h2{font-size:1.25em}pre{white-space:pre-wrap}table{max-width:100%;overflow:auto;display:block}</style>
                    <body>${page.body}</body>
                """.trimIndent()
                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
            host
        },
        onReset = null,
        onRelease = { host -> host.releaseReader(rendererGone = false) },
    )
}
