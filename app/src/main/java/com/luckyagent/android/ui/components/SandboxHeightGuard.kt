package com.luckyagent.android.ui.components

import kotlin.math.roundToInt

internal const val SANDBOX_SETTLE_GRACE_MS = 450L
internal const val SANDBOX_SETTLE_MAX_WAIT_MS = 2_500L

internal data class SandboxHeightTransition(
    val state: SandboxHeightState,
    val persistHeightDp: Int?,
)

/**
 * Pure state machine that guards sandboxed WebView containers (OpenUI HTML,
 * inline HTML, Mermaid) against transient height collapses while a remounted
 * document is still loading and laying out.
 */
internal data class SandboxHeightState(
    val heightDp: Int = 0,
    val lockedFloorUntilSettled: Boolean = false,
    val pageLoaded: Boolean = false,
    val settled: Boolean = false,
    val pendingShrinkHeightDp: Int? = null,
) {
    fun onDocumentLoadStart(): SandboxHeightState = copy(
        lockedFloorUntilSettled = heightDp > 0,
        pageLoaded = false,
        settled = false,
        pendingShrinkHeightDp = null,
    )

    fun onMeasured(measuredDp: Int): SandboxHeightTransition {
        if (measuredDp <= 0) {
            return SandboxHeightTransition(this, null)
        }
        if (!lockedFloorUntilSettled || settled) {
            return SandboxHeightTransition(
                state = copy(heightDp = measuredDp, pendingShrinkHeightDp = null),
                persistHeightDp = measuredDp,
            )
        }
        if (measuredDp >= heightDp) {
            return SandboxHeightTransition(
                state = copy(heightDp = measuredDp, pendingShrinkHeightDp = null),
                persistHeightDp = measuredDp,
            )
        }
        return SandboxHeightTransition(
            state = copy(pendingShrinkHeightDp = measuredDp),
            persistHeightDp = null,
        )
    }

    fun onPageFinished(): SandboxHeightState = copy(pageLoaded = true)

    fun onSettled(): SandboxHeightTransition {
        val pending = pendingShrinkHeightDp
        if (pending != null && pending > 0 && pending < heightDp) {
            return SandboxHeightTransition(
                state = copy(
                    heightDp = pending,
                    lockedFloorUntilSettled = false,
                    settled = true,
                    pendingShrinkHeightDp = null,
                ),
                persistHeightDp = pending,
            )
        }
        return SandboxHeightTransition(
            state = copy(
                lockedFloorUntilSettled = false,
                settled = true,
                pendingShrinkHeightDp = null,
            ),
            persistHeightDp = null,
        )
    }

    companion object {
        fun initial(cachedHeightDp: Int): SandboxHeightState = if (cachedHeightDp > 0) {
            SandboxHeightState(
                heightDp = cachedHeightDp,
                lockedFloorUntilSettled = true,
            )
        } else {
            SandboxHeightState()
        }
    }
}

/**
 * Resolves the stable placeholder height for a paused or off-window inline HTML
 * block so list scroll positions stay anchored without mounting a live WebView.
 */
internal fun resolveHtmlPlaceholderHeightDp(
    source: String,
    cachedMeasuredDp: Float?,
    viewportDp: Float,
): Float? {
    if (!inlineHtmlShouldRender(source)) return 96f
    if (cachedMeasuredDp != null && cachedMeasuredDp.isFinite() && cachedMeasuredDp > 0f) {
        return inlineHtmlCardHeight(cachedMeasuredDp.roundToInt(), viewportDp)
    }
    return null
}
