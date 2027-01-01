package com.luckyagent.android.ui.components

import okhttp3.Dns
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class ChatLinkPolicyTest {
    @Test fun plainAndMarkdownLinksShareOneBoundedList() {
        val nodes = richTextNodes("看 https://blog.example/post，和 [文章](https://blog.example/post#intro) " +
            "[视频](https://www.bilibili.com/video/BV1234567890) " +
            "`https://code.example/ignore` https://last.example/x https://overflow.example/x")
        assertEquals(listOf("https://blog.example/post", "https://www.bilibili.com/video/BV1234567890",
            "https://last.example/x"), linkCandidates(nodes))
    }

    @Test fun keepTheFirstAnchorForBrowserNavigation() {
        val nodes = richTextNodes("[章节](https://blog.example/post#first) [下一章](https://blog.example/post#second)")
        assertEquals(listOf("https://blog.example/post#first"), linkCandidates(nodes))
    }

    @Test fun unsafeLinksNeverQualify() {
        for (url in listOf("http://blog.example", "javascript:alert(1)", "content://a.example",
            "https://127.0.0.1/", "https://[::1]/", "https://0x7f.0.0.1", "https://127.1",
            "https://admin@blog.example", "https://test.local", "https://example.com:8443/",
            "https://example.com\\@private.local", "file:///tmp/x", "intent://video.example")) {
            assertNull(url, chatHttps(url))
        }
    }

    @Test fun dnsRejectsMixedAnswersAndSpecialNetworksWithoutConnecting() {
        val public = InetAddress.getByName("93.184.216.34")
        assertTrue(publicPreviewAddress(public))
        for (addr in listOf("0.0.0.0", "127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1",
            "100.64.0.1", "169.254.169.254", "198.18.0.1", "224.0.0.1", "::1", "fd00::1",
            "fe80::1", "::ffff:127.0.0.1", "2002:7f00:1::", "64:ff9b::7f00:1")) {
            val dns = PreviewDns(object : Dns {
                override fun lookup(hostname: String) = listOf(public, InetAddress.getByName(addr))
            })
            try { dns.lookup("blog.example"); fail(addr) } catch (_: UnknownHostException) {}
        }
    }

    @Test fun onlyExactProvidersAndTheirOwnCoverOrigins() {
        val page = chatHttps("https://www.bilibili.com/video/BV1234567890")!!
        val fake = chatHttps("https://www.bilibili.com.attacker.example/video/BV1234567890")!!
        val youtube = chatHttps("https://www.youtube.com/watch?v=abcdefghijk")!!
        assertNotNull(videoProvider(page))
        assertNull(videoProvider(fake))
        assertNotNull(videoProvider(youtube))
        assertNotNull(videoProvider(chatHttps("https://youtu.be/abcdefghijk")!!))
        val html = """<title>视频</title><meta property="og:image" content="//i0.hdslb.com/cover.jpg">"""
        val card = parseLinkPreview(page.toString(), html, "text/html")!!
        assertNotNull(trustedCover(page, card.image))
        assertNull(trustedCover(fake, card.image))
        assertNull(trustedCover(youtube, card.image))
        assertNull(trustedCover(page, "https://i0.hdslb.com.evil.example/track"))
        assertNull(trustedCover(page, "http://i0.hdslb.com/img"))
    }

    @Test fun syntheticPagesRejectRedirectsAndLimitBytes() {
        fun body(status: Int, type: String, data: String, cover: Boolean = false) = Response.Builder()
            .protocol(Protocol.HTTP_1_1).request(Request.Builder().url("https://blog.example/").build())
            .code(status).message("fixture").header("Content-Type", type).header("Location", "https://127.0.0.1")
            .body(data.toResponseBody()).build().use { readPreviewBody(it, cover) }
        assertNull(body(302, "text/html", "<title>redirect</title>"))
        assertNull(body(403, "text/html", "blocked"))
        assertNull(body(200, "application/json", "{}"))
        assertNull(body(200, "image/svg+xml", "<svg/>", true))
        assertNull(body(200, "image/png", "x".repeat(1_048_577), true))
        val bytes = body(200, "text/html", "<title>Athena Blog</title>" + "x".repeat(150000))!!
        assertEquals(131072, bytes.size)
        assertEquals("Athena Blog", parseLinkPreview("https://blog.example", String(bytes), "text/html")?.title)
    }
}
