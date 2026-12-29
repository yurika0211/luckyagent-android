package com.luckyagent.android.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.view.MotionEvent
import android.widget.FrameLayout
import android.view.ViewConfiguration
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
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcher
import com.luckyagent.android.data.openui.parseWebWidgetAction
import com.luckyagent.android.perf.PerfProbe
import com.luckyagent.android.ui.theme.CloverLightColors
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.DEFAULT_FONT_FAMILY
import com.luckyagent.android.ui.theme.FONT_FAMILY_MONO
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import com.luckyagent.android.ui.theme.ionPalette
import com.luckyagent.android.ui.theme.normalizeFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val fontFamily: String = DEFAULT_FONT_FAMILY,
) {
    fun normalizedFontFamily(): String = normalizeFontFamily(fontFamily)

    fun fontBodyCssStack(): String = when (normalizedFontFamily()) {
        FONT_FAMILY_WENKAI -> "'CloverWenKai','Noto Serif CJK SC',system-ui,-apple-system,sans-serif"
        FONT_FAMILY_SERIF -> "'Noto Serif CJK SC',Georgia,serif"
        FONT_FAMILY_MONO -> fontMonoCssStack()
        FONT_FAMILY_SANS -> "system-ui,-apple-system,'Noto Sans CJK SC',sans-serif"
        else -> "'CloverWenKai','Noto Serif CJK SC',system-ui,-apple-system,sans-serif"
    }

    fun fontMonoCssStack(): String = "ui-monospace,'SFMono-Regular',Menlo,Consolas,monospace"

    fun toCssVariables(): String = buildString {
        val bodyFont = fontBodyCssStack()
        val monoFont = fontMonoCssStack()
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
        append("--font-body:").append(bodyFont).append(';')
        append("--font-mono:").append(monoFont).append(';')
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
        append("--lucky-font-body:").append(bodyFont).append(';')
        append("--lucky-font-mono:").append(monoFont).append(';')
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
        put("fontFamily", normalizedFontFamily())
        put("fontBody", fontBodyCssStack())
    }.toString()
}

private fun Color.toCssHex(): String = String.format(Locale.US, "#%06X", toArgb() and 0xFFFFFF)

@Composable
internal fun rememberHtmlThemeTokens(): HtmlThemeTokens {
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    val ion = ionPalette(isDark)
    val fontFamily = CloverTheme.fontFamilyId
    return remember(colors, isDark, ion, fontFamily) {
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
            fontFamily = fontFamily,
        )
    }
}

