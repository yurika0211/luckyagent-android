package com.luckyagent.android.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.UUID

/** Keep the user-supplied address separate from the URI returned by the system picker. */
internal sealed interface BrowserEntry {
    val title: String

    class Web private constructor(val url: String, override val title: String) : BrowserEntry {
        companion object {
            fun parse(input: String): Web? {
                val target = chatHttps(typedBrowserUrl(input)) ?: return null
                return Web(target.toString(), target.host)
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

    fun visit(entry: BrowserEntry) {
        while (history.lastIndex > index) history.removeAt(history.lastIndex)
        history.add(entry)
        if (history.size > 64) history.removeAt(0)
        select(history.lastIndex)
    }

    fun submit() {
        val page = BrowserEntry.Web.parse(draft)
        if (page == null) {
            error = "请输入有效的公开 HTTPS 网址"
            return
        }
        if ((current as? BrowserEntry.Web)?.url == page.url) select(index) else visit(page)
    }

    fun back() { if (canGoBack) select(index - 1) }
    fun forward() { if (canGoForward) select(index + 1) }

    private fun select(target: Int) {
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
