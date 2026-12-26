package com.luckyagent.android.ui.components

import com.luckyagent.android.R
import com.luckyagent.android.data.api.SharedHttpClient
import com.luckyagent.android.ui.util.validatedArtifactPath
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

internal const val HTML_DOCUMENT_LIMIT = 2 * 1024 * 1024
internal const val HTML_EXTERNAL_IMAGE_LIMIT = 2 * 1024 * 1024
internal const val HTML_EXTERNAL_IMAGE_CACHE_LIMIT = 4 * 1024 * 1024
internal const val HTML_PREVIEW_ORIGIN = "https://html-preview.luckyagent.invalid/"
internal const val HTML_FONT_REGULAR_URL = "${HTML_PREVIEW_ORIGIN}_lucky_fonts/clover_wenkai_regular.ttf"
internal const val HTML_FONT_MEDIUM_URL = "${HTML_PREVIEW_ORIGIN}_lucky_fonts/clover_wenkai_medium.ttf"
private val previewOrigin = HTML_PREVIEW_ORIGIN.toHttpUrlOrNull()!!
private val unsafeRawFontPathRegex = Regex("%(?:25|2e|2f|5c|00)", RegexOption.IGNORE_CASE)

internal fun parseBundledFontResourceId(requestUrl: String): Int? {
    if (requestUrl.isBlank() || requestUrl != requestUrl.trim()) return null
    val rawAfterScheme = requestUrl.substringAfter("://", missingDelimiterValue = "")
    val rawPath = rawAfterScheme.substringAfter('/', missingDelimiterValue = "")
    if ('\\' in requestUrl || rawPath.contains("..") || unsafeRawFontPathRegex.containsMatchIn(rawPath)) {
        return null
    }
    val request = requestUrl.toHttpUrlOrNull() ?: return null
    if (!sameHtmlOrigin(requestUrl, HTML_PREVIEW_ORIGIN) ||
        !sameHtmlOrigin(request.toString(), HTML_PREVIEW_ORIGIN) ||
        request.hasUserInfo() ||
        !request.safePath() ||
        request.encodedQuery != null ||
        request.encodedFragment != null
    ) {
        return null
    }
    if (rawPath != request.encodedPath.removePrefix("/")) return null
    return when (request.pathSegments) {
        listOf("_lucky_fonts", "clover_wenkai_regular.ttf") -> R.font.clover_wenkai_regular
        listOf("_lucky_fonts", "clover_wenkai_medium.ttf") -> R.font.clover_wenkai_medium
        else -> null
    }
}

private fun HttpUrl.isArtifactRoute() = encodedPath.endsWith("/api/v1/artifacts")
private fun HttpUrl.artifactPath() = queryParameterValues("path").singleOrNull()?.let(::validatedArtifactPath)
private fun HttpUrl.hasUserInfo() = username.isNotEmpty() || password.isNotEmpty()
private fun HttpUrl.safePath() = pathSegments.none {
    (it.isNotEmpty() && it.trimEnd(' ').all { c -> c == '.' }) ||
        '/' in it || '\\' in it || it.any { c -> c <= '\u001f' } ||
        Regex("%(?:25|2e|2f|5c|00)", RegexOption.IGNORE_CASE).containsMatchIn(it)
}

/** Every fetch, including redirects, stays beside the document that authorized it. */
internal class HtmlResourceScope(documentUrl: String) {
    private val document = documentUrl.toHttpUrlOrNull()
    private val artifactPath = document?.takeIf { it.isArtifactRoute() }?.artifactPath()
    private val directory = if (document?.isArtifactRoute() == true) {
        artifactPath?.substringBeforeLast('/')?.plus("/")
    } else document?.encodedPath?.substringBeforeLast('/')?.plus("/")

    fun allows(source: String): Boolean {
        val target = source.toHttpUrlOrNull() ?: return false
        val origin = document ?: return false
        val dir = directory ?: return false
        if (origin.hasUserInfo() || target.hasUserInfo() || !sameHtmlOrigin(source, origin.toString())) return false
        if (origin.isArtifactRoute()) {
            if (target.encodedPath != origin.encodedPath) return false
            val path = target.artifactPath() ?: return false
            return path.startsWith(dir)
        }
        // A generic document must never gain access to authenticated artifact routes.
        return !target.isArtifactRoute() && target.safePath() && target.encodedPath.startsWith(dir)
    }
}

