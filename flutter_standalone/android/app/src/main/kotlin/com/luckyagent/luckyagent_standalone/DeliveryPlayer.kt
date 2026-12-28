package com.luckyagent.luckyagent_standalone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import io.flutter.view.TextureRegistry
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val CHANNEL = "luckyagent.standalone/delivery"
private val main = Handler(Looper.getMainLooper())

/** No server URL, credentials, file path or storage permissions enter this adapter. */
internal class DeliveryPlayer(private val context: Context, private val engine: FlutterEngine) {
    private val controls = MethodChannel(engine.dartExecutor.binaryMessenger, CHANNEL)
    private var current: Playback? = null

    init {
        controls.setMethodCallHandler { call, result ->
            val id = call.argument<String>("id")
            if (id == null || !id.matches(Regex("[0-9a-f-]{36}"))) {
                result.error("invalid_id", "Invalid playback identifier", null)
                return@setMethodCallHandler
            }
            val active = current?.takeIf { it.id == id }
            when (call.method) {
                "open" -> {
                    val size = call.argument<Number>("size")?.toLong() ?: 0L
                    if (size <= 0L) {
                        result.error("invalid_size", "Invalid media size", null)
                        return@setMethodCallHandler
                    }
                    val video = call.argument<Boolean>("video") == true
                    // Flutter's software renderer returns a texture ID but never registers
                    // the external texture. Avoid starting invisible playback and range reads.
                    if (video && engine.renderer.isSoftwareRenderingEnabled) {
                        result.error("software_video_unsupported", null, null)
                        return@setMethodCallHandler
                    }
                    stop()
                    val events = MethodChannel(engine.dartExecutor.binaryMessenger, "$CHANNEL/$id")
                    val texture = if (video) {
                        engine.renderer.createSurfaceTexture()
                    } else null
                    val playback = Playback(id, context, events, size, texture) { failed ->
                        if (current === failed) stop()
                    }
                    current = playback
                    try {
                        playback.prepare()
                    } catch (_: Exception) {
                        stop()
                    }
                }
                "play", "pause", "seek" ->
                    active?.control(call.method, call.argument<Number>("position")?.toInt())
                "close" -> if (active != null) {
                    current = null
                    active.close()
                }
                else -> {
                    result.notImplemented()
                    return@setMethodCallHandler
                }
            }
            result.success(null)
        }
    }

    fun stop() {
        val playback = current ?: return
        current = null
        playback.close()
        playback.events.invokeMethod("failed", null)
    }

    fun dispose() {
        controls.setMethodCallHandler(null)
        current?.close()
        current = null
    }
}

