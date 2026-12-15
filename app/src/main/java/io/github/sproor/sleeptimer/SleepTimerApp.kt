package io.github.sproor.sleeptimer

import android.app.Application
import android.os.Build
import android.os.SystemClock
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.data.SettingsRepository
import io.github.sproor.sleeptimer.domain.MS_PER_MINUTE
import io.github.sproor.sleeptimer.domain.isActive
import io.github.sproor.sleeptimer.domain.remainingMs
import io.github.sproor.sleeptimer.endgame.EndSequence
import io.github.sproor.sleeptimer.endgame.MediaPauser
import io.github.sproor.sleeptimer.endgame.ScreenLocker
import io.github.sproor.sleeptimer.endgame.VolumeFader
import io.github.sproor.sleeptimer.setup.SystemStatus
import io.github.sproor.sleeptimer.tile.SleepTimerTileService
import io.github.sproor.sleeptimer.timer.AlarmScheduler
import io.github.sproor.sleeptimer.timer.TimerController
import io.github.sproor.sleeptimer.timer.TimerNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Composition root: creates the app-wide singletons once and forwards timer state to the tile and the widget.
 * Components reach them with `(applicationContext as SleepTimerApp)`.
 */
class SleepTimerApp : Application() {

    /** Lives as long as the process. Main thread: all timer transitions run there. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: SettingsRepository
        private set
    lateinit var notifications: TimerNotifications
        private set
    lateinit var screenLocker: ScreenLocker
        private set
    lateinit var endSequence: EndSequence
        private set
    lateinit var timerController: TimerController
        private set
    lateinit var systemStatus: SystemStatus
        private set

    override fun onCreate() {
        super.onCreate()
        Logx.i(
            "SleepTimerApp.onCreate",
            "app started",
            "versionName" to BuildConfig.VERSION_NAME,
            "sdkInt" to Build.VERSION.SDK_INT,
            "manufacturer" to Build.MANUFACTURER,
            "logLevel" to Logx.levelName,
        )
        settings = SettingsRepository(this)
        notifications = TimerNotifications(this).also { it.ensureChannels() }
        screenLocker = ScreenLocker(this)
        endSequence = EndSequence(VolumeFader(this), MediaPauser(this), screenLocker)
        timerController = TimerController(
            context = this,
            scope = appScope,
            settings = settings,
            alarms = AlarmScheduler(this),
            endSequence = endSequence,
            notifications = notifications,
        )
        // setup/ must not import endgame/, so the screen lock service is passed in as functions.
        systemStatus = SystemStatus(
            context = this,
            isLockServiceEnabled = screenLocker::isEnabled,
            openLockServiceSettings = screenLocker::openAccessibilitySettings,
            openAppInfoScreen = screenLocker::openAppInfo,
        )
        appScope.launch { pushTileUpdates() }
    }

    /**
     * The tile is an active tile: the system redraws it only when asked. Ask on every state change and, while
     * the timer runs, each time the minutes left change, so the tile is current whenever the shade opens.
     */
    private suspend fun pushTileUpdates() {
        combine(timerController.state, settings.lastMinutes) { state, _ -> state }
            .collectLatest { state ->
                SleepTimerTileService.requestUpdate(this)
                while (state.isActive) {
                    val toNextMinute = state.remainingMs(SystemClock.elapsedRealtime()) % MS_PER_MINUTE
                    delay((if (toNextMinute == 0L) MS_PER_MINUTE else toNextMinute) + TILE_TICK_SLACK_MS)
                    SleepTimerTileService.requestUpdate(this)
                }
            }
    }

    private companion object {
        /** Lands the tile update just after the minute changes, not just before it. */
        const val TILE_TICK_SLACK_MS = 200L
    }
}
