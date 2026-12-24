package com.luckyagent.android.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GraphCameraInertiaTest {
    @Test
    fun stepInertiaMovesCameraAndDecaysToZero() {
        var cam = GraphCamera(GraphPoint(0f, 0f), scale = 1f)
        var vel = GraphCameraVelocity(vx = 800f, vy = -400f)

        val (afterOne, velOne) = cam.stepInertia(vel, dtSeconds = 0.016f, width = 360f, height = 640f)
        assertTrue(afterOne.center.x < cam.center.x)
        assertTrue(afterOne.center.y > cam.center.y)
        assertTrue(abs(velOne.vx) < abs(vel.vx))
        assertTrue(abs(velOne.vy) < abs(vel.vy))

        cam = afterOne
        vel = velOne
        var steps = 0
        while (!vel.isZero && steps < 300) {
            val (nextCam, nextVel) = cam.stepInertia(vel, dtSeconds = 0.016f, width = 360f, height = 640f)
            cam = nextCam
            vel = nextVel
            steps++
        }
        assertTrue(vel.isZero)
        assertTrue(steps < 300)
        assertTrue(cam.center.isFinite)
    }

    @Test
    fun stepInertiaStopsImmediatelyBelowThresholdOrNonFinite() {
        val cam = GraphCamera(GraphPoint(10f, 20f), scale = 2f)
        val (sameCam, zeroVel) = cam.stepInertia(
            GraphCameraVelocity(vx = 5f, vy = -5f),
            dtSeconds = 0.016f,
            width = 400f,
            height = 400f,
            stopThresholdPx = 18f,
        )
        assertEquals(cam, sameCam)
        assertTrue(zeroVel.isZero)

        val (safeCam, safeVel) = cam.stepInertia(
            GraphCameraVelocity(vx = Float.NaN, vy = 100f),
            dtSeconds = 0.016f,
            width = 400f,
            height = 400f,
        )
        assertEquals(cam, safeCam)
        assertTrue(safeVel.isZero)
    }

    @Test
    fun lerpTowardsConvergesSmoothlyAndClampsHugeDt() {
        val start = GraphCamera(GraphPoint(0f, 0f), scale = 0.5f)
        val target = GraphCamera(GraphPoint(200f, -100f), scale = 2.0f)

        // Huge dt (e.g. 5 seconds) must be clamped to 0.05s so camera does not teleport in 1 frame.
        val clampedStep = start.lerpTowards(target, dtSeconds = 5f)
        assertTrue(clampedStep.center.x in 1f..100f)
        assertTrue(clampedStep.scale in 0.51f..1.9f)

        var cam = start
        repeat(120) {
            cam = cam.lerpTowards(target, dtSeconds = 0.016f)
        }
        assertEquals(target.center.x, cam.center.x, 1f)
        assertEquals(target.center.y, cam.center.y, 1f)
        assertEquals(target.scale, cam.scale, 0.01f)
    }

    @Test
    fun visualRadiusPxMatchesAndClampsAcrossScales() {
        val low = ForceSimulation.visualRadiusPx(degree = 0, cameraScale = 0.1f, minRadiusPx = 8f, maxRadiusPx = 48f)
        assertEquals(8f, low, 0.001f)

        val high = ForceSimulation.visualRadiusPx(degree = 25, cameraScale = 8f, minRadiusPx = 8f, maxRadiusPx = 48f)
        assertEquals(48f, high, 0.001f)

        val mid = ForceSimulation.visualRadiusPx(degree = 4, cameraScale = 1.5f, minRadiusPx = 4f, maxRadiusPx = 100f)
        assertEquals(ForceSimulation.nodeRadius(4) * 1.5f, mid, 0.001f)
        assertFalse(mid.isNaN())
    }
}
