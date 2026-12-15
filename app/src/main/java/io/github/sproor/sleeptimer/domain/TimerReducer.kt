package io.github.sproor.sleeptimer.domain

/** Commands and lifecycle signals that change the timer state. Times are passed in by the caller. */
sealed interface TimerEvent {
    /** Start or restart the countdown. `minutes <= 0` is rejected. */
    data class Start(val minutes: Int, val nowElapsedMs: Long, val nowWallClockMs: Long) : TimerEvent

    /** "+5 min" from the notification. Capped so that no more than 480 minutes remain. */
    data class AddMinutes(val minutes: Int, val nowElapsedMs: Long) : TimerEvent

    /** Stop in any phase: back to idle, alarm cancelled, volume restored. */
    data object Stop : TimerEvent

    /** The end sequence captured the media [volume] and starts fading it out. */
    data class FadeStarted(val volume: Int) : TimerEvent

    /** The countdown reached its end: pause media and lock the screen. */
    data object EndReached : TimerEvent

    /** The end sequence completed. */
    data object Finished : TimerEvent
}

/** Side effects that the imperative shell (`TimerController`) executes after a transition, in order. */
sealed interface TimerEffect {
    data class SaveLastMinutes(val minutes: Int) : TimerEffect

    /** Schedule (or replace) the alarm that starts the fade. */
    data class ScheduleFadeAlarm(val atElapsedMs: Long) : TimerEffect
    data object CancelAlarm : TimerEffect

    /** Make sure the foreground service runs and shows the countdown. */
    data object StartService : TimerEffect
    data object StopService : TimerEffect

    /** Start the end sequence right away (used to resume an interrupted fade). */
    data object BeginFade : TimerEffect

    /** Stop a fade or end sequence that is in progress. */
    data object CancelEndSequence : TimerEffect

    /** Put the media volume back to [volume]. */
    data class RestoreVolume(val volume: Int) : TimerEffect
}

/** Result of [TimerReducer.reduce]. [accepted] is false when the event does not apply to the current state. */
data class Transition(
    val state: TimerState,
    val effects: List<TimerEffect> = emptyList(),
    val accepted: Boolean = true,
)

/** Why a saved timer was discarded when the app started. */
enum class ClearReason { REBOOTED, EXPIRED, INVALID }

sealed interface RestoreResult {
    data class Restored(val state: TimerState, val effects: List<TimerEffect>) : RestoreResult
    data class Cleared(val reason: ClearReason, val discarded: TimerState) : RestoreResult
}

/**
 * The timer state machine: `(state, event) → (new state, effects)`.
 * Pure Kotlin: no Android, no logging, no clock.
 */
object TimerReducer {
    const val MAX_MINUTES = DialMath.MAX_MINUTES
    const val FADE_MS = 30_000L
    const val ADD_MINUTES = 5

    private const val MAX_DURATION_MS = MAX_MINUTES * MS_PER_MINUTE

    fun reduce(state: TimerState, event: TimerEvent): Transition = when (event) {
        is TimerEvent.Start -> start(state, event)
        is TimerEvent.AddMinutes -> addMinutes(state, event)
        TimerEvent.Stop -> stop(state)
        is TimerEvent.FadeStarted -> fadeStarted(state, event.volume)
        TimerEvent.EndReached -> endReached(state)
        TimerEvent.Finished -> finished(state)
    }

    /**
     * Decides whether a timer saved before the process died is still valid.
     * A reboot or an end time in the past discards it: a pause hours late is worse than none.
     */
    fun restore(
        saved: TimerState,
        savedBootCount: Int?,
        currentBootCount: Int?,
        nowElapsedMs: Long,
    ): RestoreResult {
        if (saved is TimerState.Idle) return RestoreResult.Restored(TimerState.Idle, emptyList())
        if (savedBootCount != null && currentBootCount != null && savedBootCount != currentBootCount) {
            return RestoreResult.Cleared(ClearReason.REBOOTED, saved)
        }
        return when (saved) {
            is TimerState.Running -> restoreRunning(saved, nowElapsedMs)
            is TimerState.Fading -> restoreFading(saved, nowElapsedMs)
            is TimerState.Finishing -> RestoreResult.Cleared(ClearReason.EXPIRED, saved)
            TimerState.Idle -> RestoreResult.Restored(TimerState.Idle, emptyList())
        }
    }

    private fun restoreRunning(saved: TimerState.Running, nowElapsedMs: Long): RestoreResult {
        val remaining = saved.endAtElapsedMs - nowElapsedMs
        if (remaining <= 0L) return RestoreResult.Cleared(ClearReason.EXPIRED, saved)
        if (remaining > MAX_DURATION_MS + MS_PER_MINUTE) return RestoreResult.Cleared(ClearReason.INVALID, saved)
        val effects = listOf(
            TimerEffect.ScheduleFadeAlarm(saved.endAtElapsedMs - FADE_MS),
            TimerEffect.StartService,
        )
        return RestoreResult.Restored(saved, effects)
    }

    private fun restoreFading(saved: TimerState.Fading, nowElapsedMs: Long): RestoreResult {
        val remaining = saved.endAtElapsedMs - nowElapsedMs
        if (remaining <= 0L) return RestoreResult.Cleared(ClearReason.EXPIRED, saved)
        if (remaining > FADE_MS + MS_PER_MINUTE) return RestoreResult.Cleared(ClearReason.INVALID, saved)
        return RestoreResult.Restored(saved, listOf(TimerEffect.StartService, TimerEffect.BeginFade))
    }

