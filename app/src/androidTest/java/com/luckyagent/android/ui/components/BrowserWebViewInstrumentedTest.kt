package com.luckyagent.android.ui.components

import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class BrowserWebViewInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    // Respond at the OkHttp boundary. No DNS lookup, external traffic or app connection.
    private val requests = CopyOnWriteArrayList<Request>()
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        requests.add(request)
        val html = """
            <!doctype html><meta charset="utf-8"><title>initial</title>
            <script>
                if (typeof LuckyHtmlBridge === "undefined" && typeof LuckyOpenUiBridge === "undefined") {
                    document.title = "rendered";
                }
            </script>
        """.trimIndent()
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Test")
            .body(html.toResponseBody("text/html; charset=utf-8".toMediaType()))
            .apply {
                when (request.url.encodedPath) {
                    "/redirect" -> code(302).header("Location", "/page")
                    "/unsafe" -> code(302).header("Location", "http://127.0.0.1/")
                    "/missing" -> code(404)
                    else -> code(200)
                }
            }.build()
    }.build()

    @Test fun rendersHttpsAndLargeLocalDocumentInSeparateViewsAcrossHistory() {
        val tab = BrowserTab().apply { draft = "example.org/page"; submit() }
        val file = BrowserEntry.Document.picked("content://test/1", "text/html", "large.html")!!
        val local = ("<!doctype html><!--" + "x".repeat(2_700_000) +
            "--><title>tail</title><script>document.title='unsafe'</script><h1>Body</h1>").toByteArray()
        val completions = CopyOnWriteArrayList<Int>()
        val errors = CopyOnWriteArrayList<String>()
        lateinit var current: WebView
        compose.setContent {
            val revision = tab.revision
            val page = tab.current!!
            key(revision) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        BrowserReaderHost(context).apply {
                            current = attachReader { WebView(context) }!!
                            load(
                                current, tab, page,
                                openDocument = { if (it === file) local.inputStream() else null },
                                onError = { errors.add(it) },
                                onFinished = { completions.add(revision) },
                                loads = BrowserLoads(client),
                            )
                        }
                    },
                    onReset = null,
                    onRelease = { it.releaseReader(false) },
                )
            }
        }
        fun rendered(title: String, javascript: Boolean) {
            val revision = compose.runOnIdle { tab.revision }
            compose.waitUntil(timeoutMillis = 15_000) { errors.isNotEmpty() || revision in completions }
            compose.runOnIdle {
                assertTrue(errors.toString(), errors.isEmpty())
                assertEquals(title, current.title)
                assertEquals(javascript, current.settings.javaScriptEnabled)
                assertFalse(current.settings.allowContentAccess)
                assertFalse(current.settings.allowFileAccess)
                assertFalse(current.settings.domStorageEnabled)
            }
        }
        rendered("rendered", true)
        val remote = current
        compose.runOnIdle { tab.visit(file) }
        rendered("tail", false)
        assertNotSame(remote, current)
        compose.runOnIdle { tab.back() }
        rendered("rendered", true)
        compose.runOnIdle { tab.forward() }
        rendered("tail", false)
        assertTrue(requests.isNotEmpty())
        assertTrue(requests.all { it.url.host == "example.org" && it.method == "GET" &&
            it.header("Authorization") == null && it.header("Cookie") == null })
    }

    @Test fun transportRejectsUnsafeSubresourcesRedirectsAndNonGetWithoutWebViewFallback() {
        val entry = BrowserEntry.Web.parse("example.org")!!
        val errors = mutableListOf<String>()
        var destination: String? = null
        val transport = BrowserTransport(entry, "Browser", { error("No local document") },
            { destination = it.url }, { errors.add(it) }, BrowserLoads(client))
        transport.use {
            for (url in listOf("file:///sdcard/a", "content://docs/1", "https://127.0.0.1/",
                "http://example.org/", "https://a:b@example.org/", "intent://example.org/")) {
                assertEquals(403, it.intercept(url, "GET", false).statusCode)
            }
            assertTrue(errors.isEmpty())
            assertEquals(403, it.intercept(entry.url, "POST", true).statusCode)
            assertEquals(1, errors.size)
            assertTrue(requests.isEmpty())
            assertEquals(403, it.intercept(entry.url + "unsafe", "GET", true).statusCode)
            assertNull(destination)
            assertEquals(2, errors.size)
            it.intercept(entry.url + "redirect", "GET", true)
            assertEquals(entry.url + "page", destination)
            assertEquals(2, requests.size)
            assertEquals(403, it.intercept(entry.url + "missing", "GET", true).statusCode)
            assertEquals(3, errors.size)
            it.intercept(entry.url, "GET", true).apply {
                assertEquals(200, statusCode)
                assertTrue(responseHeaders.getValue("Content-Security-Policy").contains("sandbox allow-scripts"))
                data.close()
            }
        }
        assertEquals(403, transport.intercept(entry.url, "GET", true).statusCode)
        assertEquals(4, requests.size)
    }

    @Test fun onlyPickedMainDocumentCanReadTheProvider() {
        val entry = BrowserEntry.Document.picked("content://test/id", "text/html", "large.html")!!
        var opens = 0
        val errors = mutableListOf<String>()
        BrowserTransport(entry, "Browser", { opens++; null }, {}, { errors.add(it) }, BrowserLoads(client)).use {
            assertEquals(403, it.intercept(it.start, "GET", false).statusCode)
            assertEquals(403, it.intercept("https://example.org/", "GET", false).statusCode)
            assertEquals(403, it.intercept("content://test/id", "GET", true).statusCode)
            assertEquals(0, opens)
            assertEquals(403, it.intercept(it.start, "GET", true).statusCode)
            assertEquals(1, opens)
            assertTrue(errors.single().contains("文件选择器"))
            assertTrue(requests.isEmpty())
        }
    }
}
