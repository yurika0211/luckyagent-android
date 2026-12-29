package com.luckyagent.android.ui.components

import android.animation.ValueAnimator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the decoded Android frames, including the off-screen and reduced-motion fallback. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class CloverFramesInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun waitingAdvancesOnlyWhileVisibleAndAllowed() {
        var visible by mutableStateOf(false)
        compose.setContent {
            CloverFrames(size = 32.dp, animate = visible, contentDescription = "frame")
        }
        fun pixels(): Int {
            val map = compose.onNodeWithContentDescription("frame").captureToImage().toPixelMap()
            var hash = 1
            for (y in 0 until map.height) for (x in 0 until map.width) {
                hash = 31 * hash + map[x, y].hashCode()
            }
            return hash
        }
        val still = pixels()
        compose.runOnIdle { visible = true }
        if (ValueAnimator.areAnimatorsEnabled()) {
            val first = pixels()
            compose.waitUntil(timeoutMillis = 6_000) { pixels() != first }
        } else {
            assertEquals(still, pixels())
        }
        compose.runOnIdle { visible = false }
        assertEquals(still, pixels())
    }
}
