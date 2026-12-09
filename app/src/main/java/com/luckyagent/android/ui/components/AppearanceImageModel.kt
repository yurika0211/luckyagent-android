package com.luckyagent.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
): ImageRequest? {
    val context = LocalContext.current
    val trimmed = fileName.trim()
    val revision by AppearanceStore.revision.collectAsStateWithLifecycle()
    val cachedStamp = remember(trimmed, revision) {
        if (trimmed.isEmpty()) null else AppearanceStore.peekLastModified(trimmed)
    }
    val stamp by produceState(initialValue = cachedStamp, trimmed, revision, context) {
        value = if (trimmed.isEmpty()) {
            null
        } else {
            AppearanceStore.peekLastModified(trimmed)
                ?: withContext(Dispatchers.IO) { AppearanceStore.cachedLastModified(context, trimmed) }
        }
    }
    return remember(trimmed, stamp, crossfade, context) {
        val currentStamp = stamp ?: return@remember null
        val file = AppearanceStore.file(context, trimmed)
        val cacheKey = "${file.absolutePath}:$currentStamp"
        ImageRequest.Builder(context)
            .data(file)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .apply { if (crossfade) crossfade(true) }
            .build()
    }
}
