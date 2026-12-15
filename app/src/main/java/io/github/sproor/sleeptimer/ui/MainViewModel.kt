package io.github.sproor.sleeptimer.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.DialMath
import io.github.sproor.sleeptimer.domain.TimerSource
import io.github.sproor.sleeptimer.domain.TimerState
import io.github.sproor.sleeptimer.domain.endAtWallClockMsOrNull
import io.github.sproor.sleeptimer.domain.remainingMinutesCeil
import io.github.sproor.sleeptimer.domain.remainingMs
import io.github.sproor.sleeptimer.setup.SetupItem
import io.github.sproor.sleeptimer.setup.SetupItemId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Screen { MAIN, SETUP }

enum class Phase { IDLE, RUNNING, FADING, FINISHING }

data class MainUiState(
    /** False until the last used time has been read, so the dial does not jump from the default. */
    val loaded: Boolean = false,
    val phase: Phase = Phase.IDLE,
    val selectedMinutes: Int = 0,
    val remainingMinutes: Int = 0,
    val remainingMs: Long = 0L,
    val endAtWallClockMs: Long? = null,
) {
    /** Minutes shown on the dial: the chosen time in idle, the remaining time otherwise. */
    val dialMinutes: Int get() = if (phase == Phase.IDLE) selectedMinutes else remainingMinutes
}

/**
 * State for the two screens. The chosen dial time lives in [SavedStateHandle], so it survives rotation,
 * folding and process death; the timer itself is owned by `TimerController`.
 */
class MainViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {

    private val app = application as SleepTimerApp
    private val controller = app.timerController
    private val status = app.systemStatus

    val screen: StateFlow<Screen> = savedState.getStateFlow(KEY_SCREEN, Screen.MAIN)

    private val _setupItems = MutableStateFlow<List<SetupItem>>(emptyList())
    val setupItems: StateFlow<List<SetupItem>> = _setupItems.asStateFlow()

    private val selected = savedState.getStateFlow(KEY_SELECTED, NOT_SET)

    /** Ticks once a second while the screen is visible, so the remaining time stays fresh. */
    private val clock = flow {
        while (true) {
            emit(SystemClock.elapsedRealtime())
            delay(TICK_MS)
        }
    }

    val uiState: StateFlow<MainUiState> = combine(
        controller.state,
        selected,
        controller.lastMinutes,
        clock,
    ) { timer, chosen, last, now ->
        MainUiState(
            loaded = true,
            phase = timer.phase(),
            selectedMinutes = if (chosen == NOT_SET) last else chosen,
            remainingMinutes = timer.remainingMinutesCeil(now),
            remainingMs = timer.remainingMs(now),
            endAtWallClockMs = timer.endAtWallClockMsOrNull,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MainUiState())

    init {
        // A timer started anywhere (here, the widget, the tile) becomes the last used time. Drop the unsaved dial
        // choice, so after the countdown the dial shows that time and not an older spin.
        viewModelScope.launch {
            controller.state.collect { timer ->
                if (timer !is TimerState.Idle && selected.value != NOT_SET) savedState[KEY_SELECTED] = NOT_SET
            }
        }
    }

    fun onMinutesChange(minutes: Int) {
        savedState[KEY_SELECTED] = minutes.coerceIn(0, DialMath.MAX_MINUTES)
    }

    /** The button in the middle of the dial: Start in idle, Stop otherwise. */
    fun onCenterClick() {
        val current = uiState.value
        // Runs in the app scope: the transition must finish even if the activity goes away.
        app.appScope.launch {
            // Act on the button the user saw, not on a state that changed since (for example a restore).
            if (current.phase == Phase.IDLE) {
                Logx.i("MainViewModel.onCenterClick", "start tapped", "minutes" to current.selectedMinutes, "source" to TimerSource.APP)
                val result = controller.start(current.selectedMinutes, TimerSource.APP)
                if (result.serviceStartFailed) {
                    Logx.w("MainViewModel.onCenterClick", "service did not start from the app")
                }
            } else {
                Logx.i("MainViewModel.onCenterClick", "stop tapped", "source" to TimerSource.APP)
                controller.stop(TimerSource.APP)
            }
        }
    }

    /** Re-checks the Setup statuses; called when the activity resumes and after a permission result. */
    fun refreshSetup() {
        val before = _setupItems.value.notificationsDone()
        val items = status.items()
        _setupItems.value = items
        // A countdown notification posted before the permission was granted stays hidden; post it again.
        if (before == false && items.notificationsDone() == true) {
            Logx.i("MainViewModel.refreshSetup", "notifications allowed, reposting countdown")
            controller.ensureService(TimerSource.APP)
        }
    }

    private fun List<SetupItem>.notificationsDone(): Boolean? =
        firstOrNull { it.id == SetupItemId.NOTIFICATIONS }?.done

    fun openSetup() {
        Logx.i("MainViewModel.openSetup", "setup opened")
        savedState[KEY_SCREEN] = Screen.SETUP
        refreshSetup()
    }

    fun closeSetup() {
        savedState[KEY_SCREEN] = Screen.MAIN
    }

    private fun TimerState.phase(): Phase = when (this) {
        TimerState.Idle -> Phase.IDLE
        is TimerState.Running -> Phase.RUNNING
        is TimerState.Fading -> Phase.FADING
        is TimerState.Finishing -> Phase.FINISHING
    }

    private companion object {
        const val KEY_SCREEN = "screen"
        const val KEY_SELECTED = "selected_minutes"
        const val NOT_SET = -1
        const val TICK_MS = 1_000L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
