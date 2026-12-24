package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtifactHeightCacheTest {
    @Test
    fun widthBucketRoundsPositiveWidthsTo16DpStepsAndRejectsNonFinite() {
        assertEquals(0, artifactWidthBucketDp(0f))
        assertEquals(0, artifactWidthBucketDp(-10f))
        assertEquals(0, artifactWidthBucketDp(Float.NaN))
        assertEquals(0, artifactWidthBucketDp(Float.POSITIVE_INFINITY))
        assertEquals(16, artifactWidthBucketDp(1f))
        assertEquals(320, artifactWidthBucketDp(318f))
        assertEquals(320, artifactWidthBucketDp(322f))
        assertEquals(336, artifactWidthBucketDp(329f))
    }

    @Test
    fun cacheIsolatesEntriesByThemeAndWidthBucketAndEvictsLru() {
        val cache = ArtifactHeightCache(maxEntries = 2)
        val lightKey = ArtifactCacheKey(100, 42, artifactWidthBucketDp(320f), isDark = false)
        val darkKey = ArtifactCacheKey(100, 42, artifactWidthBucketDp(320f), isDark = true)
        val thirdKey = ArtifactCacheKey(200, 88, artifactWidthBucketDp(320f), isDark = false)

        cache.put(lightKey, 180f)
        cache.put(darkKey, 210f)
        assertEquals(180f, cache.get(lightKey))
        // Touch lightKey so darkKey becomes least recently used.
        assertEquals(210f, cache.get(darkKey))
        assertEquals(180f, cache.get(lightKey))

        cache.put(thirdKey, 240f)
        assertEquals(2, cache.size())
        assertEquals(180f, cache.get(lightKey))
        assertNull(cache.get(darkKey))
        assertEquals(240f, cache.get(thirdKey))
    }

    @Test
    fun invalidDimensionsAreNotCached() {
        val cache = ArtifactHeightCache(maxEntries = 4)
        cache.put(ArtifactCacheKey(1, 10, 0, isDark = false), 120f)
        cache.put(ArtifactCacheKey(1, 10, 320, isDark = false), 0f)
        cache.put(ArtifactCacheKey(1, 10, 320, isDark = false), -50f)
        cache.put(ArtifactCacheKey(1, 10, 320, isDark = false), Float.NaN)
        cache.put(ArtifactCacheKey(1, 10, 320, isDark = false), Float.POSITIVE_INFINITY)
        assertEquals(0, cache.size())
    }
}