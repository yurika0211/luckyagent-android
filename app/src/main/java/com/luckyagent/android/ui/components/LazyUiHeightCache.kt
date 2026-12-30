package com.luckyagent.android.ui.components

import java.util.LinkedHashMap
import kotlin.math.roundToInt

internal enum class LazyUiBlockKind {
    OPEN_UI_HTML,
    INLINE_HTML,
    MERMAID,
    SVG,
    IMAGE,
    LATEX_BLOCK,
}

internal data class LazyUiHeightKey(
    val kind: LazyUiBlockKind,
    val contentFingerprint: String,
    val widthBucketDp: Int,
    val fontScaleBucket: Int,
)

/**
 * In-memory LRU cache of measured rendered heights (in dp) for lazy-loaded
 * chat UI blocks (OpenUI WebWidgets, inline HTML, Mermaid, SVG, images, LaTeX).
 *
 * Keys hold only a compact content fingerprint plus layout bucket parameters so
 * raw HTML, SVG, or base64 payloads are never retained in memory.
 */
internal object LazyUiHeightCache {
    const val MAX_ENTRIES = 512

    private val FNV64_OFFSET_BASIS: Long = 0xcbf29ce484222325uL.toLong()
    private const val FNV64_PRIME: Long = 0x100000001b3L
    private val FNV32_OFFSET_BASIS: Int = 0x811c9dc5u.toInt()
    private const val FNV32_PRIME: Int = 0x01000193
    private const val HEX_DIGITS = "0123456789abcdef"

    private val entries = LinkedHashMap<LazyUiHeightKey, Float>(
        64,
        0.75f,
        true,
    )

    fun get(key: LazyUiHeightKey): Float? = synchronized(entries) {
        entries[key]
    }

    fun put(key: LazyUiHeightKey, heightDp: Float) {
        if (!heightDp.isFinite() || heightDp <= 0f) return
        synchronized(entries) {
            entries[key] = heightDp
            while (entries.size > MAX_ENTRIES) {
                entries.remove(entries.entries.first().key)
            }
        }
    }

    internal fun clearForTest() {
        synchronized(entries) { entries.clear() }
    }

    internal fun sizeForTest(): Int = synchronized(entries) { entries.size }

    /**
     * Computes a compact deterministic fingerprint using 64-bit FNV-1a and a
     * secondary 32-bit FNV-1a over `\u0000`-separated parts (with per-part and
     * total length folded in), without retaining any input strings.
     */
    internal fun contentFingerprint(vararg parts: String): String {
        var h64 = FNV64_OFFSET_BASIS
        var h32 = FNV32_OFFSET_BASIS
        var totalLength = 0
        for (i in parts.indices) {
            if (i > 0) {
                h64 = (h64 xor 0L) * FNV64_PRIME
                h32 = (h32 xor 0) * FNV32_PRIME
            }
            val part = parts[i]
            val len = part.length
            totalLength += len
            h64 = (h64 xor len.toLong()) * FNV64_PRIME
            h32 = (h32 xor len) * FNV32_PRIME
            for (j in 0 until len) {
                val code = part[j].code
                val lo = code and 0xFF
                val hi = code ushr 8
                h64 = (h64 xor lo.toLong()) * FNV64_PRIME
                h64 = (h64 xor hi.toLong()) * FNV64_PRIME
                h32 = (h32 xor lo) * FNV32_PRIME
                h32 = (h32 xor hi) * FNV32_PRIME
            }
        }
        return buildString(28) {
            appendHex64(h64)
            appendHex32(h32)
            append(':')
            append(totalLength.toString(16))
        }
    }

    fun widthBucket(screenWidthDp: Int): Int = screenWidthDp.coerceAtLeast(0)

    fun fontScaleBucket(fontScale: Float): Int {
        val safeScale = if (fontScale.isNaN()) 1f else fontScale
        return (safeScale.coerceIn(0.5f, 4f) * 20f).roundToInt()
    }

    fun openUiHtmlKey(
        treeId: String,
        nodeId: String,
        source: String,
        baseUrl: String,
        fontFamily: String,
        screenWidthDp: Int,
        fontScale: Float,
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.OPEN_UI_HTML,
        contentFingerprint = contentFingerprint(treeId, nodeId, source, baseUrl, fontFamily),
        widthBucketDp = widthBucket(screenWidthDp),
        fontScaleBucket = fontScaleBucket(fontScale),
    )

    fun inlineHtmlKey(
        source: String,
        baseUrl: String,
        screenWidthDp: Int,
        fontScale: Float,
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.INLINE_HTML,
        contentFingerprint = contentFingerprint(source, baseUrl),
        widthBucketDp = widthBucket(screenWidthDp),
        fontScaleBucket = fontScaleBucket(fontScale),
    )

    fun mermaidKey(
        source: String,
        screenWidthDp: Int,
        fontScale: Float,
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.MERMAID,
        contentFingerprint = contentFingerprint(source),
        widthBucketDp = widthBucket(screenWidthDp),
        fontScaleBucket = fontScaleBucket(fontScale),
    )

    fun svgKey(
        source: String,
        screenWidthDp: Int,
        viewportDp: Int,
        scope: String = "md",
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.SVG,
        contentFingerprint = contentFingerprint(scope, viewportDp.toString(), source),
        widthBucketDp = widthBucket(screenWidthDp),
        fontScaleBucket = 0,
    )

    fun imageKey(
        sourceOrUrl: String,
        screenWidthDp: Int,
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.IMAGE,
        contentFingerprint = contentFingerprint(sourceOrUrl),
        widthBucketDp = widthBucket(screenWidthDp),
        fontScaleBucket = 0,
    )

    fun latexBlockKey(
        latex: String,
        display: Boolean,
        textSizeDpBucket: Int,
    ): LazyUiHeightKey = LazyUiHeightKey(
        kind = LazyUiBlockKind.LATEX_BLOCK,
        contentFingerprint = contentFingerprint(if (display) "display" else "inline", latex),
        widthBucketDp = 0,
        fontScaleBucket = textSizeDpBucket,
    )

    private fun StringBuilder.appendHex64(value: Long) {
        for (shift in 60 downTo 0 step 4) {
            append(HEX_DIGITS[((value ushr shift) and 0xFL).toInt()])
        }
    }

    private fun StringBuilder.appendHex32(value: Int) {
        for (shift in 28 downTo 0 step 4) {
            append(HEX_DIGITS[(value ushr shift) and 0xF])
        }
    }
}
