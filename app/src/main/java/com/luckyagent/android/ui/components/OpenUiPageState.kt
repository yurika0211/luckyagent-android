package com.luckyagent.android.ui.components

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import java.util.concurrent.atomic.AtomicReference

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

    // A renderer may only request eviction of its own current parked generation.
    // Never expose a session lookup or a way to affect an attached page.
    private class Lease(val ticket: String, val release: () -> Unit)
    private val parked = AtomicReference<Lease?>()

    fun watchParked(entry: OpenUiEntry, view: WebView, ticket: Long) {
        parked.set(Lease(ticket.toString()) {
            if (entry.generation == ticket && entry.parked === view) {
                entry.session.take(entry)?.destroy()
            }
        })
    }

    fun reattach() {
        parked.set(null)
    }

    @JavascriptInterface
    fun discardParked(ticket: String?) {
        val lease = parked.get() ?: return
        if (lease.ticket != ticket || !parked.compareAndSet(lease, null)) return
        Handler(Looper.getMainLooper()).post { lease.release() }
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

internal fun OpenUiEntry.capture(view: WebView, patch: String?, route: InlinePageBridge) {
    val ticket = ++generation
    snapshot = null
    snapshotPatch = patch
    route.watchParked(this, view, ticket)
    view.evaluateJavascript("window.__luckyPark && window.__luckyPark('$ticket')") { json ->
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
        // Only retain callbacks whose timers actually fired while detached.
        // Keep native timer IDs so clearTimeout and clearInterval stay interchangeable.
        const limit = 32, lifetime = 30000, batch = 4;
        const delayed = new Map();
        const timeout = window.setTimeout.bind(window);
        const interval = window.setInterval.bind(window);
        const clear = window.clearTimeout.bind(window);
        let parked = false, expired = false, ticket, deadline = 0;
        let drainId = null, expiryId = null;
        function cancelExpiry() {
            if (expiryId !== null) clear(expiryId);
            expiryId = null;
            if (!delayed.size) deadline = 0;
        }
        function expire() {
            if (!parked || expired || !delayed.size) return;
            expired = true;
            delayed.clear();
            cancelExpiry();
            const bridge = window.LuckyOpenUiBridge;
            if (bridge && bridge.discardParked) bridge.discardParked(ticket);
        }
        function armExpiry() {
            if (!delayed.size || expiryId !== null) return;
            if (!deadline) deadline = Date.now() + lifetime;
            const wait = deadline - Date.now();
            if (wait <= 0) return expire();
            const id = timeout(() => { if (expiryId === id) expire(); }, wait);
            expiryId = id;
        }
        function drain(delay) {
            if (parked || expired || !delayed.size || drainId !== null) return;
            const id = timeout(() => {
                if (drainId !== id) return;
                drainId = null;
                try {
                    for (let n=0; n<batch && !parked && delayed.size; n++) {
                        const [key, run] = delayed.entries().next().value;
                        delayed.delete(key);
                        if (!delayed.size) deadline = 0;
                        run();
                    }
                } finally {
                    // A callback can cancel another, throw, or park this page again.
                    drain(16);
                }
            }, delay);
            drainId = id;
        }
        window.setTimeout = function (fn, delay, ...args) {
            if (typeof fn !== 'function') return timeout(fn, delay, ...args);
            const id = timeout(() => {
                if (!parked) return fn.apply(window, args);
                if (expired) return;
                if (delayed.size >= limit) return expire();
                delayed.set(id, () => fn.apply(window, args));
                armExpiry();
            }, delay);
            return id;
        };
        window.setInterval = function (fn, delay, ...args) {
            if (typeof fn !== 'function') return interval(fn, delay, ...args);
            return interval(() => { if (!parked) fn.apply(window, args); }, delay);
        };
        window.clearInterval = window.clearTimeout = id => {
            const key = Number(id) | 0;
            if (delayed.delete(key) && !delayed.size) cancelExpiry();
            clear(key);
        };
        window.__luckyResume = function () {
            if (deadline && Date.now() >= deadline) expire();
            cancelExpiry();
            parked = false;
            expired = false;
            drain(0);
        };
        function eligible(el) {
            return el.matches('details,select,textarea,input') &&
                !/^(password|hidden|file|submit|button|reset|image)$/i.test(el.type) &&
                !el.closest('[autocomplete="off"],[autocomplete*="password"],[autocomplete="one-time-code"]');
        }
        function key(el) { return [el.localName, el.id, el.name, el.type].join('|'); }
        window.__luckyPark = function (generation) {
            parked = true;
            ticket = generation;
            if (drainId !== null) clear(drainId);
            drainId = null;
            armExpiry();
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
