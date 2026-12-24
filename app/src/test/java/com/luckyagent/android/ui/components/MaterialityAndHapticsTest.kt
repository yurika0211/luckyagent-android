package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialityAndHapticsTest {

    @Test
    fun backdropBlurRequiresApi31OrHigher() {
        assertFalse(shouldUseBackdropBlur(26))
        assertFalse(shouldUseBackdropBlur(30))
        assertTrue(shouldUseBackdropBlur(31))
        assertTrue(shouldUseBackdropBlur(35))
    }

    @Test
    fun adaptiveWallpaperScrimCompensatesWhenBlurUnavailableAndBoundsResult() {
        val lightBlur = adaptiveWallpaperScrimAlpha(dimPercent = 12, blurSupported = true, isDark = false)
        val lightNoBlur = adaptiveWallpaperScrimAlpha(dimPercent = 12, blurSupported = false, isDark = false)
        val darkBlur = adaptiveWallpaperScrimAlpha(dimPercent = 12, blurSupported = true, isDark = true)
        val darkNoBlur = adaptiveWallpaperScrimAlpha(dimPercent = 12, blurSupported = false, isDark = true)

        assertTrue(lightNoBlur > lightBlur)
        assertTrue(darkNoBlur > darkBlur)
        assertTrue(darkBlur >= lightBlur)
        assertEquals(0f, adaptiveWallpaperScrimAlpha(dimPercent = -20, blurSupported = true, isDark = false), 0.001f)
        val maxDarkNoBlur = adaptiveWallpaperScrimAlpha(dimPercent = 120, blurSupported = false, isDark = true)
        assertEquals(0.82f, maxDarkNoBlur, 0.001f)
        assertTrue(maxDarkNoBlur in 0f..0.85f)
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
