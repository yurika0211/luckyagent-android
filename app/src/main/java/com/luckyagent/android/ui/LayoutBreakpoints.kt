package com.luckyagent.android.ui

enum class SessionPaneMode {
    Permanent,
    OverlayDrawer,
    CompactPager,
}

data class TabletLayoutBreakpoints(
    val windowWidthDp: Float,
    val useRail: Boolean,
    val sessionPaneMode: SessionPaneMode,
    val sessionPaneWidthDp: Float,
    val remainingMainWidthDp: Float,
)

fun resolveLayoutBreakpoints(
    windowWidthDp: Float,
    sessionPaneWidthDp: Float = 304f,
    railWidthDp: Float = 88f,
    minMainWidthDp: Float = 420f,
): TabletLayoutBreakpoints {
    if (!windowWidthDp.isFinite() || windowWidthDp < 700f) {
        return TabletLayoutBreakpoints(
            windowWidthDp = windowWidthDp,
            useRail = false,
            sessionPaneMode = SessionPaneMode.CompactPager,
            sessionPaneWidthDp = sessionPaneWidthDp,
            remainingMainWidthDp = if (windowWidthDp.isFinite()) windowWidthDp.coerceAtLeast(0f) else 0f,
        )
    }
    val afterRail = windowWidthDp - railWidthDp
    val useRail = afterRail >= minMainWidthDp
    val occupiedByRail = if (useRail) railWidthDp else 0f
    val remainingWithPermanentPane = windowWidthDp - occupiedByRail - sessionPaneWidthDp
    val sessionPaneMode = if (windowWidthDp >= 900f && remainingWithPermanentPane >= minMainWidthDp) {
        SessionPaneMode.Permanent
    } else {
        SessionPaneMode.OverlayDrawer
    }
    val remainingMain = if (sessionPaneMode == SessionPaneMode.Permanent) {
        remainingWithPermanentPane
    } else {
        windowWidthDp - occupiedByRail
    }
    return TabletLayoutBreakpoints(
        windowWidthDp = windowWidthDp,
        useRail = useRail,
        sessionPaneMode = sessionPaneMode,
        sessionPaneWidthDp = sessionPaneWidthDp,
        remainingMainWidthDp = remainingMain.coerceAtLeast(0f),
    )
}
