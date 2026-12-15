package io.github.sproor.sleeptimer.ui.dial

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.sproor.sleeptimer.domain.DialMath
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Sizes of the dial parts, derived from the dial size in pixels. */
internal data class DialGeometry(
    val center: Offset,
    /** Radius of the middle of the ring stroke. */
    val ringRadius: Float,
    val strokeWidth: Float,
    val knobRadius: Float,
) {
    /** Touches between these radii rotate the dial; the middle belongs to the center button. */
    val touchInnerRadius: Float get() = ringRadius * TOUCH_INNER_FRACTION
    val touchOuterRadius: Float get() = ringRadius * TOUCH_OUTER_FRACTION

    /** Below this radius the angle is too unstable to follow, so drag steps are skipped. */
    val deadZoneRadius: Float get() = ringRadius * DEAD_ZONE_FRACTION

    companion object {
        const val TOUCH_INNER_FRACTION = 0.6f
        const val TOUCH_OUTER_FRACTION = 1.15f
        const val DEAD_ZONE_FRACTION = 0.2f

        /** Center button diameter as a share of the ring diameter; it stays inside the touch ring. */
        const val CENTER_BUTTON_FRACTION = 0.56f

        fun of(size: Size): DialGeometry {
            val minSide = min(size.width, size.height)
            val stroke = minSide * 0.065f
            val knob = stroke * 0.85f
            val ringRadius = minSide / 2f - max(stroke / 2f, knob) - 2f
            return DialGeometry(
                center = Offset(size.width / 2f, size.height / 2f),
                ringRadius = ringRadius.coerceAtLeast(1f),
                strokeWidth = stroke,
                knobRadius = knob,
            )
        }
    }
}

internal data class DialColors(
    val track: Color,
    val arc: Color,
    val knob: Color,
    val tick: Color,
    val hourDot: Color,
)

/** Point on a circle of [radius] around [center] at a dial angle (0° at 12 o'clock, clockwise). */
internal fun pointAt(center: Offset, radius: Float, dialDegrees: Float): Offset {
    val radians = Math.toRadians((dialDegrees - 90f).toDouble())
    return Offset(center.x + radius * cos(radians).toFloat(), center.y + radius * sin(radians).toFloat())
}

/**
 * Share of the ring covered by the arc. A whole number of hours above zero shows a full ring,
 * so 60 minutes does not look like 0.
 */
internal fun arcFraction(minutes: Int): Float {
    val safe = minutes.coerceIn(0, DialMath.MAX_MINUTES)
    if (safe > 0 && safe % DialMath.MINUTES_PER_TURN == 0) return 1f
    return (safe % DialMath.MINUTES_PER_TURN) / DialMath.MINUTES_PER_TURN.toFloat()
}

/** Completed turns that are not already shown by the arc itself. */
internal fun extraHourCount(minutes: Int): Int {
    val safe = minutes.coerceIn(0, DialMath.MAX_MINUTES)
    val hours = safe / DialMath.MINUTES_PER_TURN
    return if (safe > 0 && safe % DialMath.MINUTES_PER_TURN == 0) hours - 1 else hours
}

internal fun DrawScope.drawDial(minutes: Int, showKnob: Boolean, colors: DialColors) {
    val geometry = DialGeometry.of(size)
    drawTrack(geometry, colors)
    drawTicks(geometry, colors)
    drawArc(geometry, colors, arcFraction(minutes))
    drawHourDots(geometry, colors, extraHourCount(minutes))
    if (showKnob) drawKnob(geometry, colors, DialMath.knobAngle(minutes))
}

private fun DrawScope.drawTrack(g: DialGeometry, colors: DialColors) {
    drawCircle(color = colors.track, radius = g.ringRadius, center = g.center, style = Stroke(width = g.strokeWidth))
}

/** Twelve small ticks every 5 minutes, just inside the ring. */
private fun DrawScope.drawTicks(g: DialGeometry, colors: DialColors) {
    val outer = g.ringRadius - g.strokeWidth * 0.9f
    val inner = outer - g.strokeWidth * 0.5f
    val width = g.strokeWidth * 0.12f
    for (index in 0 until 12) {
        val angle = index * 30f
        drawLine(
            color = colors.tick,
            start = pointAt(g.center, inner, angle),
            end = pointAt(g.center, outer, angle),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawArc(g: DialGeometry, colors: DialColors, fraction: Float) {
    if (fraction <= 0f) return
    val topLeft = Offset(g.center.x - g.ringRadius, g.center.y - g.ringRadius)
    drawArc(
        color = colors.arc,
        startAngle = -90f,
        sweepAngle = 360f * fraction,
        useCenter = false,
        topLeft = topLeft,
        size = Size(g.ringRadius * 2f, g.ringRadius * 2f),
        style = Stroke(width = g.strokeWidth, cap = StrokeCap.Round),
    )
}

/** One dot per completed hour, in a short row around 12 o'clock just outside the ticks. */
private fun DrawScope.drawHourDots(g: DialGeometry, colors: DialColors, count: Int) {
    if (count <= 0) return
    val radius = g.ringRadius - g.strokeWidth * 2.2f
    val dotRadius = g.strokeWidth * 0.16f
    val spacingDegrees = 7f
    val first = -spacingDegrees * (count - 1) / 2f
    for (index in 0 until count) {
        drawCircle(
            color = colors.hourDot,
            radius = dotRadius,
            center = pointAt(g.center, radius, first + index * spacingDegrees),
        )
    }
}

private fun DrawScope.drawKnob(g: DialGeometry, colors: DialColors, angle: Float) {
    val position = pointAt(g.center, g.ringRadius, angle)
    drawCircle(color = colors.knob, radius = g.knobRadius, center = position)
    drawCircle(color = colors.arc, radius = g.knobRadius * 0.45f, center = position)
}
