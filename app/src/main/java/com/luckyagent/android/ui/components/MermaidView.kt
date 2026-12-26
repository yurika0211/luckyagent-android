package com.luckyagent.android.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.ui.theme.CloverTheme
import org.json.JSONObject

private const val RENDER_TIMEOUT_MS = 3_000L

private val BRIDGE_KEY = "mermaid-bridge".hashCode()
private const val MERMAID_DOCUMENT_URL = "file:///android_asset/mermaid/index.html"

private data class MermaidRenderSpec(
    val source: String,
    val isDark: Boolean,
    val background: Int,
    val raised: Int,
    val accentSoft: Int,
    val foreground: Int,
    val line: Int,
    val fit: Boolean,
)

/**
 * Draws one mermaid block with the bundled mermaid 11 build.
 *
 * The WebView only loads the asset page. Any other request is dropped.
 * Rendering waits until the page has finished loading, then passes the
 * source through [JSONObject] so it is never spliced into HTML.
 * A render error, or no callback within 3 seconds, falls back to the source.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MermaidView(source: String) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val mermaidKey = remember(source, configuration.screenWidthDp, density.fontScale) {
        LazyUiHeightCache.mermaidKey(source, configuration.screenWidthDp, density.fontScale)
    }
    var failed by remember(source) { mutableStateOf(false) }
    var heightDp by remember(mermaidKey) { mutableFloatStateOf(LazyUiHeightCache.get(mermaidKey) ?: 0f) }
    var expanded by remember(source) { mutableStateOf(false) }
    if (failed || source.isBlank()) {
        SourceBlock(source)
        return
    }
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    val background = colors.surfaceAlt.toArgb()
    val raised = colors.surfaceElevated.toArgb()
    val accentSoft = colors.accentSoft.toArgb()
    val foreground = colors.text.toArgb()
    val line = colors.borderStrong.toArgb()
    val heightModifier = if (heightDp > 0f) {
        Modifier.height(heightDp.coerceAtMost(480f).dp)
    } else {
        Modifier.heightIn(min = 48.dp, max = 480.dp)
    }
    // The diagram lives in a WebView, which swallows the parent clickable.
    // A page tap calls MermaidBridge.onTapped; pinch-zoom stays in the preview.
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(heightModifier)
            .background(colors.surfaceAlt, RoundedCornerShape(8.dp))
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .verticalScroll(rememberScrollState()),
    ) {
        MermaidWebView(
            source = source,
            isDark = isDark,
            background = background,
            raised = raised,
            accentSoft = accentSoft,
            foreground = foreground,
            line = line,
            zoomable = false,
            fit = true,
            modifier = Modifier.fillMaxWidth(),
            onRendered = { px ->
                val dp = with(density) { px.toDp().value }.coerceAtMost(480f)
                if (dp > 0f) {
                    heightDp = dp
                    LazyUiHeightCache.put(mermaidKey, dp)
                }
            },
            onFailed = { failed = true },
            onClick = { expanded = true },
        )
    }
    if (expanded) {
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.surfaceAlt),
            ) {
                MermaidWebView(
                    source = source,
                    isDark = isDark,
                    background = background,
                    raised = raised,
                    accentSoft = accentSoft,
                    foreground = foreground,
                    line = line,
                    zoomable = true,
                    fit = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(12.dp),
                    onRendered = {},
                    onFailed = { expanded = false },
                    onClick = {},
                )
                IconButton(
                    onClick = { expanded = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .safeDrawingPadding()
                        .padding(6.dp),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭 Mermaid 放大预览", tint = colors.text)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MermaidWebView(
    source: String,
    isDark: Boolean,
    background: Int,
    raised: Int,
    accentSoft: Int,
    foreground: Int,
    line: Int,
    zoomable: Boolean,
    fit: Boolean,
    modifier: Modifier,
    onRendered: (Int) -> Unit,
    onFailed: () -> Unit,
    onClick: () -> Unit,
) {
    val spec = remember(source, isDark, background, raised, accentSoft, foreground, line, fit) {
        MermaidRenderSpec(source, isDark, background, raised, accentSoft, foreground, line, fit)
    }
    val latestSpec by rememberUpdatedState(spec)
    val latestOnRendered by rememberUpdatedState(onRendered)
    val latestOnFailed by rememberUpdatedState(onFailed)
    val latestOnClick by rememberUpdatedState(onClick)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(0)
                settings.javaScriptEnabled = true
                settings.allowFileAccess = true
                settings.blockNetworkLoads = true
                if (zoomable) {
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                }
                isClickable = false
                val bridge = MermaidBridge(
                    onRendered = { latestOnRendered(it) },
                    onFailed = { latestOnFailed() },
                    onClick = { latestOnClick() },
                )
                addJavascriptInterface(bridge, "MermaidBridge")
                setTag(BRIDGE_KEY, bridge)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (url == MERMAID_DOCUMENT_URL) bridge.pageLoaded(view, latestSpec)
                    }

                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                    ): WebResourceResponse? {
                        val url = request.url?.toString().orEmpty()
                        if (url.startsWith("file:///android_asset/mermaid/")) return null
                        return WebResourceResponse("text/plain", "utf-8", null)
                    }
                }
                loadUrl(MERMAID_DOCUMENT_URL)
            }
        },
        update = { webView ->
            (webView.getTag(BRIDGE_KEY) as? MermaidBridge)?.renderIfChanged(webView, spec)
        },
        onRelease = { webView ->
            (webView.getTag(BRIDGE_KEY) as? MermaidBridge)?.dispose()
            webView.stopLoading()
            webView.removeJavascriptInterface("MermaidBridge")
            webView.destroy()
        },
    )
}

private class MermaidBridge(
    private val onRendered: (Int) -> Unit,
    private val onFailed: () -> Unit,
    private val onClick: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var disposed = false
    private var ready = false
    private var renderedSpec: MermaidRenderSpec? = null
    private var renderId = 0

    fun pageLoaded(view: WebView, spec: MermaidRenderSpec) {
        ready = true
        renderIfChanged(view, spec)
    }

    fun renderIfChanged(view: WebView, spec: MermaidRenderSpec) {
        if (!ready || disposed || spec == renderedSpec) return
        renderedSpec = spec
        val id = ++renderId
        val payload = JSONObject()
            .put("id", id)
            .put("source", spec.source)
            .put("dark", spec.isDark)
            .put("background", hex(spec.background))
            .put("raised", hex(spec.raised))
            .put("accentSoft", hex(spec.accentSoft))
            .put("foreground", hex(spec.foreground))
            .put("line", hex(spec.line))
            .put("fit", spec.fit)
        pending?.let { handler.removeCallbacks(it) }
        val timeout = Runnable { finish(id, onFailed) }
        pending = timeout
        handler.postDelayed(timeout, RENDER_TIMEOUT_MS)
        view.evaluateJavascript("window.renderMermaid($payload)", null)
    }

    private fun finish(id: Int, report: () -> Unit) {
        if (disposed || id != renderId || pending == null) return
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        report()
    }

    fun dispose() {
        disposed = true
        pending?.let { handler.removeCallbacks(it) }
        pending = null
    }

    @JavascriptInterface
    fun onRendered(id: Int, heightPx: Int) {
        handler.post { finish(id) { onRendered(heightPx) } }
    }

    @JavascriptInterface
    fun onFailed(id: Int) {
        handler.post { finish(id, onFailed) }
    }

    @JavascriptInterface
    fun onTapped() {
        handler.post { if (!disposed) onClick() }
    }
}

private fun hex(argb: Int): String = String.format("#%06X", argb and 0xFFFFFF)

@Composable
private fun SourceBlock(source: String) {
    val colors = CloverTheme.colors
    SelectionContainer {
        Text(
            text = source,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                color = colors.textSecondary,
                lineHeight = 18.sp,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .background(colors.surfaceAlt, RoundedCornerShape(8.dp))
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
        )
    }
}
