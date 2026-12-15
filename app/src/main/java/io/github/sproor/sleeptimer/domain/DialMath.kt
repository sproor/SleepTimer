package io.github.sproor.sleeptimer.domain

import kotlin.math.atan2
import kotlin.math.floor

/**
 * Geometry of the endless rotary dial.
 *
 * Angles are in degrees, 0° at 12 o'clock and growing clockwise (screen Y axis points down).
 * One full turn is 60 minutes, so one minute is 6°. The accumulated angle is clamped to `[0; 480 × 6]`.
 */
object DialMath {
    const val MINUTES_PER_TURN = 60
    const val DEGREES_PER_MINUTE = 6f
    const val MAX_MINUTES = 480
    const val MAX_DEGREES = MAX_MINUTES * DEGREES_PER_MINUTE

    /** Half a minute: restored positions sit in the middle of a minute so touch jitter cannot flip it. */
    private const val HALF_MINUTE_DEGREES = DEGREES_PER_MINUTE / 2

    enum class Limit { MIN, MAX }

    /** Result of one drag step. */
    data class Step(
        val totalDegrees: Float,
        val minutes: Int,
        val minuteChanged: Boolean,
        val hourCrossed: Boolean,
        /** Set when the step was clamped at 0 or 480 minutes. */
        val hitLimit: Limit?,
    )

    /** Angle of the point (dx, dy) relative to the dial center, in `[0; 360)`. */
    fun angleOf(dx: Float, dy: Float): Float {
        val degrees = Math.toDegrees(atan2(dx.toDouble(), (-dy).toDouble())).toFloat()
        return if (degrees < 0f) degrees + 360f else degrees
    }

    /** Shortest signed rotation from [previous] to [current], in `(-180; 180]`. */
    fun delta(previous: Float, current: Float): Float {
        var d = (current - previous) % 360f
        if (d > 180f) d -= 360f
        if (d <= -180f) d += 360f
        return d
    }

    fun minutesOf(totalDegrees: Float): Int =
        floor(totalDegrees / DEGREES_PER_MINUTE).toInt().coerceIn(0, MAX_MINUTES)

    /** Accumulated angle that represents [minutes]. */
    fun degreesOf(minutes: Int): Float {
        val clamped = minutes.coerceIn(0, MAX_MINUTES)
        return (clamped * DEGREES_PER_MINUTE + HALF_MINUTE_DEGREES).coerceAtMost(MAX_DEGREES)
    }

    /** Knob position on the ring for [minutes]: the minute within the current hour. */
    fun knobAngle(minutes: Int): Float = (minutes.coerceIn(0, MAX_MINUTES) % MINUTES_PER_TURN) * DEGREES_PER_MINUTE

    /** Number of completed hours (full turns) for [minutes]. */
    fun fullHours(minutes: Int): Int = minutes.coerceIn(0, MAX_MINUTES) / MINUTES_PER_TURN

    /**
     * Applies one drag movement from [previousAngle] to [currentAngle] to the accumulated angle.
     */
    fun step(totalDegrees: Float, previousAngle: Float, currentAngle: Float): Step {
        val oldMinutes = minutesOf(totalDegrees)
        val unclamped = totalDegrees + delta(previousAngle, currentAngle)
        val clamped = unclamped.coerceIn(0f, MAX_DEGREES)
        val limit = when {
            unclamped < 0f -> Limit.MIN
            unclamped > MAX_DEGREES -> Limit.MAX
            else -> null
        }
        val newMinutes = minutesOf(clamped)
        return Step(
            totalDegrees = clamped,
            minutes = newMinutes,
            minuteChanged = newMinutes != oldMinutes,
            hourCrossed = newMinutes / MINUTES_PER_TURN != oldMinutes / MINUTES_PER_TURN,
            hitLimit = limit,
        )
    }
}
