package com.luckyagent.android.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.parseWebWidgetAction
import com.luckyagent.android.ui.theme.CloverLightColors
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.ionPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal data class HtmlThemeTokens(
    val isDark: Boolean,
    val bg: String,
    val surface: String,
    val surfaceAlt: String,
    val text: String,
    val textSecondary: String,
    val textMuted: String,
    val border: String,
    val borderStrong: String,
    val accent: String,
    val onAccent: String,
    val accentSoft: String,
    val clay: String,
    val onClay: String,
    val success: String,
    val warning: String,
    val danger: String,
    val info: String,
    val series: List<String>,
) {
    fun toCssVariables(): String = buildString {
        append(":root{")
        append("color-scheme:").append(if (isDark) "dark" else "light").append(';')
        append("--bg:").append(bg).append(';')
        append("--surface:").append(surface).append(';')
        append("--surface-alt:").append(surfaceAlt).append(';')
        append("--text:").append(text).append(';')
        append("--text-secondary:").append(textSecondary).append(';')
        append("--text-muted:").append(textMuted).append(';')
        append("--border:").append(border).append(';')
        append("--border-strong:").append(borderStrong).append(';')
        append("--accent:").append(accent).append(';')
        append("--on-accent:").append(onAccent).append(';')
        append("--accent-soft:").append(accentSoft).append(';')
        append("--clay:").append(clay).append(';')
        append("--on-clay:").append(onClay).append(';')
        append("--success:").append(success).append(';')
        append("--warning:").append(warning).append(';')
        append("--danger:").append(danger).append(';')
        append("--info:").append(info).append(';')
        append("--lucky-bg:").append(bg).append(';')
        append("--lucky-surface:").append(surface).append(';')
        append("--lucky-surface-alt:").append(surfaceAlt).append(';')
        append("--lucky-text:").append(text).append(';')
        append("--lucky-text-secondary:").append(textSecondary).append(';')
        append("--lucky-text-muted:").append(textMuted).append(';')
        append("--lucky-border:").append(border).append(';')
        append("--lucky-border-strong:").append(borderStrong).append(';')
        append("--lucky-accent:").append(accent).append(';')
        append("--lucky-on-accent:").append(onAccent).append(';')
        append("--lucky-accent-soft:").append(accentSoft).append(';')
        append("--lucky-clay:").append(clay).append(';')
        append("--lucky-on-clay:").append(onClay).append(';')
        append("--lucky-success:").append(success).append(';')
        append("--lucky-warning:").append(warning).append(';')
        append("--lucky-danger:").append(danger).append(';')
        append("--lucky-info:").append(info).append(';')
        append('}')
    }

    fun toJsonString(): String = buildJsonObject {
        put("isDark", isDark)
        put("bg", bg)
        put("surface", surface)
        put("surfaceAlt", surfaceAlt)
        put("text", text)
        put("textSecondary", textSecondary)
        put("textMuted", textMuted)
        put("border", border)
        put("borderStrong", borderStrong)
        put("accent", accent)
        put("onAccent", onAccent)
        put("accentSoft", accentSoft)
        put("clay", clay)
        put("onClay", onClay)
        put("success", success)
        put("warning", warning)
        put("danger", danger)
        put("info", info)
        put("series", JsonArray(series.map(::JsonPrimitive)))
    }.toString()
}

private fun Color.toCssHex(): String = String.format(Locale.US, "#%06X", toArgb() and 0xFFFFFF)

@Composable
internal fun rememberHtmlThemeTokens(): HtmlThemeTokens {
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    val ion = ionPalette(isDark)
    return remember(colors, isDark, ion) {
        HtmlThemeTokens(
            isDark = isDark,
            bg = colors.bg.toCssHex(),
            surface = ion.surface.toCssHex(),
            surfaceAlt = colors.surfaceAlt.toCssHex(),
            text = ion.text.toCssHex(),
            textSecondary = ion.text2.toCssHex(),
            textMuted = ion.text3.toCssHex(),
            border = ion.line.toCssHex(),
            borderStrong = ion.lineStrong.toCssHex(),
            accent = colors.accent.toCssHex(),
            onAccent = colors.onAccent.toCssHex(),
            accentSoft = colors.accentSoft.toCssHex(),
            clay = ion.clay.toCssHex(),
            onClay = ion.onClay.toCssHex(),
            success = colors.success.toCssHex(),
            warning = colors.warning.toCssHex(),
            danger = colors.danger.toCssHex(),
            info = colors.info.toCssHex(),
            series = ion.series.map { it.toCssHex() },
        )
    }
}

