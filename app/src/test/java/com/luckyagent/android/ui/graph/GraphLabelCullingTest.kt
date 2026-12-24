package com.luckyagent.android.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphLabelCullingTest {
    @Test
    fun resolveGraphZoomLodCoversMacroStandardAndDetail() {
        assertEquals(GraphZoomLod.Macro, resolveGraphZoomLod(0.2f))
        assertEquals(GraphZoomLod.Macro, resolveGraphZoomLod(0.44f))
        assertEquals(GraphZoomLod.Standard, resolveGraphZoomLod(0.45f))
        assertEquals(GraphZoomLod.Standard, resolveGraphZoomLod(1.0f))
        assertEquals(GraphZoomLod.Standard, resolveGraphZoomLod(1.35f))
        assertEquals(GraphZoomLod.Detail, resolveGraphZoomLod(1.36f))
        assertEquals(GraphZoomLod.Detail, resolveGraphZoomLod(3.0f))
        assertEquals(GraphZoomLod.Standard, resolveGraphZoomLod(Float.NaN))
    }

    @Test
    fun cullGraphLabelsPrioritizesForceVisibleAndHighPriorityWithZeroOverlap() {
        val candidates = listOf(
            GraphLabelCandidate("low", "Low", centerX = 100f, topY = 100f, widthPx = 80f, heightPx = 20f, priority = 1),
            GraphLabelCandidate("high", "High", centerX = 110f, topY = 104f, widthPx = 80f, heightPx = 20f, priority = 10),
            GraphLabelCandidate("forced", "Forced", centerX = 105f, topY = 102f, widthPx = 80f, heightPx = 20f, priority = 0, forceVisible = true),
            GraphLabelCandidate("separate", "Separate", centerX = 260f, topY = 100f, widthPx = 80f, heightPx = 20f, priority = 5),
        )

        val placed = cullGraphLabels(candidates, viewportWidth = 400f, viewportHeight = 300f, paddingPx = 6f)
        assertEquals(listOf("forced", "separate"), placed.map { it.id })

        // Verify zero AABB overlap including padding
        for (i in placed.indices) {
            for (j in i + 1 until placed.size) {
                val a = placed[i]
                val b = placed[j]
                val overlap = a.left < b.right + 6f && a.right + 6f > b.left &&
                    a.top < b.bottom + 6f && a.bottom + 6f > b.top
                assertFalse("Labels ${a.id} and ${b.id} overlap", overlap)
            }
        }
    }

    @Test
    fun cullGraphLabelsClipsOutOfViewportAndRespectsMaxVisible() {
        val candidates = listOf(
            GraphLabelCandidate("out_left", "Left", centerX = 10f, topY = 50f, widthPx = 60f, heightPx = 20f, priority = 100),
            GraphLabelCandidate("out_bottom", "Bottom", centerX = 150f, topY = 290f, widthPx = 60f, heightPx = 20f, priority = 100),
            GraphLabelCandidate("in_1", "In 1", centerX = 150f, topY = 40f, widthPx = 60f, heightPx = 20f, priority = 9),
            GraphLabelCandidate("in_2", "In 2", centerX = 150f, topY = 90f, widthPx = 60f, heightPx = 20f, priority = 8),
            GraphLabelCandidate("in_3", "In 3", centerX = 150f, topY = 140f, widthPx = 60f, heightPx = 20f, priority = 7),
        )

        val placed = cullGraphLabels(candidates, viewportWidth = 300f, viewportHeight = 300f, paddingPx = 6f, maxVisible = 2)
        assertEquals(listOf("in_1", "in_2"), placed.map { it.id })
        assertTrue(placed.all { it.left >= 0f && it.right <= 300f && it.top >= 0f && it.bottom <= 300f })
    }
}
