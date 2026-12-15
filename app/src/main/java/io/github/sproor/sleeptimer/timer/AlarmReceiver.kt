package io.github.sproor.sleeptimer.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.TimerSource
import kotlinx.coroutines.launch

/**
 * Fires 30 s before the end. Starts the fade through the foreground service; if the system refuses to start
 * the service, runs a short end (pause, lock, volume) right here with `goAsync()`.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FADE_ALARM) return
        val app = context.applicationContext as SleepTimerApp
        Logx.i("AlarmReceiver.onReceive", "fade alarm fired", "serviceRunning" to SleepTimerService.isRunning)
        holdHandoffWakeLock(context)

        if (SleepTimerService.isRunning) {
            app.appScope.launch { app.timerController.beginEnd(TimerSource.ALARM) }
            return
        }
        try {
            ContextCompat.startForegroundService(context, SleepTimerService.beginFadeIntent(context))
        } catch (e: IllegalStateException) {
            // On API 31+ this is ForegroundServiceStartNotAllowedException, a subclass of IllegalStateException.
            Logx.w("AlarmReceiver.onReceive", "service start refused, running short end", throwable = e)
            val pending = goAsync()
            app.appScope.launch {
                try {
                    app.timerController.shortEnd(TimerSource.ALARM)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    /**
     * The alarm's own wake lock ends when [onReceive] returns. Keep the CPU awake until the end sequence takes
     * its own wake lock: the service may need a cold start and a DataStore read first. Times out by itself.
     */
    private fun holdHandoffWakeLock(context: Context) {
        val powerManager = context.getSystemService(PowerManager::class.java)
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, HANDOFF_WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(HANDOFF_WAKE_MS)
        }
        Logx.d("AlarmReceiver.holdHandoffWakeLock", "acquired", "timeoutMs" to HANDOFF_WAKE_MS)
    }

    companion object {
        const val ACTION_FADE_ALARM = "io.github.sproor.sleeptimer.action.FADE_ALARM"

        private const val HANDOFF_WAKE_LOCK_TAG = "SleepTimer:alarmHandoff"
        private const val HANDOFF_WAKE_MS = 10_000L
    }
}
