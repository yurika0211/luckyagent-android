package com.luckyagent.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.luckyagent.android.data.settings.AppearanceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves an appearance image file (`chat-background.jpg` / `avatar.jpg`) off the
 * main thread and caches its `ImageRequest` across recompositions.
 */
@Composable
internal fun rememberAppearanceImageRequest(
    fileName: String,
    crossfade: Boolean = true,
    version: Long = 0L,
): ImageRequest? {
    val context = LocalContext.current
    val trimmed = fileName.trim()
    val revision by AppearanceStore.revision.collectAsStateWithLifecycle()
    var image by remember(trimmed, revision, context) {
        mutableStateOf(AppearanceStore.peekImageFile(trimmed, revision))
    }
    LaunchedEffect(trimmed, revision, context) {
        if (trimmed.isNotEmpty() && image == null) {
            image = withContext(Dispatchers.IO) { AppearanceStore.resolveImageFile(context, trimmed, revision) }
        }
    }
    return remember(image, crossfade, version, context) {
        val resolved = image ?: return@remember null
        val stamp = resolved.lastModified ?: return@remember null
        val cacheKey = "${resolved.file.absolutePath}:$stamp:$version"
        ImageRequest.Builder(context)
            .data(resolved.file)
            .memoryCacheKey(cacheKey)
            .diskCachePolicy(CachePolicy.DISABLED)
            .apply { if (crossfade) crossfade(true) }
            .build()
    }
}
