package com.luckyagent.android.ui.util

import com.luckyagent.android.data.media.voiceLevelFromAmplitude
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerStopAndVoiceTest {
    @Test
    fun stopButtonShowsOnlyWhenRespondingWithEmptyComposerAndNoPendingMedia() {
        assertTrue(shouldShowComposerStopButton(isResponding = true, inputText = "", hasPendingMedia = false))
        assertTrue(shouldShowComposerStopButton(isResponding = true, inputText = "   ", hasPendingMedia = false))
        assertFalse(shouldShowComposerStopButton(isResponding = false, inputText = "", hasPendingMedia = false))
        assertFalse(shouldShowComposerStopButton(isResponding = true, inputText = "follow up", hasPendingMedia = false))
        assertFalse(shouldShowComposerStopButton(isResponding = true, inputText = "", hasPendingMedia = true))
    }

    @Test
    fun resolvesVoiceCapsuleModesAcrossHoldAndLockedStates() {
        assertEquals(VoiceCapsuleMode.Holding, resolveVoiceCapsuleMode(HoldTalkPhase.Idle, locked = false, paused = false))
        assertEquals(VoiceCapsuleMode.Holding, resolveVoiceCapsuleMode(HoldTalkPhase.Holding, locked = false, paused = false))
        assertEquals(VoiceCapsuleMode.CancelArmed, resolveVoiceCapsuleMode(HoldTalkPhase.CancelArmed, locked = false, paused = false))
        assertEquals(VoiceCapsuleMode.Locking, resolveVoiceCapsuleMode(HoldTalkPhase.Locking, locked = false, paused = false))
        assertEquals(VoiceCapsuleMode.LockedLive, resolveVoiceCapsuleMode(HoldTalkPhase.Locked, locked = true, paused = false))
        assertEquals(VoiceCapsuleMode.LockedPaused, resolveVoiceCapsuleMode(HoldTalkPhase.Locked, locked = true, paused = true))
    }

    @Test
    fun smoothsVoiceSamplesWithExactAttackReleaseAndMaintainsFixedWaveformCapacity() {
        // Attack: 0.2 + (1.0 - 0.2) * 0.55 = 0.64
        assertEquals(0.64f, smoothVoiceSample(previous = 0.2f, raw = 1.0f), 0.0001f)
        // Release: 0.8 + (0.0 - 0.8) * 0.28 = 0.576
        assertEquals(0.576f, smoothVoiceSample(previous = 0.8f, raw = 0.0f), 0.0001f)
        // Clamping out-of-range inputs
        assertEquals(0.55f, smoothVoiceSample(previous = -1.0f, raw = 2.0f), 0.0001f)
        assertEquals(0.72f, smoothVoiceSample(previous = 2.0f, raw = -1.0f), 0.0001f)

        var history = emptyList<Float>()
        repeat(30) { idx ->
            history = pushWaveformSample(history, idx / 30f, capacity = 24)
        }
        assertEquals(24, history.size)
        assertEquals(6f / 30f, history.first(), 0.0001f)
        assertEquals(29f / 30f, history.last(), 0.0001f)

        assertEquals(4f, voiceBarHeightDp(-0.5f), 0.001f)
        assertEquals(4f, voiceBarHeightDp(0f), 0.001f)
        assertEquals(22f, voiceBarHeightDp(1f), 0.001f)
        assertEquals(22f, voiceBarHeightDp(1.5f), 0.001f)
        assertEquals(13f, voiceBarHeightDp(0.5f), 0.001f)

        assertEquals(0f, voiceLevelFromAmplitude(0), 0.0001f)
        assertEquals(1f, voiceLevelFromAmplitude(32767), 0.0001f)
        assertTrue(voiceLevelFromAmplitude(16384) > 0.8f)
    }

    @Test
    fun bubbleExtraTopSpacingSeparatesSpeakerTurnsWhileKeepingSameSenderTight() {
        assertEquals(0, bubbleExtraTopSpacingDp(flatTop = false, isFirstRow = true))
        assertEquals(0, bubbleExtraTopSpacingDp(flatTop = true, isFirstRow = false))
        assertEquals(8, bubbleExtraTopSpacingDp(flatTop = false, isFirstRow = false))
    }
}