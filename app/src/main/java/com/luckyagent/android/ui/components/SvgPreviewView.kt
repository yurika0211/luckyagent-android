package com.luckyagent.android.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.ui.theme.CloverLightColors
import com.luckyagent.android.ui.theme.CloverTheme
import java.io.ByteArrayInputStream

/**
 * Static SVG in the message. The card keeps the graphic's aspect ratio.
 * A tall drawing scrolls inside the card. OpenUI can park a completed page
 * in the bounded session pool after the card leaves the screen.
 */
@Composable
internal fun InlineSvgPreview(source: String, svg: SvgDocument, cacheScope: String = "md", entry: OpenUiEntry? = null) {
    var show by remember(source) { mutableStateOf(false) }
    var crashed by remember(source) { mutableStateOf(false) }
    var measured by remember(source) { mutableStateOf<SvgFrame?>(null) }
    // A declared frame is exact. Without one the square card holds the drawing
    // until the laid-out size comes back from the WebView.
    val frame = svg.frame ?: measured
    val configuration = LocalConfiguration.current
    val viewport = configuration.screenHeightDp.toFloat()
    val svgKey = remember(source, configuration.screenWidthDp, configuration.screenHeightDp, cacheScope) {
        LazyUiHeightCache.svgKey(
            source = source,
            screenWidthDp = configuration.screenWidthDp,
            viewportDp = configuration.screenHeightDp,
            scope = cacheScope,
        )
    }
    val cachedHeightDp = remember(svgKey) { LazyUiHeightCache.get(svgKey) }
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val paperColor = CloverLightColors.surface
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        val widthDp = maxWidth.value.takeIf { it.isFinite() && it > 0f } ?: 320f
        val heightDp = if (frame != null) {
            svgCardHeight(frame, widthDp, viewport)
        } else {
            cachedHeightDp ?: svgCardHeight(null, widthDp, viewport)
        }
        SideEffect { LazyUiHeightCache.put(svgKey, heightDp) }
        Box(
            Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clip(shape)
                .background(if (!crashed) paperColor else colors.surfaceAlt)
                .border(1.dp, colors.border, shape),
        ) {
            if (crashed) {
                Text(
                    HTML_RENDER_CRASH_MESSAGE,
                    modifier = Modifier.padding(8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                )
            } else if (!show) {
                SvgPage(
                    svg = svg,
                    fit = !svgCardScrolls(frame, widthDp, viewport),
                    modifier = Modifier.fillMaxSize(),
                    zoomable = false,
                    entry = entry,
                    onSize = { w, h ->
                        if (svg.frame == null && w > 0 && h > 0) measured = SvgFrame(w.toFloat(), h.toFloat())
                    },
                    onCrashed = { crashed = true },
                )
            }
            IconButton(
                onClick = { show = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background((if (!crashed) paperColor else colors.surfaceAlt).copy(alpha = 0.85f)),
            ) {
                Icon(
                    Icons.Outlined.OpenInFull,
                    contentDescription = "全屏查看 SVG",
                    tint = if (!crashed) CloverLightColors.text else colors.text,
                )
            }
        }
    }
    if (show) {
        SvgPreviewDialog(source = source, svg = svg, onDismiss = { show = false }, onCrashed = { crashed = true })
    }
}

@Composable
private fun SvgPreviewDialog(source: String, svg: SvgDocument, onDismiss: () -> Unit, onCrashed: () -> Unit) {
    var showSource by remember(source) { mutableStateOf(false) }
    var failed by remember(source) { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth()) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭 SVG 预览") }
                    Text("SVG 预览", modifier = Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    FilterChip(selected = !showSource, onClick = { showSource = false }, label = { Text("预览") })
                    Spacer(Modifier.padding(4.dp))
                    FilterChip(selected = showSource, onClick = { showSource = true }, label = { Text("源码") })
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (failed && !showSource) {
                        Text(HTML_RENDER_CRASH_MESSAGE, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    } else if (!showSource) {
                        // Full width, natural height, scroll and zoom: the whole drawing is reachable.
                        Box(Modifier.fillMaxSize().background(CloverLightColors.surface)) {
                            SvgPage(svg, fit = false, Modifier.fillMaxSize(), zoomable = true, onSize = { _, _ -> }, onCrashed = {
                                failed = true
                                onCrashed()
                            })
                        }
                    }
                    if (showSource) Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                            CodeText(source)
                        }
                    }
                }
            }
        }
    }
}

