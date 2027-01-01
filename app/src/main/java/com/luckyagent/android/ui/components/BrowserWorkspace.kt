package com.luckyagent.android.ui.components

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.luckyagent.android.ui.theme.CloverTheme
import java.io.InputStream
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
        FullWindowDialog(
            onDismissRequest = { if (tab.canGoBack) tab.back() else tabs.minimize() },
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
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = tabs::minimize) {
                    Icon(Icons.Outlined.KeyboardArrowDown, "缩小网页")
                }
                Row(
                    Modifier.weight(1f).background(colors.surfaceAlt, RoundedCornerShape(14.dp)),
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
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "打开", Modifier.size(21.dp))
                    }
                }
                IconButton(onClick = { tabs.close(tab.id) }) { Icon(Icons.Outlined.Close, "关闭网页", Modifier.size(21.dp)) }
            }
            tab.error?.let { Text(it, color = colors.danger, modifier = Modifier.padding(horizontal = 16.dp)) }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val current = tab.current
                if (current == null) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    ) {
                        Icon(Icons.Outlined.Language, null, Modifier.size(38.dp), tint = colors.textSecondary)
                        Text("打开网页", style = MaterialTheme.typography.headlineSmall)
                        Text("输入公开网址，或选择本机 HTML 文件。", style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center, color = colors.textSecondary)
                        BrowserTabRows(tabs)
                    }
                } else key(tab.revision) {
                    BrowserPage(tab, current)
                }
            }
            HorizontalDivider(color = colors.border)
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = tab::back, enabled = tab.canGoBack) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "网页后退")
                }
                IconButton(onClick = tab::forward, enabled = tab.canGoForward) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "网页前进")
                }
                val web = tab.current as? BrowserEntry.Web
                if (web?.url?.startsWith("https:") == true) IconButton(onClick = {
                    if (!openSystemBrowser(context, web.url)) tab.error = "没有可以打开网页的浏览器"
                }) { Icon(Icons.Outlined.OpenInBrowser, "在浏览器中打开完整网页") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    focus.clearFocus()
                    runCatching { document.launch(arrayOf("text/html")) }
                        .onFailure { tab.error = "未找到系统文件选择器" }
                }, contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.text)) {
                    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("本机 HTML", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun BrowserPage(tab: BrowserTab, entry: BrowserEntry) {
    val colors = CloverTheme.colors
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    val message = failure
    if (message != null) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(message, textAlign = TextAlign.Center)
            TextButton(onClick = tab::reload) { Text("重试") }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        val notice = when {
            entry is BrowserEntry.Document -> "本机预览 · 不执行脚本或加载外部资源"
            entry is BrowserEntry.Web && entry.url.startsWith("http:") -> "HTTP 未加密 · 已停用脚本"
            else -> "仅浏览 · 不支持登录和表单提交"
        }
        Text(notice, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    BrowserReaderHost(context).apply {
                        val view = attachReader { WebView(context) }
                        if (view == null) failure = "系统 WebView 不可用，请安装或启用后重试"
                        else load(
                            view, tab, entry,
                            openDocument = { context.contentResolver.openInputStream(Uri.parse(it.uri)) },
                            onError = { failure = it },
                            onFinished = { loading = false },
                        )
                    }
                },
                onReset = null,
                onRelease = { it.releaseReader(rendererGone = false) },
            )
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

// The holder belongs to Compose. Drop its child immediately on renderer loss so
// subsequent onRelease cannot call methods on a dead WebView or destroy it twice.
internal class BrowserReaderHost(context: Context) : FrameLayout(context) {
    private var transport: BrowserTransport? = null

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
        transport?.close()
        transport = null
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

    /** A fresh WebView per document, never shared with chat, attachments or OpenUI. */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    fun load(
        view: WebView,
        tab: BrowserTab,
        entry: BrowserEntry,
        openDocument: (BrowserEntry.Document) -> InputStream?,
        onError: (String) -> Unit,
        onFinished: () -> Unit,
        loads: BrowserLoads = BrowserLoads(),
    ) {
        val revision = tab.revision
        val host = this
        var restoreY = tab.scrollY
        fun current() = view.parent === host && tab.revision == revision
        fun redirect(next: BrowserEntry.Web) {
            if (!tab.redirect(next)) onError("网页跳转次数过多或目标不安全")
        }
        view.settings.apply {
            // HTTPS pages run inside a CSP sandbox without an origin, native bindings,
            // storage or permission grants. Local documents and HTTP never execute JS.
            javaScriptEnabled = entry is BrowserEntry.Web && entry.url.startsWith("https:")
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            setGeolocationEnabled(false)
            javaScriptCanOpenWindowsAutomatically = false
            // The default chrome client declines onCreateWindow. With this false a
            // popup would instead replace the current top-level browsing context.
            setSupportMultipleWindows(true)
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.isSaveEnabled = false
        view.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        view.setDownloadListener { _, _, _, _, _ ->
            if (current()) tab.error = "此预览不支持下载"
        }
        val network = BrowserTransport(
            entry, view.settings.userAgentString, openDocument,
            onRedirect = { next -> host.post { if (current()) redirect(next) } },
            onError = { message -> host.post { if (current()) onError(message) } },
            loads = loads,
        )
        transport = network
        view.setOnScrollChangeListener { _, _, y, _, _ ->
            if (current()) tab.scrollY = y
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                network.intercept(request.url.toString(), request.method, request.isForMainFrame)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!current() || !request.isForMainFrame || request.method != "GET") return true
                val target = BrowserEntry.Web.absolute(request.url.toString())
                if (entry is BrowserEntry.Document && !request.hasGesture()) return true
                if (target == null || (entry is BrowserEntry.Document && !target.url.startsWith("https:")) ||
                    (entry is BrowserEntry.Web && !entry.allows(target))) {
                    if (request.hasGesture()) tab.error = "已阻止不安全的网页跳转"
                    return true
                }
                val from = tab.current as? BrowserEntry.Web
                if (from != null && from.url.substringBefore('#') == target.url.substringBefore('#') &&
                    from.url != target.url) return false
                if (request.hasGesture()) tab.visit(target) else redirect(target)
                return true
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (current() && entry is BrowserEntry.Web) {
                    BrowserEntry.Web.absolute(url)?.let { tab.sameDocument(it, replace = isReload) }
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!current()) return
                if (restoreY > 0) {
                    view.scrollTo(0, restoreY)
                    restoreY = 0
                }
                onFinished()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (current() && request.isForMainFrame) onError("网页加载失败，请检查地址后重试")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val active = current()
                host.releaseReader(rendererGone = true)
                if (active) onError("网页渲染进程已退出，请重新打开")
                return true
            }
        }
        view.loadUrl(network.start)
    }
}