private fun openUiBridgeShimScript(themeTokens: HtmlThemeTokens?): String {
    val themeJson = themeTokens?.toJsonString() ?: "{}"
    return """
        (function(){
          if(window.LuckyOpenUi)return;
          var theme=$themeJson;
          var listeners=[];
          var lastPatch=null;
          var hasPatch=false;
          var cachedState=undefined;
          function safeParse(raw){
            if(!raw)return null;
            try{return JSON.parse(raw);}catch(e){return null;}
          }
          window.__luckyOpenUiDispatchPatch=function(patch){
            lastPatch=patch;
            hasPatch=true;
            for(var i=0;i<listeners.length;i++){
              try{listeners[i](patch);}catch(e){}
            }
            scheduleHeight();
          };
          window.LuckyOpenUi={
            getTheme:function(){return theme?JSON.parse(JSON.stringify(theme)):{};},
            saveState:function(state){
              cachedState=state===undefined?null:state;
              var json=JSON.stringify(cachedState);
              try{if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.saveState){window.LuckyOpenUiBridge.saveState(json);}}catch(e){}
            },
            restoreState:function(){
              if(cachedState!==undefined)return cachedState;
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.restoreState){
                  var parsed=safeParse(window.LuckyOpenUiBridge.restoreState());
                  cachedState=parsed;
                  return parsed;
                }
              }catch(e){}
              return null;
            },
            sendAction:function(action){
              var json=typeof action==='string'?action:JSON.stringify(action==null?{}:action);
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.sendAction){
                  return Boolean(window.LuckyOpenUiBridge.sendAction(json));
                }
              }catch(e){}
              return false;
            },
            onDataPatch:function(fn){
              if(typeof fn!=='function')return;
              listeners.push(fn);
              if(hasPatch){try{fn(lastPatch);}catch(e){}}
            }
          };
          var lastHeight=0;
          var timer=null;
          function measureHeight(){
            var b=document.body;if(!b)return 0;
            var bottom=0;var nodes=b.children;
            for(var i=0;i<nodes.length;i++){var n=nodes[i];if(n.offsetHeight<=0)continue;bottom=Math.max(bottom,n.offsetTop+n.offsetHeight);}
            if(bottom<=0)bottom=b.offsetHeight;
            return Math.ceil(bottom+8);
          }
          function reportHeight(){
            timer=null;
            var h=measureHeight();
            if(h>0&&h!==lastHeight&&window.LuckyHtmlBridge&&window.LuckyHtmlBridge.report){
              lastHeight=h;
              window.LuckyHtmlBridge.report(String(h));
            }
          }
          function scheduleHeight(){
            if(timer!==null)return;
            timer=setTimeout(reportHeight,90);
          }
          function attachObservers(){
            if(!document.body)return;
            if(typeof ResizeObserver!=='undefined'){
              try{new ResizeObserver(scheduleHeight).observe(document.body);}catch(e){}
            }
            if(typeof MutationObserver!=='undefined'){
              try{new MutationObserver(scheduleHeight).observe(document.body,{childList:true,subtree:true,attributes:true,characterData:true});}catch(e){}
            }
            scheduleHeight();
          }
          if(document.readyState==='loading'){
            document.addEventListener('DOMContentLoaded',attachObservers);
          }else{
            attachObservers();
          }
          window.addEventListener('load',scheduleHeight);
        })();
    """.trimIndent()
}

