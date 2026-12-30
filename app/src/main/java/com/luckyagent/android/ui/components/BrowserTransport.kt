package com.luckyagent.android.ui.components

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.UUID

private const val LOCAL_POLICY = "sandbox; default-src 'none'; style-src 'unsafe-inline'; " +
    "img-src data:; font-src data:; base-uri 'none'; form-action 'none'"

// Opaque-origin sandbox. Scripted HTTPS pages may render but cannot access
// origin storage, spawn workers, use WebSockets, send forms or open popups.
private const val WEB_POLICY = "sandbox allow-scripts; worker-src 'none'; child-src 'none'; " +
    "frame-src 'none'; object-src 'none'; form-action 'none'; connect-src 'none'; base-uri 'self'"

private fun unavailable() = WebResourceResponse(
    "text/plain", "utf-8", 403, "Blocked", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(byteArrayOf()),
)

internal fun browserLoadError(error: Exception, limit: Long, document: Boolean): String = when {
    error is BrowserSizeException -> "此设备预览上限为 ${limit / (1024 * 1024)} MiB，请选择较小的文件"
    document -> "无法读取该文件，请用系统文件选择器重新选择"
    else -> "网页加载失败，请检查网络、证书和公开网址后重试"
}

/**
 * All browser requests terminate here, including errors. Returning null would
 * delegate to Chromium's HTTP stack and bypass the pinned public DNS policy.
 */
internal class BrowserTransport(
    private val entry: BrowserEntry,
    private val userAgent: String,
    private val openDocument: (BrowserEntry.Document) -> InputStream?,
    private val onRedirect: (BrowserEntry.Web) -> Unit,
    private val onError: (String) -> Unit,
    private val loads: BrowserLoads = BrowserLoads(),
    private val limit: Long = browserDocumentBudget(Runtime.getRuntime().maxMemory()),
) : Closeable {
    val start = (entry as? BrowserEntry.Web)?.url ?: "https://picked-document.invalid/${UUID.randomUUID()}"
    val closed get() = loads.closed

    override fun close() = loads.close()

    private fun error(message: String, main: Boolean): WebResourceResponse {
        if (main && !closed) onError(message)
        return unavailable()
    }

    fun intercept(url: String, method: String, main: Boolean): WebResourceResponse {
        if (closed) return unavailable()
        if (method != "GET") return error("仅支持浏览网页，无法提交此请求", main)
        fun failed(cause: IOException) {
            if (main && !closed) onError(browserLoadError(cause, limit, entry is BrowserEntry.Document))
        }
        return try {
            when (entry) {
                is BrowserEntry.Document -> {
                    // The picker URI never enters Chromium. Resolve exactly this one main resource.
                    if (!main || url.substringBefore('#') != start) return unavailable()
                    val input = openDocument(entry) ?: throw IOException()
                    WebResourceResponse(
                        "text/html", null, 200, "OK",
                        mapOf("Content-Security-Policy" to LOCAL_POLICY, "Cache-Control" to "no-store"),
                        loads.stream(input, limit, ::failed),
                    )
                }
                is BrowserEntry.Web -> {
                    val target = BrowserEntry.Web.absolute(url)
                    if (target == null || !entry.allows(target)) return error("无法访问此地址", main)
                    fetch(target, main, ::failed)
                }
            }
        } catch (cause: Exception) {
            error(browserLoadError(cause, limit, entry is BrowserEntry.Document), main)
        }
    }

    private fun fetch(
        first: BrowserEntry.Web, main: Boolean, onReadError: (IOException) -> Unit,
    ): WebResourceResponse {
        var page = first
        repeat(6) {
            var redirect: BrowserEntry.Web? = null
            val result = loads.receive(page, userAgent) { response, release ->
                if (response.isRedirect) {
                    redirect = browserRedirect(page, response.header("Location").orEmpty())
                    return@receive null
                }
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException()
                val media = body.contentType()
                val mime = media?.let { "${it.type}/${it.subtype}" }
                if (main && (mime !in setOf("text/html", "application/xhtml+xml", "text/plain") ||
                        response.header("Content-Disposition").orEmpty().startsWith("attachment", true))) {
                    throw IOException("Not a readable web document")
                }
                if (body.contentLength() > limit) throw BrowserSizeException()
                val headers = mutableMapOf(
                    "Cache-Control" to "no-store",
                    "Referrer-Policy" to "no-referrer",
                    "Content-Security-Policy" to (response.headers("Content-Security-Policy") + WEB_POLICY).joinToString(", "),
                )
                // Preserve the site's cross-origin restrictions, never its cookies or auth challenges.
                for (key in listOf("Access-Control-Allow-Origin", "Cross-Origin-Resource-Policy", "X-Content-Type-Options")) {
                    response.header(key)?.let { headers[key] = it }
                }
                WebResourceResponse(
                    mime, media?.charset()?.name(), response.code, "OK", headers,
                    loads.stream(body.byteStream(), limit, onReadError, release),
                )
            }
            if (result != null) return result
            val next = redirect ?: return error("已阻止不安全的网页跳转", main)
            if (main) {
                // WebResourceResponse does not support 3xx. Navigate the verified destination
                // as a new top-level load so its URL, origin and relative links stay correct.
                if (!closed) onRedirect(next)
                return unavailable()
            }
            if (next.origin != first.origin) return unavailable()
            page = next
        }
        return error("网页跳转次数过多", main)
    }
}
