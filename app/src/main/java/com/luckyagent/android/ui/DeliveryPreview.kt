package com.luckyagent.android.ui

import com.luckyagent.android.data.openui.htmlInitialState
import com.luckyagent.android.ui.components.deliverableIdentifier
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

private val previewHttp = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .readTimeout(15, TimeUnit.SECONDS).build()

private val formats = mapOf(
    "image/png" to "png", "image/jpeg" to "jpg|jpeg", "image/webp" to "webp", "image/gif" to "gif",
    "video/mp4" to "mp4", "video/webm" to "webm",
    "audio/mpeg" to "mp3", "audio/wave" to "wav", "audio/wav" to "wav", "audio/x-wav" to "wav",
)

private fun String.normalMime() = substringBefore(';').trim().lowercase()

// Construct the endpoint from the current connection and the validated stored
// name only. Never follow a widget URL, redirect, playlist or local URI.
internal class DeliveryPreview private constructor(
    val id: String, val mime: String, val size: Long, private val endpoint: HttpUrl,
) {
    val kind = mime.substringBefore('/')

    companion object {
        fun bind(row: ChatBubble, apiBase: String): DeliveryPreview? {
            val id = row.boundDeliveryId(apiBase) ?: return null
            val props = row.openUi?.nodes?.singleOrNull()?.htmlInitialState() as? JsonObject ?: return null
            val mime = (props["mime_type"] as? JsonPrimitive)?.content?.normalMime() ?: return null
            val extensions = formats[mime]?.split('|') ?: return null
            if (props["preview_kind"] != JsonPrimitive(mime.substringBefore('/'))) return null
            val size = (props["file_size"] as? JsonPrimitive)?.longOrNull ?: return null
            if (size <= 0 || (mime.startsWith("image/") && size > 12L * 1024 * 1024)) return null
            val base = apiBase.trim().trimEnd('/').toHttpUrlOrNull() ?: return null
            if (base.username.isNotEmpty() || base.password.isNotEmpty() || base.query != null || base.fragment != null) return null
            for (media in row.attachments) {
                val file = media.descriptor
                val name = deliverableIdentifier(media, apiBase) ?: continue
                if (file.mimeType?.normalMime() != mime || file.fileSize != size ||
                    name.substringBeforeLast('.') != id || name.substringAfterLast('.').lowercase() !in extensions) continue
                val url = base.newBuilder().addPathSegments("api/v1/artifacts")
                    .addQueryParameter("path", "workspace/deliverables/" + name).build()
                return DeliveryPreview(id, mime, size, url)
            }
            return null
        }
    }

    fun request(headers: Map<String, String>, start: Long): Call {
        require(start in 0 until size)
        val builder = Request.Builder().url(endpoint).header("Accept-Encoding", "identity")
        if (kind != "image") builder.header("Range", "bytes=$start-")
        for ((key, value) in headers) {
            if (key == "Authorization" || key == "X-API-Key") builder.header(key, value)
        }
        return previewHttp.newCall(builder.build())
    }

    fun checked(response: Response, start: Long): Response {
        val range = "bytes $start-${size - 1}/$size"
        val valid = when (response.code) {
            200 -> start == 0L
            206 -> response.header("Content-Range") == range
            else -> false
        }
        if (!valid || response.request.url != endpoint || response.header("Content-Type")?.normalMime() != mime ||
            response.body?.contentLength() != size - start) {
            response.close()
            throw IOException("Invalid delivery response")
        }
        return response
    }
}
