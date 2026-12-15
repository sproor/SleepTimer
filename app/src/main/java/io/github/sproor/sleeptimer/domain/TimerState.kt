package io.github.sproor.sleeptimer.domain

/** Where a timer command came from. Used for logging and for rules that depend on the trigger. */
enum class TimerSource { APP, TILE, WIDGET, NOTIFICATION, ALARM, SERVICE, SYSTEM }

/**
 * The single timer state. Times use `SystemClock.elapsedRealtime()`; the wall-clock end time is kept only
 * to render "Turns off at …".
 */
sealed interface TimerState {

    /** Nothing is running. */
    data object Idle : TimerState

    /** Counting down. The fade starts [TimerReducer.FADE_MS] before [endAtElapsedMs]. */
    data class Running(
        val endAtElapsedMs: Long,
        val endAtWallClockMs: Long,
        val totalMinutes: Int,
    ) : TimerState

    /** The volume is fading out. [originalVolume] is the media volume captured when the fade began. */
    data class Fading(
        val endAtElapsedMs: Long,
        val endAtWallClockMs: Long,
        val totalMinutes: Int,
        val originalVolume: Int,
    ) : TimerState

    /**
     * Time is up: media is being paused and the screen locked.
     * [originalVolume] is null when the volume was never touched (the short end without a fade).
     */
    data class Finishing(val originalVolume: Int?) : TimerState
}

/** True while a countdown, fade or end sequence is in progress. */
val TimerState.isActive: Boolean get() = this !is TimerState.Idle

/** End of the countdown in elapsed-realtime milliseconds, or null when there is no countdown. */
val TimerState.endAtElapsedMsOrNull: Long?
    get() = when (this) {
        is TimerState.Running -> endAtElapsedMs
        is TimerState.Fading -> endAtElapsedMs
        else -> null
    }

/** End of the countdown in wall-clock milliseconds, or null when there is no countdown. */
val TimerState.endAtWallClockMsOrNull: Long?
    get() = when (this) {
        is TimerState.Running -> endAtWallClockMs
        is TimerState.Fading -> endAtWallClockMs
        else -> null
    }

/** Remaining time in milliseconds at [nowElapsedMs], never negative. Zero when there is no countdown. */
fun TimerState.remainingMs(nowElapsedMs: Long): Long {
    val endAt = endAtElapsedMsOrNull ?: return 0L
    return (endAt - nowElapsedMs).coerceAtLeast(0L)
}

/** Remaining whole minutes, rounded up, so that "1 min left" shows until the very end. */
fun TimerState.remainingMinutesCeil(nowElapsedMs: Long): Int {
    val remaining = remainingMs(nowElapsedMs)
    return ((remaining + MS_PER_MINUTE - 1) / MS_PER_MINUTE).toInt()
}

const val MS_PER_MINUTE = 60_000L
