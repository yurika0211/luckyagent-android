package com.luckyagent.android.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

/** All operations, including each non-blocking write, run under CallAudio's lock. */
internal class CallPlayback(private val output: Output) {
    interface Output {
        val playedFrames: Long
        fun write(samples: ShortArray, offset: Int): Int
        fun play()
        fun pause()
        fun flush()
    }

    private val queue = ArrayDeque<ShortArray>()
    private val silence = ShortArray(480)
    private var generation = -1
    private var active = false
    private var paused = false
    private var offset = 0
    private var submitted = 0L
    private var completed: (() -> Unit)? = null
    private var lastHead = 0L
    private var waitingSince: Long? = null

    val pending: Boolean
        get() = !paused && (queue.isNotEmpty() || completed != null)

    fun play(generation: Int) {
        if (generation <= this.generation) return
        discard()
        this.generation = generation
        active = true
    }

    fun enqueue(generation: Int, pcm: ByteArray) {
        if (!active || generation != this.generation || completed != null) return
        require(pcm.size in 2..960 && pcm.size % 2 == 0)
        // The server paces at 20 ms. Fail closed instead of dropping a word or blocking
        // the socket reader (which also receives pause, resume and stop).
        check(queue.size < 25)
        val samples = ShortArray(pcm.size / 2)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        queue.addLast(samples)
    }

    fun end(generation: Int, played: () -> Unit) {
        if (active && generation == this.generation && completed == null) completed = played
    }

    fun pause() {
        if (!active || paused) return
        if (submitted > 0) output.pause()
        paused = true
        waitingSince = null
    }

    fun resume() {
        if (!paused) return
        paused = false
        if (submitted > 0) output.play()
    }

    fun stop(generation: Int) {
        if (generation == this.generation) discard()
    }

    private fun discard() {
        if (submitted > 0) {
            if (!paused) output.pause()
            // AudioTrack.flush() is only effective while stopped or paused.
            output.flush()
        }
        active = false
        paused = false
        queue.clear()
        offset = 0
        submitted = 0
        completed = null
        lastHead = 0
        waitingSince = null
    }

    /** Advance the write cursor once. The caller invokes any callback outside the lock. */
    fun pump(nowMs: Long): (() -> Unit)? {
        if (!pending) return null
        val head = output.playedFrames
        val pcm = queue.peekFirst()
        if (pcm == null && head >= submitted) {
            val done = completed
            discard()
            return done
        }

        // A short final chunk after an underrun may never reach the device's start
        // threshold. Pad to restart the sink, but acknowledge only the real frames.
        val count = output.write(pcm ?: silence, offset)
        check(count >= 0)
        if (pcm != null && count > 0) {
            if (submitted == 0L) output.play()
            submitted += count
            offset += count
            if (offset == pcm.size) {
                queue.removeFirst()
                offset = 0
            }
        }
        if (!pending || head != lastHead) waitingSince = null
        if (pending && waitingSince == null) waitingSince = nowMs
        waitingSince?.let { check(nowMs - it < 2_000) }
        lastHead = head
        return null
    }
}
