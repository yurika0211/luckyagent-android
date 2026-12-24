package com.luckyagent.android.ui.graph

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class GraphPoint(val x: Float, val y: Float) {
    val isFinite: Boolean get() = x.isFinite() && y.isFinite()
}

data class GraphCameraVelocity(val vx: Float = 0f, val vy: Float = 0f) {
    val isFinite: Boolean get() = vx.isFinite() && vy.isFinite()
    val isZero: Boolean get() = vx == 0f && vy == 0f
}

/** Center is in world coordinates; scale is screen pixels per world unit. */
data class GraphCamera(val center: GraphPoint = GraphPoint(0f, 0f), val scale: Float = 1f) {
    fun toScreen(point: GraphPoint, width: Float, height: Float) = GraphPoint(
        (point.x - center.x) * scale + width / 2f,
        (point.y - center.y) * scale + height / 2f,
    )

    fun toWorld(point: GraphPoint, width: Float, height: Float) = GraphPoint(
        (point.x - width / 2f) / scale + center.x,
        (point.y - height / 2f) / scale + center.y,
    )

    /** Keep the world point under the previous pinch centroid under the moved centroid. */
    fun transform(anchor: GraphPoint, pan: GraphPoint, zoom: Float, width: Float, height: Float): GraphCamera {
        val world = toWorld(anchor, width, height)
        val nextScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
        return GraphCamera(
            GraphPoint(
                world.x - (anchor.x + pan.x - width / 2f) / nextScale,
                world.y - (anchor.y + pan.y - height / 2f) / nextScale,
            ),
            nextScale,
        )
    }

    /**
     * Advances screen-space fling velocity for [dtSeconds] using exponential decay.
     * Velocity stops cleanly when speed drops below [stopThresholdPx] px/s.
     */
    fun stepInertia(
        velocity: GraphCameraVelocity,
        dtSeconds: Float,
        width: Float,
        height: Float,
        decayPerSec: Float = 0.002f,
        stopThresholdPx: Float = 18f,
    ): Pair<GraphCamera, GraphCameraVelocity> {
        if (!velocity.isFinite || !center.isFinite || !scale.isFinite()) {
            return this to GraphCameraVelocity()
        }
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (dt <= 0f) return this to velocity
        val speed = hypot(velocity.vx, velocity.vy)
        if (speed < stopThresholdPx.coerceAtLeast(0f)) {
            return this to GraphCameraVelocity()
        }
        val decay = decayPerSec.coerceIn(1e-6f, 0.99f).pow(dt)
        val nextVx = velocity.vx * decay
        val nextVy = velocity.vy * decay
        val dxScreen = (velocity.vx + nextVx) * 0.5f * dt
        val dyScreen = (velocity.vy + nextVy) * 0.5f * dt
        val safeScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val nextCamera = if (width > 0f && height > 0f) {
            transform(
                anchor = GraphPoint(width / 2f, height / 2f),
                pan = GraphPoint(dxScreen, dyScreen),
                zoom = 1f,
                width = width,
                height = height,
            )
        } else {
            GraphCamera(
                center = GraphPoint(center.x - dxScreen / safeScale, center.y - dyScreen / safeScale),
                scale = safeScale,
            )
        }
        val nextSpeed = hypot(nextVx, nextVy)
        val nextVelocity = if (nextSpeed < stopThresholdPx.coerceAtLeast(0f)) {
            GraphCameraVelocity()
        } else {
            GraphCameraVelocity(nextVx, nextVy)
        }
        return nextCamera to nextVelocity
    }

    /**
     * Smoothly interpolates toward [target] using a frame-rate independent [halfLifeSec].
     */
    fun lerpTowards(
        target: GraphCamera,
        dtSeconds: Float,
        halfLifeSec: Float = 0.14f,
    ): GraphCamera {
        if (!center.isFinite || !scale.isFinite() || !target.center.isFinite || !target.scale.isFinite()) {
            return this
        }
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (dt <= 0f) return this
        val alpha = 1f - 0.5f.pow(dt / halfLifeSec.coerceAtLeast(0.001f))
        val curScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val targetScale = target.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val nextX = center.x + (target.center.x - center.x) * alpha
        val nextY = center.y + (target.center.y - center.y) * alpha
        val nextScale = exp(ln(curScale) + (ln(targetScale) - ln(curScale)) * alpha)
            .coerceIn(MIN_SCALE, MAX_SCALE)
        return GraphCamera(GraphPoint(nextX, nextY), nextScale)
    }

    companion object {
        const val MIN_SCALE = .03f
        const val MAX_SCALE = 8f

        fun fit(points: Collection<GraphPoint>, width: Float, height: Float, padding: Float): GraphCamera {
            val finite = points.filter { it.isFinite }
            if (finite.isEmpty() || width <= 0f || height <= 0f) return GraphCamera()
            // Reserve world-space room for node radii as well as screen-space label padding.
            val left = finite.minOf { it.x } - 30f
            val right = finite.maxOf { it.x } + 30f
            val top = finite.minOf { it.y } - 30f
            val bottom = finite.maxOf { it.y } + 30f
            val scale = min(max(1f, width - padding * 2) / (right - left),
                max(1f, height - padding * 2) / (bottom - top)).coerceIn(MIN_SCALE, 2f)
            return GraphCamera(GraphPoint((left + right) / 2, (top + bottom) / 2), scale)
        }
    }
}
