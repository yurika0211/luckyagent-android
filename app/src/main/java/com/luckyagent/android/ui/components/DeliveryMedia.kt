package com.luckyagent.android.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.luckyagent.android.ui.DeliveryPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

// Media3 receives an opaque identifier. Even a container with external
// references cannot choose a second destination or switch to a local scheme.
private class DeliveryStream(
    private val preview: DeliveryPreview,
    private val headers: Map<String, String>,
    private val active: AtomicReference<Call?>,
) : BaseDataSource(true) {
    private val target = Uri.parse("delivery://preview/" + preview.id)
    private var response: Response? = null
    private var remaining = 0L

    override fun getUri(): Uri = target

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri != target || dataSpec.position !in 0 until preview.size) throw IOException("Invalid delivery range")
        transferInitializing(dataSpec)
        val call = preview.request(headers, dataSpec.position)
        active.set(call)
        response = preview.checked(call.execute(), dataSpec.position)
        remaining = preview.size - dataSpec.position
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) remaining = minOf(remaining, dataSpec.length)
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = response?.body?.byteStream()?.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
            ?: throw IOException("Closed delivery")
        if (count < 0) throw IOException("Truncated delivery")
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun close() {
        active.getAndSet(null)?.cancel()
        response?.close() ?: return
        response = null
        transferEnded()
    }
}

private fun decodePreview(bytes: ByteArray): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0 || opts.outWidth.toLong() * opts.outHeight > 50_000_000) return null
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 2048) {
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

@Composable
internal fun DeliveryMedia(preview: DeliveryPreview, headers: Map<String, String>, visible: Boolean) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!visible || !lifecycle.isAtLeast(Lifecycle.State.STARTED)) return
    var failed by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    if (failed) {
        Text("无法预览，可下载后打开", style = MaterialTheme.typography.bodySmall)
        return
    }
    if (preview.kind == "image") {
        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
        val call = remember { preview.request(headers, 0L) }
        DisposableEffect(call) { onDispose { call.cancel() } }
        LaunchedEffect(call) {
            bitmap = withContext(Dispatchers.IO) {
                try {
                    preview.checked(call.execute(), 0L).use { response ->
                        response.body?.bytes()?.let(::decodePreview)
                    }
                } catch (_: IOException) { null }
            }
            failed = bitmap == null
        }
        bitmap?.let { image ->
            Image(image.asImageBitmap(), "查看图片", Modifier.fillMaxWidth().heightIn(max = 280.dp)
                .clickable { fullscreen = true }, contentScale = ContentScale.Fit)
            if (fullscreen) Dialog({ fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Image(image.asImageBitmap(), "关闭图片", Modifier.fillMaxSize().background(Color.Black)
                    .clickable { fullscreen = false }, contentScale = ContentScale.Fit)
            }
        }
        return
    }
    val video = preview.kind == "video"
    var requested by remember { mutableStateOf(false) }
    if (!requested) {
        OutlinedButton(onClick = { requested = true }) { Text(if (video) "播放视频" else "播放音频") }
        return
    }
    val context = LocalContext.current
    val active = remember { AtomicReference<Call?>() }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        player.addListener(listener)
        val factory = DataSource.Factory { DeliveryStream(preview, headers, active) }
        val item = MediaItem.fromUri("delivery://preview/" + preview.id)
        player.setMediaSource(ProgressiveMediaSource.Factory(factory).createMediaSource(item))
        player.prepare()
        player.play()
        onDispose {
            player.removeListener(listener)
            active.getAndSet(null)?.cancel()
            player.release()
        }
    }
    val controls: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { PlayerView(it).apply {
                    useController = true
                    controllerShowTimeoutMs = if (video) 4000 else 0
                    showController()
                } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { it.player = null },
                update = { it.player = player },
            )
            if (video) TextButton(onClick = { fullscreen = !fullscreen }, modifier = Modifier.align(Alignment.TopEnd)) {
                Text(if (fullscreen) "退出全屏" else "全屏", color = Color.White)
            }
            TextButton(onClick = { fullscreen = false; requested = false }, modifier = Modifier.align(Alignment.TopStart)) {
                Text("停止", color = Color.White)
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(if (video) 240.dp else 152.dp)) {
        if (fullscreen) Dialog({ fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            controls()
        } else controls()
    }
}
