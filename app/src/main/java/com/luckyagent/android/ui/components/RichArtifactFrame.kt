package com.luckyagent.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverDarkColors
import com.luckyagent.android.ui.theme.CloverLightColors
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import kotlin.math.roundToInt

internal data class ArtifactCacheKey(
    val contentHash: Int,
    val contentLength: Int,
    val widthBucketDp: Int,
    val isDark: Boolean,
)

internal fun artifactWidthBucketDp(widthDp: Float): Int {
    if (widthDp <= 0f || widthDp.isNaN() || widthDp.isInfinite()) return 0
    return ((widthDp / 16f).roundToInt() * 16).coerceAtLeast(16)
}

internal open class ArtifactHeightCache(private val maxEntries: Int = 128) {
    private val capacity = maxEntries.coerceAtLeast(1)
    private val map = object : LinkedHashMap<ArtifactCacheKey, Float>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ArtifactCacheKey, Float>?): Boolean =
            size > capacity
    }

    @Synchronized
    fun get(key: ArtifactCacheKey): Float? = map[key]

    @Synchronized
    fun put(key: ArtifactCacheKey, heightDp: Float) {
        if (key.widthBucketDp <= 0 || heightDp <= 0f || heightDp.isNaN() || heightDp.isInfinite()) return
        map[key] = heightDp
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}

internal object SharedArtifactHeightCache : ArtifactHeightCache(maxEntries = 128)

/**
 * Shared frame for inline Mermaid diagrams, HTML previews, and static SVG cards.
 * Uses [BoxWithConstraints] so the exact container width bucket is known on Frame 1
 * for synchronous [ArtifactHeightCache] hits without a fallback-height flash.
 */
@Composable
internal fun RichArtifactFrame(
    active: Boolean,
    label: String,
    contentHash: Int,
    contentLength: Int,
    isDark: Boolean = CloverTheme.isDark,
    measuredHeightDpForWidth: (widthDp: Float) -> Float?,
    fallbackHeightDpForWidth: (widthDp: Float) -> Float,
    backgroundColor: Color,
    expandButtonBackground: Color,
    expandContentDescription: String,
    onExpand: () -> Unit,
    showExpandButton: Boolean = true,
    cache: ArtifactHeightCache = SharedArtifactHeightCache,
    minHeightDp: Float = 48f,
    maxHeightDp: Float = 1000f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(widthDp: Float) -> Unit,
) {
    val colors = CloverTheme.colors
    val shape = RoundedCornerShape(CloverRadii.Nested)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        val frameWidthDp = maxWidth.value.takeIf { it > 0f && !it.isNaN() && !it.isInfinite() } ?: 320f
        val widthBucketDp = artifactWidthBucketDp(frameWidthDp)
        val cacheKey = remember(contentHash, contentLength, widthBucketDp, isDark) {
            ArtifactCacheKey(
                contentHash = contentHash,
                contentLength = contentLength,
                widthBucketDp = widthBucketDp,
                isDark = isDark,
            )
        }
        val measuredHeightDp = measuredHeightDpForWidth(frameWidthDp)

        LaunchedEffect(cacheKey, measuredHeightDp) {
            if (measuredHeightDp != null && measuredHeightDp > 0f && cacheKey.widthBucketDp > 0) {
                cache.put(cacheKey, measuredHeightDp)
            }
        }

        val cachedHeight = remember(cacheKey, measuredHeightDp) { cache.get(cacheKey) }
        val fallbackHeightDp = fallbackHeightDpForWidth(frameWidthDp)
        val resolvedHeightDp = (measuredHeightDp ?: cachedHeight ?: fallbackHeightDp)
            .coerceIn(minHeightDp, maxHeightDp)
        val effectiveBackground = if (active) backgroundColor else colors.surfaceAlt
        val lightBg = effectiveBackground.luminance() > 0.5f
        val borderStroke = BorderStroke(
            0.5.dp,
            if (lightBg) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f),
        )
        val expandChipBg = expandButtonBackground.compositeOver(effectiveBackground)
        val resolvedExpandTint = if (expandChipBg.luminance() > 0.5f) {
            CloverLightColors.textSecondary
        } else {
            CloverDarkColors.textSecondary
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(resolvedHeightDp.dp)
                .clip(shape)
                .background(effectiveBackground)
                .border(borderStroke, shape),
        ) {
            if (active) {
                content(frameWidthDp)
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CloverVectorMark(
                        size = 24.dp,
                        monochromeTint = colors.textTertiary,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                    )
                }
            }
            if (showExpandButton) {
                IconButton(
                    onClick = onExpand,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(44.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(expandButtonBackground)
                            .border(0.5.dp, colors.border.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInFull,
                            contentDescription = expandContentDescription,
                            tint = resolvedExpandTint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}