package io.github.sproor.sleeptimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialMathTest {

    /** Rotates the dial from [startDegrees] by [totalRotation] degrees in steps of [stepDegrees]. */
    private fun rotate(startDegrees: Float, totalRotation: Float, stepDegrees: Float = 10f): DialMath.Step {
        var total = startDegrees
        var angle = 0f
        var rotated = 0f
        var last = DialMath.step(total, angle, angle)
        val direction = if (totalRotation >= 0f) 1f else -1f
        while (kotlin.math.abs(rotated) < kotlin.math.abs(totalRotation)) {
            val next = (angle + direction * stepDegrees + 360f) % 360f
            last = DialMath.step(total, angle, next)
            total = last.totalDegrees
            angle = next
            rotated += direction * stepDegrees
        }
        return last
    }

    @Test
    fun fullTurnIsSixtyMinutes() {
        val step = rotate(startDegrees = 0f, totalRotation = 360f)
        assertEquals("one clockwise turn from 0°", 60, step.minutes)
    }

    @Test
    fun twoAndAHalfTurnsAreOneHundredFiftyMinutes() {
        val step = rotate(startDegrees = 0f, totalRotation = 900f)
        assertEquals("2.5 turns from 0°", 150, step.minutes)
    }

    @Test
    fun crossingTwelveOClockClockwiseAddsTwoDegrees() {
        assertEquals("delta 359° → 1°", 2f, DialMath.delta(359f, 1f), 0.0001f)
        assertEquals("delta 1° → 359°", -2f, DialMath.delta(1f, 359f), 0.0001f)
        val step = DialMath.step(totalDegrees = 100f, previousAngle = 359f, currentAngle = 1f)
        assertEquals("total after 359° → 1° from 100°", 102f, step.totalDegrees, 0.0001f)
    }

    @Test
    fun deltaStaysWithinHalfTurn() {
        assertEquals("delta 0° → 180°", 180f, DialMath.delta(0f, 180f), 0.0001f)
        assertEquals("delta 180° → 0°", 180f, DialMath.delta(180f, 0f), 0.0001f)
        assertEquals("delta 90° → 300°", -150f, DialMath.delta(90f, 300f), 0.0001f)
    }

    @Test
    fun neverGoesBelowZero() {
        val step = rotate(startDegrees = DialMath.degreesOf(2), totalRotation = -90f)
        assertEquals("2 min then 90° counter-clockwise", 0, step.minutes)
        assertEquals("accumulated angle clamps at 0", 0f, step.totalDegrees, 0.0001f)
        assertEquals("limit flag", DialMath.Limit.MIN, step.hitLimit)
    }

    @Test
    fun clockwiseAfterHittingZeroIncreasesRightAway() {
        val atZero = rotate(startDegrees = 0f, totalRotation = -180f)
        val back = DialMath.step(atZero.totalDegrees, previousAngle = 0f, currentAngle = 12f)
        assertEquals("12° clockwise after winding below zero", 2, back.minutes)
    }

    @Test
    fun capsAtFourHundredEightyMinutes() {
        val step = rotate(startDegrees = DialMath.degreesOf(470), totalRotation = 360f)
        assertEquals("470 min plus one turn", 480, step.minutes)
        assertEquals("limit flag", DialMath.Limit.MAX, step.hitLimit)
        val overshoot = rotate(startDegrees = 0f, totalRotation = 360f * 9)
        assertEquals("nine turns from 0", 480, overshoot.minutes)
    }

    @Test
    fun flagsWholeHourCrossing() {
        val up = DialMath.step(totalDegrees = 59 * 6f + 3f, previousAngle = 0f, currentAngle = 6f)
        assertEquals("59 → 60 minutes", 60, up.minutes)
        assertTrue("59 → 60 changes the minute", up.minuteChanged)
        assertTrue("59 → 60 crosses an hour", up.hourCrossed)

        val down = DialMath.step(totalDegrees = 60 * 6f + 3f, previousAngle = 6f, currentAngle = 0f)
        assertEquals("60 → 59 minutes", 59, down.minutes)
        assertTrue("60 → 59 crosses an hour", down.hourCrossed)

        val inside = DialMath.step(totalDegrees = 61 * 6f + 3f, previousAngle = 0f, currentAngle = 6f)
        assertEquals("61 → 62 minutes", 62, inside.minutes)
        assertTrue("61 → 62 changes the minute", inside.minuteChanged)
        assertFalse("61 → 62 does not cross an hour", inside.hourCrossed)
        assertNull("no limit inside the range", inside.hitLimit)
    }

    @Test
    fun smallMovementInsideMinuteChangesNothing() {
        val step = DialMath.step(totalDegrees = DialMath.degreesOf(30), previousAngle = 0f, currentAngle = 2f)
        assertEquals("30 min plus 2°", 30, step.minutes)
        assertFalse("minute unchanged", step.minuteChanged)
    }

    @Test
    fun anglesStartAtTwelveAndGrowClockwise() {
        assertEquals("12 o'clock", 0f, DialMath.angleOf(0f, -1f), 0.0001f)
        assertEquals("3 o'clock", 90f, DialMath.angleOf(1f, 0f), 0.0001f)
        assertEquals("6 o'clock", 180f, DialMath.angleOf(0f, 1f), 0.0001f)
        assertEquals("9 o'clock", 270f, DialMath.angleOf(-1f, 0f), 0.0001f)
    }

    @Test
    fun restoredPositionRoundTripsAndKnobShowsMinuteInHour() {
        for (minutes in listOf(0, 1, 30, 59, 60, 61, 150, 479, 480)) {
            assertEquals("degreesOf → minutesOf for $minutes", minutes, DialMath.minutesOf(DialMath.degreesOf(minutes)))
        }
        assertEquals("knob for 150 min", 180f, DialMath.knobAngle(150), 0.0001f)
        assertEquals("knob for 60 min", 0f, DialMath.knobAngle(60), 0.0001f)
        assertEquals("full hours for 150 min", 2, DialMath.fullHours(150))
    }
}
