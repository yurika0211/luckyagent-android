package com.luckyagent.android.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCaptureButtonTest {
    @Test
    fun idleComposerStartsVoiceCapture() {
        assertEquals(VoiceCaptureAction.Start, voiceCaptureAction(isRecordingVoice = false))
        assertEquals("录音", voiceCaptureButtonContentDescription(isRecordingVoice = false))
    }

    @Test
    fun activeRecordingStopsVoiceCapture() {
        assertEquals(VoiceCaptureAction.Stop, voiceCaptureAction(isRecordingVoice = true))
        assertEquals("停止录音", voiceCaptureButtonContentDescription(isRecordingVoice = true))
        assertEquals("发送语音", voiceCaptureButtonContentDescription(isRecordingVoice = true, voiceLocked = true))
    }
}
