package com.luckyagent.android.ui.components

import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class BrowserTabsTest {
    @Test fun forwardBranchAndDraftStayWithTheirTab() {
        val tabs = BrowserTabs()
        tabs.create()
        val page = tabs.selected!!
        page.draft = "example.com"
        page.submit()
        page.visit(BrowserEntry.Document.picked("content://test/a", "text/html", "a.html")!!)
        page.back()
        assertEquals("https://example.com/", page.draft)
        assertTrue(page.canGoForward)
        page.forward()
        assertEquals("a.html", page.title)
        assertEquals("", page.draft)
        page.back()
        page.draft = "file:///test.htm"
        page.submit()
        assertNotNull(page.error)
        assertTrue(page.canGoForward)
        tabs.minimize()
        tabs.create()
        val other = tabs.selected!!
        tabs.open(page.id)
        assertSame(page, tabs.selected)
        assertEquals("file:///test.htm", page.draft)
        page.draft = "example.org"
        page.submit()
        assertFalse(page.canGoForward)
        tabs.close(other.id)
        assertSame(page, tabs.selected)
        tabs.close(page.id)
        assertNull(tabs.selected)
        assertTrue(tabs.items.isEmpty())
    }

    @Test fun runtimeSwitchDoesNotReopenPriorPages() {
        val holder = BrowserTabsOwner()
        val first = holder.tabsFor(1)
        first.create()
        assertSame(first, holder.tabsFor(1))
        assertTrue(holder.tabsFor(2).items.isEmpty())
        assertTrue(holder.tabsFor(1).items.isEmpty())
    }

    @Test fun eachRedirectMustPassTheSamePublicHttpsPolicy() {
        val page = BrowserEntry.Web.parse("example.com/page")!!
        assertEquals("https://example.com/next", browserRedirect(page, "next")?.url)
        listOf("http://example.com", "https://alice@example.org/", "//localhost/a", "//127.0.0.1", "//example.com:444",
            "javascript:alert(1)", "file:///a", "content://provider/html").forEach {
            assertNull(it, browserRedirect(page, it))
        }
        assertNull(BrowserEntry.Document.picked("file:///test.htm", "text/html", "test.htm"))
        assertNull(BrowserEntry.Document.picked("content://test/1", "text/plain", "test.txt"))
        assertNotNull(BrowserEntry.Document.picked("content://test/2", null, "test.HTM"))
    }

    @Test fun staticReaderPreservesBodyAndSafeLinksOnly() {
        val page = cleanBrowserArticle(
            """
            <base href="https://other.org/"><meta http-equiv="refresh" content="0;url=https://other.org/">
            <style>* {display:none}</style><h1 onclick="alert(1)">My heading</h1>
            <a href="notes">Read</a><a href="file:///a">local</a>
            <script>hidden()</script><img src="https://images.example.com/pic">
            <iframe src="https://example.org/frame"></iframe><form>not shown</form>
            """.trimIndent(),
            "https://example.com/book/",
        )
        val body = Jsoup.parseBodyFragment(page.body).body()
        assertEquals("My heading", body.select("h1").text())
        assertEquals("https://example.com/book/notes", body.select("a[href]").single().attr("href"))
        assertTrue(body.select("script,img,style,form,iframe,meta,base,[onclick]").isEmpty())
        assertFalse(body.text().contains("hidden()"))
        assertFalse(body.text().contains("not shown"))
    }

    @Test(expected = IOException::class)
    fun scriptOnlyPageMustReportNoReadableTextInsteadOfBlankContent() {
        cleanBrowserArticle("<html><script>render()</script></html>")
    }
}
