package com.luckyagent.android.ui.components

import android.graphics.Color as AndroidColor
import android.widget.ImageView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.noties.jlatexmath.JLatexMathDrawable

/** Alignment line exposed by an inline LaTeX image for baseline-aware layouts. */
internal val LatexBaseline = HorizontalAlignmentLine { first, second -> minOf(first, second) }

internal fun latexDisplaySizeMultiplier(display: Boolean, inline: Boolean): Float = when {
    display && !inline -> 1.08f
    display -> 1.0f
    else -> 0.92f
}

// The TeX parser shares font and command tables. Serialize formula construction
// on a worker and hand each result to its own view.
internal val latexDispatcher = Dispatchers.Default.limitedParallelism(1)

@Composable
internal fun LatexView(
    latex: String,
    display: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    textSizePx: Float? = null,
    active: Boolean = true,
) {
    val density = LocalDensity.current
    val argb = color.toArgb()
    val bodyFontSize = MaterialTheme.typography.bodyLarge.fontSize
    val baseSp = if (bodyFontSize != TextUnit.Unspecified) bodyFontSize else 16.sp
    val defaultSizePx = with(density) {
        (baseSp * latexDisplaySizeMultiplier(display, inline)).toPx()
    }
    val textSize = when {
        inline && textSizePx != null -> textSizePx * if (display) 1.15f else 1f
        textSizePx != null -> textSizePx
        else -> defaultSizePx
    }
    val textSizeDpBucket = with(density) { (textSize.toDp().value * 4f).roundToInt() }
    val cacheKey = remember(latex, display, textSizeDpBucket, inline) {
        if (inline) null else LazyUiHeightCache.latexBlockKey(latex, display, textSizeDpBucket)
    }
    val cachedHeightDp = remember(cacheKey) { cacheKey?.let { LazyUiHeightCache.get(it) } }
    var result by remember(latex, display, argb, textSize, inline) {
        mutableStateOf<Result<JLatexMathDrawable>?>(null)
    }
    LaunchedEffect(latex, display, argb, textSize, inline, active) {
        if (active && result == null) {
            result = withContext(latexDispatcher) {
                runCatching {
                    JLatexMathDrawable.builder(latex.ifBlank { " " })
                        .textSize(textSize)
                        .color(argb)
                        .background(AndroidColor.TRANSPARENT)
                        .align(if (inline) JLatexMathDrawable.ALIGN_LEFT else JLatexMathDrawable.ALIGN_CENTER)
                        .padding(if (inline) 2 else 8)
                        .build()
                }
            }
        }
    }
    val drawable = result?.getOrNull()
    if (drawable == null) {
        if (!inline && result?.isFailure != true && cachedHeightDp != null) {
            Box(
                modifier
                    .fillMaxWidth()
                    .height(cachedHeightDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(latex, color = color.copy(alpha = 0.6f), maxLines = 2)
            }
        } else {
            Text(latex, color = color, modifier = modifier)
        }
        return
    }
    if (inline) {
        // TeXIcon.iconHeight is the height above the baseline, while
        // iconDepth is the part below it. Using iconHeight as the baseline
        // made the whole drawable sit too high in the text line.
        val baselineModifier = Modifier.latexBaseline(drawable.icon().iconHeight - drawable.icon().iconDepth)
        Box(modifier.heightIn(min = 22.dp).then(baselineModifier)) {
            FormulaImage(drawable)
        }
    } else {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .onSizeChanged { size ->
                    if (size.height > 0 && cacheKey != null) {
                        LazyUiHeightCache.put(cacheKey, with(density) { size.height.toDp().value })
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Box(
                    Modifier.widthIn(min = this@BoxWithConstraints.maxWidth),
                    contentAlignment = Alignment.Center,
                ) {
                    FormulaImage(drawable)
                }
            }
        }
    }
}

@Composable
private fun FormulaImage(drawable: JLatexMathDrawable) {
    AndroidView(
        factory = { context -> ImageView(context).apply { adjustViewBounds = true } },
        update = { view ->
            if (view.drawable !== drawable) view.setImageDrawable(drawable)
        },
    )
}

private fun Modifier.latexBaseline(baselinePx: Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val baseline = baselinePx.coerceIn(0, placeable.height)
    layout(
        placeable.width,
        placeable.height,
        mapOf(LatexBaseline to baseline),
    ) {
        placeable.place(0, 0)
    }
}
