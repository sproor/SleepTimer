package io.github.sproor.sleeptimer.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.core.TimeFormat
import io.github.sproor.sleeptimer.domain.TimerSource
import io.github.sproor.sleeptimer.domain.TimerState
import io.github.sproor.sleeptimer.domain.remainingMinutesCeil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * Quick Settings tile. In idle it starts the timer with the last used time; while the timer runs it shows the
 * time left and a tap stops it.
 *
 * It is an active tile: the system binds it only when the app asks ([requestUpdate]), not every time the shade
 * opens, so opening Quick Settings does not start the app process. The app asks on every state change and every
 * minute while the timer runs (see `SleepTimerApp`), and the tile refreshes every 30 s while it is listening.
 */
class SleepTimerTileService : TileService() {

    private val app get() = applicationContext as SleepTimerApp
    private var listening: Job? = null

    override fun onTileAdded() {
        super.onTileAdded()
        Logx.i("SleepTimerTileService.onTileAdded", "tile added")
        requestUpdate(this)
    }

    override fun onStartListening() {
        super.onStartListening()
        Logx.d("SleepTimerTileService.onStartListening", "listening")
        listening?.cancel()
        val ticks = flow {
            while (true) {
                emit(Unit)
                delay(REFRESH_WHILE_LISTENING_MS)
            }
        }
        listening = app.appScope.launch {
            combine(app.timerController.state, app.timerController.lastMinutes, ticks) { state, last, _ -> state to last }
                .collect { (state, last) -> render(state, last) }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        Logx.d("SleepTimerTileService.onStopListening", "stopped listening")
        super.onStopListening()
    }

    override fun onDestroy() {
        // The job lives in the app scope; without this it would keep ticking if SystemUI unbinds abruptly.
        listening?.cancel()
        listening = null
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        Logx.i("SleepTimerTileService.onClick", "tile tapped")
        app.appScope.launch {
            // The controller decides start or stop after the saved timer is restored (the tap may cold-start us).
            val result = app.timerController.toggle(TimerSource.TILE)
            if (result.serviceStartFailed) openTrampoline()
        }
    }

    /**
     * The system may refuse a foreground service started from the background. The timer itself is already
     * running (its alarm is set), so an invisible activity brings the service up from the foreground.
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openTrampoline() {
        Logx.w("SleepTimerTileService.openTrampoline", "foreground service refused, using trampoline")
        val intent = Intent(this, TileTrampolineActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: RuntimeException) {
            Logx.e("SleepTimerTileService.openTrampoline", "trampoline failed", throwable = e)
        }
    }

    private fun render(state: TimerState, lastMinutes: Int) {
        val tile = qsTile ?: return
        val status = when (state) {
            TimerState.Idle -> TimeFormat.duration(this, lastMinutes)
            is TimerState.Running -> getString(R.string.duration_min_left, state.remainingMinutesCeil(SystemClock.elapsedRealtime()))
            is TimerState.Fading -> getString(R.string.main_fading_out)
            is TimerState.Finishing -> getString(R.string.main_finishing)
        }
        tile.state = if (state is TimerState.Idle) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = getString(R.string.tile_label)
            tile.subtitle = status
        } else {
            // API 28 has no subtitle, so the status takes the label's place.
            tile.label = status
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = status
        }
        tile.updateTile()
        Logx.d("SleepTimerTileService.render", "tile updated", "state" to state::class.simpleName, "status" to status)
    }

    companion object {
        private const val REFRESH_WHILE_LISTENING_MS = 30_000L

        /** Asks the system to bind the tile so it redraws. Does nothing when the tile is not added. */
        fun requestUpdate(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, SleepTimerTileService::class.java))
            } catch (e: RuntimeException) {
                Logx.w("SleepTimerTileService.requestUpdate", "update request failed", throwable = e)
            }
        }
    }
}
