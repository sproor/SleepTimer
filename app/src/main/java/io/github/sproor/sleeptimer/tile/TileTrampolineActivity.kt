package io.github.sproor.sleeptimer.tile

import android.app.Activity
import android.os.Bundle
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.TimerSource

/**
 * Invisible and out of Recents. Opened from the tile only when the system refused to start the foreground
 * service from the background: an activity in the foreground may start it.
 */
class TileTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = (application as SleepTimerApp).timerController.ensureService(TimerSource.TILE)
        Logx.i("TileTrampolineActivity.onCreate", "service started from trampoline", "started" to started)
        finish()
    }
}