/** The WebView only sees a synthetic origin, even for ordinary HTTPS attachments. */
internal fun htmlResourceBase(documentUrl: String): String {
    val document = documentUrl.toHttpUrlOrNull() ?: return HTML_PREVIEW_ORIGIN
    val builder = previewOrigin.newBuilder()
    if (document.isArtifactRoute()) {
        val path = document.artifactPath() ?: return HTML_PREVIEW_ORIGIN
        builder.addPathSegment("artifact")
        path.split('/').forEach { builder.addPathSegment(it) }
    } else {
        if (!document.safePath() || document.hasUserInfo()) return HTML_PREVIEW_ORIGIN
        builder.addPathSegment("document")
        document.pathSegments.forEach { builder.addPathSegment(it) }
    }
    return builder.build().toString()
}

/** Only synthetic URLs in the current document directory may enter the application proxy. */
internal fun htmlResourceUrl(requestUrl: String, documentUrl: String): String? {
    val request = requestUrl.toHttpUrlOrNull() ?: return null
    val document = documentUrl.toHttpUrlOrNull() ?: return null
    if (!sameHtmlOrigin(request.toString(), HTML_PREVIEW_ORIGIN) || request.hasUserInfo() || !request.safePath()) return null
    val path = request.pathSegments.drop(1)
    val target = if (document.isArtifactRoute()) {
        if (request.pathSegments.firstOrNull() != "artifact") return null
        val artifact = validatedArtifactPath(path.joinToString("/")) ?: return null
        document.newBuilder().query(null).setQueryParameter("path", artifact).fragment(null).build()
    } else {
        if (request.pathSegments.firstOrNull() != "document") return null
        document.newBuilder().encodedPath("/" + request.encodedPathSegments.drop(1).joinToString("/"))
            .encodedQuery(request.encodedQuery).fragment(null).build()
    }
    return target.toString().takeIf { HtmlResourceScope(documentUrl).allows(it) }
}

internal fun isArtifactResourceUrl(url: String, authBaseUrl: String): Boolean {
    val target = url.toHttpUrlOrNull() ?: return false
    val endpoint = (authBaseUrl.trimEnd('/') + "/api/v1/artifacts").toHttpUrlOrNull() ?: return false
    return !target.hasUserInfo() && sameHtmlOrigin(url, authBaseUrl) &&
        target.encodedPath == endpoint.encodedPath &&
        target.artifactPath() != null
}

private val ipv4LiteralRegex = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

internal fun isPublicIpAddress(addr: InetAddress): Boolean {
    if (addr.isAnyLocalAddress ||
        addr.isLoopbackAddress ||
        addr.isLinkLocalAddress ||
        addr.isSiteLocalAddress ||
        addr.isMulticastAddress
    ) return false
    val bytes = addr.address
    if (bytes.size == 4) {
        return isPublicIpv4Bytes(bytes, 0)
    }
    if (bytes.size == 16) {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        // :: or ::1
        val zeroPrefix15 = (0 until 15).all { bytes[it].toInt() == 0 }
        if (zeroPrefix15 && (bytes[15].toInt() and 0xFF) <= 1) return false
        // fc00::/7 (Unique Local Address)
        if ((b0 and 0xFE) == 0xFC) return false
        // fe80::/10 (Link-local) and fec0::/10 (Site-local)
        if (b0 == 0xFE && ((b1 and 0xC0) == 0x80 || (b1 and 0xC0) == 0xC0)) return false
        // ff00::/8 (Multicast)
        if (b0 == 0xFF) return false
        // 100::/64 (Discard-only)
        if (b0 == 0x01 && b1 == 0x00 && (2..7).all { bytes[it].toInt() == 0 }) return false
        // ::ffff:0:0/96 (IPv4-mapped IPv6)
        val ipv4Mapped = (0 until 10).all { bytes[it].toInt() == 0 } &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        if (ipv4Mapped) return isPublicIpv4Bytes(bytes, 12)
        return true
    }
    return false
}

