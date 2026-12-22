package com.luckyagent.android.ui.components

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverTheme
import kotlin.math.PI
import kotlin.math.cos

data class CloverLeafSpec(
    val angleDegrees: Float,
    val scale: Float,
    val isSignature: Boolean,
)

data class CloverBrandSpec(
    val viewportSize: Float,
    val hubX: Float,
    val hubY: Float,
    val leaves: List<CloverLeafSpec>,
    val stemStartX: Float,
    val stemStartY: Float,
    val stemControlX: Float,
    val stemControlY: Float,
    val stemEndX: Float,
    val stemEndY: Float,
)

private val CanonicalCloverSpec = CloverBrandSpec(
    viewportSize = 108f,
    hubX = 54f,
    hubY = 51f,
    leaves = listOf(
        CloverLeafSpec(angleDegrees = -45f, scale = 1.0f, isSignature = false),
        CloverLeafSpec(angleDegrees = 40f, scale = 1.05f, isSignature = true),
        CloverLeafSpec(angleDegrees = 135f, scale = 1.0f, isSignature = false),
        CloverLeafSpec(angleDegrees = -135f, scale = 1.0f, isSignature = false),
    ),
    stemStartX = 54f,
    stemStartY = 54f,
    stemControlX = 54f,
    stemControlY = 69f,
    stemEndX = 58.5f,
    stemEndY = 83f,
)

fun cloverBrandSpec(): CloverBrandSpec = CanonicalCloverSpec

fun shouldUseAgslShader(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= 33

fun breathingPhaseIntensity(phaseRadians: Float): Float =
    ((1f - cos(phaseRadians)) * 0.5f).coerceIn(0f, 1f)

fun buildCloverLeafPath(scaleFactor: Float, leafScale: Float = 1f): Path {
    val s = scaleFactor * leafScale
    return Path().apply {
        moveTo(0f, -2.2f * s)
        cubicTo(-2.6f * s, -7.5f * s, -12.4f * s, -11.5f * s, -12.0f * s, -19.5f * s)
        cubicTo(-11.6f * s, -25.0f * s, -5.4f * s, -27.4f * s, 0f, -22.2f * s)
        cubicTo(5.4f * s, -27.4f * s, 11.6f * s, -25.0f * s, 12.0f * s, -19.5f * s)
        cubicTo(12.4f * s, -11.5f * s, 2.6f * s, -7.5f * s, 0f, -2.2f * s)
        close()
    }
}

fun buildCloverStemPath(scaleFactor: Float): Path {
    val spec = cloverBrandSpec()
    return Path().apply {
        moveTo(spec.stemStartX * scaleFactor, spec.stemStartY * scaleFactor)
        quadraticTo(
            spec.stemControlX * scaleFactor,
            spec.stemControlY * scaleFactor,
            spec.stemEndX * scaleFactor,
            spec.stemEndY * scaleFactor,
        )
    }
}

private class CloverPathCache {
    private var cachedSide: Float = -1f
    lateinit var stem: Path
    lateinit var mainLeaf: Path
    lateinit var signatureLeaf: Path

    fun ensureFor(minDimension: Float): Float {
        val scaleFactor = minDimension / cloverBrandSpec().viewportSize
        if (cachedSide != minDimension) {
            cachedSide = minDimension
            stem = buildCloverStemPath(scaleFactor)
            mainLeaf = buildCloverLeafPath(scaleFactor, leafScale = 1.0f)
            signatureLeaf = buildCloverLeafPath(scaleFactor, leafScale = 1.05f)
        }
        return scaleFactor
    }
}

private const val CLOVER_BREATHING_AGSL = """
uniform float2 uCenter;
uniform float uRadius;
uniform float uPhase;
uniform float4 uBaseColor;
uniform float4 uGlowColor;

half4 main(float2 fragCoord) {
    float dist = length(fragCoord - uCenter) / max(uRadius, 1.0);
    float radial = clamp(1.0 - dist * 0.72, 0.0, 1.0);
    float wave = 0.5 + 0.5 * cos(uPhase - dist * 1.35);
    float mixFactor = clamp(radial * wave * 0.45, 0.0, 0.60);
    half4 c = half4(mix(uBaseColor, uGlowColor, mixFactor));
    return half4(c.rgb * c.a, c.a);
}
"""

@RequiresApi(33)
private class AgslCloverBrushState {
    val shader: RuntimeShader? = runCatching { RuntimeShader(CLOVER_BREATHING_AGSL) }.getOrNull()
    val paint: Paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
}

@Composable
private fun resolveCloverPalette(monochromeTint: Color?): Triple<Color, Color, Color> {
    if (monochromeTint != null) return Triple(monochromeTint, monochromeTint, monochromeTint)
    val colors = CloverTheme.colors
    return if (CloverTheme.isDark) {
        // Keep the 3 main leaves, morning-dew signature leaf, and stem clearly distinct on dark surfaces.
        Triple(Color(0xFF4F8E2A), Color(0xFFC8EE72), Color(0xFF3E7820))
    } else {
        Triple(colors.accent, colors.leaf, colors.accentHover)
    }
}

@Composable
fun CloverVectorMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    monochromeTint: Color? = null,
    contentDescription: String? = null,
) {
    val (mainLeafColor, signatureLeafColor, stemColor) = resolveCloverPalette(monochromeTint)
    val pathCache = remember { CloverPathCache() }
    Canvas(
        modifier
            .size(size)
            .then(
                if (contentDescription == null) Modifier
                else Modifier.semantics { this.contentDescription = contentDescription },
            ),
    ) {
        drawStaticClover(
            pathCache = pathCache,
            mainLeafColor = mainLeafColor,
            signatureLeafColor = signatureLeafColor,
            stemColor = stemColor,
        )
    }
}