@Suppress("DEPRECATION") // API 23-25 also need audio focus.
private class Playback(
    val id: String,
    private val context: Context,
    val events: MethodChannel,
    size: Long,
    private val texture: TextureRegistry.SurfaceTextureEntry?,
    private val failed: (Playback) -> Unit,
) {
    private val thread = HandlerThread("delivery-player").apply { start() }
    private val worker = Handler(thread.looper)
    private val source = RangeSource(events, size)
    private val surface = texture?.let { Surface(it.surfaceTexture()) }
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0) control("pause", null)
    }
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = control("pause", null)
    }
    @Volatile private var closed = false
    private var player: MediaPlayer? = null
    private var prepared = false
    private var registered = false
    private val tick = Runnable { runOnPlayer { progress() } }

    private fun runOnPlayer(action: () -> Unit) {
        worker.post {
            if (closed) return@post
            try {
                action()
            } catch (_: Exception) {
                main.post { failed(this) }
            }
        }
    }

    fun prepare() {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(noisy, filter)
        }
        registered = true
        runOnPlayer {
            val decoder = MediaPlayer()
            player = decoder
            decoder.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).build())
            decoder.setOnErrorListener { _, _, _ ->
                main.post { failed(this) }
                true
            }
            decoder.setOnPreparedListener {
                prepared = true
                control("play", null)
            }
            decoder.setOnCompletionListener {
                audio.abandonAudioFocus(focus)
                runOnPlayer { progress() }
            }
            decoder.setOnSeekCompleteListener { runOnPlayer { progress() } }
            if (surface != null) decoder.setSurface(surface)
            decoder.setDataSource(source)
            decoder.prepareAsync()
        }
    }

    fun control(command: String, position: Int?): Unit = runOnPlayer {
        val decoder = player ?: return@runOnPlayer
        if (!prepared) return@runOnPlayer
        when (command) {
            "play" -> {
                check(audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                decoder.start()
            }
            "pause" -> {
                if (decoder.isPlaying) decoder.pause()
                audio.abandonAudioFocus(focus)
            }
            "seek" -> if (position != null && position in 0..decoder.duration) decoder.seekTo(position)
        }
        progress()
    }

    private fun progress() {
        val decoder = player ?: return
        val duration = decoder.duration
        check(duration > 0)
        val playing = decoder.isPlaying
        val state = mapOf(
            "position" to decoder.currentPosition, "duration" to duration,
            "texture" to texture?.id(), "playing" to playing,
            "width" to decoder.videoWidth, "height" to decoder.videoHeight,
        )
        main.post { if (!closed) events.invokeMethod("progress", state) }
        worker.removeCallbacks(tick)
        if (playing) worker.postDelayed(tick, 500)
    }

    fun close() {
        if (closed) return
        closed = true
        // Unblock a synchronous MediaDataSource read before releasing the
        // decoder. No MediaPlayer operation waits on Flutter's platform thread.
        source.close()
        if (registered) context.unregisterReceiver(noisy)
        worker.removeCallbacksAndMessages(null)
        worker.post {
            audio.abandonAudioFocus(focus)
            try {
                player?.release()
            } finally {
                surface?.release()
                main.post { texture?.release() }
                thread.quitSafely()
            }
        }
    }
}

/** One bounded read-ahead window; Android may probe or seek non-sequentially. */
private class RangeSource(
    private val events: MethodChannel,
    private val length: Long,
) : MediaDataSource() {
    private val pending = AtomicReference<CountDownLatch?>()
    @Volatile private var closed = false
    private var start = -1L
    private var cache = ByteArray(0)

    override fun getSize() = length

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed || position < 0 || Looper.myLooper() == Looper.getMainLooper()) {
            throw IOException("Invalid read")
        }
        if (size == 0) return 0
        if (position >= length) return -1
        if (position < start || position - start >= cache.size) {
            val count = minOf(length - position, 256L * 1024).toInt()
            cache = fetch(position, count)
            start = position
        }
        if (closed) throw IOException("Closed")
        val from = (position - start).toInt()
        val count = minOf(size, cache.size - from)
        cache.copyInto(buffer, offset, from, from + count)
        return count
    }

    private fun fetch(position: Long, count: Int): ByteArray {
        val ready = CountDownLatch(1)
        var bytes: ByteArray? = null
        pending.set(ready)
        try {
            if (closed) throw IOException("Closed")
            main.post {
                if (closed || pending.get() !== ready) return@post
                events.invokeMethod("read", mapOf("start" to position, "length" to count),
                    object : MethodChannel.Result {
                        override fun success(result: Any?) {
                            bytes = result as? ByteArray
                            ready.countDown()
                        }
                        override fun error(code: String, message: String?, details: Any?) = ready.countDown()
                        override fun notImplemented() = ready.countDown()
                    })
            }
            if (!ready.await(20, TimeUnit.SECONDS) || closed) throw IOException("Read cancelled")
            return bytes?.takeIf { it.size == count } ?: throw IOException("Invalid read")
        } catch (_: InterruptedException) {
            throw IOException("Read interrupted")
        } finally {
            pending.compareAndSet(ready, null)
        }
    }

    override fun close() {
        closed = true
        pending.getAndSet(null)?.countDown()
    }
}
