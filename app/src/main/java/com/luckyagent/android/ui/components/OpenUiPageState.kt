package com.luckyagent.android.ui.components

import android.content.Context
import android.widget.FrameLayout
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.RenderProcessGoneDetail
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.serialization.json.JsonPrimitive

// LazyColumn can deactivate a slot long before AndroidView receives onRelease.
// Reuse the empty frame only. A page always goes back to its own entry immediately.
private class PageFrame(context: Context) : FrameLayout(context) {
    var owner: PageOwner? = null
    var release: ((WebView) -> Unit)? = null

    fun detachPage() {
        val page = getChildAt(0) as? WebView ?: return
        removeView(page)
        owner?.frame = null
        owner = null
        val done = checkNotNull(release)
        release = null
        done(page)
    }
}

private class PageOwner {
    var frame: PageFrame? = null
}

@Composable
internal fun OpenUiPageHost(
    modifier: Modifier,
    factory: (Context) -> WebView,
    update: (WebView) -> Unit,
    onRelease: (WebView) -> Unit,
) {
    val owner = remember { PageOwner() }
    DisposableEffect(owner) {
        onDispose {
            owner.frame?.detachPage()
            owner.frame = null
        }
    }
    AndroidView(
        modifier = modifier,
        factory = ::PageFrame,
        onReset = { it.detachPage() },
        onRelease = { it.detachPage() },
        update = { frame ->
            if (frame.owner !== owner) frame.detachPage()
            owner.frame = frame
            frame.owner = owner
            frame.release = onRelease
            val page = frame.getChildAt(0) as? WebView ?: factory(frame.context).also {
                frame.addView(it, -1, -1)
            }
            update(page)
        },
    )
}

/**
 * addJavascriptInterface only takes effect on navigation. Keep the JS object stable
 * for this page, but never retain a row's callbacks or authority while detached.
 */
internal class InlinePageBridge {
    @Volatile var current: LuckyOpenUiBridge? = null
    @Volatile var height: ((Int) -> Unit)? = null
    @JavascriptInterface fun canSendAction() = current?.canSendAction() == true
    @JavascriptInterface fun sendAction(raw: String?) = current?.sendAction(raw) == true
    @JavascriptInterface fun restoreState() = current?.restoreState().orEmpty()
    @JavascriptInterface fun saveState(raw: String?) = current?.saveState(raw) == true
    @JavascriptInterface fun setTouchCapture(value: Boolean) { current?.setTouchCapture(value) }
    @JavascriptInterface fun invoke(id: String?, op: String?, params: String?) {
        current?.invoke(id, op, params)
    }

    fun detach() {
        current?.invalidateDocument()
        current = null
        height = null
    }
}

internal class ParkedPageClient(private val entry: OpenUiEntry) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
        blockedHtmlResource()

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        if (entry.parked === view) entry.session.take(entry)?.destroy()
        return true
    }
}

internal fun OpenUiEntry.capture(view: WebView, patch: String?) {
    val ticket = ++generation
    snapshot = null
    snapshotPatch = patch
    view.evaluateJavascript("window.__luckyPark && window.__luckyPark()") { json ->
        if (ticket == generation && json != null && json.startsWith("[") && json.length <= 16_384) {
            snapshot = json
        }
    }
}

internal fun OpenUiEntry.restore(view: WebView, patch: String?) {
    val json = snapshot?.takeIf { patch == snapshotPatch } ?: return
    // The page is untrusted. Never evaluate its snapshot as source or replay events.
    view.evaluateJavascript("window.__luckyRestore && window.__luckyRestore(JSON.parse(${JsonPrimitive(json)}))", null)
}

// Only injected into sandboxed inline OpenUI documents. onPause alone does not
// pause JavaScript. Do not use WebView.pauseTimers(), which affects every WebView.
internal val OPEN_UI_PAGE_STATE = """
    (function () {
        let parked = false;
        const delayed = new Map();
        const timeout = window.setTimeout.bind(window);
        const interval = window.setInterval.bind(window);
        const clear = window.clearTimeout.bind(window);
        window.setTimeout = function (fn, delay, ...args) {
            if (typeof fn !== 'function') return timeout(fn, delay, ...args);
            const run = () => fn.apply(window, args);
            const id = timeout(() => parked ? delayed.set(id, run) : run(), delay);
            return id;
        };
        window.setInterval = function (fn, delay, ...args) {
            if (typeof fn !== 'function') return interval(fn, delay, ...args);
            return interval(() => { if (!parked) fn.apply(window, args); }, delay);
        };
        window.clearInterval = window.clearTimeout = id => { delayed.delete(id); clear(id); };
        window.__luckyResume = function () {
            parked = false;
            delayed.forEach((run, id) => timeout(() => {
                if (!parked && delayed.delete(id)) run();
            }, 0));
        };
        function eligible(el) {
            return el.matches('details,select,textarea,input') &&
                !/^(password|hidden|file|submit|button|reset|image)$/i.test(el.type) &&
                !el.closest('[autocomplete="off"],[autocomplete*="password"],[autocomplete="one-time-code"]');
        }
        function key(el) { return [el.localName, el.id, el.name, el.type].join('|'); }
        window.__luckyPark = function () {
            parked = true;
            // Release widgets waiting on a host promise, including writes without timeouts.
            if (window.__luckyRetireInvokes) window.__luckyRetireInvokes();
            const rows = [document.documentElement.hasAttribute('data-lucky-diff-original')];
            const nodes = document.body.getElementsByTagName('*');
            let budget = 15000;
            for (let i=0; i<nodes.length && i<1500 && rows.length<128; ++i) {
                const el = nodes[i];
                let value = null;
                if (eligible(el)) {
                    if (el.localName === 'details') value = el.open;
                    else if (el.localName === 'select') value = Array.from(el.selectedOptions, o => o.index);
                    else if (/^(radio|checkbox)$/.test(el.type)) value = el.checked;
                    else if (el.value.length <= 4096) value = el.value;
                }
                if (value === null && !el.scrollTop && !el.scrollLeft) continue;
                const row = [i, key(el), value, el.scrollLeft, el.scrollTop];
                budget -= JSON.stringify(row).length + 1;
                if (budget < 0) break;
                rows.push(row);
            }
            return rows;
        };
        window.__luckyRestore = function (rows) {
            const nodes = document.body.getElementsByTagName('*');
            if (rows.shift() && window.__luckyRestoreOriginal) window.__luckyRestoreOriginal();
            rows.forEach(([i, identity, value, x, y]) => {
                const el = nodes[i];
                if (!el || key(el) !== identity) return;
                if (value !== null && eligible(el)) {
                    if (el.localName === 'details') el.open = value;
                    else if (el.localName === 'select') Array.from(el.options).forEach(o => o.selected = value.includes(o.index));
                    else if (/^(radio|checkbox)$/.test(el.type)) el.checked = value;
                    else el.value = value;
                }
                el.scrollLeft = x;
                el.scrollTop = y;
            });
        };
    })();
""".trimIndent()
