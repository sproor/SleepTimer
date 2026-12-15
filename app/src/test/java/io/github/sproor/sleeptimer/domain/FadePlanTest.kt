package io.github.sproor.sleeptimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FadePlanTest {

    @Test
    fun volumeTenOverThirtySecondsIsTenStepsOfThreeSeconds() {
        val plan = FadePlan.build(startVolume = 10, durationMs = 30_000L)
        assertEquals("steps for volume 10 / 30 s", 10, plan.size)
        plan.forEachIndexed { index, step ->
            assertEquals("offset of step ${index + 1}", 3_000L * (index + 1), step.atOffsetMs)
            assertEquals("volume of step ${index + 1}", 9 - index, step.volume)
        }
        assertEquals("last volume", 0, plan.last().volume)
    }

    @Test
    fun volumeFifteenOverThirtySecondsIsFifteenStepsOfTwoSeconds() {
        val plan = FadePlan.build(startVolume = 15, durationMs = 30_000L)
        assertEquals("steps for volume 15 / 30 s", 15, plan.size)
        assertEquals("first offset", 2_000L, plan.first().atOffsetMs)
        assertEquals("last offset", 30_000L, plan.last().atOffsetMs)
        assertEquals("last volume", 0, plan.last().volume)
    }

    @Test
    fun zeroVolumeGivesEmptyPlan() {
        assertTrue("volume 0", FadePlan.build(startVolume = 0, durationMs = 30_000L).isEmpty())
    }

    @Test
    fun shortRemainingTimeFitsThePlan() {
        val duration = FadePlan.durationFor(remainingMs = 20_000L)
        assertEquals("duration for 20 s left", 20_000L, duration)
        val plan = FadePlan.build(startVolume = 10, durationMs = duration)
        assertTrue("plan fits into 20 s: ${plan.last().atOffsetMs}", plan.last().atOffsetMs <= 20_000L)
        assertEquals("last volume", 0, plan.last().volume)
    }

    @Test
    fun fullFadeIsCappedAtThirtySeconds() {
        assertEquals("duration for 10 min left", 30_000L, FadePlan.durationFor(remainingMs = 600_000L))
        assertEquals("duration when time is up", 0L, FadePlan.durationFor(remainingMs = -5L))
    }

    @Test
    fun volumesDecreaseMonotonically() {
        val plan = FadePlan.build(startVolume = 25, durationMs = 30_000L)
        plan.zipWithNext().forEach { (a, b) ->
            assertTrue("offsets grow: $a → $b", b.atOffsetMs >= a.atOffsetMs)
            assertEquals("volume drops by one: $a → $b", a.volume - 1, b.volume)
        }
    }
}
