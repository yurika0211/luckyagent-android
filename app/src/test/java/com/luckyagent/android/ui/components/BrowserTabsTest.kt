package com.luckyagent.android.ui.components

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

    @Test fun addressBarAndPublicNetworkPolicyAreIndependentFromChatLinks() {
        assertEquals("https://baidu.com/", BrowserEntry.Web.parse("baidu.com")?.url)
        assertEquals("http://example.org/", BrowserEntry.Web.parse("http://example.org")?.url)
        assertNull(chatHttps("http://example.org/"))
        listOf("http://192.168.2.1", "https://localhost", "http://host.lan", "http://[::1]",
            "http://example.org:81", "https://user:secret@example.org", "http://@example.com/",
            "content://test/doc", "file:///sdcard/file.htm", "https://picked-document.invalid/",
            "javascript:alert(1)", "intent://example.org", "https:///example.org").forEach {
            assertNull(it, BrowserEntry.Web.parse(it))
        }
        val request = browserRequest(BrowserEntry.Web.parse("https://example.org")!!, "Browser")
        assertEquals("GET", request.method)
        assertEquals(setOf("Accept", "User-Agent"), request.headers.names())
        assertFalse(browserClient.followRedirects)
        assertFalse(browserClient.followSslRedirects)
        assertTrue(browserClient.dns is PreviewDns)
        assertEquals(java.net.Proxy.NO_PROXY, browserClient.proxy)
        assertSame(okhttp3.CookieJar.NO_COOKIES, browserClient.cookieJar)
    }

    @Test fun redirectReplacesOnlyThePendingItemAndRetainsEditedAddress() {
        val tab = BrowserTab()
        tab.visit(BrowserEntry.Web.parse("example.net")!!)
        tab.visit(BrowserEntry.Web.parse("http://example.com")!!)
        val https = BrowserEntry.Web.parse("https://example.org/page")!!
        assertTrue(tab.redirect(https))
        assertEquals(https.url, tab.draft)
        assertFalse(tab.redirect(BrowserEntry.Web.parse("http://example.org")!!))
        val revision = tab.revision
        tab.draft = "unfinished"
        tab.sameDocument(BrowserEntry.Web.parse("https://example.org/page#next")!!, replace = false)
        assertEquals("unfinished", tab.draft)
        assertEquals(revision, tab.revision)
        tab.back()
        assertEquals(https.url, tab.draft)
        tab.back()
        assertEquals("example.net", tab.title)
        tab.forward()
        assertSame(https, tab.current)
        repeat(8) { assertTrue(tab.redirect(https)) }
        assertFalse(tab.redirect(https))
        tab.reload()
        assertTrue(tab.redirect(https))
    }

    @Test fun largeUnknownLengthStreamReachesEndAndIsReleasedWithoutAnHtmlCopy() {
        val bytes = ByteArray(2_700_001).also { it[it.lastIndex] = 67 }
        val loads = BrowserLoads()
        var closed = false
        val stream = loads.stream(bytes.inputStream(), browserDocumentBudget(64L * 1024 * 1024),
            onError = { throw AssertionError(it) }, onClosed = { closed = true })
        val chunk = ByteArray(32768)
        var total = 0
        var last = -1
        while (true) {
            val count = stream.read(chunk)
            if (count < 0) break
            total += count
            last = chunk[count - 1].toInt()
        }
        assertEquals(bytes.size, total)
        assertEquals(67, last)
        assertTrue(closed)
    }

    @Test fun repeatedWebViewEofProbesAfterNetworkBodyReleased() {
        val source = object : java.io.InputStream() {
            var closed = false
            override fun close() { closed = true }
            override fun read(): Int = if (closed) throw IOException("closed") else -1
            override fun available(): Int = if (closed) throw IOException("closed") else 0
        }
        val stream = BrowserLoads().stream(source, 1024, { throw AssertionError(it) })
        assertEquals(-1, stream.read(ByteArray(16)))
        assertTrue(source.closed)
        assertEquals(0, stream.available())
        assertEquals(-1, stream.read())
        assertEquals(-1, stream.read(ByteArray(16)))
        assertEquals(0L, stream.skip(16))
    }

    @Test fun byteLimitSurvivesSkipAndCancellationClosesOpenStreams() {
        val loads = BrowserLoads()
        var failure: IOException? = null
        val body = loads.stream(ByteArray(13).inputStream(), 12, { failure = it })
        assertEquals(10L, body.skip(10))
        assertEquals(0, body.read())
        assertEquals(0, body.read())
        assertNull(failure)
        try {
            body.read()
            fail("Exceeded limit without terminating the stream")
        } catch (err: BrowserSizeException) {
            assertSame(err, failure)
        }
        var closed = 0
        loads.stream(ByteArray(1).inputStream(), 4, {}, { closed++ })
        loads.close()
        loads.close()
        assertEquals(1, closed)
    }
}
