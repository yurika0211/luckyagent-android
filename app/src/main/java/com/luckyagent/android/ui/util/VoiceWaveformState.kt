package com.luckyagent.android.ui.util

enum class VoiceCapsuleMode {
    Holding,
    CancelArmed,
    Locking,
    LockedLive,
    LockedPaused,
}

fun resolveVoiceCapsuleMode(
    phase: HoldTalkPhase,
    locked: Boolean,
    paused: Boolean,
): VoiceCapsuleMode {
    if (locked || phase == HoldTalkPhase.Locked) {
        return if (paused) VoiceCapsuleMode.LockedPaused else VoiceCapsuleMode.LockedLive
    }
    return when (phase) {
        HoldTalkPhase.CancelArmed -> VoiceCapsuleMode.CancelArmed
        HoldTalkPhase.Locking -> VoiceCapsuleMode.Locking
        HoldTalkPhase.Idle, HoldTalkPhase.Holding -> VoiceCapsuleMode.Holding
        HoldTalkPhase.Locked -> if (paused) VoiceCapsuleMode.LockedPaused else VoiceCapsuleMode.LockedLive
    }
}

/**
 * Asymmetric envelope follower so waveform peaks rise quickly on speech onset
 * and decay smoothly between syllables.
 */
fun smoothVoiceSample(
    previous: Float,
    raw: Float,
    attackAlpha: Float = 0.55f,
    releaseAlpha: Float = 0.28f,
): Float {
    val prev = previous.coerceIn(0f, 1f)
    val target = raw.coerceIn(0f, 1f)
    val alpha = (if (target >= prev) attackAlpha else releaseAlpha).coerceIn(0f, 1f)
    return (prev + (target - prev) * alpha).coerceIn(0f, 1f)
}

fun pushWaveformSample(
    history: List<Float>,
    nextSample: Float,
    capacity: Int = 24,
): List<Float> {
    if (capacity <= 0) return emptyList()
    val clamped = nextSample.coerceIn(0f, 1f)
    val combined = history.map { it.coerceIn(0f, 1f) } + clamped
    return if (combined.size <= capacity) combined else combined.subList(combined.size - capacity, combined.size)
}

fun voiceBarHeightDp(
    sample: Float,
    minHeightDp: Float = 4f,
    maxHeightDp: Float = 22f,
): Float {
    val clamped = sample.coerceIn(0f, 1f)
    val low = minOf(minHeightDp, maxHeightDp)
    val high = maxOf(minHeightDp, maxHeightDp)
    return low + (high - low) * clamped
}