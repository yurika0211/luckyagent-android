package com.luckyagent.android.ui.graph

enum class GraphZoomLod {
    Macro,
    Standard,
    Detail,
}

fun resolveGraphZoomLod(scale: Float): GraphZoomLod {
    if (!scale.isFinite()) return GraphZoomLod.Standard
    return when {
        scale < 0.45f -> GraphZoomLod.Macro
        scale <= 1.35f -> GraphZoomLod.Standard
        else -> GraphZoomLod.Detail
    }
}

data class GraphLabelCandidate(
    val id: String,
    val text: String,
    val centerX: Float,
    val topY: Float,
    val widthPx: Float,
    val heightPx: Float,
    val priority: Int = 0,
    val forceVisible: Boolean = false,
)

data class GraphLabelPlacement(
    val id: String,
    val text: String,
    val centerX: Float,
    val topY: Float,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * Deterministically selects non-overlapping label placements inside the visible viewport,
 * prioritizing [GraphLabelCandidate.forceVisible] and higher [GraphLabelCandidate.priority].
 */
fun cullGraphLabels(
    candidates: List<GraphLabelCandidate>,
    viewportWidth: Float,
    viewportHeight: Float,
    paddingPx: Float = 6f,
    maxVisible: Int = 36,
): List<GraphLabelPlacement> {
    if (candidates.isEmpty() || maxVisible <= 0 || viewportWidth <= 0f || viewportHeight <= 0f) {
        return emptyList()
    }
    val safePadding = paddingPx.coerceAtLeast(0f)
    val ordered = candidates.sortedWith(
        compareByDescending<GraphLabelCandidate> { it.forceVisible }
            .thenByDescending { it.priority }
            .thenBy { it.id },
    )
    val placed = ArrayList<GraphLabelPlacement>(minOf(ordered.size, maxVisible))
    for (candidate in ordered) {
        if (placed.size >= maxVisible) break
        if (candidate.text.isBlank()) continue
        if (!candidate.centerX.isFinite() || !candidate.topY.isFinite() ||
            !candidate.widthPx.isFinite() || !candidate.heightPx.isFinite()
        ) {
            continue
        }
        if (candidate.widthPx <= 0f || candidate.heightPx <= 0f) continue
        val left = candidate.centerX - candidate.widthPx / 2f
        val right = candidate.centerX + candidate.widthPx / 2f
        val top = candidate.topY
        val bottom = candidate.topY + candidate.heightPx
        if (left < 0f || right > viewportWidth || top < 0f || bottom > viewportHeight) {
            continue
        }
        val overlaps = placed.any { other ->
            left < other.right + safePadding &&
                right + safePadding > other.left &&
                top < other.bottom + safePadding &&
                bottom + safePadding > other.top
        }
        if (overlaps) continue
        placed += GraphLabelPlacement(
            id = candidate.id,
            text = candidate.text,
            centerX = candidate.centerX,
            topY = candidate.topY,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
        )
    }
    return placed
}
