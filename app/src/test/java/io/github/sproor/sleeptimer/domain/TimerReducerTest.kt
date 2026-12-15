package io.github.sproor.sleeptimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerReducerTest {

    private val now = 1_000_000L
    private val wallNow = 1_700_000_000_000L
    private val minute = MS_PER_MINUTE
    private val fade = TimerReducer.FADE_MS

    private fun running(minutesLeft: Int, total: Int = minutesLeft) = TimerState.Running(
        endAtElapsedMs = now + minutesLeft * minute,
        endAtWallClockMs = wallNow + minutesLeft * minute,
        totalMinutes = total,
    )

    private fun fading(secondsLeft: Int, volume: Int = 9) = TimerState.Fading(
        endAtElapsedMs = now + secondsLeft * 1_000L,
        endAtWallClockMs = wallNow + secondsLeft * 1_000L,
        totalMinutes = 10,
        originalVolume = volume,
    )

    private fun start(minutes: Int) = TimerEvent.Start(minutes, now, wallNow)
    private fun add5() = TimerEvent.AddMinutes(TimerReducer.ADD_MINUTES, now)

    // --- Start ---

    @Test
    fun startFromIdleRunsAndSavesLastMinutes() {
        val t = TimerReducer.reduce(TimerState.Idle, start(30))
        val expected = TimerState.Running(now + 30 * minute, wallNow + 30 * minute, 30)
        assertEquals("state after Start(30)", expected, t.state)
        assertEquals(
            "effects after Start(30)",
            listOf(
                TimerEffect.SaveLastMinutes(30),
                TimerEffect.ScheduleFadeAlarm(now + 30 * minute - fade),
                TimerEffect.StartService,
            ),
            t.effects,
        )
        assertTrue("accepted", t.accepted)
    }

    @Test
    fun startZeroOrNegativeIsRejected() {
        for (minutes in listOf(0, -5)) {
            val t = TimerReducer.reduce(TimerState.Idle, start(minutes))
            assertEquals("state after Start($minutes)", TimerState.Idle, t.state)
            assertTrue("no effects after Start($minutes)", t.effects.isEmpty())
            assertFalse("Start($minutes) rejected", t.accepted)
        }
    }

    @Test
    fun startAboveMaximumIsCapped() {
        val t = TimerReducer.reduce(TimerState.Idle, start(600))
        val state = t.state as TimerState.Running
        assertEquals("end of Start(600)", now + 480 * minute, state.endAtElapsedMs)
        assertTrue("saves 480", TimerEffect.SaveLastMinutes(480) in t.effects)
    }

    @Test
    fun startDuringCountdownRestartsWithNewTime() {
        val t = TimerReducer.reduce(running(minutesLeft = 12, total = 15), start(30))
        val state = t.state as TimerState.Running
        assertEquals("new end after widget restart", now + 30 * minute, state.endAtElapsedMs)
        assertEquals(
            "effects of restart",
            listOf(
                TimerEffect.SaveLastMinutes(30),
                TimerEffect.ScheduleFadeAlarm(now + 30 * minute - fade),
                TimerEffect.StartService,
            ),
            t.effects,
        )
    }

    @Test
    fun startDuringFadeCancelsFadeAndRestoresVolumeFirst() {
        val t = TimerReducer.reduce(fading(secondsLeft = 10, volume = 11), start(15))
        assertTrue("running after restart", t.state is TimerState.Running)
        assertEquals("first effect", TimerEffect.CancelEndSequence, t.effects[0])
        assertEquals("second effect", TimerEffect.RestoreVolume(11), t.effects[1])
        assertTrue("saves 15", TimerEffect.SaveLastMinutes(15) in t.effects)
    }

    @Test
    fun startWhileFinishingIsRejected() {
        val finishing = TimerState.Finishing(originalVolume = 8)
        val t = TimerReducer.reduce(finishing, start(30))
        assertEquals("state", finishing, t.state)
        assertFalse("rejected", t.accepted)
    }

    // --- +5 min ---

    @Test
    fun addFiveExtendsCountdownWithoutSavingLastMinutes() {
        val t = TimerReducer.reduce(running(minutesLeft = 10), add5())
        val state = t.state as TimerState.Running
        assertEquals("end after +5", now + 15 * minute, state.endAtElapsedMs)
        assertEquals("wall-clock end after +5", wallNow + 15 * minute, state.endAtWallClockMs)
        assertEquals("effects after +5", listOf(TimerEffect.ScheduleFadeAlarm(now + 15 * minute - fade)), t.effects)
    }

    @Test
    fun addFiveIsCappedAtFourHundredEightyMinutesLeft() {
        val t = TimerReducer.reduce(running(minutesLeft = 478), add5())
        val state = t.state as TimerState.Running
        assertEquals("end after +5 with 478 left", now + 480 * minute, state.endAtElapsedMs)

        val full = running(minutesLeft = 480)
        val atCap = TimerReducer.reduce(full, add5())
        assertEquals("no change at 480 left", full, atCap.state)
        assertTrue("no effects at 480 left", atCap.effects.isEmpty())
    }

    @Test
    fun addFiveDuringFadeCancelsFadeAndRestoresVolume() {
        val t = TimerReducer.reduce(fading(secondsLeft = 12, volume = 7), add5())
        val state = t.state as TimerState.Running
        assertEquals("end after +5 during fade", now + 12_000L + 5 * minute, state.endAtElapsedMs)
        assertEquals(
            "effects of +5 during fade",
            listOf(
                TimerEffect.CancelEndSequence,
                TimerEffect.RestoreVolume(7),
                TimerEffect.ScheduleFadeAlarm(state.endAtElapsedMs - fade),
            ),
            t.effects,
        )
    }

    @Test
    fun addFiveWhenIdleOrFinishingIsRejected() {
        assertFalse("idle", TimerReducer.reduce(TimerState.Idle, add5()).accepted)
        assertFalse("finishing", TimerReducer.reduce(TimerState.Finishing(5), add5()).accepted)
    }

    // --- Stop ---

    @Test
    fun stopWhileRunningCancelsAlarmAndService() {
        val t = TimerReducer.reduce(running(minutesLeft = 10), TimerEvent.Stop)
        assertEquals("state", TimerState.Idle, t.state)
        assertEquals("effects", listOf(TimerEffect.CancelAlarm, TimerEffect.StopService), t.effects)
    }

    @Test
    fun stopDuringFadeRestoresVolume() {
        val t = TimerReducer.reduce(fading(secondsLeft = 5, volume = 12), TimerEvent.Stop)
        assertEquals("state", TimerState.Idle, t.state)
        assertEquals(
            "effects",
            listOf(
                TimerEffect.CancelEndSequence,
                TimerEffect.RestoreVolume(12),
                TimerEffect.CancelAlarm,
                TimerEffect.StopService,
            ),
            t.effects,
        )
    }

    @Test
    fun stopWhileFinishingRestoresVolumeWhenItWasFaded() {
        val faded = TimerReducer.reduce(TimerState.Finishing(originalVolume = 6), TimerEvent.Stop)
        assertTrue("restores 6", TimerEffect.RestoreVolume(6) in faded.effects)
        val shortEnd = TimerReducer.reduce(TimerState.Finishing(originalVolume = null), TimerEvent.Stop)
        assertFalse("nothing to restore", shortEnd.effects.any { it is TimerEffect.RestoreVolume })
        assertEquals("idle", TimerState.Idle, shortEnd.state)
    }

    @Test
    fun stopWhenIdleStillCleansUp() {
        val t = TimerReducer.reduce(TimerState.Idle, TimerEvent.Stop)
        assertEquals("state", TimerState.Idle, t.state)
        assertEquals("effects", listOf(TimerEffect.CancelAlarm, TimerEffect.StopService), t.effects)
    }

    // --- End sequence ---

    @Test
    fun fadeStartedMovesRunningToFading() {
        val t = TimerReducer.reduce(running(minutesLeft = 1), TimerEvent.FadeStarted(volume = 9))
        val state = t.state as TimerState.Fading
        assertEquals("original volume", 9, state.originalVolume)
        assertEquals("end unchanged", now + minute, state.endAtElapsedMs)
    }

    @Test
    fun fadeStartedWhenIdleIsRejected() {
        val t = TimerReducer.reduce(TimerState.Idle, TimerEvent.FadeStarted(volume = 9))
        assertFalse("stale alarm rejected", t.accepted)
        assertEquals("state", TimerState.Idle, t.state)
    }

    @Test
    fun endReachedMovesToFinishing() {
        val afterFade = TimerReducer.reduce(fading(secondsLeft = 0, volume = 4), TimerEvent.EndReached)
        assertEquals("finishing after fade", TimerState.Finishing(4), afterFade.state)
        val shortEnd = TimerReducer.reduce(running(minutesLeft = 0), TimerEvent.EndReached)
        assertEquals("finishing without fade", TimerState.Finishing(null), shortEnd.state)
        assertFalse("idle rejected", TimerReducer.reduce(TimerState.Idle, TimerEvent.EndReached).accepted)
    }

    @Test
    fun finishedReturnsToIdle() {
        val t = TimerReducer.reduce(TimerState.Finishing(4), TimerEvent.Finished)
        assertEquals("state", TimerState.Idle, t.state)
        assertEquals("effects", listOf(TimerEffect.CancelAlarm, TimerEffect.StopService), t.effects)
        assertFalse("running rejected", TimerReducer.reduce(running(1), TimerEvent.Finished).accepted)
    }

    @Test
    fun onlyStartSavesLastMinutes() {
        val states = listOf(TimerState.Idle, running(10), fading(10), TimerState.Finishing(3))
        val events = listOf(add5(), TimerEvent.Stop, TimerEvent.FadeStarted(5), TimerEvent.EndReached, TimerEvent.Finished)
        for (state in states) {
            for (event in events) {
                val t = TimerReducer.reduce(state, event)
                assertFalse(
                    "$event in $state must not save last minutes",
                    t.effects.any { it is TimerEffect.SaveLastMinutes },
                )
            }
        }
    }

    // --- Restore after process death ---

    @Test
    fun restoreDiscardsTimerAfterReboot() {
        val result = TimerReducer.restore(running(10), savedBootCount = 5, currentBootCount = 6, nowElapsedMs = now)
        assertEquals("reboot", ClearReason.REBOOTED, (result as RestoreResult.Cleared).reason)
    }

    @Test
    fun restoreDiscardsExpiredTimer() {
        val saved = running(10)
        val later = saved.endAtElapsedMs + 1
        val result = TimerReducer.restore(saved, savedBootCount = 5, currentBootCount = 5, nowElapsedMs = later)
        assertEquals("expired", ClearReason.EXPIRED, (result as RestoreResult.Cleared).reason)
    }

    @Test
    fun restoreKeepsValidCountdownAndReschedulesAlarm() {
        val saved = running(10)
        val result = TimerReducer.restore(saved, savedBootCount = 5, currentBootCount = 5, nowElapsedMs = now)
        val restored = result as RestoreResult.Restored
        assertEquals("state", saved, restored.state)
        assertEquals(
            "effects",
            listOf(TimerEffect.ScheduleFadeAlarm(saved.endAtElapsedMs - fade), TimerEffect.StartService),
            restored.effects,
        )
    }

    @Test
    fun restoreResumesInterruptedFade() {
        val saved = fading(secondsLeft = 20)
        val result = TimerReducer.restore(saved, savedBootCount = 5, currentBootCount = 5, nowElapsedMs = now)
        val restored = result as RestoreResult.Restored
        assertEquals("state", saved, restored.state)
        assertTrue("begins fade", TimerEffect.BeginFade in restored.effects)
    }

    @Test
    fun restoreDiscardsInterruptedEndAndKeepsIdle() {
        val finishing = TimerReducer.restore(TimerState.Finishing(3), 5, 5, now)
        assertTrue("finishing discarded", finishing is RestoreResult.Cleared)
        val idle = TimerReducer.restore(TimerState.Idle, 5, 6, now)
        assertEquals("idle stays idle", RestoreResult.Restored(TimerState.Idle, emptyList()), idle)
    }
}
