package com.luckyagent.android.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.components.HtmlResourceBudget
import com.luckyagent.android.ui.components.HtmlResourceLoader
import com.luckyagent.android.ui.components.isArtifactResourceUrl
import com.luckyagent.android.ui.util.artifactDownloadUrl
import com.luckyagent.android.ui.util.resolveAttachmentDownloadUrl
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ThumbnailEdge = 144
private const val ThumbnailLimit = 32 * 1024
private const val ThumbnailSourceLimit = 4 * 1024 * 1024

internal fun chatHistoryThumbnailId(bubbleId: String, index: Int) = "history:$index:$bubbleId"

private data class ThumbnailSource(val localUri: String?, val artifactUrl: String? = null)

@Composable
internal fun flutterChatThumbnails(state: AppUiState, headers: Map<String, String>): Map<String, ByteArray> {
    val base = state.settings.apiBase
    val context = LocalContext.current
    val sources = remember(state.pendingMedia, state.bubbles, base) {
        buildMap {
            state.pendingMedia.asSequence().filter { it.mimeType.startsWith("image/") }.take(6).forEach {
                put(it.id, ThumbnailSource(it.uri))
            }
            state.bubbles.asReversed().asSequence().flatMap { bubble ->
                bubble.attachments.take(8).asSequence().mapIndexedNotNull { index, media ->
                    if (attachmentKind(media.descriptor) != "image") return@mapIndexedNotNull null
                    val remote = media.descriptor.fileUrl?.let { resolveAttachmentDownloadUrl(it, base) }
                        ?: media.descriptor.filePath?.let { artifactDownloadUrl(it, base) }
                    val artifact = remote?.takeIf { isArtifactResourceUrl(it, base) }
                    if (media.localUri == null && artifact == null) return@mapIndexedNotNull null
                    chatHistoryThumbnailId(bubble.id, index) to ThumbnailSource(media.localUri, artifact)
                }
            }.take(6).forEach { (id, source) -> put(id, source) }
        }
    }
    val thumbnails = remember(sources, base, headers) { mutableStateMapOf<String, ByteArray>() }
    LaunchedEffect(sources, base, headers) {
        val budget = HtmlResourceBudget(maxRequests = 16, maxBytes = 8 * 1024 * 1024, maxConcurrent = 2)
        for ((id, source) in sources) {
            launch {
                val image = withContext(Dispatchers.IO) {
                    runCatching {
                        val local = source.localUri?.let { raw ->
                            val uri = Uri.parse(raw)
                            if (uri.scheme == "content" || uri.scheme == "file") {
                                runCatching { decodeThumbnail { context.contentResolver.openInputStream(uri) } }.getOrNull()
                            } else null
                        }
                        local ?: source.artifactUrl?.let { url ->
                            HtmlResourceLoader(headers, base, budget).use { loader ->
                                val resource = loader.fetch(url, limit = ThumbnailSourceLimit)
                                decodeThumbnail { resource.bytes.inputStream() }
                            }
                        }
                    }.getOrNull()
                }
                if (image != null) thumbnails[id] = image
            }
        }
    }
    return thumbnails.toMap()
}

private fun decodeThumbnail(open: () -> InputStream?): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val input = open() ?: return null
    input.use { BitmapFactory.decodeStream(it, null, bounds) }
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (longest / sample > ThumbnailEdge) sample *= 2
    val pixels = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = open()?.use { BitmapFactory.decodeStream(it, null, pixels) } ?: return null
    return try {
        ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 72, output) || output.size() > ThumbnailLimit) null
            else output.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}