@Composable
fun CloverBreathingMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    animate: Boolean = true,
    monochromeTint: Color? = null,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val animatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
    val still = !animate || startupMotionReduced(animatorScale)
    if (still) {
        CloverVectorMark(
            modifier = modifier,
            size = size,
            monochromeTint = monochromeTint,
            contentDescription = contentDescription,
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "clover-breathing")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "clover-breathing-phase",
    )
    val agslState = if (shouldUseAgslShader()) remember { AgslCloverBrushState() } else null
    val pathCache = remember { CloverPathCache() }
    val (mainLeafColor, signatureLeafColor, stemColor) = resolveCloverPalette(monochromeTint)

    Canvas(
        modifier
            .size(size)
            .then(
                if (contentDescription == null) Modifier
                else Modifier.semantics { this.contentDescription = contentDescription },
            ),
    ) {
        val spec = cloverBrandSpec()
        val scaleFactor = pathCache.ensureFor(this.size.minDimension)
        val hub = Offset(spec.hubX * scaleFactor, spec.hubY * scaleFactor)
        val stemPath = pathCache.stem
        val mainPath = pathCache.mainLeaf
        val sigPath = pathCache.signatureLeaf
        val globalIntensity = breathingPhaseIntensity(phase)
        val breathScale = 0.97f + 0.05f * globalIntensity

        drawPath(
            path = stemPath,
            color = stemColor.copy(alpha = stemColor.alpha * (0.88f + 0.12f * globalIntensity)),
            style = Stroke(width = 4.2f * scaleFactor, cap = StrokeCap.Round),
        )

        val shader = agslState?.shader
        if (shader != null && Build.VERSION.SDK_INT >= 33) {
            val paintedWithShader = runCatching {
                spec.leaves.forEachIndexed { index, leaf ->
                    val leafPhase = phase - index * (PI.toFloat() / 2f)
                    val leafIntensity = breathingPhaseIntensity(leafPhase)
                    val base = if (leaf.isSignature) signatureLeafColor else mainLeafColor
                    val glow = if (monochromeTint != null) {
                        monochromeTint.copy(alpha = (monochromeTint.alpha * 0.72f).coerceIn(0f, 1f))
                    } else if (leaf.isSignature) {
                        lerp(signatureLeafColor, Color.White, 0.25f)
                    } else {
                        signatureLeafColor
                    }
                    val activePath = if (leaf.isSignature) sigPath else mainPath
                    val localScale = 0.96f + 0.06f * leafIntensity
                    shader.setFloatUniform("uCenter", 0f, -15f * scaleFactor * leaf.scale)
                    shader.setFloatUniform("uRadius", 26f * scaleFactor * leaf.scale)
                    shader.setFloatUniform("uPhase", leafPhase)
                    shader.setFloatUniform("uBaseColor", base.red, base.green, base.blue, base.alpha * (0.86f + 0.14f * leafIntensity))
                    shader.setFloatUniform("uGlowColor", glow.red, glow.green, glow.blue, glow.alpha)
                    agslState.paint.shader = shader
                    translate(left = hub.x, top = hub.y) {
                        rotate(degrees = leaf.angleDegrees, pivot = Offset.Zero) {
                            scale(scale = localScale, pivot = Offset.Zero) {
                                drawIntoCanvas { canvas ->
                                    canvas.nativeCanvas.drawPath(activePath.asAndroidPath(), agslState.paint)
                                }
                            }
                        }
                    }
                }
            }.isSuccess
            if (paintedWithShader) return@Canvas
        }

        // Fallback cosine phase oscillation (API 26-32 or shader fallback)
        spec.leaves.forEachIndexed { index, leaf ->
            val leafPhase = phase - index * (PI.toFloat() / 2f)
            val leafIntensity = breathingPhaseIntensity(leafPhase)
            val base = if (leaf.isSignature) signatureLeafColor else mainLeafColor
            val tinted = if (monochromeTint != null) {
                base.copy(alpha = base.alpha * (0.68f + 0.32f * leafIntensity))
            } else {
                val target = if (leaf.isSignature) lerp(signatureLeafColor, Color.White, 0.20f) else signatureLeafColor
                lerp(base, target, leafIntensity * 0.28f).copy(alpha = base.alpha * (0.86f + 0.14f * leafIntensity))
            }
            val activePath = if (leaf.isSignature) sigPath else mainPath
            val localScale = breathScale * (0.98f + 0.04f * leafIntensity)
            translate(left = hub.x, top = hub.y) {
                rotate(degrees = leaf.angleDegrees, pivot = Offset.Zero) {
                    scale(scale = localScale, pivot = Offset.Zero) {
                        drawPath(path = activePath, color = tinted)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawStaticClover(
    pathCache: CloverPathCache,
    mainLeafColor: Color,
    signatureLeafColor: Color,
    stemColor: Color,
) {
    val spec = cloverBrandSpec()
    val scaleFactor = pathCache.ensureFor(size.minDimension)
    val hub = Offset(spec.hubX * scaleFactor, spec.hubY * scaleFactor)
    val stemPath = pathCache.stem
    val mainPath = pathCache.mainLeaf
    val sigPath = pathCache.signatureLeaf

    drawPath(
        path = stemPath,
        color = stemColor,
        style = Stroke(width = 4.2f * scaleFactor, cap = StrokeCap.Round),
    )
    spec.leaves.forEach { leaf ->
        val activePath = if (leaf.isSignature) sigPath else mainPath
        val color = if (leaf.isSignature) signatureLeafColor else mainLeafColor
        translate(left = hub.x, top = hub.y) {
            rotate(degrees = leaf.angleDegrees, pivot = Offset.Zero) {
                drawPath(path = activePath, color = color)
            }
        }
    }
}
