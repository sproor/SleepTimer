package io.github.sproor.sleeptimer.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx

/** Handles "Restore volume" from the warning shown when the player did not pause. Not exported. */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RESTORE_VOLUME) return
        val volume = intent.getIntExtra(EXTRA_VOLUME, -1)
        Logx.i("NotificationActionReceiver.onReceive", "restore volume tapped", "volume" to volume)
        val app = context.applicationContext as SleepTimerApp
        if (volume >= 0) app.endSequence.restoreVolume(volume)
        app.notifications.cancelVolumeWarning()
    }

    companion object {
        const val ACTION_RESTORE_VOLUME = "io.github.sproor.sleeptimer.action.RESTORE_VOLUME"
        private const val EXTRA_VOLUME = "volume"

        fun restoreVolumeIntent(context: Context, volume: Int): Intent =
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(ACTION_RESTORE_VOLUME)
                .putExtra(EXTRA_VOLUME, volume)
    }
}
