package com.luckyagent.android.ui.components

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How long a startup wait may stay on the clover before the caller should offer a retry. */
const val StartupWaitLimitMs = 8_000L

/**
 * One sentence for each thing the cold start is actually waiting on.
 * These stay stable so a reconnect does not invent a new status vocabulary.
 */
object StartupPhase {
    const val Connecting = "正在连接…"
    const val Sessions = "正在读取会话"
    const val History = "正在读取这轮对话"
    const val SessionsNext = "连上后会显示上次的会话"
    const val HistoryNext = "连上后会显示上次的对话"
}

/** After the wait limit, name the same step and the existing retry. Do not invent a connection failure for a history read. */
fun startupTimedOutCopy(phase: String): String = when (phase) {
    StartupPhase.Connecting -> "还没连上。可以重试、改地址或重新扫码。"
    StartupPhase.Sessions -> "会话还没读到。可以重试。"
    StartupPhase.History -> "这轮对话还没读到。可以重试。"
    else -> "还没完成。可以重试。"
}

/** Whether the system asked this view to reduce motion. The clover then stays still. */
fun startupMotionReduced(animatorScale: Float): Boolean = animatorScale == 0f

/** The visible sentence after the wait limit. Timed-out copy replaces the phase, it does not stack on it. */
fun startupSpokenPhase(phase: String, timedOut: Boolean): String =
    if (timedOut) startupTimedOutCopy(phase) else phase

@Composable
internal fun rememberSystemReducedMotion(): Boolean? {
    val context = LocalContext.current
    return produceState<Boolean?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            val scale = runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f)
            startupMotionReduced(scale)
        }
    }.value
}

/**
 * Four-leaf heart clover mark. Delegates rendering and breathing animation
 * to [CloverBreathingMark].
 */
@Composable
fun CloverMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    animate: Boolean = true,
    contentDescription: String? = null,
) {
    CloverBreathingMark(
        modifier = modifier,
        size = size,
        animate = animate,
        contentDescription = contentDescription,
    )
}

/** A thin reconciliation strip. Cached content stays underneath. */
@Composable
fun StartupReconcileBar(
    phase: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = phase
                liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CloverFrames(size = 18.dp)
        Text(phase, color = CloverTheme.colors.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Centered wait used only when there is no cached content to paint.
 * The next line says what appears after this step, instead of a bare spinner.
 */
@Composable
fun StartupWait(
    phase: String,
    next: String,
    modifier: Modifier = Modifier,
    waitLimitMs: Long = StartupWaitLimitMs,
    onTimedOut: (@Composable () -> Unit)? = null,
    onWaitLimitReached: (() -> Unit)? = null,
) {
    var timedOut by remember(phase) { mutableStateOf(false) }
    LaunchedEffect(phase) {
        timedOut = false
        delay(waitLimitMs)
        timedOut = true
    }
    LaunchedEffect(timedOut) {
        if (timedOut) onWaitLimitReached?.invoke()
    }
    val spoken = startupSpokenPhase(phase, timedOut)
    Column(
        modifier
            .widthIn(max = 420.dp)
            .semantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            }
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val colors = CloverTheme.colors
        CloverFrames(size = 64.dp, launchAt = LocalCloverLaunch.current, animate = !timedOut)
        Text(spoken, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
        if (!timedOut) {
            Text(next, color = colors.textTertiary, style = MaterialTheme.typography.bodySmall)
        } else {
            onTimedOut?.invoke()
        }
    }
}