internal fun htmlPreviewDocument(
    source: String,
    resourceBaseUrl: String,
    inline: Boolean = false,
    themeTokens: HtmlThemeTokens? = null,
    allowExternalImages: Boolean = false,
    enableOpenUiBridge: Boolean = false,
): String {
    val doc = Jsoup.parse(source)
    // The document has an isolated origin; the base only resolves CSS/images and page anchors.
    doc.select("base").remove()
    resolveHtmlUrl(resourceBaseUrl, resourceBaseUrl)?.let { doc.head().prependElement("base").attr("href", htmlResourceBase(it)) }
    if (doc.selectFirst("meta[name=viewport]") == null) {
        doc.head().prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1")
    }
    // Page JS may run for DOM/SVG interaction, but must not talk to the network.
    // Subresources are mediated by shouldInterceptRequest + htmlResourceUrl / ext-img allowlist.
    doc.head().prependElement("meta").attr("http-equiv", "Content-Security-Policy").attr("content",
        "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline' data:; " +
            "img-src 'self' data: blob:; font-src 'self' data:; media-src 'self' data: blob:; " +
            "connect-src 'none'; worker-src 'none'; child-src 'none'; form-action 'none'; object-src 'none'; frame-src 'none'; base-uri 'self'")
    if (allowExternalImages) {
        doc.select("img").forEach { img ->
            img.removeAttr("srcset")
            val rawSrc = img.attr("src").trim()
            if (rawSrc.startsWith("https://", ignoreCase = true)) {
                val proxied = htmlExternalImageProxyUrl(rawSrc)
                if (proxied != null) img.attr("src", proxied) else img.removeAttr("src")
            } else if (rawSrc.startsWith("http://", ignoreCase = true)) {
                if (resourceBaseUrl.isBlank() || !sameHtmlOrigin(rawSrc, resourceBaseUrl)) {
                    img.removeAttr("src")
                }
            }
        }
        doc.select("source[srcset]").forEach { it.removeAttr("srcset") }
    }
    if (enableOpenUiBridge) {
        val anchor = doc.head().selectFirst("base")
            ?: doc.head().selectFirst("meta[http-equiv=Content-Security-Policy]")
        val shim = doc.createElement("script").appendText(openUiBridgeShimScript(themeTokens))
        if (anchor != null) anchor.after(shim) else doc.head().prependChild(shim)
    }
    val inlineFit = if (inline) {
        // A page written for a full viewport (100vh + flex centering) would otherwise
        // become one screen tall and hide its controls under the message card.
        "html,body{min-height:0!important;height:auto!important}body{display:block!important}" +
            "body *{min-height:0!important}"
    } else ""
    val themeCss = themeTokens?.toCssVariables().orEmpty()
    val bodyTextCss = if (themeTokens != null) {
        "body{color:var(--lucky-text);font-family:system-ui,-apple-system,sans-serif}"
    } else ""
    doc.head().appendElement("style").appendText(
        "${themeCss}html,body{margin:0;background:transparent}html{overflow-wrap:anywhere}$bodyTextCss" +
            "img,video{max-width:100%;height:auto}pre{overflow:auto}$inlineFit",
    )
    return doc.outerHtml()
}

/**
 * One-shot content height. Reads the body's direct children only.
 * A full-DOM walk on a timer made every inline cell stutter.
 */
internal const val INLINE_HTML_HEIGHT_JS =
    "(function(){var b=document.body;if(!b)return 0;" +
        "var bottom=0;var nodes=b.children;" +
        "for(var i=0;i<nodes.length;i++){var n=nodes[i];" +
        "if(n.offsetHeight<=0)continue;" +
        "bottom=Math.max(bottom,n.offsetTop+n.offsetHeight)}" +
        "if(bottom<=0)bottom=b.offsetHeight;" +
        "return Math.ceil(bottom+8)})()"

private class HtmlHeightBridge(
    private val onHeight: (Int) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun report(raw: String?) {
        val height = raw?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return
        main.post { onHeight(height) }
    }
}

