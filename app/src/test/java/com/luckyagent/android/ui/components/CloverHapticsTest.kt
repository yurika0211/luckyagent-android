package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloverHapticsTest {

    @Test
    fun sliderHapticBucketHandlesFivePercentAndFontScaleBoundaries() {
        assertEquals(0, sliderHapticBucket(0f, 5f))
        assertEquals(0, sliderHapticBucket(4.99f, 5f))
        assertEquals(1, sliderHapticBucket(5f, 5f))
        assertEquals(1, sliderHapticBucket(9.99f, 5f))
        assertEquals(20, sliderHapticBucket(100f, 5f))

        assertEquals(17, sliderHapticBucket(0.85f, 0.05f))
        assertEquals(17, sliderHapticBucket(0.899f, 0.05f))
        assertEquals(18, sliderHapticBucket(0.90f, 0.05f))
        assertEquals(27, sliderHapticBucket(1.35f, 0.05f))
    }

    @Test
    fun sliderHapticBucketHandlesNanAndNonPositiveStepSafely() {
        assertEquals(0, sliderHapticBucket(Float.NaN, 5f))
        assertEquals(0, sliderHapticBucket(25f, 0f))
        assertEquals(0, sliderHapticBucket(25f, -5f))
    }

    @Test
    fun shouldTriggerSliderTickOnlyWhenBucketChanges() {
        assertFalse(shouldTriggerSliderTick(0, 0))
        assertFalse(shouldTriggerSliderTick(3, 3))
        assertTrue(shouldTriggerSliderTick(3, 4))
        assertTrue(shouldTriggerSliderTick(4, 3))
    }
}
