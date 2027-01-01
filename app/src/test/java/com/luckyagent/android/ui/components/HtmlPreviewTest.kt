package com.luckyagent.android.ui.components

import com.luckyagent.android.data.openui.OpenUiAction
import com.luckyagent.android.R
import com.luckyagent.android.ui.theme.FONT_FAMILY_MONO
import com.luckyagent.android.ui.theme.FONT_FAMILY_SANS
import com.luckyagent.android.ui.theme.FONT_FAMILY_SERIF
import com.luckyagent.android.ui.theme.FONT_FAMILY_WENKAI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HtmlPreviewTest {
    @Test fun artifactResourcesResolveBesideHtmlInsteadOfBesideApiRoute() {
        val documentUrl = "https://example.test/api/v1/artifacts?path=workspace%2Freports%2Fpage.html"
        val document = Jsoup.parse(htmlPreviewDocument("<img src='images/chart.png'>", documentUrl))
        val resourceUrl = document.selectFirst("img")!!.absUrl("src")
        val resolved = htmlResourceUrl(resourceUrl, documentUrl)!!.toHttpUrl()
        assertEquals("workspace/reports/images/chart.png", resolved.queryParameter("path"))
        assertEquals("example.test", resolved.host)
    }

    @Test fun previewRetainsLayoutAndScriptAndResolvesResources() {
        val source = "<!doctype html><html><head><style>.grid{display:grid}</style></head><body><div class='grid'>x</div><script>window.answer=42</script><img src='photo.png'></body></html>"
        val document = Jsoup.parse(htmlPreviewDocument(source, "https://example.test/reports/page.html"))
        assertEquals(HTML_PREVIEW_ORIGIN + "document/reports/photo.png", document.selectFirst("img")!!.absUrl("src"))
        assertTrue(document.selectFirst("style")!!.data().contains("display:grid"))
        assertTrue(document.selectFirst("script")!!.data().contains("answer=42"))
        assertTrue(document.selectFirst("meta[name=viewport]") != null)
        assertEquals("x", document.selectFirst(".grid")!!.text())
        val csp = document.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("worker-src 'none'"))
        assertFalse(csp.contains("unsafe-eval"))
        assertTrue(csp.contains("base-uri 'self'"))
        assertFalse(csp.contains("base-uri 'none'"))
    }

    @Test fun heavyInlineHtmlStaysSourceUntilTheUserOpensIt() {
        assertTrue(inlineHtmlShouldRender("<p>short</p>"))
        assertFalse(inlineHtmlShouldRender("x".repeat(INLINE_HTML_ACTIVE_LIMIT + 1)))
        assertTrue(HTML_RENDER_CRASH_MESSAGE.contains("源码"))
    }

    @Test fun inlinePreviewCollapsesViewportHeightSoControlsStayInFlow() {
        val source = """
            <style>body{min-height:100vh;display:flex;align-items:center}button{min-height:40px}</style>
            <p id="count">0</p><button id="add">Add</button>
            <script>document.getElementById('add').onclick=function(){}</script>
        """.trimIndent()
        val inline = Jsoup.parse(htmlPreviewDocument(source, "", inline = true))
        val fit = inline.select("style").last()!!.data()
        assertTrue(fit.contains("min-height:0!important"))
        assertTrue(fit.contains("height:auto!important"))
        assertTrue(fit.contains("display:block!important"))
        assertTrue(fit.contains("padding-bottom:8px;box-sizing:border-box"))
        assertTrue(inline.selectFirst("script")!!.data().contains("onclick"))
        val dialog = Jsoup.parse(htmlPreviewDocument(source, "", inline = false))
        assertFalse(dialog.select("style").last()!!.data().contains("height:auto!important"))
        assertTrue(INLINE_HTML_HEIGHT_JS.contains("offsetHeight"))
        assertFalse(INLINE_HTML_HEIGHT_JS.contains("scrollHeight"))
        assertFalse(INLINE_HTML_HEIGHT_JS.contains("querySelectorAll"))
        assertFalse(INLINE_HTML_HEIGHT_JS.contains("bottom+8"))
        assertTrue(INLINE_HTML_HEIGHT_JS.contains("b.children"))
    }

    @Test fun measuredHtmlTallerThan480ScrollsInsideTheCardInsteadOfCropping() {
        val viewport = 800f
        val measured = 1200
        val card = inlineHtmlCardHeight(measured, viewport)
        assertTrue(card > 480f)
        assertEquals(viewport * 0.72f, card, 0.01f)
        assertTrue(inlineHtmlCardScrolls(measured, viewport))
        assertFalse(inlineHtmlCardScrolls(200, viewport))
        assertEquals("x".repeat(40_000), htmlSourceText("x".repeat(40_000)))
    }

    @Test fun absoluteThirdPartyUrlsAreNotProxied() {
        val documentUrl = "https://example.test/api/v1/artifacts?path=workspace%2Freports%2Fpage.html"
        assertNull(htmlResourceUrl("https://evil.test/steal", documentUrl))
        assertNull(htmlResourceUrl("http://127.0.0.1:9/secret", documentUrl))
        assertNull(htmlResourceUrl("https://example.test/api/v1/sessions", documentUrl))
    }

    @Test fun onlyArtifactRoutesCountAsCredentialTargets() {
        val api = "https://example.test/"
        assertTrue(isArtifactResourceUrl("https://example.test/api/v1/artifacts?path=workspace%2Fpage.html", api))
        assertFalse(isArtifactResourceUrl("https://example.test/api/v1/sessions", api))
        assertFalse(isArtifactResourceUrl("https://evil.test/api/v1/artifacts?path=workspace%2Fpage.html", api))
    }

    @Test fun documentRedirectOffOriginIsBlockedBeforeTheNextRequest() {
        MockWebServer().use { first -> MockWebServer().use { second ->
            first.start(); second.start()
            first.enqueue(MockResponse().setResponseCode(302).addHeader("Location", second.url("/page.html").toString()))
            second.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<p>ok</p>"))
            val loader = HtmlResourceLoader(mapOf("Authorization" to "Bearer sample", "X-API-Key" to "sample"), first.url("/").toString())
            assertBlocked { loader.fetch(first.url("/page.html").toString()) }
            assertNull(first.takeRequest().getHeader("Authorization"))
            assertEquals(0, second.requestCount)
            loader.close()
        } }
    }

    @Test fun artifactRedirectOffOriginIsBlockedBeforeTheNextRequest() {
        MockWebServer().use { first -> MockWebServer().use { second ->
            first.start(); second.start()
            val artifact = first.url("/api/v1/artifacts?path=workspace%2Fpage.html")
            first.enqueue(MockResponse().setResponseCode(302).addHeader("Location", second.url("/leaked").toString()))
            second.enqueue(MockResponse().setBody("secret"))
            val loader = HtmlResourceLoader(mapOf("X-API-Key" to "sample"), first.url("/").toString())
            assertBlocked { loader.fetch(artifact.toString()) }
            assertEquals("sample", first.takeRequest().getHeader("X-API-Key"))
            assertEquals(0, second.requestCount)
            loader.close()
        } }
    }

    @Test fun relativeRedirectWithinArtifactOriginKeepsCredentials() {
        MockWebServer().use { server ->
            server.start()
            val start = server.url("/api/v1/artifacts?path=workspace%2Fpage.html")
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/api/v1/artifacts?path=workspace%2Fassets%2Fpage.html"))
            server.enqueue(MockResponse().setBody("ok"))
            val loader = HtmlResourceLoader(mapOf("X-API-Key" to "sample"), server.url("/").toString())
            val result = loader.fetch(start.toString())
            assertTrue(result.url.contains("assets/page.html") || result.url.contains("assets%2Fpage.html"))
            assertEquals("sample", server.takeRequest().getHeader("X-API-Key"))
            assertEquals("sample", server.takeRequest().getHeader("X-API-Key"))
        }
    }

    @Test fun oversizedDocumentFailsWithDownloadHint() {
        MockWebServer().use { server ->
            server.start(); server.enqueue(MockResponse().setBody("long content"))
            try {
                HtmlResourceLoader(emptyMap(), server.url("/").toString()).fetch(server.url("/page").toString(), limit = 4)
                fail("Expected size limit")
            } catch (e: IOException) { assertTrue(e.message.orEmpty().contains("下载")) }
        }
    }

    @Test fun nonArtifactDocumentBaseKeepsDirectoryForRelativeAssets() {
        val base = htmlResourceBase("https://example.test/reports/page.html")
        assertEquals(HTML_PREVIEW_ORIGIN + "document/reports/page.html", base)
        // Still must not proxy absolute third-party URLs for that document.
        assertNull(htmlResourceUrl("https://cdn.example/x.css", "https://example.test/reports/page.html"))
    }

    @Test fun ordinaryDocumentAssetsResolveAndStayInTheDocumentDirectory() {
        val url = "https://example.test/reports/page.html"
        val doc = Jsoup.parse(htmlPreviewDocument("<link href='assets/style.css?v=2'><img src='photo.png'>", url))
        assertEquals("https://example.test/reports/assets/style.css?v=2",
            htmlResourceUrl(doc.selectFirst("link")!!.absUrl("href"), url))
        assertEquals("https://example.test/reports/photo.png", htmlResourceUrl(doc.selectFirst("img")!!.absUrl("src"), url))
        assertNull(htmlResourceUrl(HTML_PREVIEW_ORIGIN + "document/api/v1/sessions", url))
        assertNull(htmlResourceUrl(HTML_PREVIEW_ORIGIN + "document/reports/../private.png", url))
    }

    @Test fun normalizedTraversalAndDirectSiblingArtifactDirectoriesAreBlocked() {
        val url = "https://example.test/api/v1/artifacts?path=workspace%2Freports%2Fpage.html"
        listOf(
            "artifact/workspace/reports/../../uploads/secret.png",
            "artifact/workspace/reports/%2e%2e/private.png",
            "artifact/uploads/secret.png",
            "artifact/workspace/private.png",
            "artifact/workspace/reports/a%2f..%2f..%2fprivate.png",
            "artifact/workspace/reports/a%5c..%5cprivate.png",
        ).forEach { assertNull(it, htmlResourceUrl(HTML_PREVIEW_ORIGIN + it, url)) }
        assertNotNull(htmlResourceUrl(HTML_PREVIEW_ORIGIN + "artifact/workspace/reports/assets/photo.png", url))
    }

    @Test fun previewOriginRequiresHttpsAndTheDefaultPortAndNoUserInfo() {
        val url = "https://example.test/api/v1/artifacts?path=workspace%2Freports%2Fpage.html"
        val path = "/artifact/workspace/reports/photo.png"
        assertNull(htmlResourceUrl("http://html-preview.luckyagent.invalid$path", url))
        assertNull(htmlResourceUrl("https://html-preview.luckyagent.invalid:444$path", url))
        assertNull(htmlResourceUrl("https://user@html-preview.luckyagent.invalid$path", url))
        assertNull(htmlResourceUrl(url, url))
    }

    @Test fun genericDocumentsCannotAcquireArtifactCredentialsThroughRedirects() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(302)
                .addHeader("Location", "/api/v1/artifacts?path=workspace%2Fsecret.html"))
            HtmlResourceLoader(mapOf("X-API-Key" to "sample"), server.url("/").toString()).use { loader ->
                assertBlocked { loader.fetch(server.url("/page.html").toString()) }
            }
            assertEquals(1, server.requestCount)
            assertNull(server.takeRequest().getHeader("X-API-Key"))
        }
    }

    @Test fun artifactRedirectToAnotherDirectoryOrApiRouteIsBlocked() {
        listOf("/api/v1/artifacts?path=uploads%2Fsecret.png", "/api/v1/sessions").forEach { location ->
            MockWebServer().use { server ->
                server.start()
                server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", location))
                HtmlResourceLoader(mapOf("X-API-Key" to "sample"), server.url("/").toString()).use { loader ->
                    assertBlocked { loader.fetch(server.url("/api/v1/artifacts?path=workspace%2Freports%2Fpage.html").toString()) }
                }
                assertEquals(1, server.requestCount)
            }
        }
    }

    @Test fun requestBudgetCoversRedirectHops() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/next.html"))
            HtmlResourceLoader(emptyMap(), server.url("/").toString(), HtmlResourceBudget(maxRequests = 1)).use { loader ->
                assertBlocked { loader.fetch(server.url("/page.html").toString()) }
            }
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun totalResourceBudgetStaysExhaustedAfterAnOversizedResponse() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody("1234"))
            server.enqueue(MockResponse().setBody("5678"))
            HtmlResourceLoader(emptyMap(), server.url("/").toString(), HtmlResourceBudget(maxBytes = 6)).use { loader ->
                loader.fetch(server.url("/one.png").toString())
                assertBlocked { loader.fetch(server.url("/two.png").toString()) }
                assertBlocked { loader.fetch(server.url("/three.png").toString()) }
            }
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun previewResourceScopeCannotBeWidenedByUsingAnAssetAsTheRedirectBase() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/outside.png"))
            val document = server.url("/reports/page.html").toString()
            HtmlResourceLoader(emptyMap(), server.url("/").toString()).use { loader ->
                assertBlocked { loader.fetch(server.url("/reports/photo.png").toString(), scope = HtmlResourceScope(document)) }
            }
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun resourceConcurrencyIsBoundedAcrossParallelFetches() {
        val entered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val workers = Executors.newFixedThreadPool(3)
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val count = active.incrementAndGet()
                    maxActive.updateAndGet { maxOf(it, count) }
                    entered.countDown()
                    try { release.await(5, TimeUnit.SECONDS) }
                    finally { active.decrementAndGet() }
                    return MockResponse().setBody("ok")
                }
            }
            server.start()
            HtmlResourceLoader(emptyMap(), server.url("/").toString(), HtmlResourceBudget(maxConcurrent = 2)).use { loader ->
                try {
                    val calls = (1..3).map { i -> workers.submit<String> { String(loader.fetch(server.url("/$i.png").toString()).bytes) } }
                    assertTrue(entered.await(5, TimeUnit.SECONDS))
                    assertEquals(2, server.requestCount)
                    release.countDown()
                    calls.forEach { assertEquals("ok", it.get(5, TimeUnit.SECONDS)) }
                    assertEquals(2, maxActive.get())
                    assertEquals(3, server.requestCount)
                } finally { release.countDown(); workers.shutdownNow() }
            }
        }
    }

    @Test fun duplicateArtifactPathParametersCannotWidenTheCredentialScope() {
        val url = "https://example.test/api/v1/artifacts?path=workspace%2Freports%2Fpage.html&path=uploads%2Fsecret.html"
        assertFalse(isArtifactResourceUrl(url, "https://example.test"))
        assertFalse(HtmlResourceScope(url).allows(url))
    }

    @Test fun sandboxThemeAndBridgePreserveCspAndRewriteExternalImagesOnlyWhenEnabled() {
        val tokens = HtmlThemeTokens(
            isDark = true,
            bg = "#1A1B16",
            surface = "#23241E",
            surfaceAlt = "#23241E",
            text = "#ECEFDF",
            textSecondary = "#C2C6B5",
            textMuted = "#A0A395",
            border = "#3C3E35",
            borderStrong = "#888B7E",
            accent = "#9FCE53",
            onAccent = "#16190F",
            accentSoft = "#314029",
            clay = "#E58C6D",
            onClay = "#1C100C",
            success = "#7DCA83",
            warning = "#E8AE63",
            danger = "#ED7D7B",
            info = "#75B8E6",
            series = listOf("#E58C6D", "#6BC7B0"),
        )
        val source = "<img id='pub' src='https://cdn.example.com/a.png' srcset='https://cdn.example.com/2x.png 2x'><img id='priv' src='https://127.0.0.1/secret.png'><img id='clear' src='http://cdn.example.com/c.png'><script>window.LuckyOpenUi.getTheme()</script>"
        val html = htmlPreviewDocument(
            source = source,
            resourceBaseUrl = "",
            inline = true,
            themeTokens = tokens,
            allowExternalImages = true,
            enableOpenUiBridge = true,
        )
        val doc = Jsoup.parse(html)
        val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("img-src 'self' data: blob:"))
        val pubSrc = doc.selectFirst("#pub")!!.attr("src")
        assertTrue(pubSrc.startsWith("${HTML_PREVIEW_ORIGIN}ext-img?url="))
        assertEquals("https://cdn.example.com/a.png", parseExternalImageProxyUrl(pubSrc))
        assertFalse(doc.selectFirst("#pub")!!.hasAttr("srcset"))
        assertFalse(doc.selectFirst("#priv")!!.hasAttr("src"))
        assertFalse(doc.selectFirst("#clear")!!.hasAttr("src"))
        val scripts = doc.select("script")
        assertTrue(scripts.first()!!.data().contains("window.LuckyOpenUi"))
        assertTrue(scripts.first()!!.data().contains("ResizeObserver"))
        val styles = doc.select("style").last()!!.data()
        assertTrue(styles.contains("--lucky-accent:#9FCE53"))
        assertTrue(styles.contains(OPEN_UI_DIFF_CSS.trim()))

        // Even when author places <script> before <meta name="viewport"> in <head>, shim comes first.
        val headOrderSource = "<html><head><script>window.early=window.LuckyOpenUi.getTheme()</script><meta name='viewport' content='width=device-width'></head><body><p>ok</p></body></html>"
        val headOrderDoc = Jsoup.parse(
            htmlPreviewDocument(
                source = headOrderSource,
                resourceBaseUrl = "",
                inline = true,
                themeTokens = tokens,
                enableOpenUiBridge = true,
            ),
        )
        val orderedScripts = headOrderDoc.head().select("script")
        assertEquals(2, orderedScripts.size)
        assertTrue(orderedScripts[0].data().contains("window.LuckyOpenUi"))
        assertTrue(orderedScripts[1].data().contains("window.early"))
    }

    @Test fun externalImageUrlValidationBlocksPrivateAndNonHttpsTargets() {
        assertTrue(isPublicExternalImageUrl("https://cdn.example.com/photo.png"))
        assertTrue(isPublicExternalImageUrl("https://93.184.216.34/photo.png"))
        assertFalse(isPublicExternalImageUrl("http://cdn.example.com/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://user:pass@cdn.example.com/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://localhost/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://printer.local/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://127.0.0.1/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://10.0.0.5/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://172.16.4.2/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://192.168.1.1/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(isPublicExternalImageUrl("https://100.64.0.1/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://[::1]/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://[fc00::1]/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://[fe80::1]/photo.png"))
        assertFalse(isPublicExternalImageUrl("https://[::ffff:127.0.0.1]/photo.png"))
        assertNull(parseExternalImageProxyUrl("${HTML_PREVIEW_ORIGIN}ext-img?url=https%3A%2F%2Fcdn.example.com%2Fa.png&url=https%3A%2F%2Fcdn.example.com%2Fb.png"))
    }

    @Test fun externalImageProxyBlocksSsrfDnsBeforeAnyNetworkRequest() {
        listOf("127.0.0.1", "10.0.0.1", "169.254.169.254", "100.64.0.1", "224.0.0.1", "::1", "fc00::1").forEach { ip ->
            val dnsLookups = AtomicInteger(0)
            val loader = HtmlResourceLoader(
                headers = mapOf("Authorization" to "Bearer secret", "X-API-Key" to "secret"),
                authBaseUrl = "https://api.example.test",
                dns = object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        dnsLookups.incrementAndGet()
                        return listOf(InetAddress.getByName(ip))
                    }
                },
            )
            assertBlocked { loader.fetchExternalImage("https://cdn.example.com/photo.png") }
            assertEquals(1, dnsLookups.get())
            loader.close()
        }
    }

    @Test fun externalImageProxyStripsHeadersValidatesMagicBytesEnforcesRedirectsAndCaches() {
        val pngBytes = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        )
        assertEquals("image/png", sniffRasterImageMime(pngBytes))
        assertNull(sniffRasterImageMime("<svg xmlns='http://www.w3.org/2000/svg'></svg>".toByteArray()))
        assertNull(sniffRasterImageMime("<html><body>nope</body></html>".toByteArray()))

        val callCount = AtomicInteger(0)
        val observedHeaders = mutableListOf<String?>()
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                observedHeaders += req.header("Authorization")
                observedHeaders += req.header("X-API-Key")
                observedHeaders += req.header("Referer")
                observedHeaders += req.header("Cookie")
                val n = callCount.incrementAndGet()
                when (req.url.encodedPath) {
                    "/redirect-1" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(302).message("Found")
                        .header("Location", "https://cdn.example.com/redirect-2")
                        .body(ByteArray(0).toResponseBody("text/plain".toMediaType())).build()
                    "/redirect-2" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(302).message("Found")
                        .header("Location", "https://cdn.example.com/final.png")
                        .body(ByteArray(0).toResponseBody("text/plain".toMediaType())).build()
                    "/final.png" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(pngBytes.toResponseBody("image/png".toMediaType())).build()
                    "/svg" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body("<svg/>".toResponseBody("image/svg+xml".toMediaType())).build()
                    "/fake-png" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body("<html>evil</html>".toResponseBody("image/png".toMediaType())).build()
                    "/loop-hop" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(302).message("Found")
                        .header("Location", "https://127.0.0.1/private.png")
                        .body(ByteArray(0).toResponseBody("text/plain".toMediaType())).build()
                    "/too-many" -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(302).message("Found")
                        .header("Location", "https://cdn.example.com/too-many?n=$n")
                        .body(ByteArray(0).toResponseBody("text/plain".toMediaType())).build()
                    else -> Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(pngBytes.toResponseBody("image/png".toMediaType())).build()
                }
            })
            .build()

        HtmlResourceLoader(
            headers = mapOf("Authorization" to "Bearer secret", "X-API-Key" to "secret"),
            authBaseUrl = "https://api.example.test",
            externalImageClient = client,
        ).use { loader ->
            val first = loader.fetchExternalImage("https://cdn.example.com/redirect-1")
            assertEquals("image/png", first.mimeType)
            assertArrayEquals(pngBytes, first.bytes)
            assertEquals(3, callCount.get())
            assertTrue(observedHeaders.all { it == null })

            // Second fetch hits bounded 4 MB LRU cache without extra network calls
            val cached = loader.fetchExternalImage("https://cdn.example.com/redirect-1")
            assertArrayEquals(pngBytes, cached.bytes)
            assertEquals(3, callCount.get())

            // Rejects SVG, HTML disguised as PNG, redirect to loopback, and >4 redirects
            assertBlocked { loader.fetchExternalImage("https://cdn.example.com/svg") }
            assertBlocked { loader.fetchExternalImage("https://cdn.example.com/fake-png") }
            assertBlocked { loader.fetchExternalImage("https://cdn.example.com/loop-hop") }
            assertBlocked { loader.fetchExternalImage("https://cdn.example.com/too-many") }
        }
    }

    private fun assertBlocked(action: () -> Unit) {
        try { action(); fail("Expected the resource policy or budget to block loading") }
        catch (_: IOException) { }
    }

    @Test fun sandboxShimEnforcesViewportDebounceDragSuppressionAndBridgeContracts() {
        val source = "<html><head><meta name='viewport' content='width=1200'></head><body><p>ok</p></body></html>"
        val html = htmlPreviewDocument(
            source = source,
            resourceBaseUrl = "",
            inline = true,
            enableOpenUiBridge = true,
        )
        val doc = Jsoup.parse(html)
        val viewports = doc.select("meta[name=viewport]")
        assertEquals(1, viewports.size)
        assertEquals("width=device-width, initial-scale=1", viewports.single().attr("content"))

        val shim = doc.head().selectFirst("script")!!.data()
        assertTrue(shim.contains("canSendAction"))
        assertTrue(shim.contains("if(typeof window.sendAction==='undefined')"))
        assertTrue(shim.contains("return window.LuckyOpenUi.sendAction(action);"))
        val plainPreview = Jsoup.parse(htmlPreviewDocument(source, "", inline = true, enableOpenUiBridge = false))
        assertFalse(plainPreview.select("script").any { it.data().contains("window.sendAction=function") })
        assertTrue(shim.contains("cloneJson"))
        assertTrue(shim.contains("__luckyOpenUiFlushState"))
        assertTrue(shim.contains("setTouchCapture"))
        assertTrue(shim.contains("140"))
        assertTrue(shim.contains("{childList:true,subtree:true}"))
        assertTrue(shim.contains("Math.abs(h-lastHeight)>=2"))
        assertFalse(shim.contains("attributes:true"))
        assertFalse(shim.contains("characterData:true"))
        assertFalse(shim.contains("bottom+8"))
    }

    @Test fun malformedWidgetActionsAreRejectedWithVisibleFeedbackAndNeverDispatched() {
        val notices = mutableListOf<String>()
        val actions = mutableListOf<OpenUiAction>()
        val bridge = LuckyOpenUiBridge(
            treeId = "t", nodeId = "widget", readState = { null }, writeState = { true },
            canSendActionCheck = { true }, isMainThread = { true },
            onNotice = { notices += it }, onAction = { actions += it; true },
        )
        for (invalid in listOf(null, "", "arbitrary free text", "[]")) {
            assertFalse(bridge.sendAction(invalid))
        }
        assertEquals(4, notices.size)
        assertTrue(notices.all { it.contains("格式无效") })
        assertTrue(actions.isEmpty())
        assertTrue(bridge.sendAction("""{"widget_id":"widget","action_id":"choose","label":"Synthetic"}"""))
        assertEquals("choose", actions.single().actionId)
        assertEquals("Synthetic", actions.single().values["label"])
    }

    @Test fun expiredActionCannotRunWhenMainResumesOrDuplicateARetry() {
        val jobs = ArrayDeque<Runnable>()
        var actions = 0
        var main = false
        val raw = """{"operation":"step"}"""
        val bridge = LuckyOpenUiBridge(
            treeId = "t", nodeId = "w", readState = { null }, writeState = { true },
            canSendActionCheck = { true }, onAction = { actions++; true },
            isMainThread = { main }, postToMain = { jobs.addLast(it); true },
            actionTimeoutMs = 0,
        )
        assertFalse(bridge.sendAction(raw))
        assertEquals(1, jobs.size)
        main = true
        assertTrue(bridge.sendAction(raw))
        jobs.removeFirst().run()
        assertEquals(1, actions)
    }

    @Test fun interruptedWaitCannotInviteARetryOfAnAlreadyStartedAction() {
        val started = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val worker = Executors.newSingleThreadExecutor()
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val raw = """{"operation":"step"}"""
        try {
            val bridge = LuckyOpenUiBridge(
                treeId = "t", nodeId = "w", readState = { null }, writeState = { true },
                canSendActionCheck = { true }, isMainThread = { false },
                onAction = {
                    calls.incrementAndGet()
                    started.countDown()
                    release.await(5, java.util.concurrent.TimeUnit.SECONDS)
                },
                postToMain = { task ->
                    worker.execute(task)
                    check(started.await(2, java.util.concurrent.TimeUnit.SECONDS))
                    Thread.currentThread().interrupt()
                    true
                },
            )
            assertTrue(bridge.sendAction(raw))
            assertTrue(Thread.interrupted())
            assertFalse(bridge.sendAction(raw))
            release.countDown()
            worker.submit {}.get(2, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(1, calls.get())
        } finally {
            Thread.interrupted()
            release.countDown()
            worker.shutdownNow()
        }
    }

    @Test fun queuedActionRechecksPermissionAndDocumentBeforeDispatch() {
        var calls = 0
        lateinit var bridge: LuckyOpenUiBridge
        for (retire in listOf(false, true)) {
            var allowed = true
            bridge = LuckyOpenUiBridge(
                treeId = "t", nodeId = "w", readState = { null }, writeState = { true },
                canSendActionCheck = { allowed }, onAction = { calls++; true },
                isMainThread = { false }, postToMain = { task ->
                    if (retire) bridge.invalidateDocument() else allowed = false
                    task.run()
                    true
                },
            )
            assertFalse(bridge.sendAction("""{"operation":"step"}"""))
        }
        assertEquals(0, calls)
    }

    @Test fun luckyOpenUiBridgeSyncsSendActionResultEnforcesUtf8CapAndReportsBlockReason() {
        val notices = mutableListOf<String>()
        var stored: String? = null
        var allowed = true
        var actionResult = true
        val worker = Executors.newSingleThreadExecutor()
        try {
            val bridge = LuckyOpenUiBridge(
                treeId = "t1",
                nodeId = "w1",
                readState = { stored },
                writeState = { raw -> stored = raw; true },
                canSendActionCheck = { allowed },
                blockReason = { "未连接服务器，无法发送" },
                onAction = { actionResult },
                onNotice = { notices += it },
                isMainThread = { false },
                postToMain = { task ->
                    worker.execute(task)
                    true
                },
            )

            assertTrue(bridge.canSendAction())
            assertTrue(bridge.saveState("""{"ok":1}"""))
            assertEquals("""{"ok":1}""", bridge.restoreState())

            // 25_000 CJK chars = 75_000 UTF-8 bytes (> 64 KB), even though length < 65_536
            val cjkOver64Kb = "\"${"中".repeat(25_000)}\""
            assertFalse(bridge.saveState(cjkOver64Kb))
            assertEquals("""{"ok":1}""", bridge.restoreState())

            // Synchronous off-main-thread sendAction reflects false & true from main thread
            actionResult = false
            assertFalse(bridge.sendAction("""{"operation":"step"}"""))
            actionResult = true
            assertTrue(bridge.sendAction("""{"operation":"step"}"""))

            // Blocked sendAction surfaces blockReason via onNotice
            allowed = false
            assertFalse(bridge.canSendAction())
            assertFalse(bridge.sendAction("""{"operation":"step"}"""))
            val deadline = System.currentTimeMillis() + 2_000
            while (notices.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertEquals(listOf("未连接服务器，无法发送"), notices)
        } finally {
            worker.shutdownNow()
        }
    }

    @Test fun sandboxDialogAuthBaseUrlDoesNotFallBackToUntrustedNodeBaseUrl() {
        val tokens = HtmlThemeTokens(
            isDark = false, bg = "#FFFFFF", surface = "#FFFFFF", surfaceAlt = "#F5F5F5",
            text = "#111111", textSecondary = "#555555", textMuted = "#888888",
            border = "#DDDDDD", borderStrong = "#BBBBBB", accent = "#336699", onAccent = "#FFFFFF",
            accentSoft = "#E5EEF7", clay = "#CC6644", onClay = "#FFFFFF",
            success = "#2E7D32", warning = "#ED6C02", danger = "#D32F2F", info = "#0288D1",
            series = listOf("#CC6644"),
        )
        val config = OpenUiSandboxDialogConfig(
            treeId = "t1",
            nodeId = "w1",
            authBaseUrl = "",
            themeTokens = tokens,
            allowExternalImages = false,
            dataPatch = null,
            initialState = null,
            canSendAction = false,
            actionBlockReason = null,
            readWidgetState = { null },
            writeWidgetState = { _, _ -> false },
            onStructuredAction = { false },
        )
        val untrustedBaseUrl = "https://evil.test/"
        val resolvedAuthBase = resolveDialogAuthBaseUrl(config.authBaseUrl, untrustedBaseUrl)
        assertEquals("", resolvedAuthBase)
        assertFalse(isArtifactResourceUrl("https://evil.test/api/v1/artifacts?path=workspace%2Fsecret.html", resolvedAuthBase))
        assertEquals(untrustedBaseUrl, resolveDialogAuthBaseUrl(null, untrustedBaseUrl))

        MockWebServer().use { evil ->
            evil.start()
            evil.enqueue(MockResponse().setBody("ok"))
            HtmlResourceLoader(
                headers = mapOf("Authorization" to "Bearer secret", "X-API-Key" to "secret"),
                authBaseUrl = resolveDialogAuthBaseUrl(config.authBaseUrl, evil.url("/").toString()),
            ).use { loader ->
                loader.fetch(evil.url("/api/v1/artifacts?path=workspace%2Fpage.html").toString())
                val req = evil.takeRequest()
                assertNull(req.getHeader("Authorization"))
            assertNull(req.getHeader("X-API-Key"))
            }
        }
    }

    @Test fun htmlPreviewDocumentStampsDataThemeAndExposesAsyncInvokeShim() {
        val darkTokens = HtmlThemeTokens(
            isDark = true, bg = "#1A1B16", surface = "#23241E", surfaceAlt = "#23241E",
            text = "#ECEFDF", textSecondary = "#C2C6B5", textMuted = "#A0A395",
            border = "#3C3E35", borderStrong = "#888B7E", accent = "#9FCE53", onAccent = "#16190F",
            accentSoft = "#314029", clay = "#E58C6D", onClay = "#1C100C",
            success = "#7DCA83", warning = "#E8AE63", danger = "#ED7D7B", info = "#75B8E6",
            series = listOf("#E58C6D"),
        )
        val darkDoc = Jsoup.parse(
            htmlPreviewDocument(
                source = "<p>hello</p>",
                resourceBaseUrl = "",
                themeTokens = darkTokens,
                enableOpenUiBridge = true,
            ),
        )
        assertEquals("dark", darkDoc.selectFirst("html")!!.attr("data-theme"))
        val lightDoc = Jsoup.parse(
            htmlPreviewDocument(
                source = "<p>hello</p>",
                resourceBaseUrl = "",
                themeTokens = darkTokens.copy(isDark = false),
                enableOpenUiBridge = true,
            ),
        )
        assertEquals("light", lightDoc.selectFirst("html")!!.attr("data-theme"))

        val csp = darkDoc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("worker-src 'none'"))

        val shim = darkDoc.head().selectFirst("script")!!.data()
        assertTrue(shim.contains("__luckyOpenUiPending"))
        assertTrue(shim.contains("__luckyOpenUiResolveInvoke"))
        assertTrue(shim.contains("invoke:function(op,params)"))
        assertTrue(shim.contains("30000"))

        val okScript = buildResolveInvokeJs("c_1\"alert(1)", Result.success("""{"ok":true}"""))
        assertTrue(okScript.startsWith("window.__luckyOpenUiResolveInvoke&&window.__luckyOpenUiResolveInvoke("))
        assertTrue(okScript.contains("true"))
        val errScript = buildResolveInvokeJs("c_2", Result.failure(IllegalArgumentException("bad \"op\"")))
        assertTrue(errScript.contains("false"))
        assertTrue(errScript.contains("bad \\\"op\\\""))
    }

    @Test fun writesCheckCurrentPolicyAndIgnoreRepliesForReplacedDocuments() {
        var allowed = false
        var pending: ((Result<String>) -> Unit)? = null
        val results = mutableListOf<Result<String>>()
        val bridge = LuckyOpenUiBridge(
            treeId = "tree", nodeId = "widget", readState = { null }, writeState = { true },
            canSendActionCheck = { allowed }, onAction = { true }, isMainThread = { true }, postToMain = { true },
            onInvoke = { _, _, reply -> pending = reply },
            resolveInvoke = { _, value -> results += value },
        )
        bridge.invoke("1", "createDeliverableLink", "{}")
        assertTrue(results.single().isFailure)
        assertTrue(pending == null)
        allowed = true
        bridge.invoke("2", "createDeliverableLink", "{}")
        bridge.invalidateDocument()
        checkNotNull(pending)(Result.success("old"))
        assertEquals(1, results.size)
        pending = null
        bridge.invoke("3", "createDeliverableLink", "{}")
        assertTrue(pending == null)
        assertFalse(bridge.sendAction("""{"operation":"createDeliverableLink"}"""))
    }

    @Test fun luckyOpenUiBridgeInvokeValidatesLimitsEnforcesConcurrencyAndDeliversAsync() {
        val settled = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Result<String>>>()
        val pendingReplies = java.util.concurrent.CopyOnWriteArrayList<(Result<String>) -> Unit>()
        val worker = Executors.newSingleThreadExecutor()
        try {
            val bridge = LuckyOpenUiBridge(
                treeId = "t1",
                nodeId = "w1",
                readState = { null },
                writeState = { true },
                canSendActionCheck = { true },
                onAction = { true },
                isMainThread = { false },
                postToMain = { task ->
                    worker.execute(task)
                    true
                },
                onInvoke = { op, _, reply ->
                    if (op == "sync.fast") {
                        reply(Result.success("""{"op":"$op"}"""))
                    } else {
                        pendingReplies += reply
                    }
                },
                resolveInvoke = { callId, result ->
                    settled += (callId to result)
                },
            )

            // Reject blank callId, blank op, and > 32 KB UTF-8 payload
            bridge.invoke("", "models.list", "{}")
            bridge.invoke("c1", "   ", "{}")
            bridge.invoke("c2", "models.list", "\"${"中".repeat(12_000)}\"")

            val validationDeadline = System.currentTimeMillis() + 2_000
            while (settled.size < 3 && System.currentTimeMillis() < validationDeadline) {
                Thread.sleep(10)
            }
            assertEquals(3, settled.size)
            assertTrue(settled.all { it.second.isFailure })
            settled.clear()

            // Fill 16 in-flight slots; 17th must be rejected immediately
            for (i in 1..16) {
                bridge.invoke("hold_$i", "logs.query", "{}")
            }
            val waitDispatched = System.currentTimeMillis() + 2_000
            while (pendingReplies.size < 16 && System.currentTimeMillis() < waitDispatched) {
                Thread.sleep(10)
            }
            assertEquals(16, pendingReplies.size)

            bridge.invoke("overflow_17", "logs.query", "{}")
            val waitOverflow = System.currentTimeMillis() + 2_000
            while (settled.isEmpty() && System.currentTimeMillis() < waitOverflow) {
                Thread.sleep(10)
            }
            assertEquals("overflow_17", settled.single().first)
            assertTrue(settled.single().second.isFailure)
            settled.clear()

            // Settle one slot and verify new invoke succeeds
            pendingReplies.removeAt(0)(Result.success("""{"entries":[]}"""))
            bridge.invoke("fast_after_free", "sync.fast", "{}")
            val waitFast = System.currentTimeMillis() + 2_000
            while (settled.size < 2 && System.currentTimeMillis() < waitFast) {
                Thread.sleep(10)
            }
            assertTrue(settled.any { it.first == "hold_1" && it.second.isSuccess })
            assertTrue(settled.any { it.first == "fast_after_free" && it.second.getOrNull() == """{"op":"sync.fast"}""" })

            // Clean up remaining pending replies
            pendingReplies.forEach { it(Result.success("{}")) }
        } finally {
            worker.shutdownNow()
        }
    }

    @Test fun editorialBaseCssUsesZeroSpecificityAndPreservesCsp() {
        val source = "<!doctype html><html><head><style>body{font-size:18px;line-height:1.8}</style></head><body><button>Go</button></body></html>"
        val inlineDoc = Jsoup.parse(
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = "",
                inline = true,
                enableOpenUiBridge = true,
            ),
        )
        assertTrue(inlineDoc.selectFirst("style")!!.data().contains("font-size:18px;line-height:1.8"))
        val injectedInlineStyle = inlineDoc.select("style").last()!!.data()
        assertTrue(
            injectedInlineStyle.contains(
                ":where(body){font-size:14px;line-height:1.6;-webkit-font-smoothing:antialiased;text-rendering:optimizeLegibility;font-variant-numeric:tabular-nums}",
            ),
        )
        assertTrue(injectedInlineStyle.contains(":where(*,::before,::after){box-sizing:border-box}"))
        assertTrue(injectedInlineStyle.contains(":where(button,input,select,textarea){font:inherit;color:inherit}"))
        assertTrue(injectedInlineStyle.contains("height:auto!important"))

        val csp = inlineDoc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("worker-src 'none'"))
        assertTrue(csp.contains("default-src 'none'"))
        assertTrue(csp.contains("base-uri 'self'"))

        val fullDoc = Jsoup.parse(htmlPreviewDocument(source = source, resourceBaseUrl = "", inline = false))
        val injectedFullStyle = fullDoc.select("style").last()!!.data()
        assertTrue(injectedFullStyle.contains(":where(body){font-size:14px;line-height:1.6"))
        assertFalse(injectedFullStyle.contains("height:auto!important"))
    }

    @Test fun parseBundledFontResourceIdResolvesKnownFontsAndRejectsUnsafeUrls() {
        assertEquals(R.font.clover_wenkai_regular, parseBundledFontResourceId(HTML_FONT_REGULAR_URL))
        assertEquals(R.font.clover_wenkai_medium, parseBundledFontResourceId(HTML_FONT_MEDIUM_URL))

        listOf(
            // Path traversal and encoded traversal
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/../_lucky_fonts/clover_wenkai_regular.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/%2e%2e/_lucky_fonts/clover_wenkai_regular.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/%2E%2E/_lucky_fonts/clover_wenkai_medium.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/./clover_wenkai_regular.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts\\clover_wenkai_regular.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts%5cclover_wenkai_regular.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts%2fclover_wenkai_regular.ttf",
            // Wrong origin / scheme / port
            "http://html-preview.luckyagent.invalid/_lucky_fonts/clover_wenkai_regular.ttf",
            "https://html-preview.luckyagent.invalid:444/_lucky_fonts/clover_wenkai_regular.ttf",
            "https://evil.test/_lucky_fonts/clover_wenkai_regular.ttf",
            // Userinfo
            "https://user@html-preview.luckyagent.invalid/_lucky_fonts/clover_wenkai_regular.ttf",
            "https://user:pass@html-preview.luckyagent.invalid/_lucky_fonts/clover_wenkai_medium.ttf",
            // Query / fragment smuggling
            "${HTML_FONT_REGULAR_URL}?v=1",
            "${HTML_FONT_REGULAR_URL}?",
            "${HTML_FONT_MEDIUM_URL}#frag",
            // Unknown or extra path segments
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/unknown.ttf",
            "${HTML_PREVIEW_ORIGIN}_lucky_fonts/",
            "${HTML_PREVIEW_ORIGIN}other/clover_wenkai_regular.ttf",
            "${HTML_FONT_REGULAR_URL}/extra",
            " $HTML_FONT_REGULAR_URL",
            "",
        ).forEach { invalid ->
            assertNull("Expected null for $invalid", parseBundledFontResourceId(invalid))
        }
    }

    private fun sampleThemeTokens(fontFamily: String = FONT_FAMILY_WENKAI) = HtmlThemeTokens(
        isDark = false,
        bg = "#F7F6F1",
        surface = "#FFFFFF",
        surfaceAlt = "#EFECE3",
        text = "#1E2019",
        textSecondary = "#595D4F",
        textMuted = "#8A8E80",
        border = "#DDDAD0",
        borderStrong = "#B7B3A6",
        accent = "#5D8A2F",
        onAccent = "#FFFFFF",
        accentSoft = "#E6F0D8",
        clay = "#C96A4B",
        onClay = "#FFFFFF",
        success = "#2E7D32",
        warning = "#ED6C02",
        danger = "#D32F2F",
        info = "#0288D1",
        series = listOf("#C96A4B"),
        fontFamily = fontFamily,
    )

    @Test fun htmlPreviewDocumentWithWenkaiInjectsFontFaceTokensAndPreservesCsp() {
        val tokens = sampleThemeTokens(FONT_FAMILY_WENKAI)
        val html = htmlPreviewDocument(
            source = "<p>hello</p><code>x</code>",
            resourceBaseUrl = "",
            inline = true,
            themeTokens = tokens,
            enableOpenUiBridge = true,
        )
        val doc = Jsoup.parse(html)
        val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("font-src 'self' data:"))
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("default-src 'none'"))

        val injectedStyle = doc.select("style").last()!!.data()
        assertTrue(
            injectedStyle.contains(
                "@font-face{font-family:'CloverWenKai';src:url('$HTML_FONT_REGULAR_URL') format('truetype');font-weight:100 499;font-style:normal;font-display:swap}",
            ),
        )
        assertTrue(
            injectedStyle.contains(
                "@font-face{font-family:'CloverWenKai';src:url('$HTML_FONT_MEDIUM_URL') format('truetype');font-weight:500 900;font-style:normal;font-display:swap}",
            ),
        )
        val expectedWenkaiStack = "'CloverWenKai','Noto Serif CJK SC',system-ui,-apple-system,sans-serif"
        val expectedMonoStack = "ui-monospace,'SFMono-Regular',Menlo,Consolas,monospace"
        assertTrue(injectedStyle.contains("--font-body:$expectedWenkaiStack;"))
        assertTrue(injectedStyle.contains("--lucky-font-body:$expectedWenkaiStack;"))
        assertTrue(injectedStyle.contains("--font-mono:$expectedMonoStack;"))
        assertTrue(injectedStyle.contains("--lucky-font-mono:$expectedMonoStack;"))
        assertTrue(injectedStyle.contains("body{color:var(--lucky-text);font-family:var(--lucky-font-body)}"))
        assertTrue(injectedStyle.contains(":where(code,pre,kbd,samp){font-family:var(--lucky-font-mono)}"))

        val json = Json.parseToJsonElement(tokens.toJsonString()).jsonObject
        assertEquals(FONT_FAMILY_WENKAI, json["fontFamily"]!!.jsonPrimitive.content)
        assertEquals(expectedWenkaiStack, json["fontBody"]!!.jsonPrimitive.content)
    }

    @Test fun htmlPreviewDocumentWithSansSerifAndMonoOmitsWenkaiFontFaceAndUsesMatchingStack() {
        val sansTokens = sampleThemeTokens(FONT_FAMILY_SANS)
        val sansDoc = Jsoup.parse(htmlPreviewDocument("<p>sans</p>", "", themeTokens = sansTokens))
        val sansStyle = sansDoc.select("style").last()!!.data()
        assertFalse(sansStyle.contains("@font-face"))
        assertFalse(sansStyle.contains("CloverWenKai"))
        val expectedSansStack = "system-ui,-apple-system,'Noto Sans CJK SC',sans-serif"
        assertTrue(sansStyle.contains("--lucky-font-body:$expectedSansStack;"))
        assertTrue(sansStyle.contains("body{color:var(--lucky-text);font-family:var(--lucky-font-body)}"))
        val sansJson = Json.parseToJsonElement(sansTokens.toJsonString()).jsonObject
        assertEquals(FONT_FAMILY_SANS, sansJson["fontFamily"]!!.jsonPrimitive.content)
        assertEquals(expectedSansStack, sansJson["fontBody"]!!.jsonPrimitive.content)

        val serifTokens = sampleThemeTokens(FONT_FAMILY_SERIF)
        val serifDoc = Jsoup.parse(htmlPreviewDocument("<p>serif</p>", "", themeTokens = serifTokens))
        val serifStyle = serifDoc.select("style").last()!!.data()
        assertFalse(serifStyle.contains("@font-face"))
        assertFalse(serifStyle.contains("CloverWenKai"))
        val expectedSerifStack = "'Noto Serif CJK SC',Georgia,serif"
        assertTrue(serifStyle.contains("--lucky-font-body:$expectedSerifStack;"))
        val serifJson = Json.parseToJsonElement(serifTokens.toJsonString()).jsonObject
        assertEquals(FONT_FAMILY_SERIF, serifJson["fontFamily"]!!.jsonPrimitive.content)
        assertEquals(expectedSerifStack, serifJson["fontBody"]!!.jsonPrimitive.content)

        val monoTokens = sampleThemeTokens(FONT_FAMILY_MONO)
        val monoDoc = Jsoup.parse(htmlPreviewDocument("<p>mono</p>", "", themeTokens = monoTokens))
        val monoStyle = monoDoc.select("style").last()!!.data()
        assertFalse(monoStyle.contains("@font-face"))
        val expectedMonoStack = "ui-monospace,'SFMono-Regular',Menlo,Consolas,monospace"
        assertTrue(monoStyle.contains("--lucky-font-body:$expectedMonoStack;"))
    }

    @Test fun openUiBridgeShimReMeasuresAfterFontsReadyWithoutRelaxingCsp() {
        val html = htmlPreviewDocument(
            source = "<p>hello</p>",
            resourceBaseUrl = "",
            inline = true,
            themeTokens = sampleThemeTokens(FONT_FAMILY_WENKAI),
            enableOpenUiBridge = true,
        )
        val doc = Jsoup.parse(html)
        val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))
        assertTrue(csp.contains("default-src 'none'"))
        assertTrue(csp.contains("font-src 'self' data:"))

        val shim = doc.head().selectFirst("script")!!.data()
        assertTrue(shim.contains("if(document.fonts&&document.fonts.ready){document.fonts.ready.then(scheduleHeight);}"))
    }

    @Test fun luckyOpenUiBridgeReportsInFlightCountOnSuccessFailureAndIgnoresAfterRetirement() {
        val counts = mutableListOf<Int>()
        val results = mutableListOf<Pair<String, Result<String>>>()
        val pending = mutableMapOf<String, (Result<String>) -> Unit>()
        var nextKey = 0
        val bridge = LuckyOpenUiBridge(
            treeId = "t1",
            nodeId = "w1",
            readState = { null },
            writeState = { true },
            canSendActionCheck = { true },
            onAction = { true },
            isMainThread = { true },
            postToMain = { task ->
                task.run()
                true
            },
            onInvoke = { _, _, reply ->
                pending["req_${++nextKey}"] = reply
            },
            resolveInvoke = { callId, result ->
                results += callId to result
            },
            onInFlightCountChanged = { count ->
                counts += count
            },
        )

        // Synchronous validation error before incrementing does not emit count changes.
        bridge.invoke("bad_op", "   ", "{}")
        assertTrue(counts.isEmpty())
        assertEquals(1, results.size)
        assertTrue(results.single().second.isFailure)
        results.clear()

        // Success reply: 1 -> 0
        bridge.invoke("c1", "models.list", "{}")
        assertEquals(listOf(1), counts)
        pending.remove("req_1")!!.invoke(Result.success("""{"ok":true}"""))
        assertEquals(listOf(1, 0), counts)
        assertEquals("c1", results.single().first)
        assertTrue(results.single().second.isSuccess)

        // Duplicate reply does not emit another count or go negative.
        bridge.invoke("c2", "models.list", "{}")
        assertEquals(listOf(1, 0, 1), counts)
        val failReply = pending.remove("req_2")!!
        failReply(Result.failure(IllegalStateException("boom")))
        failReply(Result.failure(IllegalStateException("duplicate")))
        assertEquals(listOf(1, 0, 1, 0), counts)
        assertEquals("c2", results.last().first)
        assertTrue(results.last().second.isFailure)

        // Retirement suppresses any subsequent notifications and resolves.
        bridge.invoke("c3", "models.list", "{}")
        assertEquals(listOf(1, 0, 1, 0, 1), counts)
        val retiredReply = pending.remove("req_3")!!
        bridge.invalidateDocument()
        retiredReply(Result.success("""{"late":true}"""))
        bridge.invoke("c4", "models.list", "{}")
        assertEquals(listOf(1, 0, 1, 0, 1), counts)
        assertEquals(2, results.size)
    }

    @Test fun luckyOpenUiBridgeDispatchesInFlightCountOnMainThreadAndCleansUpWhenPostFails() {
        val counts = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val pendingReplies = java.util.concurrent.CopyOnWriteArrayList<(Result<String>) -> Unit>()
        val worker = Executors.newSingleThreadExecutor()
        try {
            val bridge = LuckyOpenUiBridge(
                treeId = "t1",
                nodeId = "w1",
                readState = { null },
                writeState = { true },
                canSendActionCheck = { true },
                onAction = { true },
                isMainThread = { false },
                postToMain = { task ->
                    worker.execute(task)
                    true
                },
                onInvoke = { _, _, reply ->
                    pendingReplies += reply
                },
                onInFlightCountChanged = { count ->
                    counts += count
                },
            )
            bridge.invoke("async_1", "models.list", "{}")
            val waitStart = System.currentTimeMillis() + 2_000
            while (pendingReplies.isEmpty() && System.currentTimeMillis() < waitStart) {
                Thread.sleep(10)
            }
            assertEquals(1, pendingReplies.size)
            assertEquals(listOf(1), counts.toList())

            pendingReplies.removeAt(0)(Result.success("{}"))
            val waitEnd = System.currentTimeMillis() + 2_000
            while (counts.size < 2 && System.currentTimeMillis() < waitEnd) {
                Thread.sleep(10)
            }
            assertEquals(listOf(1, 0), counts.toList())
        } finally {
            worker.shutdownNow()
        }

        // If postToMain rejects dispatch, inFlightInvokes decrements cleanly back to 0.
        val failCounts = mutableListOf<Int>()
        var dispatchAttempts = 0
        val failingBridge = LuckyOpenUiBridge(
            treeId = "t1",
            nodeId = "w1",
            readState = { null },
            writeState = { true },
            canSendActionCheck = { true },
            onAction = { true },
            isMainThread = { false },
            postToMain = { task ->
                dispatchAttempts += 1
                // Let notify run, reject the dispatch task, then let reply notify run.
                if (dispatchAttempts == 2) {
                    false
                } else {
                    task.run()
                    true
                }
            },
            onInvoke = { _, _, _ -> fail("handler must not run when dispatch post fails") },
            onInFlightCountChanged = { failCounts += it },
        )
        failingBridge.invoke("fail_post", "models.list", "{}")
        assertEquals(listOf(1, 0), failCounts)
    }

    @Test fun openUiInlineHtmlHeightExpandsPastViewportCapUpToSafetyLimit() {
        val viewport = 800f
        assertEquals(48f, openUiInlineHtmlHeight(0, viewport), 0.01f)
        assertEquals(48f, openUiInlineHtmlHeight(-12, viewport), 0.01f)
        assertEquals(24f, openUiInlineHtmlHeight(10, viewport), 0.01f)

        // Expands past the 72% viewport cap used by plain InlineHtmlPreview
        val tallMeasured = 1200
        assertEquals(viewport * 0.72f, inlineHtmlCardHeight(tallMeasured, viewport), 0.01f)
        assertEquals(1200f, openUiInlineHtmlHeight(tallMeasured, viewport), 0.01f)

        // Coerced at OPENUI_INLINE_MAX_HEIGHT_DP safety limit
        assertEquals(4096f, OPENUI_INLINE_MAX_HEIGHT_DP, 0.01f)
        assertEquals(OPENUI_INLINE_MAX_HEIGHT_DP, openUiInlineHtmlHeight(8000, viewport), 0.01f)
    }

    @Test fun openUiInlineDocumentHidesRootVerticalOverflowWhileFullscreenAndPlainInlineKeepScroll() {
        val source = "<p>widget</p>"

        val openUiInline = Jsoup.parse(
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = "",
                inline = true,
                enableOpenUiBridge = true,
            ),
        )
        val openUiInlineStyle = openUiInline.select("style").last()!!.data()
        assertTrue(openUiInlineStyle.contains("html,body{min-height:0!important;height:auto!important;overflow-y:hidden!important}"))
        val csp = openUiInline.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("connect-src 'none'"))

        val plainInline = Jsoup.parse(
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = "",
                inline = true,
                enableOpenUiBridge = false,
            ),
        )
        val plainInlineStyle = plainInline.select("style").last()!!.data()
        assertTrue(plainInlineStyle.contains("html,body{min-height:0!important;height:auto!important}"))
        assertFalse(plainInlineStyle.contains("overflow-y:hidden!important"))

        val openUiFullscreen = Jsoup.parse(
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = "",
                inline = false,
                enableOpenUiBridge = true,
            ),
        )
        val openUiFullscreenStyle = openUiFullscreen.select("style").last()!!.data()
        assertFalse(openUiFullscreenStyle.contains("overflow-y:hidden!important"))
        assertFalse(openUiFullscreenStyle.contains("height:auto!important"))

        val plainFullscreen = Jsoup.parse(
            htmlPreviewDocument(
                source = source,
                resourceBaseUrl = "",
                inline = false,
                enableOpenUiBridge = false,
            ),
        )
        assertFalse(plainFullscreen.select("style").last()!!.data().contains("overflow-y:hidden!important"))
    }

    @Test fun luckyOpenUiBridgeTouchCaptureUpdatesFlagSynchronouslyAndIgnoresRetiredDocument() {
        val flag = AtomicBoolean(false)
        val bridge = LuckyOpenUiBridge(
            treeId = "t1",
            nodeId = "w1",
            readState = { null },
            writeState = { true },
            canSendActionCheck = { true },
            onAction = { true },
            touchCaptured = flag,
            isMainThread = { false },
            postToMain = { error("Touch capture must be available before the next native input event") },
        )

        bridge.setTouchCapture(true)
        assertTrue(flag.get())
        bridge.setTouchCapture(false)
        assertFalse(flag.get())

        bridge.invalidateDocument()
        bridge.setTouchCapture(true)
        assertFalse(flag.get())
    }
}