private fun isPublicIpv4Bytes(bytes: ByteArray, offset: Int): Boolean {
    val b0 = bytes[offset].toInt() and 0xFF
    val b1 = bytes[offset + 1].toInt() and 0xFF
    val b2 = bytes[offset + 2].toInt() and 0xFF
    return when {
        b0 == 0 -> false // 0.0.0.0/8
        b0 == 10 -> false // 10.0.0.0/8
        b0 == 100 && (b1 and 0xC0) == 64 -> false // 100.64.0.0/10 CGNAT
        b0 == 127 -> false // 127.0.0.0/8 loopback
        b0 == 169 && b1 == 254 -> false // 169.254.0.0/16 link-local
        b0 == 172 && b1 in 16..31 -> false // 172.16.0.0/12 private
        b0 == 192 && b1 == 0 && b2 == 0 -> false // 192.0.0.0/24
        b0 == 192 && b1 == 168 -> false // 192.168.0.0/16 private
        b0 == 198 && (b1 == 18 || b1 == 19) -> false // 198.18.0.0/15 benchmarking
        b0 >= 224 -> false // multicast & reserved
        else -> true
    }
}

internal fun isPublicExternalImageUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
    if (!parsed.scheme.equals("https", ignoreCase = true)) return false
    if (parsed.hasUserInfo()) return false
    val host = parsed.host.trim().lowercase()
    if (host.isBlank()) return false
    if (host == "localhost" ||
        host.endsWith(".localhost") ||
        host.endsWith(".local") ||
        host.endsWith(".internal") ||
        host.endsWith(".invalid") ||
        host.endsWith(".arpa")
    ) return false
    if (ipv4LiteralRegex.matches(host) || ':' in host) {
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return isPublicIpAddress(addr)
    }
    return true
}

internal fun htmlExternalImageProxyUrl(rawUrl: String): String? {
    val normalized = rawUrl.trim().toHttpUrlOrNull()?.toString() ?: return null
    if (!isPublicExternalImageUrl(normalized)) return null
    return previewOrigin.newBuilder()
        .addPathSegment("ext-img")
        .addQueryParameter("url", normalized)
        .build()
        .toString()
}

internal fun parseExternalImageProxyUrl(requestUrl: String): String? {
    val request = requestUrl.toHttpUrlOrNull() ?: return null
    if (!sameHtmlOrigin(request.toString(), HTML_PREVIEW_ORIGIN) || request.hasUserInfo() || !request.safePath()) {
        return null
    }
    if (request.pathSegments != listOf("ext-img")) return null
    val target = request.queryParameterValues("url").singleOrNull()?.trim() ?: return null
    val normalized = target.toHttpUrlOrNull()?.toString() ?: return null
    return normalized.takeIf(::isPublicExternalImageUrl)
}

internal fun sniffRasterImageMime(bytes: ByteArray): String? {
    if (bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
        bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() &&
        bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte()
    ) return "image/png"
    if (bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
    ) return "image/jpeg"
    if (bytes.size >= 6) {
        val header = String(bytes, 0, 6, Charsets.US_ASCII)
        if (header == "GIF87a" || header == "GIF89a") return "image/gif"
    }
    if (bytes.size >= 12 &&
        String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
        String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
    ) return "image/webp"
    if (bytes.size >= 14 && bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()) {
        return "image/bmp"
    }
    if (bytes.size >= 6 &&
        bytes[0] == 0.toByte() && bytes[1] == 0.toByte() &&
        bytes[2] == 1.toByte() && bytes[3] == 0.toByte()
    ) return "image/x-icon"
    if (bytes.size >= 12 && String(bytes, 4, 4, Charsets.US_ASCII) == "ftyp") {
        val brand = String(bytes, 8, 4, Charsets.US_ASCII)
        if (brand == "avif" || brand == "avis") return "image/avif"
        if (brand == "heic" || brand == "heix" || brand == "mif1") return "image/heic"
    }
    return null
}

