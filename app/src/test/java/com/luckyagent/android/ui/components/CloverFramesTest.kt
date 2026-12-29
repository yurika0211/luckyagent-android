package com.luckyagent.android.ui.components

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloverFramesTest {
    @Test
    fun startupPlaysOnceAcrossWaitPhasesAndHoldsItsLastFrame() {
        assertEquals(CloverFrame(true, 0, 45), cloverFrameAt(-1, launch = true))
        assertEquals(CloverFrame(true, 34, 1), cloverFrameAt(1574, launch = true))
        assertEquals(CloverFrame(true, 35, 465), cloverFrameAt(1575, launch = true))
        assertEquals(CloverFrame(true, 35, 1), cloverFrameAt(2039, launch = true))
        assertEquals(CloverFrame(false, 0, 45), cloverFrameAt(2040, launch = true))
        assertEquals(CloverFrame(false, 0, 45), cloverFrameAt(3840, launch = true))
        assertFalse(cloverFrameAt(86_400_000, launch = true).startup)
    }

    @Test
    fun generationSkipsTheEntranceAndRecoversAfterMissedDeadlines() {
        assertEquals(CloverFrame(false, 0, 45), cloverFrameAt(0, launch = false))
        assertEquals(CloverFrame(false, 39, 1), cloverFrameAt(1799, launch = false))
        assertEquals(CloverFrame(false, 0, 45), cloverFrameAt(1800, launch = false))
        assertEquals(CloverFrame(false, 7, 43), cloverFrameAt(2117, launch = false))
    }

    @Test
    fun everyScheduledAssetDecodesAtTheSourceSizeAndTheStillIsTheRestingFrame() {
        val main = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
        val assets = main.resolve("assets")
        var elapsed = 0L
        for (i in 0 until 76) {
            val tick = cloverFrameAt(elapsed, launch = true)
            assertEquals(i < 36, tick.startup)
            assertEquals(if (i < 36) i else i - 36, tick.index)
            val image = ImageIO.read(assets.resolve(tick.path))
            val expected = if (tick.startup) 192 else 128
            assertEquals(tick.path, expected, image.width)
            assertEquals(tick.path, expected, image.height)
            assertTrue(tick.path, image.colorModel.hasAlpha())
            assertEquals(tick.path, 0, image.getRGB(0, 0) ushr 24)
            elapsed += tick.remainingMs
        }
        assertEquals(3840L, elapsed)
        assertArrayEquals(
            assets.resolve(cloverFrameAt(2039, launch = true).path).readBytes(),
            main.resolve("res/drawable-nodpi/clover_rest.png").readBytes(),
        )
    }
}
