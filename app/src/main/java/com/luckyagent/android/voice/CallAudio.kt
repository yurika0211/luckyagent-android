package com.luckyagent.android.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

private const val INPUT_RATE = 16_000
private const val OUTPUT_RATE = 24_000
private const val PCM = AudioFormat.ENCODING_PCM_16BIT

/** One authorized call. The two workers never wait for one another's data or callbacks. */
internal class CallAudio(context: Context) : VoiceAudio {
    private val app = context.applicationContext
    private val lock = Object()
    private var route: CallRoute? = null
    private var closed = false
    private var onFailure: (() -> Unit)? = null
    private var mic: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var track: AudioTrack? = null
    private var playback: CallPlayback? = null

    override fun start(send: (ByteArray) -> Unit, failure: () -> Unit): Boolean = synchronized(lock) {
        check(!closed && mic == null)
        check(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        onFailure = failure
        try {
            val callRoute = CallRoute(app, ::fail)
            route = callRoute
            callRoute.open()
            val minIn = AudioRecord.getMinBufferSize(INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, PCM)
            val minOut = AudioTrack.getMinBufferSize(OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, PCM)
            check(minIn > 0 && minOut > 0)
            val input = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(format(INPUT_RATE, AudioFormat.CHANNEL_IN_MONO))
                .setBufferSizeInBytes(maxOf(minIn, 640 * 4))
                .build()
            mic = input
            check(input.state == AudioRecord.STATE_INITIALIZED)
            // Effects are optional and may already be applied by the device.
            val echoEnabled = runCatching {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(input.audioSessionId)
                    aec?.enabled = true
                }
                aec?.enabled == true
            }.getOrDefault(false)
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(input.audioSessionId)
                    ns?.enabled = true
                }
            }
            val output = AudioTrack.Builder()
                .setAudioAttributes(callRoute.attributes)
                .setAudioFormat(format(OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO))
                .setBufferSizeInBytes(maxOf(minOut, 960 * 3))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = output
            check(output.state == AudioTrack.STATE_INITIALIZED)
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { output.setStartThresholdInFrames(480) }
            }
            playback = CallPlayback(TrackOutput(output))
            input.startRecording()
            check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            worker("voice-record") { capture(input, send) }
            worker("voice-play") { render() }
            echoEnabled
        } catch (error: Throwable) {
            release()
            throw error
        }
    }

    private fun format(rate: Int, channels: Int) = AudioFormat.Builder()
        .setEncoding(PCM).setSampleRate(rate).setChannelMask(channels).build()

    private fun worker(name: String, run: () -> Unit) = thread(name = name) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
        try {
            run()
        } catch (_: Exception) {
            fail()
        }
    }

    private fun capture(input: AudioRecord, send: (ByteArray) -> Unit) {
        val samples = ShortArray(INPUT_RATE / 50)
        var offset = 0
        var lastRead = SystemClock.elapsedRealtime()
        while (true) {
            // Non-blocking I/O lets close() safely stop and release the hardware
            // without a join or a read racing with release().
            val count = synchronized(lock) {
                if (closed) return
                input.read(samples, offset, samples.size - offset, AudioRecord.READ_NON_BLOCKING)
            }
            check(count >= 0)
            if (count == 0) {
                check(SystemClock.elapsedRealtime() - lastRead < 2_000)
                Thread.sleep(5)
                continue
            }
            lastRead = SystemClock.elapsedRealtime()
            offset += count
            if (offset == samples.size) {
                val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                pcm.asShortBuffer().put(samples)
                send(pcm.array())
                offset = 0
            }
        }
    }

    private fun render() {
        while (true) {
            val done = synchronized(lock) {
                if (closed) return
                val player = checkNotNull(playback)
                val callback = player.pump(SystemClock.elapsedRealtime())
                if (callback == null) lock.wait(if (player.pending) 4L else 0L)
                callback
            }
            done?.invoke()
        }
    }

    private inline fun update(action: CallPlayback.() -> Unit) = synchronized(lock) {
        playback?.action()
        lock.notifyAll()
    }

    override fun play(generation: Int) = update { play(generation) }
    override fun enqueue(generation: Int, pcm: ByteArray) = update { enqueue(generation, pcm) }
    override fun pause() = update { pause() }
    override fun resume() = update { resume() }
    override fun stop(generation: Int) = update { stop(generation) }
    override fun end(generation: Int, played: () -> Unit) = update { end(generation, played) }
    override fun speaker(enabled: Boolean) = synchronized(lock) {
        !closed && route?.speaker(enabled) == true
    }

    private fun fail() {
        val callback = synchronized(lock) {
            val action = onFailure
            release()
            action
        }
        callback?.invoke()
    }

    override fun close() = synchronized(lock) { release() }

    private fun release() {
        if (closed) return
        closed = true
        onFailure = null
        playback = null
        lock.notifyAll()
        runCatching { mic?.stop() }
        runCatching { track?.pause() }
        runCatching { track?.flush() }
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { mic?.release() }
        runCatching { track?.release() }
        aec = null
        ns = null
        mic = null
        track = null
        route?.close()
        route = null
    }
}

private class TrackOutput(private val track: AudioTrack) : CallPlayback.Output {
    override val playedFrames: Long
        get() = track.playbackHeadPosition.toLong() and 0xffff_ffffL

    override fun write(samples: ShortArray, offset: Int) =
        track.write(samples, offset, samples.size - offset, AudioTrack.WRITE_NON_BLOCKING)

    override fun play() = track.play()
    override fun pause() = track.pause()
    override fun flush() = track.flush()
}

@Suppress("DEPRECATION") // Speakerphone is the communication route API on Android 8 through 11.
private class CallRoute(context: Context, lost: () -> Unit) {
    private val manager = checkNotNull(context.getSystemService(AudioManager::class.java))
    val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { change -> if (change < 0) lost() }
        .build()
    private var focused = false
    private var previousSpeaker: Boolean? = null
    private var selected = false

    fun open() {
        check(manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        focused = true
        if (Build.VERSION.SDK_INT < 31) previousSpeaker = manager.isSpeakerphoneOn
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT < 31) manager.isSpeakerphoneOn = false
    }

    fun speaker(enabled: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 31) {
            manager.isSpeakerphoneOn = enabled
            return manager.isSpeakerphoneOn == enabled
        }
        // Clear the override to follow the default headset or earpiece again.
        if (!enabled) {
            if (selected) manager.clearCommunicationDevice()
            selected = false
            return true
        }
        val speaker = manager.availableCommunicationDevices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } ?: return false
        if (!manager.setCommunicationDevice(speaker)) return false
        selected = true
        return true
    }

    fun close() {
        if (!focused) return
        if (Build.VERSION.SDK_INT >= 31 && selected) runCatching { manager.clearCommunicationDevice() }
        previousSpeaker?.let { runCatching { manager.isSpeakerphoneOn = it } }
        // Drop our own mode request. The previous global mode may belong to another app.
        runCatching { manager.mode = AudioManager.MODE_NORMAL }
        runCatching { manager.abandonAudioFocusRequest(focus) }
    }
}