/** One budget covers the document and all its subresources, including redirect hops. */
internal class HtmlResourceBudget(
    private val maxRequests: Int = 64,
    private val maxBytes: Int = 8 * 1024 * 1024,
    maxConcurrent: Int = 4,
) {
    private val permits = Semaphore(maxConcurrent, true)
    private var requests = 0
    private var bytes = 0

    fun acquire() {
        if (!permits.tryAcquire(15, TimeUnit.SECONDS)) throw IOException("预览资源加载繁忙，请重试")
    }
    fun release() { permits.release() }

    @Synchronized fun request() {
        if (requests >= maxRequests) throw IOException("预览资源数量超过上限，请下载查看")
        if (bytes >= maxBytes) throw IOException("预览资源总大小超过上限，请下载查看")
        requests++
    }
    @Synchronized fun consume(count: Int) {
        if (count > maxBytes - bytes) {
            bytes = maxBytes
            throw IOException("预览资源总大小超过上限，请下载查看")
        }
        bytes += count
    }
}

internal class HtmlResourceLoader(
    private val headers: Map<String, String>,
    private val authBaseUrl: String,
    private val budget: HtmlResourceBudget = HtmlResourceBudget(),
    private val dns: Dns = Dns.SYSTEM,
    externalImageClient: OkHttpClient? = null,
) : AutoCloseable {
    private val client = sharedClient
    private val externalClient = externalImageClient
        ?: if (dns === Dns.SYSTEM) sharedExternalClient else createExternalClient(dns)
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    private val imageCacheLock = Any()
    private val imageCache = LinkedHashMap<String, Resource>(16, 0.75f, true)
    private var imageCacheBytes = 0
    @Volatile private var closed = false

    data class Resource(val bytes: ByteArray, val mimeType: String, val charset: String, val url: String)

    fun fetchExternalImage(source: String, limit: Int = HTML_EXTERNAL_IMAGE_LIMIT): Resource {
        if (closed) throw IOException("预览已关闭")
        val initialUrl = source.trim().toHttpUrlOrNull()?.toString()
            ?: throw IOException("外部图片地址无效")
        if (!isPublicExternalImageUrl(initialUrl)) {
            throw IOException("外部图片地址不被允许")
        }
        synchronized(imageCacheLock) {
            imageCache[initialUrl]?.let { return it }
        }
        var url = initialUrl
        val cappedLimit = limit.coerceIn(1, HTML_EXTERNAL_IMAGE_LIMIT)
        budget.acquire()
        try {
            repeat(5) {
                if (closed) throw IOException("预览已关闭")
                if (!isPublicExternalImageUrl(url)) throw IOException("外部图片地址不被允许")
                budget.request()
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .build()
                withResponse(externalClient, request) { response ->
                    if (response.code in setOf(301, 302, 303, 307, 308)) {
                        val location = response.header("Location") ?: throw IOException("重定向地址无效")
                        val nextUrl = url.toHttpUrlOrNull()?.resolve(location)?.toString()
                            ?: throw IOException("重定向地址无效")
                        if (!isPublicExternalImageUrl(nextUrl)) {
                            throw IOException("重定向目标不被允许")
                        }
                        url = nextUrl
                    } else {
                        if (!response.isSuccessful) throw IOException("图片请求返回 ${response.code}")
                        val body = response.body ?: throw IOException("图片内容为空")
                        val contentType = body.contentType()
                        val declaredMime = contentType?.let { "${it.type}/${it.subtype}".lowercase() }.orEmpty()
                        if (!declaredMime.startsWith("image/") || declaredMime.contains("svg")) {
                            throw IOException("不支持的图片类型：$declaredMime")
                        }
                        val bytes = body.byteStream().use { it.readHtmlLimited(cappedLimit, budget::consume) }
                        val sniffedMime = sniffRasterImageMime(bytes) ?: throw IOException("图片文件内容格式无效")
                        val resource = Resource(bytes, sniffedMime, "UTF-8", url)
                        cacheExternalImage(initialUrl, resource)
                        return resource
                    }
                }
            }
            throw IOException("外部图片重定向次数过多")
        } finally {
            budget.release()
        }
    }

    private fun cacheExternalImage(key: String, resource: Resource) {
        val size = resource.bytes.size
        if (size > HTML_EXTERNAL_IMAGE_CACHE_LIMIT) return
        synchronized(imageCacheLock) {
            if (closed) return
            imageCache.remove(key)?.let { previous ->
                imageCacheBytes -= previous.bytes.size
            }
            val iterator = imageCache.entries.iterator()
            while (imageCacheBytes + size > HTML_EXTERNAL_IMAGE_CACHE_LIMIT && iterator.hasNext()) {
                val eldest = iterator.next()
                imageCacheBytes -= eldest.value.bytes.size
                iterator.remove()
            }
            imageCache[key] = resource
            imageCacheBytes += size
        }
    }

    fun fetch(source: String, limit: Int = HTML_DOCUMENT_LIMIT, scope: HtmlResourceScope? = null): Resource {
        var url = resolveHtmlUrl(source, authBaseUrl) ?: throw IOException("地址不是有效的 HTTP/HTTPS 地址")
        val allowed = scope ?: HtmlResourceScope(url)
        budget.acquire()
        try {
            repeat(6) {
                if (closed) throw IOException("预览已关闭")
                if (!allowed.allows(url)) throw IOException("资源超出当前文档目录，已阻止加载")
                budget.request()
                val request = Request.Builder().url(url).get().apply {
                    if (isArtifactResourceUrl(url, authBaseUrl)) {
                        headers.forEach { (name, value) -> header(name, value) }
                    }
                }.build()
                withResponse(client, request) { response ->
                    if (response.code in setOf(301, 302, 303, 307, 308)) {
                        url = response.header("Location")?.let { resolveHtmlUrl(it, url) }
                            ?: throw IOException("重定向地址无效")
                        // The next iteration checks the complete policy before making a request.
                    } else {
                        if (!response.isSuccessful) throw IOException("服务器返回 ${response.code}")
                        val body = response.body ?: throw IOException("文件内容为空")
                        val type = body.contentType()
                        return Resource(body.byteStream().use { it.readHtmlLimited(limit, budget::consume) },
                            type?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream",
                            type?.charset()?.name() ?: "UTF-8", url)
                    }
                }
            }
            throw IOException("重定向次数过多")
        } finally { budget.release() }
    }

    private inline fun <T> withResponse(client: OkHttpClient, request: Request, read: (Response) -> T): T {
        val call = client.newCall(request)
        activeCalls.add(call)
        try {
            if (closed) {
                call.cancel()
                throw IOException("预览已关闭")
            }
            return call.execute().use(read)
        } finally {
            activeCalls.remove(call)
        }
    }

    override fun close() {
        closed = true
        activeCalls.forEach { it.cancel() }
        activeCalls.clear()
        synchronized(imageCacheLock) {
            imageCache.clear()
            imageCacheBytes = 0
        }
    }

    private companion object {
        val sharedClient: OkHttpClient by lazy {
            SharedHttpClient.base.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        val sharedExternalClient: OkHttpClient by lazy { createExternalClient(Dns.SYSTEM) }

        private fun createExternalClient(dns: Dns): OkHttpClient = sharedClient.newBuilder()
            // Public image traffic uses its own pool and DNS policy, separate from authenticated artifacts.
            .connectionPool(ConnectionPool())
            .cookieJar(CookieJar.NO_COOKIES)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = dns.lookup(hostname)
                    if (addresses.isEmpty() || addresses.any { !isPublicIpAddress(it) }) {
                        throw UnknownHostException("Blocked non-public IP for $hostname")
                    }
                    return addresses
                }
            })
            .build()
    }
}

internal fun InputStream.readHtmlLimited(limit: Int, consume: (Int) -> Unit = {}): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (count > limit - out.size()) throw IOException("内容超过 ${limit / 1024 / 1024} MB 的预览上限，请下载查看")
        consume(count)
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
