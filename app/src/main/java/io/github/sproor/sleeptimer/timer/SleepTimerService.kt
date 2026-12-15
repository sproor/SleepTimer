package io.github.sproor.sleeptimer.timer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.TimerReducer
import io.github.sproor.sleeptimer.domain.TimerSource
import io.github.sproor.sleeptimer.domain.TimerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while the timer runs and shows the countdown notification.
 *
 * It holds no timer logic: every action goes to `TimerController`. Two extra jobs follow the controller state:
 * one re-renders the notification and stops the service when the timer becomes idle, the other is the backup
 * timer that starts the fade if the alarm did not. The backup timer holds no wake lock, so it only helps while
 * the device is awake (an inexact alarm that arrives late while the screen is on); in Doze the alarm leads.
 */
class SleepTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as SleepTimerApp
    private var pendingCommands = 0
    private var commandsSeen = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        Logx.i("SleepTimerService.onCreate", "service created")
        scope.launch { followState() }
        scope.launch { runBackupTimer() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_SYNC
        val fgsType = enterForeground()
        Logx.d("SleepTimerService.onStartCommand", "command", "action" to action, "startId" to startId, "fgsType" to fgsType)

        commandsSeen = true
        pendingCommands++
        // Commands run in the app scope so that stopping the service never cancels a half-done transition.
        app.appScope.launch {
            try {
                handle(action, intent)
            } finally {
                pendingCommands--
                stopIfIdle("command handled")
            }
        }
        if (fgsType == FGS_FAILED) {
            // Not in the foreground: the action still runs while the process lives, but the service must go.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        Logx.i("SleepTimerService.onDestroy", "service destroyed")
        super.onDestroy()
    }

    private suspend fun handle(action: String, intent: Intent?) {
        val controller = app.timerController
        when (action) {
            ACTION_START -> {
                val minutes = intent?.getIntExtra(EXTRA_MINUTES, 0) ?: 0
                val source = intent?.getStringExtra(EXTRA_SOURCE)?.let(::sourceOf) ?: TimerSource.SERVICE
                Logx.i("SleepTimerService.handle", "start command", "minutes" to minutes, "source" to source)
                controller.start(minutes, source)
            }
            ACTION_ADD5 -> controller.addFive(TimerSource.NOTIFICATION)
            ACTION_STOP -> controller.stop(TimerSource.NOTIFICATION)
            ACTION_BEGIN_FADE -> controller.beginEnd(TimerSource.ALARM)
            ACTION_SYNC -> Unit
            else -> Logx.w("SleepTimerService.handle", "unknown action", "action" to action)
        }
    }

    /**
     * Must run in every `onStartCommand`, before the action. API 34+ passes the `specialUse` type; older versions
     * call `startForeground` without a type because `specialUse` is not defined there.
     */
    private fun enterForeground(): String {
        val notification = app.notifications.countdown(app.timerController.state.value)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    TimerNotifications.ID_COUNTDOWN,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
                "specialUse"
            } else {
                startForeground(TimerNotifications.ID_COUNTDOWN, notification)
                "none"
            }
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is an IllegalStateException.
            Logx.e("SleepTimerService.enterForeground", "startForeground failed", throwable = e)
            FGS_FAILED
        } catch (e: SecurityException) {
            Logx.e("SleepTimerService.enterForeground", "startForeground refused", throwable = e)
            FGS_FAILED
        }
    }

    private suspend fun followState() {
        app.timerController.state.collect { state ->
            if (state is TimerState.Idle) {
                stopIfIdle("timer idle")
            } else {
                app.notifications.updateCountdown(state)
            }
        }
    }

    /** Starts the fade at `endAt − 30 s` if the alarm has not done it yet. Restarts on every state change. */
    private suspend fun runBackupTimer() {
        app.timerController.state.collectLatest { state ->
            if (state !is TimerState.Running) return@collectLatest
            val waitMs = state.endAtElapsedMs - TimerReducer.FADE_MS - SystemClock.elapsedRealtime()
            Logx.d("SleepTimerService.runBackupTimer", "armed", "inMs" to waitMs)
            if (waitMs > 0) delay(waitMs)
            Logx.d("SleepTimerService.runBackupTimer", "fired")
            app.timerController.beginEnd(TimerSource.SERVICE)
        }
    }

    private fun stopIfIdle(reason: String) {
        // Before the first command the state may still be idle on purpose (a Start is about to arrive).
        if (!commandsSeen || pendingCommands > 0) return
        if (app.timerController.state.value !is TimerState.Idle) return
        Logx.d("SleepTimerService.stopIfIdle", "stopping", "reason" to reason)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_SYNC = "io.github.sproor.sleeptimer.action.SYNC"
        const val ACTION_START = "io.github.sproor.sleeptimer.action.START"
        const val ACTION_ADD5 = "io.github.sproor.sleeptimer.action.ADD5"
        const val ACTION_STOP = "io.github.sproor.sleeptimer.action.STOP"
        const val ACTION_BEGIN_FADE = "io.github.sproor.sleeptimer.action.BEGIN_FADE"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_SOURCE = "source"
        private const val FGS_FAILED = "failed"

        /** True between `onCreate` and `onDestroy`. */
        @Volatile
        var isRunning: Boolean = false
            private set

        fun beginFadeIntent(context: Context): Intent =
            Intent(context, SleepTimerService::class.java).setAction(ACTION_BEGIN_FADE)

        fun startIntent(context: Context, minutes: Int, source: TimerSource): Intent =
            Intent(context, SleepTimerService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_MINUTES, minutes)
                .putExtra(EXTRA_SOURCE, source.name)

        /** Starts the service in the foreground (or refreshes it). Returns false when the system refused. */
        fun start(context: Context, source: TimerSource): Boolean {
            val intent = Intent(context, SleepTimerService::class.java).setAction(ACTION_SYNC)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: IllegalStateException) {
                Logx.w("SleepTimerService.start", "foreground service start refused", "source" to source, throwable = e)
                false
            } catch (e: SecurityException) {
                Logx.w("SleepTimerService.start", "foreground service start denied", "source" to source, throwable = e)
                false
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SleepTimerService::class.java))
        }

        private fun sourceOf(name: String): TimerSource =
            TimerSource.entries.firstOrNull { it.name == name } ?: TimerSource.SERVICE
    }
}
