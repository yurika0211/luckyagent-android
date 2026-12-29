package com.luckyagent.android.ui.components

import android.animation.ValueAnimator
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.luckyagent.android.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

// One clock for settings, saved connection and initial history. A retry, a new
// screen or a rotation must not restart the entrance or hold the UI open.
internal val LocalCloverLaunch = staticCompositionLocalOf<Long?> { null }

private const val FrameMs = 45L
private const val StartupMs = 35 * FrameMs + 465L
private const val WaitingFrames = 40

internal data class CloverFrame(val startup: Boolean, val index: Int, val remainingMs: Long) {
    val path: String
        get() = "clover/" + (if (startup) "startup/" else "waiting/") +
            index.toString().padStart(3, '0') + ".png"
}

// Preserve the source cadence, including its long final hold. Slow decodes
// skip missed frames instead of adding latency to all subsequent frames.
internal fun cloverFrameAt(elapsedMs: Long, launch: Boolean): CloverFrame {
    val time = elapsedMs.coerceAtLeast(0L)
    if (launch && time < StartupMs) {
        val index = (time / FrameMs).coerceAtMost(35L).toInt()
        val end = if (index == 35) StartupMs else (index + 1) * FrameMs
        return CloverFrame(true, index, end - time)
    }
    val waiting = if (launch) time - StartupMs else time
    return CloverFrame(false, (waiting / FrameMs % WaitingFrames).toInt(), FrameMs - waiting % FrameMs)
}

/**
 * Animate only the existing wait indicator. Decode one startup frame at a time,
 * and retain at most one small waiting cycle while visible. No cache survives
 * teardown. The still is the last approved startup frame, including its alpha.
 */
@Composable
internal fun CloverFrames(
    size: Dp = 20.dp,
    launchAt: Long? = null,
    animate: Boolean = true,
    contentDescription: String? = null,
) {
    val assets = LocalContext.current.assets
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focused = LocalWindowInfo.current.isWindowFocused
    val sample = if (size <= 24.dp || with(LocalDensity.current) { size.roundToPx() } <= 64) 2 else 1
    val frame = remember { mutableStateOf<ImageBitmap?>(null) }
    val origin = launchAt ?: remember { SystemClock.elapsedRealtime() }
    if (animate && focused) {
        LaunchedEffect(lifecycle, origin, sample, assets) {
            val scale = coroutineContext[MotionDurationScale]
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                snapshotFlow { (scale?.scaleFactor ?: 1f) > 0f }.collectLatest { enabled ->
                    if (!enabled || !ValueAnimator.areAnimatorsEnabled()) return@collectLatest
                    val waiting = arrayOfNulls<ImageBitmap>(WaitingFrames)
                    val options = BitmapFactory.Options().apply {
                        // 40 × 64² RGBA = 640 KiB for a small composer mark.
                        inSampleSize = sample
                    }
                    try {
                        while (isActive) {
                            val now = SystemClock.elapsedRealtime()
                            val tick = cloverFrameAt(now - origin, launchAt != null)
                            val cached = if (tick.startup) null else waiting[tick.index]
                            val next = cached ?: withContext(Dispatchers.IO) {
                                assets.open(tick.path).use {
                                    BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
                                }
                            } ?: break
                            if (!tick.startup) waiting[tick.index] = next
                            frame.value = next
                            delay((now + tick.remainingMs - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                        }
                    } catch (_: IOException) {
                        // Missing or unreadable assets leave the still visible.
                    } finally {
                        frame.value = null
                    }
                }
            }
        }
    }
    Image(
        painter = painterResource(R.drawable.clover_rest),
        contentDescription = contentDescription,
        modifier = Modifier.size(size).drawWithContent {
            // Invalidate only this draw, not the conversation or the composer.
            val current = if (animate && focused) frame.value else null
            if (current == null) drawContent()
            else drawImage(current, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()))
        },
    )
}
