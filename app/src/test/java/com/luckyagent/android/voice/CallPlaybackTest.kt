package com.luckyagent.android.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CallPlaybackTest {
    private class Device : CallPlayback.Output {
        override var playedFrames = 0L
        val samples = mutableListOf<Short>()
        var capacity = 1
        var playing = false
        var flushes = 0

        override fun write(samples: ShortArray, offset: Int): Int {
            val n = minOf(capacity, samples.size - offset)
            repeat(n) { this.samples.add(samples[offset + it]) }
            return n
        }

        override fun play() { playing = true }
        override fun pause() { playing = false }
        override fun flush() {
            check(!playing)
            samples.clear()
            playedFrames = 0
            flushes++
        }
    }

    private val device = Device()
    private val player = CallPlayback(device)
    private var acks = 0

    @Test
    fun pauseKeepsPartialWritesAndResumeContinuesAtExactSample() {
        player.play(1)
        player.enqueue(1, byteArrayOf(1, 2, -1, -1))
        player.pump(0)
        assertTrue(device.playing)
        assertEquals(listOf<Short>(513), device.samples)
        player.pause()
        player.end(1) { acks++ }
        assertFalse(device.playing)
        assertFalse(player.pending)
        assertNull(player.pump(10_000))
        player.resume()
        assertTrue(device.playing)
        player.pump(10_010)
        assertEquals(listOf<Short>(513, -1), device.samples)
        assertEquals(0, device.flushes)
        assertEquals(0, acks)
    }

    @Test
    fun stopDiscardsDeviceBufferPartialWriteQueueAndPendingCallback() {
        player.play(3)
        player.enqueue(3, byteArrayOf(1, 0, 2, 0))
        player.enqueue(3, byteArrayOf(3, 0))
        player.end(3) { acks++ }
        player.pump(0)
        player.pause()
        player.stop(3)
        player.resume()
        player.play(3)
        player.enqueue(3, byteArrayOf(4, 0))
        player.end(3) { acks++ }
        assertNull(player.pump(10))
        assertTrue(device.samples.isEmpty())
        assertEquals(1, device.flushes)
        assertFalse(player.pending)
        player.play(4)
        player.enqueue(4, byteArrayOf(5, 0))
        player.stop(3)
        player.pump(20)
        assertEquals(listOf<Short>(5), device.samples)
        assertEquals(0, acks)
    }

    @Test
    fun replacementFlushesEvenWithoutStopAndIgnoresLateFrames() {
        player.play(1)
        player.enqueue(1, byteArrayOf(1, 0))
        player.pump(0)
        player.play(2)
        player.enqueue(1, byteArrayOf(2, 0))
        player.end(1) { throw AssertionError("old generation acknowledged") }
        player.enqueue(2, byteArrayOf(3, 0))
        player.pump(20)
        assertEquals(1, device.flushes)
        assertEquals(listOf<Short>(3), device.samples)
    }

    @Test
    fun shortTailGetsSilenceToRestartUnderrunAndAckWaitsForPlaybackHead() {
        player.play(1)
        player.enqueue(1, byteArrayOf(7, 0))
        player.end(1) { acks++ }
        player.enqueue(1, byteArrayOf(8, 0))
        assertNull(player.pump(0))
        assertNull(player.pump(20))
        assertEquals(listOf<Short>(7, 0), device.samples)
        assertEquals(0, acks)
        device.playedFrames = 1
        player.pump(40)?.invoke()
        player.pump(60)?.invoke()
        assertEquals(1, acks)
        assertFalse(player.pending)
        assertFalse(device.playing)
    }

    @Test
    fun backlogAndStalledDeviceAreBounded() {
        player.play(1)
        repeat(25) { player.enqueue(1, ByteArray(960)) }
        assertThrows(IllegalStateException::class.java) { player.enqueue(1, ByteArray(960)) }
        device.capacity = 0
        assertNull(player.pump(0))
        assertThrows(IllegalStateException::class.java) { player.pump(2_000) }
    }
}
