package io.github.sproor.sleeptimer.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.core.AppIntents
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.core.TimeFormat
import io.github.sproor.sleeptimer.domain.TimerState
import io.github.sproor.sleeptimer.domain.endAtElapsedMsOrNull

/** Notification channels, the countdown notification and the warnings shown after the end. */
class TimerNotifications(context: Context) {

    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    fun ensureChannels() {
        val timer = NotificationChannel(
            CHANNEL_TIMER,
            appContext.getString(R.string.notif_channel_timer),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = appContext.getString(R.string.notif_channel_timer_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        val warnings = NotificationChannel(
            CHANNEL_WARNINGS,
            appContext.getString(R.string.notif_channel_warnings),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = appContext.getString(R.string.notif_channel_warnings_description)
        }
        appContext.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(timer, warnings))
        Logx.d("TimerNotifications.ensureChannels", "channels ready")
    }

    /** True when the user allows notifications (API 33+ permission or the app-wide switch). */
    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return manager.areNotificationsEnabled()
    }

    /** The foreground notification for [state]: a system-driven countdown with +5 min and Stop. */
    fun countdown(state: TimerState): Notification {
        val builder = NotificationCompat.Builder(appContext, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_moon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())

        val endAtElapsed = state.endAtElapsedMsOrNull
        if (endAtElapsed != null) {
            // Convert from elapsed time at render time, so a wall-clock change cannot shift the countdown.
            val endAtWall = System.currentTimeMillis() + (endAtElapsed - SystemClock.elapsedRealtime())
            builder
                .setWhen(endAtWall)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setContentText(TimeFormat.turnsOffAt(appContext, endAtWall))
        }
        val title = when (state) {
            is TimerState.Fading -> R.string.notif_fading_title
            is TimerState.Finishing -> R.string.notif_finishing_title
            else -> R.string.notif_running_title
        }
        builder.setContentTitle(appContext.getString(title))

        if (state is TimerState.Running || state is TimerState.Fading) {
            builder.addAction(0, appContext.getString(R.string.notif_action_add_five), serviceIntent(SleepTimerService.ACTION_ADD5))
        }
        if (state !is TimerState.Idle) {
            builder.addAction(0, appContext.getString(R.string.notif_action_stop), serviceIntent(SleepTimerService.ACTION_STOP))
        }
        return builder.build()
    }

    /** Re-posts the countdown notification for [state] while the service is in the foreground. */
    fun updateCountdown(state: TimerState) {
        if (!canPost()) return
        try {
            manager.notify(ID_COUNTDOWN, countdown(state))
            Logx.d("TimerNotifications.updateCountdown", "updated", "state" to state)
        } catch (e: SecurityException) {
            Logx.w("TimerNotifications.updateCountdown", "notification refused", throwable = e)
        }
    }

    fun showScreenNotTurnedOff() {
        val setUp = PendingIntent.getActivity(
            appContext,
            REQUEST_OPEN_SETUP,
            AppIntents.openApp(appContext, openSetup = true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_WARNINGS)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle(appContext.getString(R.string.notif_screen_not_off_title))
            .setContentText(appContext.getString(R.string.notif_screen_not_off_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(appContext.getString(R.string.notif_screen_not_off_text)))
            .setContentIntent(setUp)
            .setAutoCancel(true)
            // Posted as the user falls asleep: no sound or vibration, it is read in the morning.
            .setSilent(true)
            .addAction(0, appContext.getString(R.string.notif_action_set_up), setUp)
            .build()
        post(ID_SCREEN_NOT_OFF, notification, "screenNotTurnedOff")
    }

    // A tap on the body restores the volume too: that is all this warning is for, so no activity opens.
    @SuppressLint("LaunchActivityFromNotification")
    fun showVolumeNotRestored(volume: Int) {
        val restore = PendingIntent.getBroadcast(
            appContext,
            REQUEST_RESTORE_VOLUME,
            NotificationActionReceiver.restoreVolumeIntent(appContext, volume),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_WARNINGS)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle(appContext.getString(R.string.notif_volume_not_restored_title))
            .setContentText(appContext.getString(R.string.notif_volume_not_restored_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(appContext.getString(R.string.notif_volume_not_restored_text)))
            .setContentIntent(restore)
            .setAutoCancel(true)
            .setSilent(true)
            .addAction(0, appContext.getString(R.string.notif_action_restore_volume), restore)
            .build()
        post(ID_VOLUME_NOT_RESTORED, notification, "volumeNotRestored")
    }

    fun cancelVolumeWarning() = manager.cancel(ID_VOLUME_NOT_RESTORED)

    /** The "Set up" action does not auto-cancel like a tap on the body, so Setup removes the warning itself. */
    fun cancelScreenWarning() = manager.cancel(ID_SCREEN_NOT_OFF)

    fun cancelWarnings() {
        manager.cancel(ID_SCREEN_NOT_OFF)
        manager.cancel(ID_VOLUME_NOT_RESTORED)
    }

    private fun post(id: Int, notification: Notification, kind: String) {
        if (!canPost()) {
            Logx.w("TimerNotifications.post", "notifications are off, warning not shown", "kind" to kind)
            return
        }
        try {
            manager.notify(id, notification)
            Logx.i("TimerNotifications.post", "warning shown", "kind" to kind)
        } catch (e: SecurityException) {
            Logx.w("TimerNotifications.post", "notification refused", "kind" to kind, throwable = e)
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        appContext,
        REQUEST_OPEN_APP,
        AppIntents.openApp(appContext),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceIntent(action: String): PendingIntent = PendingIntent.getService(
        appContext,
        action.hashCode(),
        Intent(appContext, SleepTimerService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_TIMER = "timer"
        const val CHANNEL_WARNINGS = "warnings"
        const val ID_COUNTDOWN = 1
        const val ID_SCREEN_NOT_OFF = 2
        const val ID_VOLUME_NOT_RESTORED = 3

        private const val REQUEST_OPEN_APP = 10
        private const val REQUEST_OPEN_SETUP = 11
        private const val REQUEST_RESTORE_VOLUME = 12
    }
}
