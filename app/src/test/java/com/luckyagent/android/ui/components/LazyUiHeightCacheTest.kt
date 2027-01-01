package com.luckyagent.android.ui.components

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LazyUiHeightCacheTest {

    @Before
    fun setUp() {
        LazyUiHeightCache.clearForTest()
    }

    @After
    fun tearDown() {
        LazyUiHeightCache.clearForTest()
    }

    @Test
    fun putAndGetRoundtripAndOverwrite() {
        val key = LazyUiHeightCache.mermaidKey("graph TD; A-->B;", screenWidthDp = 390, fontScale = 1.0f)
        assertNull(LazyUiHeightCache.get(key))

        LazyUiHeightCache.put(key, 240.5f)
        assertEquals(240.5f, LazyUiHeightCache.get(key))
        assertEquals(1, LazyUiHeightCache.sizeForTest())

        LazyUiHeightCache.put(key, 312f)
        assertEquals(312f, LazyUiHeightCache.get(key))
        assertEquals(1, LazyUiHeightCache.sizeForTest())
    }

    @Test
    fun ignoresNonPositiveAndNonFiniteHeights() {
        val key = LazyUiHeightCache.inlineHtmlKey("<p>hi</p>", "https://example.com", 360, 1.0f)

        LazyUiHeightCache.put(key, 0f)
        LazyUiHeightCache.put(key, -1f)
        LazyUiHeightCache.put(key, -250f)
        LazyUiHeightCache.put(key, Float.NaN)
        LazyUiHeightCache.put(key, Float.POSITIVE_INFINITY)
        LazyUiHeightCache.put(key, Float.NEGATIVE_INFINITY)

        assertNull(LazyUiHeightCache.get(key))
        assertEquals(0, LazyUiHeightCache.sizeForTest())

        // Invalid updates also must not overwrite an existing valid entry.
        LazyUiHeightCache.put(key, 180f)
        LazyUiHeightCache.put(key, 0f)
        LazyUiHeightCache.put(key, Float.NaN)
        assertEquals(180f, LazyUiHeightCache.get(key))
    }

    @Test
    fun lruEvictsOldestAtMaxEntriesAndRefreshesOnAccess() {
        val keys = List(LazyUiHeightCache.MAX_ENTRIES + 1) { index ->
            LazyUiHeightCache.imageKey("https://example.com/img-$index.png", screenWidthDp = 400)
        }

        for (i in 0 until LazyUiHeightCache.MAX_ENTRIES) {
            LazyUiHeightCache.put(keys[i], (100 + i).toFloat())
        }
        assertEquals(LazyUiHeightCache.MAX_ENTRIES, LazyUiHeightCache.sizeForTest())

        // Touch keys[0] so it becomes most recently used; keys[1] becomes the LRU candidate.
        assertEquals(100f, LazyUiHeightCache.get(keys[0]))

        LazyUiHeightCache.put(keys[LazyUiHeightCache.MAX_ENTRIES], 999f)
        assertEquals(LazyUiHeightCache.MAX_ENTRIES, LazyUiHeightCache.sizeForTest())
        assertEquals(100f, LazyUiHeightCache.get(keys[0]))
        assertNull(LazyUiHeightCache.get(keys[1]))
        assertEquals(999f, LazyUiHeightCache.get(keys[LazyUiHeightCache.MAX_ENTRIES]))
    }

    @Test
    fun widthBucketAndFontScaleBucketIsolateKeys() {
        assertEquals(0, LazyUiHeightCache.widthBucket(-20))
        assertEquals(390, LazyUiHeightCache.widthBucket(390))

        assertEquals(10, LazyUiHeightCache.fontScaleBucket(0.2f))
        assertEquals(20, LazyUiHeightCache.fontScaleBucket(1.0f))
        assertEquals(80, LazyUiHeightCache.fontScaleBucket(5.5f))

        val narrow = LazyUiHeightCache.mermaidKey("graph LR; A-->B;", screenWidthDp = 360, fontScale = 1.0f)
        val wide = LazyUiHeightCache.mermaidKey("graph LR; A-->B;", screenWidthDp = 412, fontScale = 1.0f)
        val largeFont = LazyUiHeightCache.mermaidKey("graph LR; A-->B;", screenWidthDp = 360, fontScale = 1.3f)

        assertNotEquals(narrow, wide)
        assertNotEquals(narrow, largeFont)

        LazyUiHeightCache.put(narrow, 160f)
        LazyUiHeightCache.put(wide, 200f)
        LazyUiHeightCache.put(largeFont, 220f)

        assertEquals(160f, LazyUiHeightCache.get(narrow))
        assertEquals(200f, LazyUiHeightCache.get(wide))
        assertEquals(220f, LazyUiHeightCache.get(largeFont))
    }

    @Test
    fun openUiHtmlKeyIsolatesTreeNodeSourceBaseUrlAndFontFamily() {
        val base = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-1",
            nodeId = "node-1",
            source = "<div>hello</div>",
            baseUrl = "https://host/a",
            fontFamily = "sans",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )
        val diffTree = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-2",
            nodeId = "node-1",
            source = "<div>hello</div>",
            baseUrl = "https://host/a",
            fontFamily = "sans",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )
        val diffNode = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-1",
            nodeId = "node-2",
            source = "<div>hello</div>",
            baseUrl = "https://host/a",
            fontFamily = "sans",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )
        val diffSource = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-1",
            nodeId = "node-1",
            source = "<div>world</div>",
            baseUrl = "https://host/a",
            fontFamily = "sans",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )
        val diffBaseUrl = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-1",
            nodeId = "node-1",
            source = "<div>hello</div>",
            baseUrl = "https://host/b",
            fontFamily = "sans",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )
        val diffFont = LazyUiHeightCache.openUiHtmlKey(
            treeId = "tree-1",
            nodeId = "node-1",
            source = "<div>hello</div>",
            baseUrl = "https://host/a",
            fontFamily = "serif",
            screenWidthDp = 390,
            fontScale = 1.0f,
        )

        assertEquals(LazyUiBlockKind.OPEN_UI_HTML, base.kind)
        assertNotEquals(base, diffTree)
        assertNotEquals(base, diffNode)
        assertNotEquals(base, diffSource)
        assertNotEquals(base, diffBaseUrl)
        assertNotEquals(base, diffFont)
    }

    @Test
    fun svgKeyIsolatesScopeAndViewportWithZeroFontScale() {
        val mdKey = LazyUiHeightCache.svgKey("<svg></svg>", screenWidthDp = 390, viewportDp = 800, scope = "md")
        val openUiKey = LazyUiHeightCache.svgKey("<svg></svg>", screenWidthDp = 390, viewportDp = 800, scope = "openui")
        val tallerViewport = LazyUiHeightCache.svgKey("<svg></svg>", screenWidthDp = 390, viewportDp = 920, scope = "md")

        assertEquals(LazyUiBlockKind.SVG, mdKey.kind)
        assertEquals(0, mdKey.fontScaleBucket)
        assertNotEquals(mdKey, openUiKey)
        assertNotEquals(mdKey, tallerViewport)
    }

    @Test
    fun imageAndLatexKeyBuildersSetExpectedBuckets() {
        val image = LazyUiHeightCache.imageKey("https://example.com/a.webp", screenWidthDp = 412)
        assertEquals(LazyUiBlockKind.IMAGE, image.kind)
        assertEquals(412, image.widthBucketDp)
        assertEquals(0, image.fontScaleBucket)

        val displayMath = LazyUiHeightCache.latexBlockKey("\\frac{a}{b}", display = true, textSizeDpBucket = 16)
        val inlineMath = LazyUiHeightCache.latexBlockKey("\\frac{a}{b}", display = false, textSizeDpBucket = 16)
        assertEquals(LazyUiBlockKind.LATEX_BLOCK, displayMath.kind)
        assertEquals(0, displayMath.widthBucketDp)
        assertEquals(16, displayMath.fontScaleBucket)
        assertNotEquals(displayMath, inlineMath)
    }

    @Test
    fun contentFingerprintIsStableCompactAndSeparatesPartBoundaries() {
        val fp1 = LazyUiHeightCache.contentFingerprint("ab", "c")
        val fp2 = LazyUiHeightCache.contentFingerprint("ab", "c")
        val fpShifted = LazyUiHeightCache.contentFingerprint("a", "bc")
        val fpNullEmbeddedA = LazyUiHeightCache.contentFingerprint("a\u0000b", "c")
        val fpNullEmbeddedB = LazyUiHeightCache.contentFingerprint("a", "b\u0000c")

        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fpShifted)
        assertNotEquals(fpNullEmbeddedA, fpNullEmbeddedB)

        val largeSource = "<svg>" + "path".repeat(5_000) + "</svg>"
        val largeFp = LazyUiHeightCache.contentFingerprint(largeSource)
        assertTrue("Expected compact fingerprint, got length ${largeFp.length}", largeFp.length <= 32)
    }
}
