package io.github.sproor.sleeptimer.timer

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.data.SettingsRepository
import io.github.sproor.sleeptimer.domain.FadePlan
import io.github.sproor.sleeptimer.domain.RestoreResult
import io.github.sproor.sleeptimer.domain.TimerEffect
import io.github.sproor.sleeptimer.domain.TimerEvent
import io.github.sproor.sleeptimer.domain.TimerReducer
import io.github.sproor.sleeptimer.domain.TimerSource
import io.github.sproor.sleeptimer.domain.TimerState
import io.github.sproor.sleeptimer.endgame.EndResult
import io.github.sproor.sleeptimer.endgame.EndSequence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Outcome of [TimerController.dispatch]. */
data class DispatchResult(
    val state: TimerState,
    val accepted: Boolean,
    /** True when the foreground service could not be started (for example from the tile on API 31+). */
    val serviceStartFailed: Boolean,
)

/**
 * The only class that changes the timer state.
 *
 * Commands come in through [dispatch]; [TimerReducer] decides, this class executes the effects (alarms, the
 * service, persistence, volume) and runs the end sequence. The state goes out through [state].
 * All work runs on the main thread of [scope]; a mutex keeps transitions in order across suspension points.
 */
class TimerController(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val alarms: AlarmScheduler,
    private val endSequence: EndSequence,
    private val notifications: TimerNotifications,
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
    private val wallNow: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val ready = CompletableDeferred<Unit>()
    private val _state = MutableStateFlow<TimerState>(TimerState.Idle)
    private var endJob: Job? = null

    /**
     * True once [endJob] has passed the wait for the fade start (or runs the short end). Until then a later
     * trigger replaces the job: the waiting job sleeps without a wake lock, the new trigger holds one.
     */
    private var endEngaged = false

    val state: StateFlow<TimerState> = _state.asStateFlow()

    /** Last minutes chosen with Start: the tile and the dial show it in idle. */
    val lastMinutes: Flow<Int> = settings.lastMinutes

    init {
        scope.launch { restore() }
    }

    suspend fun start(minutes: Int, source: TimerSource): DispatchResult {
        Logx.i("TimerController.start", "start requested", "minutes" to minutes, "source" to source)
        return dispatch(TimerEvent.Start(minutes, elapsedNow(), wallNow()), source)
    }

    /**
     * Tile tap: starts with the last used time in idle, stops otherwise. Decides only after the saved timer has
     * been restored, so a tap that cold-starts the process stops a running timer instead of restarting it.
     */
    suspend fun toggle(source: TimerSource): DispatchResult {
        val lastMinutes = settings.lastMinutesNow()
        return dispatchFor(source) { current ->
            if (current is TimerState.Idle) {
                Logx.i("TimerController.toggle", "start requested", "minutes" to lastMinutes, "source" to source)
                TimerEvent.Start(lastMinutes, elapsedNow(), wallNow())
            } else {
                Logx.i("TimerController.toggle", "stop requested", "source" to source)
                TimerEvent.Stop
            }
        }
    }

    suspend fun addFive(source: TimerSource): DispatchResult {
        Logx.i("TimerController.addFive", "+5 requested", "source" to source)
        return dispatch(TimerEvent.AddMinutes(TimerReducer.ADD_MINUTES, elapsedNow()), source)
    }

    suspend fun stop(source: TimerSource): DispatchResult {
        Logx.i("TimerController.stop", "stop requested", "source" to source)
        return dispatch(TimerEvent.Stop, source)
    }

    /** Tries again to bring up the foreground service, for example from an activity in the foreground. */
    fun ensureService(source: TimerSource): Boolean {
        if (_state.value is TimerState.Idle) return true
        return SleepTimerService.start(appContext, source)
    }

    suspend fun dispatch(event: TimerEvent, source: TimerSource): DispatchResult = dispatchFor(source) { event }

    /** Picks the event from the current state under the mutex, so no other transition slips in between. */
    private suspend fun dispatchFor(source: TimerSource, eventFor: (TimerState) -> TimerEvent): DispatchResult {
        ready.await()
        return mutex.withLock {
            val before = _state.value
            val event = eventFor(before)
            val transition = TimerReducer.reduce(before, event)
            Logx.d(
                "TimerController.dispatch",
                "transition",
                "event" to event,
                "source" to source,
                "from" to before,
                "to" to transition.state,
                "accepted" to transition.accepted,
            )
            if (!transition.accepted) return@withLock DispatchResult(before, accepted = false, serviceStartFailed = false)

            _state.value = transition.state
            settings.saveRuntime(transition.state)
            var serviceStartFailed = false
            for (effect in transition.effects) {
                if (!run(effect, source)) serviceStartFailed = true
            }
            DispatchResult(transition.state, accepted = true, serviceStartFailed = serviceStartFailed)
        }
    }

    /** Starts the end sequence (fade → pause → lock → volume) unless it already runs. */
    suspend fun beginEnd(source: TimerSource) {
        ready.await()
        launchEnd(source)
    }

    /**
     * Short end for `AlarmReceiver.goAsync()` when the service cannot start: pause, lock and volume, no fade.
     * Fits into about 9 seconds.
     */
    suspend fun shortEnd(source: TimerSource) {
        ready.await()
        val current = endJob
        if (current?.isActive == true) {
            if (endEngaged) {
                Logx.d("TimerController.shortEnd", "end sequence already running")
                return
            }
            current.cancel()
            Logx.d("TimerController.shortEnd", "replacing a waiting end job")
        }
        Logx.w("TimerController.shortEnd", "short end without fade", "source" to source)
        // Runs as the end job, so Stop cancels it like the normal end.
        endEngaged = true
        val job = scope.launch { runShortEnd(source) }
        endJob = job
        job.join()
    }

    private suspend fun runShortEnd(source: TimerSource) {
        withWakeLock(SHORT_END_WAKE_MS) {
            val reached = dispatch(TimerEvent.EndReached, source)
            if (!reached.accepted) return@withWakeLock
            val originalVolume = (reached.state as? TimerState.Finishing)?.originalVolume
            report(endSequence.finish(originalVolume))
            dispatch(TimerEvent.Finished, source)
        }
    }

    /** Runs one effect. Returns false only when the foreground service could not be started. */
    private fun run(effect: TimerEffect, source: TimerSource): Boolean {
        Logx.d("TimerController.run", "effect", "effect" to effect)
        when (effect) {
            is TimerEffect.SaveLastMinutes -> scope.launch { settings.saveLastMinutes(effect.minutes) }
            is TimerEffect.ScheduleFadeAlarm -> alarms.scheduleFade(effect.atElapsedMs)
            TimerEffect.CancelAlarm -> alarms.cancel()
            TimerEffect.StartService -> return SleepTimerService.start(appContext, source)
            TimerEffect.StopService -> SleepTimerService.stop(appContext)
            TimerEffect.BeginFade -> launchEnd(source)
            TimerEffect.CancelEndSequence -> cancelEnd()
            is TimerEffect.RestoreVolume -> endSequence.restoreVolume(effect.volume)
        }
        return true
    }

    private suspend fun restore() {
        try {
            val saved = settings.loadRuntime() ?: return
            val result = TimerReducer.restore(saved.state, saved.bootCount, settings.currentBootCount(), elapsedNow())
            when (result) {
                is RestoreResult.Cleared -> {
                    settings.discardStaleRuntime(result.reason, result.discarded)
                    reportInterruptedEnd(result.discarded)
                }
                is RestoreResult.Restored -> mutex.withLock {
                    _state.value = result.state
                    Logx.i("TimerController.restore", "timer restored after process start", "state" to result.state)
                    ready.complete(Unit)
                    result.effects.forEach { run(it, TimerSource.SYSTEM) }
                }
            }
        } finally {
            ready.complete(Unit)
        }
    }

    /**
     * A fade or end that the process did not survive can leave the volume lowered. The player may still be
     * playing, so the volume is not raised here: the "Restore volume" warning offers it instead.
     */
    private fun reportInterruptedEnd(discarded: TimerState) {
        val originalVolume = when (discarded) {
            is TimerState.Fading -> discarded.originalVolume
            is TimerState.Finishing -> discarded.originalVolume
            TimerState.Idle, is TimerState.Running -> null
        } ?: return
        val currentVolume = endSequence.currentVolume()
        if (currentVolume >= originalVolume) {
            Logx.d("TimerController.reportInterruptedEnd", "volume already back", "volume" to currentVolume)
            return
        }
        Logx.w(
            "TimerController.reportInterruptedEnd",
            "end sequence interrupted by process death, volume left lowered",
            "volume" to currentVolume,
            "originalVolume" to originalVolume,
        )
        notifications.showVolumeNotRestored(originalVolume)
    }

    private fun launchEnd(source: TimerSource) {
        val current = endJob
        if (current?.isActive == true) {
            if (endEngaged) {
                Logx.d("TimerController.launchEnd", "end sequence already running", "source" to source)
                return
            }
            // An early trigger still waits for the fade time without a wake lock; this trigger holds one.
            current.cancel()
            Logx.d("TimerController.launchEnd", "replacing a waiting end job", "source" to source)
        }
        Logx.i("TimerController.launchEnd", "end sequence started", "source" to source, "state" to _state.value)
        endEngaged = false
        endJob = scope.launch { runEnd(source) }
    }

    private fun cancelEnd() {
        val job = endJob ?: return
        if (job.isActive) {
            job.cancel()
            Logx.i("TimerController.cancelEnd", "end sequence cancelled")
        }
        endJob = null
    }

    /** Steps 1–8 of the end sequence. Stop and +5 cancel this job through [TimerEffect.CancelEndSequence]. */
    private suspend fun runEnd(source: TimerSource) {
        if (!waitForFadeStart()) return
        endEngaged = true
        val startedAt = elapsedNow()
        withWakeLock(END_WAKE_MS) {
            // 1–2: capture the volume and enter Fading (or resume a fade interrupted by process death).
            val originalVolume = enterFading(source) ?: return@withWakeLock
            val fading = _state.value as? TimerState.Fading ?: return@withWakeLock
            Logx.i(
                "TimerController.runEnd",
                "step fading",
                "originalVolume" to originalVolume,
                "tookMs" to elapsedNow() - startedAt,
            )

            // 3: fade from the current volume within the time that is left.
            val fadeMs = FadePlan.durationFor(fading.endAtElapsedMs - elapsedNow())
            endSequence.fade(endSequence.currentVolume(), fadeMs)

            // 4: wait for the end, then Finishing.
            val waitStartedAt = elapsedNow()
            val untilEnd = fading.endAtElapsedMs - waitStartedAt
            if (untilEnd > 0) delay(untilEnd)
            if (!dispatch(TimerEvent.EndReached, source).accepted) return@withWakeLock
            Logx.i("TimerController.runEnd", "step end reached", "tookMs" to elapsedNow() - waitStartedAt)

            // 5–7: pause, lock, restore the volume or report it.
            report(endSequence.finish(originalVolume))

            // 8: idle; the persisted timer is cleared and the service stops.
            dispatch(TimerEvent.Finished, source)
            Logx.i("TimerController.runEnd", "step finished", "totalMs" to elapsedNow() - startedAt)
        }
    }

    /**
     * An early trigger (a backup timer or an alarm that fired early) waits until `endAt − 30 s`. Re-reads the
     * state on each round because +5 can move the end. Returns false when there is nothing to end.
     */
    private suspend fun waitForFadeStart(): Boolean {
        while (true) {
            when (val current = _state.value) {
                is TimerState.Fading -> return true
                is TimerState.Running -> {
                    val waitMs = current.endAtElapsedMs - TimerReducer.FADE_MS - elapsedNow()
                    if (waitMs <= 0) return true
                    Logx.d("TimerController.waitForFadeStart", "early trigger, waiting", "waitMs" to waitMs)
                    delay(waitMs.coerceAtMost(MAX_WAIT_STEP_MS))
                }
                else -> {
                    Logx.w("TimerController.waitForFadeStart", "nothing to end", "state" to current)
                    return false
                }
            }
        }
    }

    private suspend fun enterFading(source: TimerSource): Int? = when (val current = _state.value) {
        is TimerState.Fading -> current.originalVolume
        is TimerState.Running -> {
            val volume = endSequence.currentVolume()
            if (dispatch(TimerEvent.FadeStarted(volume), source).accepted) volume else null
        }
        else -> null
    }

    private fun report(result: EndResult) {
        if (!result.screenLocked) notifications.showScreenNotTurnedOff()
        result.mutedVolumeToRestore?.let { notifications.showVolumeNotRestored(it) }
    }

    private suspend fun withWakeLock(timeoutMs: Long, block: suspend () -> Unit) {
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        wakeLock.setReferenceCounted(false)
        val acquiredAt = elapsedNow()
        wakeLock.acquire(timeoutMs)
        Logx.i("TimerController.withWakeLock", "step wake lock acquired", "timeoutMs" to timeoutMs)
        try {
            block()
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
            Logx.i("TimerController.withWakeLock", "wake lock released", "heldMs" to elapsedNow() - acquiredAt)
        }
    }

    private companion object {
        const val WAKE_LOCK_TAG = "SleepTimer:end"
        const val END_WAKE_MS = TimerReducer.FADE_MS + 30_000L
        const val SHORT_END_WAKE_MS = 15_000L
        const val MAX_WAIT_STEP_MS = 60_000L
    }
}
