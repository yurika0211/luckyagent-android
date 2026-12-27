package com.luckyagent.android.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import org.jsoup.Jsoup

data class LinkPreview(
    val url: String,
    val title: String,
    val description: String,
    val site: String,
    val image: String?,
)

internal fun parseLinkPreview(url: String, html: String, contentType: String?): LinkPreview? {
    val type = contentType?.substringBefore(';')?.trim()?.lowercase()
    if (type !in setOf("text/html", "application/xhtml+xml")) return null
    val page = chatHttps(url) ?: return null
    val doc = Jsoup.parse(html, url)
    fun meta(property: String) = doc.selectFirst("meta[property=$property],meta[name=$property]")
        ?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
    val title = meta("og:title") ?: doc.title().trim().takeIf { it.isNotEmpty() } ?: return null
    val description = meta("og:description") ?: meta("description").orEmpty()
    val image = meta("og:image")?.let { page.resolve(it) }?.toString()?.let(::inAppBrowserUrl)
    return LinkPreview(url, title.take(160), description.take(240), meta("og:site_name")?.take(60) ?: page.host, image)
}

private suspend fun fetchCover(page: HttpUrl, preview: LinkPreview): Bitmap? {
    val url = trustedCover(page, preview.image) ?: return null
    val bytes = previewBytes(url, true) ?: return null
    return withContext(Dispatchers.Default) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096 ||
            bounds.outMimeType !in setOf("image/jpeg", "image/png", "image/webp")) return@withContext null
        bounds.inJustDecodeBounds = false
        bounds.inSampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / bounds.inSampleSize > 768) bounds.inSampleSize *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    }
}

@Composable
internal fun LinkPreviewCard(url: String, onOpen: () -> Unit) {
    val page = remember(url) { chatHttps(url) } ?: return
    val provider = remember(page) { videoProvider(page) }
    var requested by remember(url) { mutableStateOf(false) }
    var finished by remember(url) { mutableStateOf(false) }
    var preview by remember(url) { mutableStateOf<LinkPreview?>(null) }
    var cover by remember(url) { mutableStateOf<Bitmap?>(null) }
    if (requested) LaunchedEffect(url) {
        val bytes = previewBytes(page, false)
        val card = bytes?.let {
            withContext(Dispatchers.Default) {
                runCatching { parseLinkPreview(url, String(it, Charsets.UTF_8), "text/html") }.getOrNull()
            }
        }
        preview = card
        finished = true
        if (card != null && provider != null) cover = fetchCover(page, card)
    }
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(shape)
        .background(colors.surfaceAlt).border(1.dp, colors.border, shape)) {
        cover?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 164.dp), contentScale = ContentScale.Crop)
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(listOfNotNull(provider, page.host).joinToString(" · "), color = colors.textSecondary,
                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            preview?.let {
                Text(it.title, color = colors.text, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (it.description.isNotBlank()) Text(it.description, color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (requested && preview == null) Text(if (finished) "暂无预览" else "正在读取预览",
                color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth()) {
                if (!requested) TextButton(onClick = { requested = true }, modifier = Modifier.weight(1f)) {
                    Text(if (provider != null) "加载封面" else "加载预览", color = colors.accent)
                }
                TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                    Text(if (provider == null) "打开网页" else "前往播放", color = colors.accent)
                }
            }
        }
    }
}

@Composable
internal fun MessageLinkCards(markdown: ParsedMarkdown) {
    val pages = remember(markdown) {
        val nodes = markdown.blocks.flatMap { block ->
            when (block) {
                is MdBlock.Paragraph -> markdown.richNodes[block.text].orEmpty()
                is MdBlock.ListItem -> markdown.richNodes[block.text].orEmpty()
                is MdBlock.Heading -> markdown.richNodes[block.text].orEmpty()
                else -> emptyList()
            }
        }
        linkCandidates(nodes)
    }
    var open by remember(markdown) { mutableStateOf<String?>(null) }
    open?.let { InAppBrowser(it) { open = null } }
    key(markdown) {
        pages.forEach { url ->
            key(url) { LinkPreviewCard(url) { open = url } }
        }
    }
}
