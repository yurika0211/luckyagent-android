package com.luckyagent.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object CloverRadii {
    val Card = 20.dp
    val CardInnerPadding = 8.dp
    val Nested = 12.dp
    val SegmentedOuter = 14.dp
    val SegmentedPadding = 4.dp
    val SegmentedInner = 10.dp
    val Media = 16.dp
    val Chip = 8.dp
    val Sheet = 24.dp
    val ComposerPill = 28.dp
    val Pill = 999.dp
    val Hairline = 0.5.dp
}

fun concentricInnerRadiusDp(outerRadiusDp: Float, paddingDp: Float): Float =
    (outerRadiusDp - paddingDp).coerceAtLeast(0f)

fun concentricOuterRadiusDp(innerRadiusDp: Float, paddingDp: Float): Float =
    (innerRadiusDp + paddingDp).coerceAtLeast(0f)

val CloverShapes = Shapes(
    small = RoundedCornerShape(CloverRadii.Chip),
    medium = RoundedCornerShape(CloverRadii.Card),
    large = RoundedCornerShape(CloverRadii.Sheet),
)