private fun openUiBridgeShimScript(themeTokens: HtmlThemeTokens?): String {
    val themeJson = themeTokens?.toJsonString() ?: "{}"
    val mutations = JsonArray(OpenUiHostRpcDispatcher.mutationOps.map { JsonPrimitive(it) })
    return """
        (function(){
          if(window.LuckyOpenUi)return;
          var theme=$themeJson;
          var listeners=[];
          var lastPatch=null;
          var hasPatch=false;
          var cachedState=undefined;
          var dragging=false;
          var lastHeight=0;
          var timer=null;
          var invokeSeq=0;
          var pending=window.__luckyOpenUiPending={};
          var mutations=$mutations;
          function safeParse(raw){
            if(!raw)return null;
            try{return JSON.parse(raw);}catch(e){return null;}
          }
          function cloneJson(v){
            if(v===undefined||v===null)return null;
            try{return JSON.parse(JSON.stringify(v));}catch(e){return null;}
          }
          function isCaptureTarget(t){
            if(!t||!t.closest)return false;
            return Boolean(t.closest('input[type="range"],input[type=range],canvas,[data-touch-capture],[data-lucky-drag]'));
          }
          function beginTouch(e){
            if(isCaptureTarget(e.target)){
              dragging=true;
              try{if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.setTouchCapture){window.LuckyOpenUiBridge.setTouchCapture(true);}}catch(err){}
            }
          }
          function endTouch(){
            if(!dragging)return;
            dragging=false;
            try{if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.setTouchCapture){window.LuckyOpenUiBridge.setTouchCapture(false);}}catch(err){}
            scheduleHeight();
          }
          document.addEventListener('pointerdown',beginTouch,{passive:true,capture:true});
          document.addEventListener('touchstart',beginTouch,{passive:true,capture:true});
          window.addEventListener('pointerup',endTouch,{passive:true,capture:true});
          window.addEventListener('pointercancel',endTouch,{passive:true,capture:true});
          window.addEventListener('touchend',endTouch,{passive:true,capture:true});
          window.addEventListener('touchcancel',endTouch,{passive:true,capture:true});
          window.__luckyOpenUiDispatchPatch=function(patch){
            lastPatch=patch;
            hasPatch=true;
            for(var i=0;i<listeners.length;i++){
              try{listeners[i](patch);}catch(e){}
            }
            scheduleHeight();
          };
          window.__luckyOpenUiFlushState=function(){
            if(cachedState!==undefined){
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.saveState){
                  window.LuckyOpenUiBridge.saveState(JSON.stringify(cachedState));
                }
              }catch(e){}
            }
            return true;
          };
          window.__luckyOpenUiResolveInvoke=function(callId,ok,resultJson,errorMsg){
            var entry=pending[callId];
            if(!entry)return false;
            delete pending[callId];
            if(entry.timer!==null)clearTimeout(entry.timer);
            if(ok){
              var val=null;
              if(resultJson!==undefined&&resultJson!==null&&resultJson!==''){
                try{val=JSON.parse(resultJson);}catch(e){val=resultJson;}
              }
              entry.resolve(val);
            }else{
              entry.reject(new Error(errorMsg||'OpenUI invoke failed'));
            }
            scheduleHeight();
            return true;
          };
          window.__luckyRetireInvokes=function(){
            Object.keys(pending).forEach(function(id){
              window.__luckyOpenUiResolveInvoke(id,false,null,'卡片已离屏，操作结果请以当前状态为准');
            });
          };
          window.LuckyOpenUi={
            getTheme:function(){return theme?JSON.parse(JSON.stringify(theme)):{};},
            canSendAction:function(){
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.canSendAction){
                  return Boolean(window.LuckyOpenUiBridge.canSendAction());
                }
              }catch(e){}
              return false;
            },
            saveState:function(state){
              var cloned=cloneJson(state);
              var json=JSON.stringify(cloned);
              if(typeof json!=='string')return false;
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.saveState){
                  var ok=Boolean(window.LuckyOpenUiBridge.saveState(json));
                  if(ok)cachedState=cloned;
                  return ok;
                }
              }catch(e){}
              return false;
            },
            restoreState:function(){
              if(cachedState!==undefined)return cloneJson(cachedState);
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.restoreState){
                  var parsed=safeParse(window.LuckyOpenUiBridge.restoreState());
                  cachedState=parsed;
                  return cloneJson(parsed);
                }
              }catch(e){}
              return null;
            },
            sendAction:function(action){
              try{
                if(window.LuckyOpenUiBridge&&window.LuckyOpenUiBridge.sendAction){
                  // Forward invalid/empty JSON to native validation for a visible error.
                  // A string is still parsed as JSON there, never interpreted as an instruction.
                  var json;
                  try{json=typeof action==='string'?action:JSON.stringify(action);}catch(e){json='';}
                  return Boolean(window.LuckyOpenUiBridge.sendAction(typeof json==='string'?json:''));
                }
              }catch(e){}
              return false;
            },
            invoke:function(op,params){
              return new Promise(function(resolve,reject){
                if(!window.LuckyOpenUiBridge||!window.LuckyOpenUiBridge.invoke){
                  reject(new Error('OpenUI host bridge unavailable'));
                  return;
                }
                var paramsJson;
                try{
                  paramsJson=JSON.stringify(params==null?{}:params);
                }catch(e){
                  reject(e instanceof Error?e:new Error('Invalid invoke params'));
                  return;
                }
                if(typeof paramsJson!=='string'){
                  reject(new Error('Invalid invoke params'));
                  return;
                }
                var callId='c_'+(++invokeSeq)+'_'+Date.now();
                // A write can wait for a native decision and then an HTTP response.
                // Only the host can settle it. Discarding a late reply invites duplicate writes.
                var operation=String(op||'').trim();
                var timerId=mutations.indexOf(operation)!==-1 ? null : setTimeout(function(){
                  var entry=pending[callId];
                  if(!entry)return;
                  delete pending[callId];
                  entry.reject(new Error('OpenUI invoke timeout: '+String(op||'')));
                },30000);
                pending[callId]={resolve:resolve,reject:reject,timer:timerId};
                try{
                  window.LuckyOpenUiBridge.invoke(callId,operation,paramsJson);
                }catch(e){
                  if(pending[callId]){
                    delete pending[callId];
                    clearTimeout(timerId);
                  }
                  reject(e instanceof Error?e:new Error('OpenUI invoke failed'));
                }
              });
            },
            onDataPatch:function(fn){
              if(typeof fn!=='function')return;
              listeners.push(fn);
              if(hasPatch){try{fn(lastPatch);}catch(e){}}
            }
          };
          // Some already generated cards call this legacy bare identifier from onclick.
          // Use exactly the namespaced path: no extra operation, permission or retry.
          // Widget-defined handlers can still override it.
          if(typeof window.sendAction==='undefined'){
            window.sendAction=function(action){return window.LuckyOpenUi.sendAction(action);};
          }
          function measureHeight(){
            var b=document.body;if(!b)return 0;
            var vh=window.innerHeight||0;
            var nodes=b.children;
            var overrides=[];
            for(var i=0;i<nodes.length;i++){
              var n=nodes[i];
              if(!n||!n.style)continue;
              var sh=n.style.height||'';
              var cs='';
              try{cs=window.getComputedStyle?window.getComputedStyle(n).height:'';}catch(e){}
              if(/100\s*[ds]?vh/i.test(sh)||(vh>0&&n.offsetHeight>=vh-1&&n.children&&n.children.length>0&&cs===vh+'px')){
                overrides.push([n,sh,n.style.getPropertyPriority('height')]);
                n.style.setProperty('height','auto','important');
              }
            }
            var bottom=0;
            for(var j=0;j<nodes.length;j++){
              var c=nodes[j];
              if(c.offsetHeight<=0)continue;
              bottom=Math.max(bottom,c.offsetTop+c.offsetHeight);
            }
            if(bottom<=0)bottom=b.offsetHeight;
            var pad=0;
            try{pad=parseFloat(window.getComputedStyle?window.getComputedStyle(b).paddingBottom:'0')||0;}catch(e){}
            var h=Math.ceil(Math.max(bottom>0?bottom+pad:0,b.offsetHeight));
            for(var k=0;k<overrides.length;k++){
              var o=overrides[k];
              if(o[1])o[0].style.setProperty('height',o[1],o[2]);
              else o[0].style.removeProperty('height');
            }
            return h;
          }
          function reportHeight(){
            timer=null;
            if(dragging)return;
            var h=measureHeight();
            if(h>0&&Math.abs(h-lastHeight)>=2&&window.LuckyHtmlBridge&&window.LuckyHtmlBridge.report){
              lastHeight=h;
              window.LuckyHtmlBridge.report(String(h));
            }
          }
          function scheduleHeight(){
            if(dragging)return;
            if(timer!==null)clearTimeout(timer);
            timer=setTimeout(reportHeight,140);
          }
          function attachObservers(){
            if(!document.body)return;
            if(typeof ResizeObserver!=='undefined'){
              try{new ResizeObserver(scheduleHeight).observe(document.body);}catch(e){}
            }
            if(typeof MutationObserver!=='undefined'){
              try{new MutationObserver(scheduleHeight).observe(document.body,{childList:true,subtree:true});}catch(e){}
            }
            try{
              if(document.fonts&&document.fonts.ready){document.fonts.ready.then(scheduleHeight);}
            }catch(e){}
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
    val doc = PerfProbe.shared.measure("html.parse", inputUnits = source.length) { Jsoup.parse(source) }
    themeTokens?.let {
        doc.selectFirst("html")?.attr("data-theme", if (it.isDark) "dark" else "light")
    }
    // The document has an isolated origin; the base only resolves CSS/images and page anchors.
    doc.select("base").remove()
    resolveHtmlUrl(resourceBaseUrl, resourceBaseUrl)?.let { doc.head().prependElement("base").attr("href", htmlResourceBase(it)) }
    if (enableOpenUiBridge) {
        doc.select("meta[name=viewport]").remove()
        doc.head().prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1")
    } else if (doc.selectFirst("meta[name=viewport]") == null) {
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
        val shim = doc.createElement("script").apply {
            val pageState = if (inline) OPEN_UI_PAGE_STATE + "\n" else ""
            appendChild(DataNode(pageState + openUiBridgeShimScript(themeTokens) + "\n" + OPEN_UI_DIFF_SCRIPT))
        }
        if (anchor != null) anchor.after(shim) else doc.head().prependChild(shim)
    }
    val inlineFit = if (inline) {
        // A page written for a full viewport (100vh + flex centering) would otherwise
        // become one screen tall and hide its controls under the message card.
        val overflowRule = if (enableOpenUiBridge) ";overflow-y:hidden!important" else ""
        "html,body{min-height:0!important;height:auto!important$overflowRule}" +
            "body{display:block!important;padding-bottom:8px;box-sizing:border-box}" +
            "body *{min-height:0!important}"
    } else ""
    val fontFaceCss = if (themeTokens != null && themeTokens.normalizedFontFamily() == FONT_FAMILY_WENKAI) {
        "@font-face{font-family:'CloverWenKai';src:url('$HTML_FONT_REGULAR_URL') format('truetype');font-weight:100 499;font-style:normal;font-display:swap}" +
            "@font-face{font-family:'CloverWenKai';src:url('$HTML_FONT_MEDIUM_URL') format('truetype');font-weight:500 900;font-style:normal;font-display:swap}"
    } else ""
    val themeCss = themeTokens?.toCssVariables().orEmpty()
    val bodyTextCss = if (themeTokens != null) {
        "body{color:var(--lucky-text);font-family:var(--lucky-font-body)}"
    } else ""
    val editorialBaseCss =
        ":where(body){font-size:14px;line-height:1.6;-webkit-font-smoothing:antialiased;text-rendering:optimizeLegibility;font-variant-numeric:tabular-nums}" +
            ":where(*,::before,::after){box-sizing:border-box}" +
            ":where(button,input,select,textarea){font:inherit;color:inherit}"
    val monoBaseCss = if (themeTokens != null) {
        ":where(code,pre,kbd,samp){font-family:var(--lucky-font-mono)}"
    } else {
        ":where(code,pre,kbd,samp){font-family:var(--lucky-font-mono,ui-monospace,monospace)}"
    }
    val baseStyle = doc.head().appendElement("style").appendText(
        "${fontFaceCss}${themeCss}html,body{margin:0;background:transparent}html{overflow-wrap:anywhere}$bodyTextCss" +
            "img,video{max-width:100%;height:auto}pre{overflow:auto}$inlineFit$editorialBaseCss$monoBaseCss",
    )
    if (enableOpenUiBridge) baseStyle.appendChild(DataNode(OPEN_UI_DIFF_CSS))
    return doc.outerHtml()
}

/**
 * One-shot content height. Reads the body's direct children only.
 * A full-DOM walk on a timer made every inline cell stutter.
 */
internal const val INLINE_HTML_HEIGHT_JS =
    "(function(){var b=document.body;if(!b)return 0;" +
        "var vh=window.innerHeight||0;var nodes=b.children;var ov=[];" +
        "for(var i=0;i<nodes.length;i++){var n=nodes[i];if(!n||!n.style)continue;" +
        "var sh=n.style.height||'';var cs='';" +
        "try{cs=window.getComputedStyle?window.getComputedStyle(n).height:''}catch(e){}" +
        "if(/100\\s*[ds]?vh/i.test(sh)||(vh>0&&n.offsetHeight>=vh-1&&n.children&&n.children.length>0&&cs===vh+'px')){" +
        "ov.push([n,sh,n.style.getPropertyPriority('height')]);n.style.setProperty('height','auto','important')}}" +
        "var bottom=0;" +
        "for(var j=0;j<nodes.length;j++){var c=nodes[j];if(c.offsetHeight<=0)continue;" +
        "bottom=Math.max(bottom,c.offsetTop+c.offsetHeight)}" +
        "if(bottom<=0)bottom=b.offsetHeight;" +
        "var pad=0;try{pad=parseFloat(window.getComputedStyle?window.getComputedStyle(b).paddingBottom:'0')||0}catch(e){}" +
        "var h=Math.ceil(Math.max(bottom>0?bottom+pad:0,b.offsetHeight));" +
        "for(var k=0;k<ov.length;k++){var o=ov[k];if(o[1])o[0].style.setProperty('height',o[1],o[2]);else o[0].style.removeProperty('height')}" +
        "return h})()"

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

internal fun buildResolveInvokeJs(callId: String, result: Result<String>): String {
    val quotedId = JsonPrimitive(callId).toString()
    return if (result.isSuccess) {
        val rawJson = result.getOrNull() ?: "null"
        val quotedPayload = JsonPrimitive(rawJson).toString()
        "window.__luckyOpenUiResolveInvoke&&window.__luckyOpenUiResolveInvoke($quotedId,true,$quotedPayload,null)"
    } else {
        val msg = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "调用失败"
        val quotedErr = JsonPrimitive(msg).toString()
        "window.__luckyOpenUiResolveInvoke&&window.__luckyOpenUiResolveInvoke($quotedId,false,null,$quotedErr)"
    }
}

internal class LuckyOpenUiBridge(
    private val treeId: String,
    private val nodeId: String,
    private val readState: () -> String?,
    private val writeState: (String) -> Boolean,
    private val canSendActionCheck: () -> Boolean,
    private val blockReason: () -> String? = { null },
    private val onAction: (OpenUiAction) -> Boolean,
    private val onNotice: (String) -> Unit = {},
    private val touchCaptured: AtomicBoolean? = null,
    private val isMainThread: () -> Boolean = { Looper.myLooper() == Looper.getMainLooper() },
    private val postToMain: (Runnable) -> Boolean = { task -> Handler(Looper.getMainLooper()).post(task) },
    private val onInvoke: ((op: String, paramsJson: String, reply: (Result<String>) -> Unit) -> Unit)? = null,
    private val resolveInvoke: (callId: String, result: Result<String>) -> Unit = { _, _ -> },
    private val onInFlightCountChanged: (Int) -> Unit = {},
    private val actionTimeoutMs: Long = 1_500,
) {
    private val dispatching = AtomicBoolean(false)
    private val inFlightInvokes = AtomicInteger(0)
    private val retired = AtomicBoolean(false)

    fun invalidateDocument() {
        retired.set(true)
    }

    private companion object {
        const val MAX_INVOKE_PARAMS_BYTES = 32_768
        const val MAX_IN_FLIGHT_INVOKES = 16
    }

    private fun deliverInvokeResult(callId: String, result: Result<String>) {
        val deliver = Runnable {
            if (!retired.get()) resolveInvoke(callId, result)
        }
        if (isMainThread()) deliver.run() else postToMain(deliver)
    }

    private fun notifyInFlightCount() {
        if (retired.get()) return
        val notify = Runnable {
            if (!retired.get()) onInFlightCountChanged(inFlightInvokes.get().coerceAtLeast(0))
        }
        if (isMainThread()) notify.run() else postToMain(notify)
    }

    @JavascriptInterface
    fun invoke(callId: String?, op: String?, paramsJson: String?) {
        if (retired.get()) return
        val cid = callId?.trim().orEmpty()
        if (cid.isEmpty()) {
            deliverInvokeResult("", Result.failure(IllegalArgumentException("callId 不能为空")))
            return
        }
        val operation = op?.trim().orEmpty()
        if (operation.isEmpty()) {
            deliverInvokeResult(cid, Result.failure(IllegalArgumentException("operation 不能为空")))
            return
        }
        val rawParams = paramsJson ?: "{}"
        if (rawParams.toByteArray(Charsets.UTF_8).size > MAX_INVOKE_PARAMS_BYTES) {
            deliverInvokeResult(cid, Result.failure(IllegalArgumentException("invoke 参数超过 32 KB 限制")))
            return
        }
        val handler = onInvoke
        if (handler == null) {
            deliverInvokeResult(cid, Result.failure(IllegalStateException("当前组件未启用宿主机调用")))
            return
        }
        while (true) {
            val current = inFlightInvokes.get()
            if (current >= MAX_IN_FLIGHT_INVOKES) {
                deliverInvokeResult(cid, Result.failure(IllegalStateException("并发调用过多，请稍后再试")))
                return
            }
            if (inFlightInvokes.compareAndSet(current, current + 1)) break
        }
        notifyInFlightCount()
        val settled = AtomicBoolean(false)
        val reply: (Result<String>) -> Unit = { result ->
            if (settled.compareAndSet(false, true)) {
                inFlightInvokes.updateAndGet { (it - 1).coerceAtLeast(0) }
                try {
                    deliverInvokeResult(cid, result)
                } finally {
                    notifyInFlightCount()
                }
            }
        }
        val dispatch = Runnable {
            try {
                if (retired.get()) {
                    reply(Result.failure(IllegalStateException("卡片已关闭")))
                    return@Runnable
                }
                if (OpenUiHostRpcDispatcher.isMutationOperation(operation) && !canSendActionCheck()) {
                    reply(Result.failure(IllegalStateException(blockReason() ?: "当前卡片不可操作")))
                    return@Runnable
                }
                handler(operation, rawParams, reply)
            } catch (t: Throwable) {
                reply(Result.failure(t))
            }
        }
        if (isMainThread()) {
            dispatch.run()
        } else if (!postToMain(dispatch)) {
            reply(Result.failure(IllegalStateException("无法调度宿主机调用")))
        }
    }

    @JavascriptInterface
    fun canSendAction(): Boolean = !retired.get() && canSendActionCheck()

    @JavascriptInterface
    fun setTouchCapture(captured: Boolean) {
        if (!retired.get()) touchCaptured?.set(captured)
    }

    @JavascriptInterface
    fun restoreState(): String = if (retired.get()) "" else readState().orEmpty()

    @JavascriptInterface
    fun saveState(raw: String?): Boolean {
        if (retired.get()) return false
        val text = raw?.trim() ?: return false
        if (text.toByteArray(Charsets.UTF_8).size > 64 * 1024) return false
        return writeState(text)
    }

    private fun rejectAction(reason: String): Boolean {
        val notify = Runnable { if (!retired.get()) onNotice(reason) }
        if (!retired.get()) {
            if (isMainThread()) notify.run() else postToMain(notify)
        }
        return false
    }

    @JavascriptInterface
    fun sendAction(raw: String?): Boolean {
        if (!canSendAction()) {
            return rejectAction(blockReason()?.takeIf { it.isNotBlank() } ?: "当前不可提交")
        }
        val action = parseWebWidgetAction(raw.orEmpty(), treeId, nodeId)
            ?: return rejectAction("卡片操作格式无效，无法发送")
        if (!dispatching.compareAndSet(false, true)) return false
        if (isMainThread()) {
            return try {
                onAction(action)
            } finally {
                dispatching.set(false)
            }
        }
        val latch = CountDownLatch(1)
        val result = AtomicBoolean(false)
        // Exactly one side owns dispatching: a cancelled post or the main-thread handler.
        val pending = AtomicBoolean(true)
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(actionTimeoutMs)
        val posted = postToMain dispatch@{
            if (!pending.get()) return@dispatch
            val allowed = canSendAction() && System.nanoTime() < deadline
            if (!pending.compareAndSet(true, false)) return@dispatch
            try {
                result.set(allowed && onAction(action))
            } finally {
                dispatching.set(false)
                latch.countDown()
            }
        }
        val completed = posted && try {
            latch.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (completed) return result.get()
        if (pending.compareAndSet(true, false)) {
            dispatching.set(false)
            return false
        }
        // A handler already executing cannot be recalled. Report acceptance
        // instead of inviting a second submission while its result is pending.
        return latch.count != 0L || result.get()
    }
}

internal data class OpenUiSandboxDialogConfig(
    val treeId: String,
    val nodeId: String,
    val authBaseUrl: String,
    val themeTokens: HtmlThemeTokens,
    val allowExternalImages: Boolean,
    val dataPatch: JsonElement?,
    val initialState: JsonElement?,
    val canSendAction: Boolean,
    val actionBlockReason: String?,
    val readWidgetState: (String) -> String?,
    val writeWidgetState: (String, String) -> Boolean,
    val onStructuredAction: (OpenUiAction) -> Boolean,
    val onInvoke: ((op: String, paramsJson: String, reply: (Result<String>) -> Unit) -> Unit)? = null,
)

private data class InlinePolicy(
    val baseUrl: String,
    val authBaseUrl: String,
    val headers: Map<String, String>,
    val allowExternalImages: Boolean,
    val theme: HtmlThemeTokens,
)

private data class SandboxWebTag(
    val policy: InlinePolicy? = null,
    val route: InlinePageBridge = InlinePageBridge(),
    val awaitingInput: AtomicBoolean = AtomicBoolean(false),
    var document: String = "",
    var pageLoaded: Boolean = false,
    var lastDispatchedPatch: String? = null,
    var bridge: LuckyOpenUiBridge? = null,
) {
    // Android attaches a new JS interface on the next navigation. Retire the previous
    // object first so the unloading document cannot dispatch as its replacement.
    fun bind(view: WebView, next: LuckyOpenUiBridge) {
        bridge?.invalidateDocument()
        bridge = next
        view.addJavascriptInterface(next, "LuckyOpenUiBridge")
    }
}

/** Locks a diagonal drag to its first axis outside Android's touch slop. */
internal class InlineSandboxDrag(private val touchSlop: Float) {
    private var downX = 0f
    private var downY = 0f
    private var horizontal: Boolean? = null

    fun start(x: Float, y: Float) {
        downX = x
        downY = y
        horizontal = null
    }

    fun isTap(x: Float, y: Float): Boolean =
        horizontal == null && maxOf(abs(x - downX), abs(y - downY)) <= touchSlop

    fun isHorizontal(x: Float, y: Float): Boolean {
        if (horizontal == null) {
            val dx = abs(x - downX)
            val dy = abs(y - downY)
            if (maxOf(dx, dy) > touchSlop) horizontal = dx > dy
        }
        return horizontal == true
    }
}

private fun configureSandboxWebView(
    view: WebView,
    zoomable: Boolean,
    touchCaptured: AtomicBoolean? = null,
    allowVerticalScroll: Boolean = true,
) {
    view.setBackgroundColor(0)
    view.settings.javaScriptEnabled = true
    view.settings.allowFileAccess = false
    view.settings.allowContentAccess = false
    view.settings.domStorageEnabled = false
    view.isNestedScrollingEnabled = false
    if (!allowVerticalScroll) {
        view.isVerticalScrollBarEnabled = false
        view.overScrollMode = android.view.View.OVER_SCROLL_NEVER
    }
    if (touchCaptured != null) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (allowVerticalScroll) {
                    // The fullscreen preview owns both axes, including nested DOM scrollers.
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    touchCaptured.set(false)
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
    } else if (!zoomable) {
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var pastSlop = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    pastSlop = false
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (!pastSlop) {
                        if (dx * dx + dy * dy >= touchSlop * touchSlop) {
                            pastSlop = true
                        } else {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            return@setOnTouchListener false
                        }
                    }
                    val canScroll = if (abs(dx) > abs(dy)) {
                        v.canScrollHorizontally(if (dx > 0f) -1 else 1)
                    } else {
                        v.canScrollVertically(if (dy > 0f) -1 else 1)
                    }
                    v.parent?.requestDisallowInterceptTouchEvent(canScroll)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pastSlop = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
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
    bundledFontProvider: ((Int) -> InputStream?)? = null,
): WebResourceResponse? {
    val url = request.url?.toString().orEmpty()
    if (request.method != "GET") return blockedHtmlResource()
    val scheme = request.url?.scheme?.lowercase()
    // data/blob/about stay inside the WebView engine; never proxy them through OkHttp.
    if (scheme == "data" || scheme == "blob" || scheme == "about") return null
    val fontResId = parseBundledFontResourceId(url)
    if (fontResId != null) {
        val stream = runCatching { bundledFontProvider?.invoke(fontResId) }.getOrNull()
        return if (stream != null) {
            WebResourceResponse(
                "font/ttf",
                null,
                200,
                "OK",
                mapOf("Cache-Control" to "public, max-age=31536000, immutable"),
                stream,
            )
        } else {
            blockedHtmlResource()
        }
    }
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
        }
    }
    return true
}

private fun dispatchOpenUiPatch(view: WebView, tag: SandboxWebTag, pendingPatch: String?) {
    if (tag.pageLoaded && pendingPatch != null && tag.lastDispatchedPatch != pendingPatch) {
        tag.lastDispatchedPatch = pendingPatch
        view.evaluateJavascript(
            "window.__luckyOpenUiDispatchPatch&&window.__luckyOpenUiDispatchPatch(JSON.parse(${JsonPrimitive(pendingPatch)}))",
            null,
        )
    }
}

private suspend fun flushOpenUiWebViewState(view: WebView?) {
    if (view == null) return
    withTimeoutOrNull(200L) {
        suspendCancellableCoroutine<Unit> { cont ->
            view.evaluateJavascript("window.__luckyOpenUiFlushState&&window.__luckyOpenUiFlushState()") {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
@OptIn(ExperimentalComposeUiApi::class)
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
    streaming: Boolean = false,
    actionBlockReason: String? = null,
    headers: Map<String, String>,
    readWidgetState: (String) -> String?,
    writeWidgetState: (String, String) -> Boolean,
    onStructuredAction: (OpenUiAction) -> Boolean,
    onNotice: (String) -> Unit,
    onOpenUiInvoke: ((op: String, paramsJson: String, reply: (Result<String>) -> Unit) -> Unit)? = null,
    entry: OpenUiEntry? = null,
) {
    val colors = CloverTheme.colors
    if (source.isBlank()) {
        Text("无可渲染内容", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        return
    }
    val appContext = LocalContext.current.applicationContext
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val themeTokens = rememberHtmlThemeTokens()
    val cacheKey = remember(
        treeId,
        nodeId,
        source,
        baseUrl,
        themeTokens.normalizedFontFamily(),
        configuration.screenWidthDp,
        density.fontScale,
    ) {
        LazyUiHeightCache.openUiHtmlKey(
            treeId = treeId,
            nodeId = nodeId,
            source = source,
            baseUrl = baseUrl,
            fontFamily = themeTokens.normalizedFontFamily(),
            screenWidthDp = configuration.screenWidthDp,
            fontScale = density.fontScale,
        )
    }
    var showFull by remember(treeId, nodeId) { mutableStateOf(false) }
    var crashed by remember(treeId, nodeId) { mutableStateOf(false) }
    var heightState by remember(cacheKey) {
        mutableStateOf(SandboxHeightState.initial(LazyUiHeightCache.get(cacheKey)?.roundToInt() ?: 0))
    }
    var settleEpoch by remember(cacheKey) { mutableIntStateOf(0) }
    var inFlightInvokes by remember(cacheKey) { mutableIntStateOf(0) }
    val render = inlineHtmlShouldRender(source) && !crashed
    val viewport = configuration.screenHeightDp.toFloat()
    val height = if (!render) 56.dp else openUiInlineHtmlHeight(heightState.heightDp, viewport).dp
    val patchJson = remember(dataPatch) { dataPatch?.toString() }
    val initialStateJson = remember(initialState) { initialState?.toString() }
    val loader = remember(headers, authBaseUrl) { HtmlResourceLoader(headers, authBaseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }

    val currentBase by rememberUpdatedState(baseUrl)
    val currentLoader by rememberUpdatedState(loader)
    val currentAllowExternalImages by rememberUpdatedState(allowExternalImages)
    val currentPatchJson by rememberUpdatedState(patchJson)
    val currentInitialStateJson by rememberUpdatedState(initialStateJson)
    val currentCanSendAction by rememberUpdatedState(canSendAction)
    val currentBlockReason by rememberUpdatedState(actionBlockReason)
    val currentReadState by rememberUpdatedState(readWidgetState)
    val currentWriteState by rememberUpdatedState(writeWidgetState)
    val currentOnAction by rememberUpdatedState(onStructuredAction)
    val currentOnNotice by rememberUpdatedState(onNotice)
    val currentOnInvoke by rememberUpdatedState(onOpenUiInvoke)
    val currentOnHeight by rememberUpdatedState<(Int) -> Unit> { measured ->
        val transition = heightState.onMeasured(measured)
        heightState = transition.state
        transition.persistHeightDp?.let { LazyUiHeightCache.put(cacheKey, it.toFloat()) }
    }
    val currentOnPageFinished by rememberUpdatedState {
        heightState = heightState.onPageFinished()
    }
    val currentOnInFlightChanged by rememberUpdatedState<(Int) -> Unit> { count ->
        inFlightInvokes = count.coerceAtLeast(0)
    }
    val currentOnCrash by rememberUpdatedState { crashed = true }

    val touchCaptured = remember(treeId, nodeId) { AtomicBoolean(false) }
    var webViewRef by remember(treeId, nodeId) { mutableStateOf<WebView?>(null) }

    val inlineDrag = remember(touchCaptured, density) {
        InlineSandboxDrag(ViewConfiguration.get(appContext).scaledTouchSlop.toFloat())
    }
    val observeInlineTouch: (MotionEvent) -> Unit = remember(inlineDrag) {
        { event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchCaptured.set(false)
                    inlineDrag.start(event.rawX, event.rawY)
                }
                MotionEvent.ACTION_UP -> if (inlineDrag.isTap(event.rawX, event.rawY)) {
                    (webViewRef?.tag as? SandboxWebTag)?.awaitingInput?.set(false)
                }
                MotionEvent.ACTION_MOVE -> {
                    // Decide in Compose's Initial pass. The chat can otherwise claim the move
                    // before AndroidView dispatches it. Chromium hit-tests its nested scrollers.
                    val horizontal = inlineDrag.isHorizontal(event.rawX, event.rawY)
                    webViewRef?.parent?.requestDisallowInterceptTouchEvent(horizontal || touchCaptured.get())
                }
                else -> Unit
            }
        }
    }

    fun newDocumentBridge(view: WebView, tag: SandboxWebTag): LuckyOpenUiBridge {
        return LuckyOpenUiBridge(
            treeId = treeId,
            nodeId = nodeId,
            readState = { currentReadState(nodeId)?.takeIf { it.isNotBlank() } ?: currentInitialStateJson },
            writeState = { raw -> currentWriteState(nodeId, raw) },
            canSendActionCheck = { currentCanSendAction && !tag.awaitingInput.get() },
            blockReason = { currentBlockReason },
            onAction = { action ->
                val sent = currentOnAction(action)
                if (!sent) currentOnNotice(currentBlockReason ?: "无法发给模型")
                sent
            },
            onNotice = { msg -> currentOnNotice(msg) },
            touchCaptured = touchCaptured,
            onInvoke = { op, paramsJson, reply ->
                val handler = currentOnInvoke
                if (tag.awaitingInput.get()) {
                    reply(Result.failure(IllegalStateException("恢复页面不会自动执行操作")))
                } else if (handler == null) {
                    reply(Result.failure(IllegalStateException("当前组件未启用宿主机调用")))
                } else {
                    handler(op, paramsJson, reply)
                }
            },
            resolveInvoke = { cid, result ->
                view.evaluateJavascript(buildResolveInvokeJs(cid, result), null)
            },
            onInFlightCountChanged = { count -> currentOnInFlightChanged(count) },
        )
    }

    val shouldMountWebView = render && !streaming && active && !showFull
    // Retain a finished document across visibility changes, never across content or policy changes.
    val policy = InlinePolicy(baseUrl, authBaseUrl, headers, allowExternalImages, themeTokens)
    val prepared = remember(treeId, nodeId, source, policy, entry) {
        val previous = entry?.parked?.tag as? SandboxWebTag
        mutableStateOf(previous?.takeIf { it.policy == policy }?.document)
    }
    val document = prepared.value
    var webViewMounted by remember(prepared) { mutableStateOf(shouldMountWebView && document != null) }
    LaunchedEffect(shouldMountWebView, prepared) {
        if (shouldMountWebView) {
            if (prepared.value == null) {
                prepared.value = withContext(Dispatchers.Default) {
                    htmlPreviewDocument(
                        source = source,
                        resourceBaseUrl = baseUrl,
                        inline = true,
                        themeTokens = themeTokens,
                        allowExternalImages = allowExternalImages,
                        enableOpenUiBridge = true,
                    )
                }
            }
            webViewMounted = true
        } else if (webViewMounted) {
            if (entry == null) flushOpenUiWebViewState(webViewRef)
            webViewMounted = false
        }
    }
    LaunchedEffect(
        cacheKey,
        settleEpoch,
        webViewMounted,
        heightState.pageLoaded,
        heightState.settled,
        heightState.lockedFloorUntilSettled,
        inFlightInvokes,
    ) {
        if (webViewMounted && heightState.lockedFloorUntilSettled && heightState.pageLoaded && !heightState.settled && inFlightInvokes == 0) {
            delay(SANDBOX_SETTLE_GRACE_MS)
            if (heightState.lockedFloorUntilSettled && !heightState.settled) {
                val transition = heightState.onSettled()
                heightState = transition.state
                transition.persistHeightDp?.let { LazyUiHeightCache.put(cacheKey, it.toFloat()) }
            }
        }
    }
    LaunchedEffect(
        cacheKey,
        settleEpoch,
        webViewMounted,
        heightState.pageLoaded,
        heightState.lockedFloorUntilSettled,
    ) {
        if (webViewMounted && heightState.lockedFloorUntilSettled && heightState.pageLoaded && !heightState.settled) {
            delay(SANDBOX_SETTLE_MAX_WAIT_MS)
            if (heightState.lockedFloorUntilSettled && !heightState.settled) {
                val transition = heightState.onSettled()
                heightState = transition.state
                transition.persistHeightDp?.let { LazyUiHeightCache.put(cacheKey, it.toFloat()) }
            }
        }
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
    } else if (streaming) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceAlt)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("互动内容生成中…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
    } else if (!active && (!webViewMounted || entry != null)) {
        Spacer(Modifier.fillMaxWidth().height(height))
    } else if (webViewMounted && document != null && !showFull) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            // The AndroidView holder owns its child even after composition disposal.
            // Detach explicitly before transferring the page to the session.
            AndroidView(
                modifier = Modifier.fillMaxSize().motionEventSpy(observeInlineTouch),
                factory = { context ->
                    val cached = entry?.session?.take(entry)
                    val reuse = cached != null && (cached.tag as? SandboxWebTag)?.policy == policy
                    if (!reuse) cached?.destroy()
                    val page = if (reuse) checkNotNull(cached) else WebView(context)
                    val tag = (page.tag as? SandboxWebTag) ?: SandboxWebTag(policy).also {
                        page.tag = it
                        it.awaitingInput.set(entry != null && !entry.session.firstLoad(entry.address))
                        val route = it.route
                        page.addJavascriptInterface(HtmlHeightBridge { px -> route.height?.invoke(px) }, "LuckyHtmlBridge")
                        page.addJavascriptInterface(it.route, "LuckyOpenUiBridge")
                    }
                    tag.route.height = { px -> currentOnHeight(px) }
                    tag.route.current = newDocumentBridge(page, tag)
                    page.apply {
                        configureSandboxWebView(
                            this,
                            zoomable = false,
                            touchCaptured = touchCaptured,
                            allowVerticalScroll = false,
                        )
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                interceptSandboxResource(
                                    request = request,
                                    documentUrl = currentBase,
                                    resourceLoader = currentLoader,
                                    allowExternalImages = currentAllowExternalImages,
                                    bundledFontProvider = { resId -> appContext.resources.openRawResource(resId) },
                                )

                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                handleSandboxUrlOverride(view, request, currentBase)

                            override fun onPageFinished(view: WebView, url: String) {
                                if (!tag.pageLoaded) {
                                    tag.pageLoaded = true
                                    dispatchOpenUiPatch(view, tag, currentPatchJson)
                                    entry?.restore(view, currentPatchJson)
                                    entry?.loaded = true
                                    currentOnPageFinished()
                                }
                            }

                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
                                tag.pageLoaded = false
                                currentOnCrash()
                                return true
                            }
                        }
                        webViewRef = this
                        onResume()
                        if (reuse) {
                            evaluateJavascript("window.__luckyResume && window.__luckyResume()", null)
                            currentOnPageFinished()
                        }
                    }
                    FrameLayout(context).apply { addView(page, -1, -1) }
                },
                update = { frame ->
                    val view = frame.getChildAt(0) as WebView
                    val tag = view.tag as SandboxWebTag
                    if (tag.document != document) {
                        touchCaptured.set(false)
                        tag.document = document
                        tag.pageLoaded = false
                        tag.lastDispatchedPatch = null
                        heightState = heightState.onDocumentLoadStart()
                        inFlightInvokes = 0
                        settleEpoch += 1
                        view.loadDataWithBaseURL(HTML_PREVIEW_ORIGIN, document, "text/html", null, null)
                    } else {
                        dispatchOpenUiPatch(view, tag, currentPatchJson)
                    }
                },
                onRelease = { frame ->
                    val view = frame.getChildAt(0) as WebView
                    val tag = view.tag as SandboxWebTag
                    frame.removeView(view)
                    tag.route.detach()
                    tag.awaitingInput.set(true)
                    touchCaptured.set(false)
                    currentOnInFlightChanged(0)
                    if (webViewRef === view) webViewRef = null
                    view.onPause()
                    if (entry != null && tag.pageLoaded && !showFull && !crashed) {
                        view.setOnTouchListener(null)
                        view.webViewClient = ParkedPageClient(entry)
                        entry.capture(view, tag.lastDispatchedPatch)
                        entry.session.park(entry, view)
                    } else {
                        view.stopLoading()
                        view.destroy()
                    }
                },
            )
            HtmlFullscreenPillButton(
                onClick = {
                    scope.launch {
                        flushOpenUiWebViewState(webViewRef)
                        entry?.snapshot = null
                        showFull = true
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    } else {
        Spacer(Modifier.fillMaxWidth().height(height))
    }

    if (showFull) {
        HtmlPreviewDialog(
            source = source,
            baseUrl = baseUrl,
            headers = headers,
            sandboxConfig = OpenUiSandboxDialogConfig(
                treeId = treeId,
                nodeId = nodeId,
                authBaseUrl = authBaseUrl,
                themeTokens = themeTokens,
                allowExternalImages = allowExternalImages,
                dataPatch = dataPatch,
                initialState = initialState,
                canSendAction = canSendAction,
                actionBlockReason = actionBlockReason,
                readWidgetState = { id -> currentReadState(id) },
                writeWidgetState = { id, raw -> currentWriteState(id, raw) },
                onStructuredAction = { action -> currentOnAction(action) },
                onInvoke = currentOnInvoke,
            ),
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

internal const val OPENUI_INLINE_MAX_HEIGHT_DP = 4096f

internal fun openUiInlineHtmlHeight(
    measuredPx: Int,
    @Suppress("UNUSED_PARAMETER") viewportDp: Float,
): Float {
    if (measuredPx <= 0) return 48f
    return measuredPx.toFloat().coerceIn(24f, OPENUI_INLINE_MAX_HEIGHT_DP)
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
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val cacheKey = remember(source, baseUrl, configuration.screenWidthDp, density.fontScale) {
        LazyUiHeightCache.inlineHtmlKey(
            source = source,
            baseUrl = baseUrl,
            screenWidthDp = configuration.screenWidthDp,
            fontScale = density.fontScale,
        )
    }
    var show by remember(source) { mutableStateOf(false) }
    var crashed by remember(source) { mutableStateOf(false) }
    var contentHeight by remember(cacheKey) {
        mutableIntStateOf(LazyUiHeightCache.get(cacheKey)?.roundToInt() ?: 0)
    }
    val render = inlineHtmlShouldRender(source) && !crashed
    val viewport = configuration.screenHeightDp.toFloat()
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
            .border(1.dp, colors.border, shape),
    ) {
        if (render && !show) {
            HtmlPageView(
                source = source,
                baseUrl = baseUrl,
                loader = loader,
                modifier = Modifier.fillMaxSize(),
                visible = true,
                zoomable = false,
                onContentHeight = { measured ->
                    contentHeight = measured
                    if (measured > 0) {
                        LazyUiHeightCache.put(cacheKey, measured.toFloat())
                    }
                },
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
        HtmlFullscreenPillButton(
            onClick = { show = true },
            modifier = Modifier.align(Alignment.TopEnd),
        )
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
private fun HtmlFullscreenPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    val pillShape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(32.dp)
            .clip(pillShape)
            .background(colors.surface.copy(alpha = 0.78f))
            .border(1.dp, colors.border.copy(alpha = 0.7f), pillShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.OpenInFull,
            contentDescription = "全屏查看",
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun HtmlPreviewCard(source: String, baseUrl: String, headers: Map<String, String>) {
    InlineHtmlPreview(source = source, baseUrl = baseUrl, headers = headers)
}

internal fun resolveDialogAuthBaseUrl(sandboxAuthBaseUrl: String?, fallbackBaseUrl: String): String =
    sandboxAuthBaseUrl ?: fallbackBaseUrl

/** One full-page viewer used by both fenced HTML and file attachments. */
@Composable
internal fun HtmlPreviewDialog(
    source: String? = null,
    uri: String? = null,
    title: String = "HTML 预览",
    baseUrl: String = "",
    headers: Map<String, String> = emptyMap(),
    sandboxConfig: OpenUiSandboxDialogConfig? = null,
    onDownload: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onRenderCrashed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var attempt by remember { mutableIntStateOf(0) }
    val authBase = resolveDialogAuthBaseUrl(sandboxConfig?.authBaseUrl, baseUrl)
    val loader = remember(headers, authBase, source, uri, attempt) { HtmlResourceLoader(headers, authBase) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    var content by remember(source, uri) { mutableStateOf(source) }
    var resourceBase by remember(source, uri, baseUrl) { mutableStateOf(if (source != null) "" else resolveHtmlUrl(uri.orEmpty(), baseUrl) ?: "") }
    var error by remember(source, uri) { mutableStateOf<String?>(null) }
    var showSource by remember { mutableStateOf(false) }
    var renderFailed by remember(source, uri) { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var dialogWebView by remember { mutableStateOf<WebView?>(null) }
    val dismissWithFlush: () -> Unit = {
        if (sandboxConfig != null && dialogWebView != null) {
            scope.launch {
                flushOpenUiWebViewState(dialogWebView)
                onDismiss()
            }
        } else {
            onDismiss()
        }
    }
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
    Dialog(onDismissRequest = dismissWithFlush, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = dismissWithFlush) { Icon(Icons.Outlined.Close, "关闭 HTML 预览") }
                        Text(title, modifier = Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1)
                        IconButton(enabled = content != null || onDownload != null, onClick = {
                            if (onDownload != null) onDownload() else save.launch("LuckyAgent.html")
                        }) { Icon(Icons.Outlined.Download, "下载 HTML") }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !showSource, onClick = { showSource = false }, label = { Text("预览") })
                        FilterChip(
                            selected = showSource,
                            onClick = {
                                if (!showSource && sandboxConfig != null && dialogWebView != null) {
                                    scope.launch {
                                        flushOpenUiWebViewState(dialogWebView)
                                        showSource = true
                                    }
                                } else {
                                    showSource = true
                                }
                            },
                            label = { Text("源码") },
                        )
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
                                val surfaceColor = if (sandboxConfig?.themeTokens?.isDark == true) {
                                    ionPalette(true).surface
                                } else {
                                    CloverLightColors.surface
                                }
                                Box(Modifier.fillMaxSize().background(surfaceColor)) {
                                    HtmlPageView(
                                        source = content.orEmpty(),
                                        baseUrl = resourceBase.ifBlank { baseUrl },
                                        loader = loader,
                                        modifier = Modifier.fillMaxSize(),
                                        visible = true,
                                        zoomable = sandboxConfig == null,
                                        sandboxConfig = sandboxConfig,
                                        onNotice = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                        onWebViewReady = { dialogWebView = it },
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
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp),
                )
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
    sandboxConfig: OpenUiSandboxDialogConfig? = null,
    onNotice: (String) -> Unit = {},
    onWebViewReady: (WebView?) -> Unit = {},
    onContentHeight: ((Int) -> Unit)? = null,
    onRenderCrashed: () -> Unit = {},
) {
    val appContext = LocalContext.current.applicationContext
    val themeTokens = sandboxConfig?.themeTokens
    val allowExternalImages = sandboxConfig?.allowExternalImages == true
    val enableOpenUiBridge = sandboxConfig != null
    var documentState by remember(source, baseUrl, zoomable, themeTokens, allowExternalImages, enableOpenUiBridge) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(source, baseUrl, zoomable, themeTokens, allowExternalImages, enableOpenUiBridge) {
        documentState = withContext(Dispatchers.Default) {
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = baseUrl,
                inline = !zoomable && !enableOpenUiBridge,
                themeTokens = themeTokens,
                allowExternalImages = allowExternalImages,
                enableOpenUiBridge = enableOpenUiBridge,
            )
        }
    }
    val document = documentState ?: return
    val currentBase by rememberUpdatedState(baseUrl)
    val currentLoader by rememberUpdatedState(loader)
    val currentSandbox by rememberUpdatedState(sandboxConfig)
    val currentPatchJson by rememberUpdatedState(sandboxConfig?.dataPatch?.toString())
    val currentInitialStateJson by rememberUpdatedState(sandboxConfig?.initialState?.toString())
    val currentOnNotice by rememberUpdatedState(onNotice)
    val reportHeight by rememberUpdatedState(onContentHeight)
    val reportCrash by rememberUpdatedState(onRenderCrashed)
    val measureHeight = onContentHeight != null && sandboxConfig == null
    val touchCaptured = remember(sandboxConfig?.treeId, sandboxConfig?.nodeId) { AtomicBoolean(false) }
    var webViewRef by remember(sandboxConfig?.treeId, sandboxConfig?.nodeId) { mutableStateOf<WebView?>(null) }
    val bridge = remember {
        HtmlHeightBridge { height -> reportHeight?.invoke(height) }
    }
    fun newDocumentBridge(view: WebView): LuckyOpenUiBridge? {
        return sandboxConfig?.let { initial ->
            LuckyOpenUiBridge(
                treeId = initial.treeId,
                nodeId = initial.nodeId,
                readState = {
                    currentSandbox?.readWidgetState?.invoke(initial.nodeId)?.takeIf { it.isNotBlank() }
                        ?: currentInitialStateJson
                },
                writeState = { raw -> currentSandbox?.writeWidgetState?.invoke(initial.nodeId, raw) ?: false },
                canSendActionCheck = { currentSandbox?.canSendAction == true },
                blockReason = { currentSandbox?.actionBlockReason },
                onAction = { action ->
                    val cfg = currentSandbox ?: return@LuckyOpenUiBridge false
                    val sent = cfg.onStructuredAction(action)
                    if (!sent) currentOnNotice(cfg.actionBlockReason ?: "无法发给模型")
                    sent
                },
                onNotice = { msg -> currentOnNotice(msg) },
                touchCaptured = touchCaptured,
                onInvoke = { op, paramsJson, reply ->
                    val handler = currentSandbox?.onInvoke
                    if (handler == null) {
                        reply(Result.failure(IllegalStateException("当前组件未启用宿主机调用")))
                    } else {
                        handler(op, paramsJson, reply)
                    }
                },
                resolveInvoke = { cid, result ->
                    view.evaluateJavascript(buildResolveInvokeJs(cid, result), null)
                },
            )
        }
    }
    fun WebView.reportContentHeight() {
        if (!measureHeight) return
        evaluateJavascript(
            "LuckyHtmlBridge.report(String($INLINE_HTML_HEIGHT_JS))",
            null,
        )
    }
    AndroidView(modifier = modifier, factory = { context -> WebView(context).apply {
        configureSandboxWebView(this, zoomable = zoomable, touchCaptured = if (sandboxConfig != null) touchCaptured else null)
        if (measureHeight) addJavascriptInterface(bridge, "LuckyHtmlBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                interceptSandboxResource(
                    request = request,
                    documentUrl = currentBase,
                    resourceLoader = currentLoader,
                    allowExternalImages = currentSandbox?.allowExternalImages == true,
                    bundledFontProvider = { resId -> appContext.resources.openRawResource(resId) },
                )

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleSandboxUrlOverride(view, request, currentBase)

            override fun onPageFinished(view: WebView, url: String) {
                if (currentSandbox != null) {
                    val tag = view.tag as? SandboxWebTag
                    if (tag != null) {
                        tag.pageLoaded = true
                        dispatchOpenUiPatch(view, tag, currentPatchJson)
                    }
                } else {
                    // Once, after layout. A 250ms full-tree rescan on every cell kept
                    // historical previews busy after they had already settled.
                    view.reportContentHeight()
                }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
                // The renderer is already dead. Returning false makes the app exit.
                view.stopLoading()
                reportCrash()
                return true
            }
        }
        webViewRef = this
        onWebViewReady(this)
    } }, update = { view ->
        webViewRef = view
        onWebViewReady(view)
        // Hidden means the fullscreen viewer owns this page. Pause the inline
        // instance so two WebViews are not running the same document.
        if (visible) {
            if (view.visibility != android.view.View.VISIBLE) {
                view.onResume()
                view.visibility = android.view.View.VISIBLE
            }
        } else if (view.visibility != android.view.View.INVISIBLE) {
            view.onPause()
            view.visibility = android.view.View.INVISIBLE
        }
        if (currentSandbox != null) {
            val tag = (view.tag as? SandboxWebTag) ?: SandboxWebTag().also { view.tag = it }
            if (tag.document != document) {
                newDocumentBridge(view)?.let { tag.bind(view, it) }
                tag.document = document
                tag.pageLoaded = false
                tag.lastDispatchedPatch = null
                view.loadDataWithBaseURL(HTML_PREVIEW_ORIGIN, document, "text/html", null, null)
            } else {
                dispatchOpenUiPatch(view, tag, currentPatchJson)
            }
        } else {
            val loaded = view.tag as? String
            if (loaded != document) {
                view.tag = document
                view.loadDataWithBaseURL(HTML_PREVIEW_ORIGIN, document, "text/html", null, null)
            }
        }
    }, onRelease = { view ->
        (view.tag as? SandboxWebTag)?.bridge?.invalidateDocument()
        if (webViewRef === view) webViewRef = null
        onWebViewReady(null)
        view.stopLoading()
        view.onPause()
        view.removeJavascriptInterface("LuckyHtmlBridge")
        view.webViewClient = WebViewClient()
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
