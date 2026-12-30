package com.luckyagent.android.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Keep the user-supplied address separate from the URI returned by the system picker. */
internal sealed interface BrowserEntry {
    val title: String

    class Web private constructor(val url: String, override val title: String) : BrowserEntry {
        companion object {
            fun parse(input: String): Web? {
                val raw = input.trim()
                return absolute(if ("://" in raw) raw else "https://$raw")
            }

            /** Only the address bar can opt in to a public, standard-port HTTP page.
             * Chat links and existing HTTPS documents never downgrade. */
            fun absolute(raw: String): Web? {
                if (raw.length > 2048 || raw.any { it <= ' ' || it == '\\' || it == '\u007f' }) return null
                if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) return null
                val authority = raw.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
                if (authority.isEmpty() || '@' in authority) return null
                val address = raw.toHttpUrlOrNull() ?: return null
                if (address.port != (if (address.isHttps) 443 else 80)) return null
                // Share the host, credential and IP-literal rules without widening the chat URL policy.
                val check = address.newBuilder().scheme("https").port(443).build()
                if (chatHttps(check.toString()) != check || address.host.endsWith(".invalid")) return null
                return Web(address.toString(), address.host)
            }
        }
    }

    class Document private constructor(val uri: String, override val title: String) : BrowserEntry {
        companion object {
            fun picked(uri: String, mimeType: String?, name: String?): Document? {
                if (!uri.startsWith("content://") || !isHtmlAttachment(mimeType, name)) return null
                val title = name?.take(128)?.filterNot(Char::isISOControl)
                return Document(uri, title?.takeIf(String::isNotBlank) ?: "本机 HTML")
            }
        }
    }
}

/** No Activity, WebView, HTML body or server credentials are retained while minimized. */
internal class BrowserTab(val id: String = UUID.randomUUID().toString()) {
    private val history = mutableStateListOf<BrowserEntry>()
    private var index by mutableStateOf(-1)
    val current get() = history.getOrNull(index)
    val title get() = current?.title ?: "新网页"
    val canGoBack get() = index > 0
    val canGoForward get() = index + 1 < history.size
    var draft by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var scrollY = 0
    var revision by mutableStateOf(0)
        private set

    private var redirects = 0

    fun visit(entry: BrowserEntry) {
        while (history.lastIndex > index) history.removeAt(history.lastIndex)
        history.add(entry)
        if (history.size > 64) history.removeAt(0)
        select(history.lastIndex)
    }

    fun submit() {
        val page = BrowserEntry.Web.parse(draft)
        if (page == null) {
            error = "请输入公开的 HTTP 或 HTTPS 网址"
            return
        }
        if ((current as? BrowserEntry.Web)?.url == page.url) select(index) else visit(page)
    }

    fun back() { if (canGoBack) select(index - 1) }
    fun forward() { if (canGoForward) select(index + 1) }

    fun reload() { if (current != null) select(index) }

    /** A verified server redirect replaces, rather than appends to, the pending history item. */
    fun redirect(page: BrowserEntry.Web): Boolean {
        val from = current as? BrowserEntry.Web ?: return false
        if (redirects >= 8 || !from.allows(page)) return false
        val editing = draft != from.url
        history[index] = page
        if (!editing) draft = page.url
        redirects++
        revision++
        return true
    }

    // A fragment or history.pushState navigation within the loaded origin has already
    // happened. Record its URL without replacing the live WebView or discarding edits.
    fun sameDocument(page: BrowserEntry.Web, replace: Boolean) {
        val from = current as? BrowserEntry.Web ?: return
        if (page.url == from.url || from.origin != page.origin) return
        if (replace) history[index] = page else {
            while (history.lastIndex > index) history.removeAt(history.lastIndex)
            history.add(page)
            if (history.size > 64) history.removeAt(0)
            index = history.lastIndex
        }
        if (draft == from.url) draft = page.url
    }

    private fun select(target: Int) {
        redirects = 0
        index = target
        scrollY = 0
        draft = (current as? BrowserEntry.Web)?.url.orEmpty()
        error = null
        revision++
    }
}

internal class BrowserTabs {
    private val openTabs = mutableStateListOf<BrowserTab>()
    val items: List<BrowserTab> get() = openTabs
    var selected by mutableStateOf<BrowserTab?>(null)
        private set

    fun create() {
        val tab = BrowserTab()
        openTabs.add(0, tab)
        selected = tab
    }

    fun open(id: String) {
        openTabs.firstOrNull { it.id == id }?.let { selected = it }
    }

    fun minimize() { selected = null }

    fun close(id: String) {
        if (selected?.id == id) minimize()
        openTabs.removeAll { it.id == id }
    }
}

/** Activity recreation retains tabs, switching runtime never restores another connection's pages. */
internal class BrowserTabsOwner : ViewModel() {
    private var connection: Long? = null
    private var pages = BrowserTabs()

    fun tabsFor(value: Long): BrowserTabs {
        if (connection != value) {
            connection = value
            pages = BrowserTabs()
        }
        return pages
    }
}