private class LuckyOpenUiBridge(
    private val treeId: String,
    private val nodeId: String,
    private val readState: () -> String?,
    private val writeState: (String) -> Unit,
    private val canSendAction: () -> Boolean,
    private val onAction: (OpenUiAction) -> Boolean,
) {
    private val main = Handler(Looper.getMainLooper())
    private val dispatching = AtomicBoolean(false)

    @JavascriptInterface
    fun restoreState(): String = readState().orEmpty()

    @JavascriptInterface
    fun saveState(raw: String?) {
        val text = raw?.trim() ?: return
        if (text.length > 64 * 1024) return
        writeState(text)
    }

    @JavascriptInterface
    fun sendAction(raw: String?): Boolean {
        if (!canSendAction()) return false
        val action = parseWebWidgetAction(raw.orEmpty(), treeId, nodeId) ?: return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!dispatching.compareAndSet(false, true)) return false
            return try {
                onAction(action)
            } finally {
                dispatching.set(false)
            }
        }
        if (!dispatching.compareAndSet(false, true)) return false
        val posted = main.post {
            try {
                onAction(action)
            } finally {
                dispatching.set(false)
            }
        }
        if (!posted) dispatching.set(false)
        return posted
    }
}

private data class SandboxWebTag(
    var document: String = "",
    var pageLoaded: Boolean = false,
    var lastDispatchedPatch: String? = null,
)

private fun configureSandboxWebView(view: WebView, zoomable: Boolean) {
    view.setBackgroundColor(0)
    view.settings.javaScriptEnabled = true
    view.settings.allowFileAccess = false
    view.settings.allowContentAccess = false
    view.settings.domStorageEnabled = false
    view.isNestedScrollingEnabled = false
    view.setOnTouchListener { v, event ->
        if (!zoomable) {
            // A drag belongs to the message list. A tap still reaches the page.
            v.parent?.requestDisallowInterceptTouchEvent(
                event.actionMasked != android.view.MotionEvent.ACTION_MOVE,
            )
        }
        false
    }
    if (zoomable) {
        view.settings.setSupportZoom(true)
        view.settings.builtInZoomControls = true
        view.settings.displayZoomControls = false
    }
    // Preview document is https://html-preview...; artifact bytes are injected via interception.
    view.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
}

private fun interceptSandboxResource(
    request: WebResourceRequest,
    documentUrl: String,
    resourceLoader: HtmlResourceLoader,
    allowExternalImages: Boolean,
): WebResourceResponse? {
    val url = request.url?.toString().orEmpty()
    if (request.method != "GET") return blockedHtmlResource()
    val scheme = request.url?.scheme?.lowercase()
    // data/blob/about stay inside the WebView engine; never proxy them through OkHttp.
    if (scheme == "data" || scheme == "blob" || scheme == "about") return null
    if (allowExternalImages) {
        val externalImageUrl = parseExternalImageProxyUrl(url)
        if (externalImageUrl != null) {
            return try {
                val resource = resourceLoader.fetchExternalImage(externalImageUrl)
                WebResourceResponse(resource.mimeType, resource.charset, ByteArrayInputStream(resource.bytes))
            } catch (_: Exception) {
                blockedHtmlResource()
            }
        }
    }
    val target = htmlResourceUrl(url, documentUrl) ?: return blockedHtmlResource()
    return try {
        val resource = resourceLoader.fetch(target, scope = HtmlResourceScope(documentUrl))
        WebResourceResponse(resource.mimeType, resource.charset, ByteArrayInputStream(resource.bytes))
    } catch (_: Exception) {
        blockedHtmlResource()
    }
}

