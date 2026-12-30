package com.luckyagent.android.ui.components

import java.io.Closeable
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

// Do not use the authenticated runtime client, proxy, cookie jar or automatic redirects.
// PreviewDns validates every address actually dialled, including on resource redirects.
internal val browserClient by lazy {
    OkHttpClient.Builder().dns(PreviewDns()).proxy(Proxy.NO_PROXY)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .build()
}

internal val BrowserEntry.Web.origin get() = url.substringBefore("://") + "://" + title

internal fun BrowserEntry.Web.allows(next: BrowserEntry.Web) =
    !url.startsWith("https:") || next.url.startsWith("https:")

internal fun browserRedirect(from: BrowserEntry.Web, location: String): BrowserEntry.Web? {
    if (location.isBlank() || location.any { it <= ' ' || it == '\\' } || location.length > 2048) return null
    val resolved = from.url.toHttpUrl().resolve(location) ?: return null
    return BrowserEntry.Web.absolute(resolved.toString())?.takeIf(from::allows)
}

private const val MiB = 1024L * 1024L

// Bound the renderer's input relative to the process memory class, not an attachment
// or text-extraction limit. There is no byte-array/UTF-16/DOM copy in the app process.
internal fun browserDocumentBudget(heap: Long) = (heap / 8).coerceIn(4 * MiB, 64 * MiB)

internal class BrowserSizeException : IOException()

/** Enforce the limit even on unknown-length providers and decompressed responses. */
internal class BrowserBody(
    private val source: InputStream,
    private val limit: Long,
    private val onError: (IOException) -> Unit,
    private val onClose: () -> Unit,
) : FilterInputStream(source) {
    @Volatile private var exhausted = false
    private var remaining = limit
    @Volatile private var closed = false

    private inline fun consume(read: () -> Int): Int = try {
        val count = read()
        if (count < 0) {
            exhausted = true
            close()
        }
        else {
            remaining -= count
            if (remaining < 0) throw BrowserSizeException()
        }
        count
    } catch (error: IOException) {
        if (!closed) onError(error)
        close()
        throw error
    }

    // Some WebView versions probe available() and read() again after EOF.
    override fun available(): Int = if (exhausted) 0 else super.available()

    override fun read(): Int {
        if (exhausted) return -1
        var result = -1
        consume {
            result = source.read()
            if (result == -1) -1 else 1
        }
        return result
    }

    override fun read(bytes: ByteArray) = read(bytes, 0, bytes.size)
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || offset > bytes.size - length) throw IndexOutOfBoundsException()
        if (length == 0) return 0
        if (exhausted) return -1
        return consume { source.read(bytes, offset, minOf(remaining + 1, length.toLong()).toInt()) }
    }

    override fun markSupported() = false
    override fun reset(): Unit = throw IOException("No rewind")
    override fun skip(count: Long): Long {
        if (exhausted || count <= 0) return 0
        val skipped = super.skip(count.coerceIn(0L, remaining))
        remaining -= skipped
        return skipped
    }

    @Synchronized override fun close() {
        if (closed) return
        closed = true
        try {
            super.close()
        } finally {
            onClose()
        }
    }
}

internal fun browserRequest(page: BrowserEntry.Web, agent: String): Request =
    Request.Builder().url(page.url)
        .header("User-Agent", agent)
        .header("Accept", "*/*")
        .build()

/** Each visible document owns its in-flight calls and SAF stream. No WebView,
 * Activity or network body is kept by the tab once it is minimized. */
internal class BrowserLoads(private val client: Call.Factory = browserClient) : Closeable {
    private val calls = ConcurrentHashMap.newKeySet<Call>()
    private val streams = ConcurrentHashMap.newKeySet<BrowserBody>()
    @Volatile var closed = false
        private set

    override fun close() {
        closed = true
        calls.forEach { it.cancel() }
        streams.forEach { runCatching { it.close() } }
    }

    fun stream(
        source: InputStream,
        limit: Long,
        onError: (IOException) -> Unit,
        onClosed: () -> Unit = {},
    ): BrowserBody {
        lateinit var body: BrowserBody
        body = BrowserBody(source, limit, onError) {
            streams.remove(body)
            onClosed()
        }
        streams.add(body)
        if (closed) {
            body.close()
            throw IOException("Closed")
        }
        return body
    }

    /** A non-null result takes ownership of the response body until the renderer closes it. */
    fun <T : Any> receive(
        page: BrowserEntry.Web,
        agent: String,
        use: (Response, () -> Unit) -> T?,
    ): T? {
        val call = client.newCall(browserRequest(page, agent))
        calls.add(call)
        var response: Response? = null
        var retained = false
        try {
            if (closed) throw IOException("Closed")
            response = call.execute()
            val result = use(response) { calls.remove(call) }
            retained = result != null
            return result
        } finally {
            if (!retained) {
                calls.remove(call)
                response?.close()
            }
        }
    }
}
