package com.luckyagent.android.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import kotlin.math.floor

/**
 * Semantic tactile feedback aligned with platform haptic constants.
 */
class CloverHaptics(private val view: View) {
    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun toggle(enabled: Boolean = true) {
        val code = if (Build.VERSION.SDK_INT >= 34) {
            if (enabled) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(code)
    }

    fun confirm() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    fun reject() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }
}

@Composable
fun rememberCloverHaptics(): CloverHaptics {
    val view = LocalView.current
    return remember(view) { CloverHaptics(view) }
}

fun sliderHapticBucket(value: Float, stepSize: Float = 5f): Int {
    if (stepSize <= 0f || value.isNaN()) return 0
    return floor((value / stepSize).toDouble()).toInt()
}

fun shouldTriggerSliderTick(previousBucket: Int, nextBucket: Int): Boolean =
    previousBucket != nextBucket