private fun handleSandboxUrlOverride(
    view: WebView,
    request: WebResourceRequest,
    currentBase: String,
): Boolean {
    val url = request.url?.toString().orEmpty()
    if (url.substringBefore('#') == HTML_PREVIEW_ORIGIN.substringBefore('#')) return false
    if (request.url?.fragment != null && url.substringBefore('#') == htmlResourceBase(currentBase).substringBefore('#')) {
        view.evaluateJavascript("location.hash=" + JsonPrimitive(request.url.fragment).toString(), null)
    } else if (request.hasGesture()) {
        val mapped = htmlResourceUrl(url, currentBase)
        val external = mapped ?: resolveHtmlUrl(url, currentBase)?.takeIf { candidate ->
            val parsed = candidate.toHttpUrlOrNull()
            parsed != null && parsed.host != Uri.parse(HTML_PREVIEW_ORIGIN).host &&
                (parsed.scheme == "http" || parsed.scheme == "https")
        }
        external?.let { page ->
            val allowed = inAppBrowserUrl(page)
            if (allowed != null) chatLinkOpener?.invoke(allowed)
            else runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
        }
    }
    return true
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun OpenUiHtmlSandbox(
    treeId: String,
    nodeId: String,
    source: String,
    baseUrl: String,
    authBaseUrl: String = baseUrl,
    dataPatch: JsonElement?,
    initialState: JsonElement?,
    allowExternalImages: Boolean,
    canSendAction: Boolean,
    active: Boolean,
    headers: Map<String, String>,
    readWidgetState: (String) -> String?,
    writeWidgetState: (String, String) -> Unit,
    onStructuredAction: (OpenUiAction) -> Boolean,
    onNotice: (String) -> Unit,
) {
    val colors = CloverTheme.colors
    if (source.isBlank()) {
        Text("无可渲染内容", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        return
    }
    var showFull by remember(treeId, nodeId, source) { mutableStateOf(false) }
    var crashed by remember(treeId, nodeId, source) { mutableStateOf(false) }
    var contentHeight by remember(treeId, nodeId, source) { mutableIntStateOf(0) }
    val render = inlineHtmlShouldRender(source) && !crashed
    val viewport = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    val height = if (!render) 56.dp else inlineHtmlCardHeight(contentHeight, viewport).dp
    val scrolls = render && inlineHtmlCardScrolls(contentHeight, viewport)
    val themeTokens = rememberHtmlThemeTokens()
    val document = remember(source, baseUrl, themeTokens, allowExternalImages) {
        htmlPreviewDocument(
            source = source,
            resourceBaseUrl = baseUrl,
            inline = true,
            themeTokens = themeTokens,
            allowExternalImages = allowExternalImages,
            enableOpenUiBridge = true,
        )
    }
    val patchJson = remember(dataPatch) { dataPatch?.toString() }
    val initialStateJson = remember(initialState) { initialState?.toString() }
    val loader = remember(headers, authBaseUrl, source) { HtmlResourceLoader(headers, authBaseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }

    val currentBase by rememberUpdatedState(baseUrl)
    val currentLoader by rememberUpdatedState(loader)
    val currentAllowExternalImages by rememberUpdatedState(allowExternalImages)
    val currentPatchJson by rememberUpdatedState(patchJson)
    val currentInitialStateJson by rememberUpdatedState(initialStateJson)
    val currentCanSendAction by rememberUpdatedState(canSendAction)
    val currentReadState by rememberUpdatedState(readWidgetState)
    val currentWriteState by rememberUpdatedState(writeWidgetState)
    val currentOnAction by rememberUpdatedState(onStructuredAction)
    val currentOnNotice by rememberUpdatedState(onNotice)
    val currentOnHeight by rememberUpdatedState<(Int) -> Unit> { measured -> contentHeight = measured }
    val currentOnCrash by rememberUpdatedState { crashed = true }

    val heightBridge = remember(treeId, nodeId, source) {
        HtmlHeightBridge { measured -> currentOnHeight(measured) }
    }
    val openUiBridge = remember(treeId, nodeId, source) {
        LuckyOpenUiBridge(
            treeId = treeId,
            nodeId = nodeId,
            readState = { currentReadState(nodeId)?.takeIf { it.isNotBlank() } ?: currentInitialStateJson },
            writeState = { raw -> currentWriteState(nodeId, raw) },
            canSendAction = { currentCanSendAction },
            onAction = { action ->
                val sent = currentOnAction(action)
                if (!sent) currentOnNotice("无法发给模型")
                sent
            },
        )
    }

    if (!render) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(
                if (crashed) HTML_RENDER_CRASH_MESSAGE else "这段内容较大，点击全屏查看。",
                style = MaterialTheme.typography.bodySmall,
                color = if (crashed) colors.danger else colors.textSecondary,
            )
            if (!crashed) {
                TextButton(onClick = { showFull = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("全屏查看", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    } else if (!active) {
        Spacer(Modifier.fillMaxWidth().height(height))
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (scrolls) Modifier.height(contentHeight.dp) else Modifier.fillMaxHeight()),
                factory = { context ->
                    WebView(context).apply {
                        configureSandboxWebView(this, zoomable = false)
                        addJavascriptInterface(heightBridge, "LuckyHtmlBridge")
                        addJavascriptInterface(openUiBridge, "LuckyOpenUiBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                interceptSandboxResource(request, currentBase, currentLoader, currentAllowExternalImages)

                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                handleSandboxUrlOverride(view, request, currentBase)

                            override fun onPageFinished(view: WebView, url: String) {
                                val tag = view.tag as? SandboxWebTag
                                val pendingPatch = currentPatchJson
                                if (tag != null) {
                                    tag.pageLoaded = true
                                    if (pendingPatch != null && tag.lastDispatchedPatch != pendingPatch) {
                                        tag.lastDispatchedPatch = pendingPatch
                                        view.evaluateJavascript(
                                            "window.__luckyOpenUiDispatchPatch&&window.__luckyOpenUiDispatchPatch(JSON.parse(${JsonPrimitive(pendingPatch)}))",
                                            null,
                                        )
                                    }
                                }
                                view.evaluateJavascript("LuckyHtmlBridge.report(String($INLINE_HTML_HEIGHT_JS))", null)
                            }

                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
                                view.stopLoading()
                                currentOnCrash()
                                return true
                            }
                        }
                    }
                },
                update = { view ->
                    view.onResume()
                    view.visibility = android.view.View.VISIBLE
                    val tag = (view.tag as? SandboxWebTag) ?: SandboxWebTag().also { view.tag = it }
                    val pendingPatch = currentPatchJson
                    if (tag.document != document) {
                        tag.document = document
                        tag.pageLoaded = false
                        tag.lastDispatchedPatch = null
                        view.loadDataWithBaseURL(HTML_PREVIEW_ORIGIN, document, "text/html", null, null)
                    } else if (tag.pageLoaded && pendingPatch != null && tag.lastDispatchedPatch != pendingPatch) {
                        tag.lastDispatchedPatch = pendingPatch
                        view.evaluateJavascript(
                            "window.__luckyOpenUiDispatchPatch&&window.__luckyOpenUiDispatchPatch(JSON.parse(${JsonPrimitive(pendingPatch)}))",
                            null,
                        )
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.onPause()
                    view.destroy()
                },
            )
        }
    }

    if (showFull) {
        HtmlPreviewDialog(
            source = source,
            baseUrl = baseUrl,
            headers = headers,
            onDismiss = { showFull = false },
            onRenderCrashed = { crashed = true },
        )
    }
}

/**
 * Card height for measured HTML. Same idea as [svgCardHeight]: the card is at
 * most 72% of the viewport, and a taller page scrolls inside the card.
 * There is no 480dp hard crop.
 */
internal fun inlineHtmlCardHeight(measuredPx: Int, viewportDp: Float): Float {
    val natural = measuredPx.toFloat().coerceAtLeast(0f)
    val cap = viewportDp.coerceAtLeast(160f) * 0.72f
    if (natural <= 0f) return 48f
    return natural.coerceIn(24f, cap)
}

internal fun inlineHtmlCardScrolls(measuredPx: Int, viewportDp: Float): Boolean {
    if (measuredPx <= 0) return false
    return measuredPx.toFloat() > inlineHtmlCardHeight(measuredPx, viewportDp) + 1f
}

/** Heavy pages stay as source until the user asks. A light page can render inline. */
internal const val INLINE_HTML_ACTIVE_LIMIT = 48_000

internal fun inlineHtmlShouldRender(source: String): Boolean = source.length <= INLINE_HTML_ACTIVE_LIMIT

internal const val HTML_RENDER_CRASH_MESSAGE = "这段 HTML 把预览进程打崩了，已改显示源码。聊天其他内容不受影响。"

/**
 * Fenced HTML sits in the message flow. Page controls stay tappable; the corner
 * button opens the existing full-screen preview. Attachments keep [HtmlPreviewDialog].
 * A heavy page, or one whose renderer crashes, falls back to source instead of
 * taking the process down. Full screen pauses the inline renderer so the same
 * page is not running twice.
 */
@Composable
internal fun InlineHtmlPreview(source: String, baseUrl: String, headers: Map<String, String>) {
    var show by remember(source) { mutableStateOf(false) }
    var crashed by remember(source) { mutableStateOf(false) }
    var contentHeight by remember(source) { mutableIntStateOf(0) }
    val render = inlineHtmlShouldRender(source) && !crashed
    val viewport = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    // JS offsetHeight is a CSS pixel. With width=device-width that matches 1 dp, so do not divide by density again.
    val height = if (!render) {
        96.dp
    } else {
        inlineHtmlCardHeight(contentHeight, viewport).dp
    }
    val scrolls = render && inlineHtmlCardScrolls(contentHeight, viewport)
    val loader = remember(headers, baseUrl, source) { HtmlResourceLoader(headers, baseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val paperColor = CloverLightColors.surface
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(height)
            .clip(shape)
            .background(if (render && !show) paperColor else colors.surfaceAlt)
            .border(1.dp, colors.border, shape)
            .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
    ) {
        if (render && !show) {
            HtmlPageView(
                source = source,
                baseUrl = baseUrl,
                loader = loader,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (scrolls) Modifier.height(contentHeight.dp) else Modifier.fillMaxHeight()),
                visible = true,
                zoomable = false,
                onContentHeight = { contentHeight = it },
                onRenderCrashed = { crashed = true },
            )
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    if (crashed) HTML_RENDER_CRASH_MESSAGE else "这段 HTML 较大，点右上角再预览。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (crashed) colors.danger else colors.textSecondary,
                    maxLines = 2,
                )
            }
        }
        IconButton(
            onClick = { show = true },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background((if (render && !show) paperColor else colors.surfaceAlt).copy(alpha = 0.85f)),
        ) {
            Icon(
                Icons.Outlined.OpenInFull,
                contentDescription = "全屏查看 HTML",
                tint = if (render && !show) CloverLightColors.text else colors.text,
            )
        }
    }
    if (show) {
        HtmlPreviewDialog(
            source = source,
            baseUrl = baseUrl,
            headers = headers,
            onDismiss = { show = false },
            onRenderCrashed = { crashed = true },
        )
    }
}

@Composable
internal fun HtmlPreviewCard(source: String, baseUrl: String, headers: Map<String, String>) {
    InlineHtmlPreview(source = source, baseUrl = baseUrl, headers = headers)
}

/** One full-page viewer used by both fenced HTML and file attachments. */
@Composable
internal fun HtmlPreviewDialog(
    source: String? = null,
    uri: String? = null,
    title: String = "HTML 预览",
    baseUrl: String = "",
    headers: Map<String, String> = emptyMap(),
    onDownload: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onRenderCrashed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    val loader = remember(headers, baseUrl, source, uri, attempt) { HtmlResourceLoader(headers, baseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    var content by remember(source, uri) { mutableStateOf(source) }
    var resourceBase by remember(source, uri, baseUrl) { mutableStateOf(if (source != null) "" else resolveHtmlUrl(uri.orEmpty(), baseUrl) ?: "") }
    var error by remember(source, uri) { mutableStateOf<String?>(null) }
    var showSource by remember { mutableStateOf(false) }
    var renderFailed by remember(source, uri) { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { target ->
        if (target != null) scope.launch {
            saved = runCatching { withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(target)?.bufferedWriter()?.use { it.write(content.orEmpty()) }
                    ?: throw IOException("无法写入文件")
            }; "已保存 HTML" }.getOrElse { "保存失败：${it.message}" }
        }
    }
    LaunchedEffect(source, uri, loader, attempt) {
        if (source != null) return@LaunchedEffect
        error = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val parsed = Uri.parse(uri ?: throw IOException("附件没有可预览的地址"))
                if (parsed.scheme == "content") {
                    val bytes = context.contentResolver.openInputStream(parsed)?.use { it.readHtmlLimited(HTML_DOCUMENT_LIMIT) }
                        ?: throw IOException("无法读取附件")
                    String(bytes, Charsets.UTF_8) to ""
                } else {
                    val response = loader.fetch(uri.orEmpty())
                    String(response.bytes, charset(response.charset)) to response.url
                }
            }
            content = loaded.first
            resourceBase = loaded.second
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "无法加载 HTML" }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭 HTML 预览") }
                    Text(title, modifier = Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1)
                    IconButton(enabled = content != null || onDownload != null, onClick = {
                        if (onDownload != null) onDownload() else save.launch("LuckyAgent.html")
                    }) { Icon(Icons.Outlined.Download, "下载 HTML") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showSource, onClick = { showSource = false }, label = { Text("预览") })
                    FilterChip(selected = showSource, onClick = { showSource = true }, label = { Text("源码") })
                }
                saved?.let { Text(it, Modifier.padding(12.dp)) }
                when {
                    error != null -> Column(Modifier.padding(16.dp)) {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { attempt++ }) { Text("重试") }
                    }
                    content == null -> CircularProgressIndicator(Modifier.padding(24.dp))
                    else -> Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (renderFailed != null && !showSource) {
                            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                                Text(renderFailed.orEmpty(), color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(8.dp))
                                HtmlSourceText(content.orEmpty(), source != null)
                            }
                        } else if (!showSource) {
                            Box(Modifier.fillMaxSize().background(CloverLightColors.surface)) {
                                HtmlPageView(
                                    content.orEmpty(),
                                    resourceBase,
                                    loader,
                                    Modifier.fillMaxSize(),
                                    visible = true,
                                    onRenderCrashed = {
                                        renderFailed = HTML_RENDER_CRASH_MESSAGE
                                        onRenderCrashed()
                                    },
                                )
                            }
                        }
                        if (showSource) Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                                HtmlSourceText(content.orEmpty(), source != null)
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlPageView(
    source: String,
    baseUrl: String,
    loader: HtmlResourceLoader,
    modifier: Modifier,
    visible: Boolean,
    zoomable: Boolean = true,
    onContentHeight: ((Int) -> Unit)? = null,
    onRenderCrashed: () -> Unit = {},
) {
    val document = remember(source, baseUrl, zoomable) { htmlPreviewDocument(source, baseUrl, inline = !zoomable) }
    val currentBase by rememberUpdatedState(baseUrl)
    val currentLoader by rememberUpdatedState(loader)
    val reportHeight by rememberUpdatedState(onContentHeight)
    val reportCrash by rememberUpdatedState(onRenderCrashed)
    val measureHeight = onContentHeight != null
    val bridge = remember {
        HtmlHeightBridge { height -> reportHeight?.invoke(height) }
    }
    fun WebView.reportContentHeight() {
        if (!measureHeight) return
        evaluateJavascript(
            "LuckyHtmlBridge.report(String($INLINE_HTML_HEIGHT_JS))",
            null,
        )
    }
    AndroidView(modifier = modifier, factory = { context -> WebView(context).apply {
        configureSandboxWebView(this, zoomable = zoomable)
        if (measureHeight) addJavascriptInterface(bridge, "LuckyHtmlBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                interceptSandboxResource(request, currentBase, currentLoader, allowExternalImages = false)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleSandboxUrlOverride(view, request, currentBase)

            override fun onPageFinished(view: WebView, url: String) {
                // Once, after layout. A 250ms full-tree rescan on every cell kept
                // historical previews busy after they had already settled.
                view.reportContentHeight()
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
                // The renderer is already dead. Returning false makes the app exit.
                view.stopLoading()
                reportCrash()
                return true
            }
        }
    } }, update = { view ->
        // Hidden means the fullscreen viewer owns this page. Pause the inline
        // instance so two WebViews are not running the same document.
        if (visible) {
            view.onResume()
            view.visibility = android.view.View.VISIBLE
        } else {
            view.onPause()
            view.visibility = android.view.View.INVISIBLE
        }
        val loaded = view.tag as? String
        if (loaded != document) {
            view.tag = document
            view.loadDataWithBaseURL(HTML_PREVIEW_ORIGIN, document, "text/html", null, null)
        }
    }, onRelease = { view ->
        view.stopLoading()
        view.onPause()
        view.destroy()
    })
}

internal fun blockedHtmlResource() = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))

/** Full source in the preview tab. The card no longer cuts the text at 32_000. */
internal fun htmlSourceText(content: String): String = content

@Composable
internal fun HtmlSourceText(content: String, @Suppress("UNUSED_PARAMETER") complete: Boolean) {
    CodeText(htmlSourceText(content))
}
