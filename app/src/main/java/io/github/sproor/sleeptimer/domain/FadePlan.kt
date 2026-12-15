package io.github.sproor.sleeptimer.domain

/** One volume change of the fade: at [atOffsetMs] after the fade started, set the volume to [volume]. */
data class FadeStep(val atOffsetMs: Long, val volume: Int)

/** Even volume steps from the start volume down to 0. */
object FadePlan {

    /**
     * Builds the fade from [startVolume] to 0 within [durationMs] (normally 30 s, less when the countdown has
     * less time left). One step per volume unit; the last step reaches 0 at the end of the duration.
     * A volume of 0 gives an empty plan.
     */
    fun build(startVolume: Int, durationMs: Long): List<FadeStep> {
        if (startVolume <= 0) return emptyList()
        val duration = durationMs.coerceAtLeast(0L)
        val stepMs = duration / startVolume
        return (1..startVolume).map { index ->
            FadeStep(atOffsetMs = stepMs * index, volume = startVolume - index)
        }
    }

    /** Fade duration for a countdown with [remainingMs] left: the full fade, or whatever time is left. */
    fun durationFor(remainingMs: Long): Long = remainingMs.coerceIn(0L, TimerReducer.FADE_MS)
}
