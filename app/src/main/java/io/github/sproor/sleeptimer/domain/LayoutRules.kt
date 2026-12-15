package io.github.sproor.sleeptimer.domain

import kotlin.math.min

/** Where the dial goes relative to the controls. */
enum class DialLayout {
    /** Dial on top, controls below. */
    Vertical,

    /** Dial on the left, controls on the right. */
    Horizontal,
}

/** Layout choice from the window size in dp, using the Material window size class breakpoints. */
object LayoutRules {
    /** Below this height the window is "compact height" (phones in landscape). */
    const val COMPACT_HEIGHT_MAX_DP = 480f

    /** From this width the window is "medium width". */
    const val MEDIUM_WIDTH_MIN_DP = 600f

    /** From this width the window is "expanded width". */
    const val EXPANDED_WIDTH_MIN_DP = 840f

    const val DIAL_MIN_DP = 200f
    const val DIAL_MAX_DP = 560f
    const val DIAL_PANE_FRACTION = 0.9f

    /**
     * Horizontal when the height is compact, the width is expanded, or the width is medium and the window is
     * wider than tall. Otherwise vertical, for example a tablet in portrait.
     */
    fun chooseLayout(widthDp: Float, heightDp: Float): DialLayout = when {
        heightDp < COMPACT_HEIGHT_MAX_DP -> DialLayout.Horizontal
        widthDp >= EXPANDED_WIDTH_MIN_DP -> DialLayout.Horizontal
        widthDp >= MEDIUM_WIDTH_MIN_DP && widthDp > heightDp -> DialLayout.Horizontal
        else -> DialLayout.Vertical
    }

    /** Dial diameter for a pane of [paneWidthDp] × [paneHeightDp]: 90% of the shorter side, within 200–560 dp. */
    fun dialSize(paneWidthDp: Float, paneHeightDp: Float): Float =
        (min(paneWidthDp, paneHeightDp) * DIAL_PANE_FRACTION).coerceIn(DIAL_MIN_DP, DIAL_MAX_DP)
}
