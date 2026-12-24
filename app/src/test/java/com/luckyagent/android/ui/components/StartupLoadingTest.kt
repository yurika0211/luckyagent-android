package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class StartupLoadingTest {

    @Test
    fun fourLeafCloverSpecMatchesCanonicalGeometryAndSafeZone() {
        val spec = cloverBrandSpec()
        assertEquals(108f, spec.viewportSize, 0.001f)
        assertEquals(54f, spec.hubX, 0.001f)
        assertEquals(51f, spec.hubY, 0.001f)
        assertEquals(4, spec.leaves.size)

        val signatureLeaves = spec.leaves.filter { it.isSignature }
        assertEquals(1, signatureLeaves.size)
        assertEquals(40f, signatureLeaves.single().angleDegrees, 0.001f)
        assertEquals(1.05f, signatureLeaves.single().scale, 0.001f)

        val mainAngles = spec.leaves.filterNot { it.isSignature }.map { it.angleDegrees }.toSet()
        assertEquals(setOf(-45f, 135f, -135f), mainAngles)
        assertTrue(spec.leaves.filterNot { it.isSignature }.all { it.scale == 1.0f })

        assertEquals(54f, spec.stemStartX, 0.001f)
        assertEquals(54f, spec.stemStartY, 0.001f)
        assertEquals(54f, spec.stemControlX, 0.001f)
        assertEquals(69f, spec.stemControlY, 0.001f)
        assertEquals(58.5f, spec.stemEndX, 0.001f)
        assertEquals(83f, spec.stemEndY, 0.001f)

        // All leaf lobes and the curved stem stay inside the adaptive icon safe zone (r <= 36 around (54, 54)).
        val center = 54.0
        val localControlPoints = listOf(
            0.0 to -2.2,
            -2.6 to -7.5, -12.4 to -11.5, -12.0 to -19.5,
            -11.6 to -25.0, -5.4 to -27.4, 0.0 to -22.2,
            5.4 to -27.4, 11.6 to -25.0, 12.0 to -19.5,
            12.4 to -11.5, 2.6 to -7.5,
        )
        spec.leaves.forEach { leaf ->
            val rad = Math.toRadians(leaf.angleDegrees.toDouble())
            val cosA = cos(rad)
            val sinA = sin(rad)
            localControlPoints.forEach { (lx, ly) ->
                val sx = lx * leaf.scale
                val sy = ly * leaf.scale
                val wx = spec.hubX + sx * cosA - sy * sinA
                val wy = spec.hubY + sx * sinA + sy * cosA
                val r = hypot(wx - center, wy - center)
                assertTrue("Leaf point ($wx, $wy) at angle ${leaf.angleDegrees} exceeds adaptive radius 36 ($r)", r <= 36.0)
            }
        }
        val stemRadius = hypot(spec.stemEndX - center, spec.stemEndY - center)
        assertTrue("Stem end exceeds adaptive radius 36 ($stemRadius)", stemRadius <= 36.0)
    }

    @Test
    fun startupMotionReducedDetectsZeroAnimatorScale() {
        assertTrue(startupMotionReduced(0f))
        assertFalse(startupMotionReduced(-1f))
        assertFalse(startupMotionReduced(0.5f))
        assertFalse(startupMotionReduced(1f))
    }

    @Test
    fun agslShaderPredicateRequiresApi33OrHigher() {
        assertFalse(shouldUseAgslShader(26))
        assertFalse(shouldUseAgslShader(32))
        assertTrue(shouldUseAgslShader(33))
        assertTrue(shouldUseAgslShader(35))
    }

    @Test
    fun breathingPhaseIntensityIsBoundedAndPeriodic() {
        assertEquals(0f, breathingPhaseIntensity(0f), 0.0001f)
        assertEquals(1f, breathingPhaseIntensity(PI.toFloat()), 0.0001f)
        assertEquals(0f, breathingPhaseIntensity((2.0 * PI).toFloat()), 0.0001f)

        for (step in 0..72) {
            val phase = (step / 72.0 * 2.0 * PI).toFloat()
            val intensity = breathingPhaseIntensity(phase)
            assertTrue("intensity out of bounds: $intensity", intensity in 0f..1f)
        }
    }
}
