package com.luckyagent.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme

fun cloverImageOutlineColor(isDark: Boolean): Color =
    if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)

fun Modifier.cloverImageOutline(shape: Shape): Modifier = composed {
    val outlineColor = cloverImageOutlineColor(CloverTheme.isDark)
    drawWithCache {
        val strokePx = CloverRadii.Hairline.toPx()
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawWithContent {
            drawContent()
            drawOutline(
                outline = outline,
                color = outlineColor,
                style = Stroke(width = strokePx),
            )
        }
    }
}

fun Modifier.cloverPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    static: Boolean = false,
): Modifier = composed {
    if (!enabled || static) return@composed this
    val context = LocalContext.current
    val animatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
    if (startupMotionReduced(animatorScale)) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "clover-press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun Modifier.cloverTopSheen(
    shape: Shape,
    isDark: Boolean,
    hasWallpaper: Boolean,
): Modifier {
    val topAlpha = when {
        isDark && hasWallpaper -> 0.14f
        isDark -> 0.08f
        hasWallpaper -> 0.50f
        else -> 0.28f
    }
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clip = Path().apply { addOutline(outline) }
        val sheenHeight = 2.dp.toPx()
        val brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = topAlpha), Color.Transparent),
            startY = 0f,
            endY = sheenHeight,
        )
        onDrawWithContent {
            drawContent()
            clipPath(clip) {
                drawRect(
                    brush = brush,
                    size = Size(size.width, sheenHeight),
                )
            }
        }
    }
}