private class SvgSizeBridge(private val onSize: (Int, Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun report(raw: String?) {
        val parts = raw?.split(',') ?: return
        val width = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return
        val height = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: return
        if (width <= 0 || height <= 0) return
        main.post { onSize(width, height) }
    }
}

private class SvgPageClient(
    private val measureSize: Boolean,
    val fit: Boolean,
    private val entry: OpenUiEntry?,
) : WebViewClient() {
    var onCrash: (() -> Unit)? = null
    var loaded = false
    // Keep the weak parse result alive only while this page occupies a pool slot.
    var parkedDocument: SvgDocument? = null

    override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest): WebResourceResponse? {
        if (request.method != "GET") return blockedHtmlResource()
        val scheme = request.url?.scheme?.lowercase()
        // data:/about: stay in the WebView. CSP already allows data: images;
        // handing them an empty 200 body makes an embedded image look blank.
        if (scheme == "data" || scheme == "about") return null
        return blockedHtmlResource()
    }

    override fun onPageFinished(view: WebView, url: String) {
        if (measureSize) view.evaluateJavascript("LuckySvgBridge.report(String($SVG_SIZE_JS))", null)
        if (entry != null && !loaded) {
            loaded = true
            entry.loaded = true
            if (!fit && entry.svgScrollY > 0) view.scrollTo(0, entry.svgScrollY)
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        loaded = false
        if (entry != null && entry.parked === view) {
            entry.session.take(entry)
            view.destroy()
        } else {
            onCrash?.invoke()
        }
        return true
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SvgPage(
    svg: SvgDocument,
    fit: Boolean,
    modifier: Modifier,
    zoomable: Boolean,
    onSize: (Int, Int) -> Unit,
    onCrashed: () -> Unit,
    entry: OpenUiEntry? = null,
) {
    // Only validated inline OpenUI documents with a declared frame are reusable.
    // Markdown, full screen and legacy charts with a JavaScript probe stay transient.
    val measureSize = svg.frame == null
    val cache = entry?.takeIf { !zoomable && !measureSize && it.version.type == "Svg" }
    var documentState by remember(svg, fit, cache) {
        val warm = cache?.parked?.takeIf { (it.webViewClient as? SvgPageClient)?.fit == fit }
        mutableStateOf(warm?.tag as? String)
    }
    LaunchedEffect(svg, fit, cache) {
        if (documentState == null) {
            documentState = withContext(Dispatchers.Default) { svgPreviewDocument(svg, fit) }
        }
    }
    val document = documentState ?: return
    val reportSize by rememberUpdatedState(onSize)
    val reportCrash by rememberUpdatedState(onCrashed)
    val currentFit by rememberUpdatedState(fit)
    val bridge = remember { SvgSizeBridge { w, h -> reportSize(w, h) } }
    val create: (Context) -> WebView = { context ->
        val parked = cache?.let { it.session.take(it) }
        val view = if (parked != null && parked.tag == document) {
            parked.apply { onResume() }
        } else {
            parked?.destroy()
            WebView(context).apply {
                // A percentage height in the document requires an exact viewport.
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(0)
                settings.javaScriptEnabled = measureSize
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.domStorageEnabled = false
                isNestedScrollingEnabled = false
                if (measureSize) addJavascriptInterface(bridge, "LuckySvgBridge")
                if (zoomable) {
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                }
                webViewClient = SvgPageClient(measureSize, fit, cache)
            }
        }
        val client = view.webViewClient as SvgPageClient
        client.onCrash = { reportCrash() }
        client.parkedDocument = null
        var lastY = 0f
        view.setOnTouchListener { touched, event ->
            val keep = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastY = event.y
                    !currentFit
                }
                MotionEvent.ACTION_MOVE -> {
                    val goingDown = event.y - lastY > 0f
                    lastY = event.y
                    !currentFit && touched.canScrollVertically(if (goingDown) -1 else 1)
                }
                else -> false
            }
            touched.parent?.requestDisallowInterceptTouchEvent(keep)
            false
        }
        view
    }
    val updatePage: (WebView) -> Unit = { view ->
        if (view.tag != document) {
            view.tag = document
            view.loadDataWithBaseURL(null, document, "text/html", "utf-8", null)
        }
    }
    val release: (WebView) -> Unit = { view ->
        val client = view.webViewClient as SvgPageClient
        client.onCrash = null
        view.setOnTouchListener(null)
        view.onPause()
        if (cache != null && client.loaded) {
            cache.svgScrollY = view.scrollY.coerceAtLeast(0)
            client.parkedDocument = svg
            cache.session.park(cache, view)
        } else {
            view.stopLoading()
            view.removeJavascriptInterface("LuckySvgBridge")
            view.webViewClient = WebViewClient()
            view.destroy()
        }
    }
    if (cache == null) {
        AndroidView(modifier = modifier, factory = create, update = updatePage, onRelease = release)
    } else {
        AndroidView(
            modifier = modifier,
            factory = { context -> FrameLayout(context).apply { addView(create(context)) } },
            update = { updatePage(it.getChildAt(0) as WebView) },
            onRelease = { frame ->
                val view = frame.getChildAt(0) as WebView
                frame.removeView(view)
                release(view)
            },
        )
    }
}
