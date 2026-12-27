package com.luckyagent.android.ui.components

import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume

private val numericHost = Regex("""(?:0x[0-9a-f]+|[0-9]+)(?:\.(?:0x[0-9a-f]+|[0-9]+))*""")
private val label = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val bareLink = Regex("""https://[^\s<>"'，。！？；、（）【】]+""", RegexOption.IGNORE_CASE)

internal fun chatHttps(raw: String?): HttpUrl? {
    val value = raw?.trim() ?: return null
    if (value.length > 2048 || !value.startsWith("https://", true) ||
        value.any { it <= ' ' || it == '\\' || it == '\u007f' } ||
        '@' in value.substring(8).substringBefore('/').substringBefore('?').substringBefore('#')) return null
    val url = value.toHttpUrlOrNull() ?: return null
    val host = url.host
    if (url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        host.length > 253 || '.' !in host || host.split('.').any { !label.matches(it) } ||
        host.substringAfterLast('.') in setOf("local", "internal", "localhost", "lan", "home", "arpa", "onion") ||
        numericHost.matches(host) || host.substringAfterLast('.').all(Char::isDigit)) return null
    return url
}

internal fun linkCandidates(nodes: List<HtmlNode>): List<String> {
    val links = linkedMapOf<String, String>()
    fun add(value: String?) {
        val target = chatHttps(value) ?: return
        links.putIfAbsent(target.newBuilder().fragment(null).build().toString(), target.toString())
    }
    fun visit(node: HtmlNode) {
        if (links.size >= 3) return
        when (node) {
            is HtmlNode.Text -> for (match in bareLink.findAll(node.value)) {
                add(match.value.trimEnd('.', ',', ';', '!', '?', ')', ']', '}'))
                if (links.size >= 3) break
            }
            is HtmlNode.Element -> when {
                node.tag in setOf("code", "pre", "img", "script", "style") -> Unit
                node.href != null -> add(node.href)
                else -> node.children.forEach(::visit)
            }
        }
    }
    nodes.forEach(::visit)
    return links.values.toList()
}

internal fun videoProvider(url: HttpUrl): String? = when {
    url.host in setOf("www.bilibili.com", "m.bilibili.com", "bilibili.com") &&
        Regex("""/video/(?:BV[A-Za-z0-9]{10}|av[0-9]+)/?""").matches(url.encodedPath) -> "哔哩哔哩"
    url.host == "youtu.be" && Regex("/[A-Za-z0-9_-]{11}").matches(url.encodedPath) -> "YouTube"
    url.host in setOf("www.youtube.com", "youtube.com", "m.youtube.com") &&
        url.encodedPath == "/watch" && url.queryParameter("v")?.matches(Regex("[A-Za-z0-9_-]{11}")) == true -> "YouTube"
    else -> null
}

internal fun trustedCover(page: HttpUrl, image: String?): HttpUrl? {
    val cover = chatHttps(image) ?: return null
    val allowed = when (videoProvider(page)) {
        "哔哩哔哩" -> setOf("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com")
        "YouTube" -> setOf("i.ytimg.com")
        else -> emptySet()
    }
    return cover.takeIf { it.host in allowed }
}

internal fun publicPreviewAddress(ip: InetAddress): Boolean {
    if (ip.isAnyLocalAddress || ip.isLinkLocalAddress || ip.isLoopbackAddress ||
        ip.isSiteLocalAddress || ip.isMulticastAddress) return false
    val bytes = ip.address.map { it.toInt() and 255 }
    val (a,b,c,d) = bytes
    if (bytes.size == 16) {
        return a in 0x20..0x3f && !(a == 0x20 && (b == 2 ||
            b == 1 && (c < 2 || c == 0x0d && d == 0xb8))) && !(a == 0x3f && b == 0xff)
    }
    return a in 1..223 && !(a == 100 && b in 64..127) &&
        !(a == 192 && (b == 0 || b == 88 && c == 99)) &&
        !(a == 198 && (b in 18..19 || b == 51 && c == 100)) &&
        !(a == 203 && b == 0 && c == 113)
}

// Filter the addresses actually dialled by OkHttp, including every DNS answer.
// Do not inherit the authenticated API client, a proxy or a cookie jar.
internal class PreviewDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.isEmpty() || !addresses.all(::publicPreviewAddress)) throw UnknownHostException("Private destination")
        return addresses
    }
}

private val previewClient by lazy {
    OkHttpClient.Builder().dns(PreviewDns()).proxy(Proxy.NO_PROXY)
        .callTimeout(5, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).build()
}

internal fun readPreviewBody(response: Response, cover: Boolean): ByteArray? {
    if (response.code != 200) return null
    val type = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
    val limit = if (cover) {
        if (type !in setOf("image/jpeg","image/png","image/webp")) return null
        1_048_576L
    } else {
        if (type !in setOf("text/html","application/xhtml+xml")) return null
        128 * 1024L
    }
    val body = response.body ?: return null
    if (cover && body.contentLength() > limit) return null
    val bytes = response.peekBody(limit + 1).bytes()
    return if (bytes.size <= limit) bytes else if (cover) null else bytes.copyOf(limit.toInt())
}

internal suspend fun previewBytes(url: HttpUrl, cover: Boolean): ByteArray? = suspendCancellableCoroutine { continuation ->
    if (chatHttps(url.toString()) != url) {
        continuation.resume(null)
        return@suspendCancellableCoroutine
    }
    val request = Request.Builder().url(url)
        .header("Accept", if (cover) "image/jpeg,image/png,image/webp" else "text/html,application/xhtml+xml")
        .build()
    val call = previewClient.newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { continuation.resume(null) }
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(runCatching { response.use { readPreviewBody(it, cover) } }.getOrNull())
        }
    })
}
