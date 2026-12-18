package com.luckyagent.android.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLevelTest {
    @Test
    fun silenceAndNoiseFloorStayFlat() {
        assertEquals(0f, voiceLevelFromAmplitude(0), 0f)
        assertEquals(0f, voiceLevelFromAmplitude(-1), 0f)
        // -50 dBFS is below the 45 dB window.
        assertEquals(0f, voiceLevelFromAmplitude(100), 0f)
    }

    @Test
    fun fullScaleIsOne() {
        assertEquals(1f, voiceLevelFromAmplitude(32767), 1e-4f)
        assertEquals(1f, voiceLevelFromAmplitude(40000), 0f)
    }

    @Test
    fun speechLandsInTheMiddleAndRisesWithLoudness() {
        val quiet = voiceLevelFromAmplitude(1_000)
        val normal = voiceLevelFromAmplitude(5_000)
        val loud = voiceLevelFromAmplitude(15_000)
        assertTrue(quiet in 0.2f..0.4f)
        assertTrue(normal in 0.5f..0.7f)
        assertTrue(quiet < normal && normal < loud)
    }
}
