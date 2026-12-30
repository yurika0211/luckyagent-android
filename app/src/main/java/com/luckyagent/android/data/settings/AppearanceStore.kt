package com.luckyagent.android.data.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.luckyagent.android.data.media.ChatImageCompress
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

object AppearanceStore {
    const val BACKGROUND_FILE = "chat-background.jpg"
    const val AVATAR_FILE = "avatar.png"
    const val LEGACY_AVATAR_FILE = "avatar.jpg"

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()
    internal data class ImageFile(val file: File, val lastModified: Long?)
    private val imageFiles = ConcurrentHashMap<String, ImageFile>()

    fun file(context: Context, name: String): File = File(context.filesDir, name)

    fun resolveAvatarFile(context: Context, preferredName: String): File? =
        resolveAvatarFile(context.filesDir, preferredName)

    fun imageRequest(context: Context, file: File, version: Long = 0L): ImageRequest {
        val key = "${file.absolutePath}:$version"
        return ImageRequest.Builder(context)
            .data(file)
            .memoryCacheKey(key)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(true)
            .build()
    }

    /** Call on an IO dispatcher because resolving the app's files directory can touch disk. */
    internal fun resolveImageFile(context: Context, name: String, revision: Int): ImageFile {
        val key = "$revision:$name"
        imageFiles[key]?.let { return it }
        val target = resolveAvatarFile(context, name) ?: file(context, name)
        val image = ImageFile(target, target.takeIf(File::exists)?.lastModified())
        if (_revision.value == revision) imageFiles[key] = image
        return image
    }

    internal fun peekImageFile(name: String, revision: Int): ImageFile? = imageFiles["$revision:$name"]

    private fun bumpRevision() {
        _revision.value += 1
        imageFiles.clear()
    }

    fun importImage(context: Context, source: Uri, name: String, maxEdge: Int): Boolean {
        val bitmap = decode(context, source, maxEdge) ?: return false
        val scaled = scaleDown(bitmap, maxEdge)
        if (scaled !== bitmap) bitmap.recycle()
        val target = file(context, name)
        val temp = File(target.parentFile, "$name.tmp")
        val format = avatarCompressFormatForFileName(name)
        val quality = avatarCompressQualityForFileName(name)
        return try {
            FileOutputStream(temp).use { out ->
                if (!scaled.compress(format, quality, out)) return false
            }
            if (target.exists() && !target.delete()) return false
            val renamed = temp.renameTo(target)
            if (renamed && name == AVATAR_FILE) {
                file(context, LEGACY_AVATAR_FILE).delete()
            }
            if (renamed) bumpRevision()
            renamed
        } finally {
            scaled.recycle()
            if (temp.exists()) temp.delete()
        }
    }

    private fun decode(context: Context, source: Uri, maxEdge: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            val decoded = runCatching {
                val decoderSource = ImageDecoder.createSource(context.contentResolver, source)
                ImageDecoder.decodeBitmap(decoderSource) { decoder, info, _ ->
                    val edge = max(info.size.width, info.size.height)
                    if (edge > maxEdge) {
                        val scale = maxEdge.toFloat() / edge
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }
        val orientation = runCatching {
            context.contentResolver.openInputStream(source)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = sampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        val decoded = context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        return if (exifOrientationNeedsTransform(orientation)) {
            ChatImageCompress.applyOrientation(decoded, orientation)
        } else {
            decoded
        }
    }

    fun clear(context: Context, name: String) {
        file(context, name).delete()
        if (name == AVATAR_FILE || name == LEGACY_AVATAR_FILE) {
            file(context, AVATAR_FILE).delete()
            file(context, LEGACY_AVATAR_FILE).delete()
        }
        bumpRevision()
    }

    private fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        while (max(width, height) / sample > maxEdge * 2) sample *= 2
        return sample
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val edge = max(bitmap.width, bitmap.height)
        if (edge <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / edge
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}

internal fun exifOrientationNeedsTransform(orientation: Int): Boolean = orientation in 2..8

internal fun nextAppearanceVersion(currentVersion: Long, nowMs: Long = System.currentTimeMillis()): Long =
    max(currentVersion + 1L, nowMs)

internal fun avatarCompressFormatForFileName(fileName: String): Bitmap.CompressFormat =
    if (fileName.trim().lowercase().endsWith(".png")) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG

internal fun avatarCompressQualityForFileName(fileName: String): Int =
    if (fileName.trim().lowercase().endsWith(".png")) 100 else 85

internal fun resolveAvatarFile(dir: File, preferredName: String): File? {
    val trimmed = preferredName.trim()
    if (trimmed.isEmpty()) return null
    val preferred = File(dir, trimmed)
    if (preferred.exists()) return preferred
    if (trimmed == AppearanceStore.AVATAR_FILE || trimmed == AppearanceStore.LEGACY_AVATAR_FILE) {
        val png = File(dir, AppearanceStore.AVATAR_FILE)
        if (png.exists()) return png
        val jpg = File(dir, AppearanceStore.LEGACY_AVATAR_FILE)
        if (jpg.exists()) return jpg
    }
    return null
}
