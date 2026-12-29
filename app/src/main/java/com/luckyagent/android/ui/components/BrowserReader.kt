package com.luckyagent.android.ui.components

import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

// No API client, credentials, cookies, WebView session, proxies or automatic redirects.
// PreviewDns verifies every address returned by the resolver on the actual client.
private val readerClient by lazy {
    OkHttpClient.Builder().dns(PreviewDns()).proxy(Proxy.NO_PROXY)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .build()
}

internal data class BrowserArticle(val body: String, val finalUrl: String?)

private data class ReaderResponse(val location: String? = null, val source: String? = null)

private suspend fun readPage(page: BrowserEntry.Web): ReaderResponse = suspendCancellableCoroutine { result ->
    val request = Request.Builder().url(page.url).header("Accept", "text/html,application/xhtml+xml").build()
    val call = readerClient.newCall(request)
    result.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            result.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                result.resume(response.use {
                    if (it.isRedirect) {
                        return@use ReaderResponse(location = it.header("Location") ?: throw IOException())
                    }
                    if (!it.isSuccessful) throw IOException()
                    val body = it.body ?: throw IOException()
                    val mime = body.contentType()
                    val type = mime?.let { media -> media.type + "/" + media.subtype }
                    if (type != "text/html" && type != "application/xhtml+xml") throw IOException()
                    if (body.contentLength() > HTML_DOCUMENT_LIMIT) throw IOException()
                    val bytes = body.byteStream().use { input -> input.readHtmlLimited(HTML_DOCUMENT_LIMIT) }
                    ReaderResponse(source = String(bytes, mime?.charset() ?: Charsets.UTF_8))
                })
            } catch (e: Exception) {
                result.resumeWithException(e)
            }
        }
    })
}

internal fun browserRedirect(from: BrowserEntry.Web, location: String): BrowserEntry.Web? {
    if (location.any { it <= ' ' || it == '\\' } || location.length > 2048) return null
    val resolved = chatHttps(from.url)?.resolve(location) ?: return null
    return BrowserEntry.Web.parse(resolved.toString())
}

internal suspend fun readBrowserArticle(start: BrowserEntry.Web): BrowserArticle {
    var page = start
    repeat(5) {
        val response = readPage(page)
        response.source?.let { return cleanBrowserArticle(it, page.url) }
        page = browserRedirect(page, response.location.orEmpty()) ?: throw IOException()
    }
    throw IOException()
}

// Do not pass the original document to WebView, not even for local SAF content.
internal fun cleanBrowserArticle(source: String, finalUrl: String? = null): BrowserArticle {
    val allow = Safelist.none().addTags(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "strong", "b", "em", "i", "u", "br",
        "blockquote", "hr", "section", "div", "article", "ul", "ol", "li", "table",
        "thead", "tbody", "tr", "td", "th", "pre", "code", "a", "sub", "sup",
    ).addAttributes("a", "href").addProtocols("a", "href", "https")
    val document = Jsoup.parse(source, finalUrl.orEmpty())
    document.select("base, script, style, iframe, object, embed, template, svg, math, form, [hidden]").remove()
    // Resolve links against the fetched page only. A picked document cannot nominate a base URI.
    document.setBaseUri(finalUrl.orEmpty())
    document.select("a[href]").forEach { node ->
        val target = chatHttps(node.absUrl("href"))
        if (target == null) node.removeAttr("href") else node.attr("href", target.toString())
    }
    val cleaned = org.jsoup.safety.Cleaner(allow).clean(document)
    if (cleaned.body().text().isBlank()) throw IOException()
    cleaned.outputSettings().prettyPrint(false)
    return BrowserArticle(cleaned.body().html(), finalUrl)
}