    private fun start(state: TimerState, event: TimerEvent.Start): Transition {
        if (event.minutes <= 0) return rejected(state)
        if (state is TimerState.Finishing) return rejected(state)

        val minutes = event.minutes.coerceAtMost(MAX_MINUTES)
        val durationMs = minutes * MS_PER_MINUTE
        val running = TimerState.Running(
            endAtElapsedMs = event.nowElapsedMs + durationMs,
            endAtWallClockMs = event.nowWallClockMs + durationMs,
            totalMinutes = minutes,
        )
        val effects = buildList {
            if (state is TimerState.Fading) {
                add(TimerEffect.CancelEndSequence)
                add(TimerEffect.RestoreVolume(state.originalVolume))
            }
            add(TimerEffect.SaveLastMinutes(minutes))
            add(TimerEffect.ScheduleFadeAlarm(running.endAtElapsedMs - FADE_MS))
            add(TimerEffect.StartService)
        }
        return Transition(running, effects)
    }

    private fun addMinutes(state: TimerState, event: TimerEvent.AddMinutes): Transition {
        if (event.minutes <= 0) return rejected(state)
        return when (state) {
            is TimerState.Running -> extendRunning(state, event)
            is TimerState.Fading -> extendFading(state, event)
            TimerState.Idle, is TimerState.Finishing -> rejected(state)
        }
    }

    private fun extendRunning(state: TimerState.Running, event: TimerEvent.AddMinutes): Transition {
        val addedMs = cappedAddMs(state.endAtElapsedMs, event)
        if (addedMs <= 0L) return Transition(state)
        val extended = TimerState.Running(
            endAtElapsedMs = state.endAtElapsedMs + addedMs,
            endAtWallClockMs = state.endAtWallClockMs + addedMs,
            totalMinutes = state.totalMinutes + (addedMs / MS_PER_MINUTE).toInt(),
        )
        return Transition(extended, listOf(TimerEffect.ScheduleFadeAlarm(extended.endAtElapsedMs - FADE_MS)))
    }

    /** "+5" during the fade cancels it and gives the volume back right away. */
    private fun extendFading(state: TimerState.Fading, event: TimerEvent.AddMinutes): Transition {
        val addedMs = cappedAddMs(state.endAtElapsedMs, event)
        val running = TimerState.Running(
            endAtElapsedMs = state.endAtElapsedMs + addedMs,
            endAtWallClockMs = state.endAtWallClockMs + addedMs,
            totalMinutes = state.totalMinutes + (addedMs / MS_PER_MINUTE).toInt(),
        )
        val effects = listOf(
            TimerEffect.CancelEndSequence,
            TimerEffect.RestoreVolume(state.originalVolume),
            TimerEffect.ScheduleFadeAlarm(running.endAtElapsedMs - FADE_MS),
        )
        return Transition(running, effects)
    }

    /** Milliseconds to add so that the remaining time stays within [MAX_MINUTES]. */
    private fun cappedAddMs(endAtElapsedMs: Long, event: TimerEvent.AddMinutes): Long {
        val requested = event.minutes * MS_PER_MINUTE
        val maxEndAt = event.nowElapsedMs + MAX_DURATION_MS
        val room = (maxEndAt - endAtElapsedMs).coerceAtLeast(0L)
        return requested.coerceAtMost(room)
    }

    private fun stop(state: TimerState): Transition {
        val effects = buildList {
            when (state) {
                is TimerState.Fading -> {
                    add(TimerEffect.CancelEndSequence)
                    add(TimerEffect.RestoreVolume(state.originalVolume))
                }
                is TimerState.Finishing -> {
                    add(TimerEffect.CancelEndSequence)
                    state.originalVolume?.let { add(TimerEffect.RestoreVolume(it)) }
                }
                TimerState.Idle, is TimerState.Running -> Unit
            }
            add(TimerEffect.CancelAlarm)
            add(TimerEffect.StopService)
        }
        return Transition(TimerState.Idle, effects)
    }

    private fun fadeStarted(state: TimerState, volume: Int): Transition {
        if (state !is TimerState.Running) return rejected(state)
        val fading = TimerState.Fading(
            endAtElapsedMs = state.endAtElapsedMs,
            endAtWallClockMs = state.endAtWallClockMs,
            totalMinutes = state.totalMinutes,
            originalVolume = volume.coerceAtLeast(0),
        )
        return Transition(fading)
    }

    private fun endReached(state: TimerState): Transition = when (state) {
        is TimerState.Fading -> Transition(TimerState.Finishing(state.originalVolume), listOf(TimerEffect.CancelAlarm))
        // Short end without a fade (for example from the alarm receiver): the volume was never touched.
        is TimerState.Running -> Transition(TimerState.Finishing(null), listOf(TimerEffect.CancelAlarm))
        TimerState.Idle, is TimerState.Finishing -> rejected(state)
    }

    private fun finished(state: TimerState): Transition {
        if (state !is TimerState.Finishing) return rejected(state)
        return Transition(TimerState.Idle, listOf(TimerEffect.CancelAlarm, TimerEffect.StopService))
    }

    private fun rejected(state: TimerState) = Transition(state, emptyList(), accepted = false)
}
