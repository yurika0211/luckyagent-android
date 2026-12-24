package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialityAndHapticsTest {

    @Test
    fun wallpaperScrimAlphaIsExactAndBounded() {
        assertEquals(0f, wallpaperScrimAlpha(0), 0.001f)
        assertEquals(0f, wallpaperScrimAlpha(-20), 0.001f)
        assertEquals(0.12f, wallpaperScrimAlpha(12), 0.001f)
        assertEquals(0.70f, wallpaperScrimAlpha(70), 0.001f)
        assertEquals(0.70f, wallpaperScrimAlpha(120), 0.001f)
    }

    @Test
    fun effectiveCardAndChromeAlphaUseSolidPaperWithoutWallpaper() {
        assertEquals(1f, effectiveCardAlpha(hasWallpaper = false, userCardOpacity = 0.42f), 0.001f)
        assertEquals(1f, effectiveChromeAlpha(hasWallpaper = false, userChromeOpacity = 0.15f), 0.001f)

        assertEquals(0.42f, effectiveCardAlpha(hasWallpaper = true, userCardOpacity = 0.42f), 0.001f)
        assertEquals(0.15f, effectiveChromeAlpha(hasWallpaper = true, userChromeOpacity = 0.15f), 0.001f)
        assertEquals(0f, effectiveCardAlpha(hasWallpaper = true, userCardOpacity = -0.2f), 0.001f)
        assertEquals(1f, effectiveChromeAlpha(hasWallpaper = true, userChromeOpacity = 1.5f), 0.001f)
    }

    @Test
    fun sliderHapticBucketsTriggerOnlyAcrossStepBoundaries() {
        assertEquals(0, sliderHapticBucket(0f))
        assertEquals(0, sliderHapticBucket(4.9f))
        assertEquals(1, sliderHapticBucket(5.0f))
        assertEquals(1, sliderHapticBucket(9.9f))
        assertEquals(2, sliderHapticBucket(10.0f))

        assertFalse(shouldTriggerSliderTick(1, 1))
        assertTrue(shouldTriggerSliderTick(1, 2))
        assertTrue(shouldTriggerSliderTick(2, 1))
    }
}
