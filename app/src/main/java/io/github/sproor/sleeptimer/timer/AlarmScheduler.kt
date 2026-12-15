package io.github.sproor.sleeptimer.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import io.github.sproor.sleeptimer.core.Logx

/**
 * Schedules the alarm that starts the fade 30 s before the end.
 *
 * Exact alarms wake the device in Doze, survive process death and exempt the foreground service start from
 * background limits. Without exact alarms (API 31–32 with the permission revoked) an inexact alarm is used: it
 * can come a few minutes late in Doze. The service's backup timer covers the gap only while the device is awake.
 */
class AlarmScheduler(context: Context) {

    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    /** API 30 and lower need no permission; API 31+ asks `canScheduleExactAlarms()`. */
    fun canExact(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return alarmManager.canScheduleExactAlarms()
    }

    /** Schedules (or replaces) the fade alarm. Returns true when the alarm is exact. */
    fun scheduleFade(atElapsedMs: Long): Boolean {
        val pendingIntent = fadePendingIntent()
        val inMs = atElapsedMs - SystemClock.elapsedRealtime()
        if (canExact()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsedMs, pendingIntent)
                Logx.d("AlarmScheduler.scheduleFade", "scheduled", "exact" to true, "inMs" to inMs)
                return true
            } catch (e: SecurityException) {
                Logx.w("AlarmScheduler.scheduleFade", "exact alarm refused, using inexact", throwable = e)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, atElapsedMs, pendingIntent)
        Logx.w("AlarmScheduler.scheduleFade", "inexact alarm, service backup timer covers it", "exact" to false, "inMs" to inMs)
        return false
    }

    fun cancel() {
        alarmManager.cancel(fadePendingIntent())
        Logx.d("AlarmScheduler.cancel", "fade alarm cancelled")
    }

    private fun fadePendingIntent(): PendingIntent {
        val intent = Intent(appContext, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FADE_ALARM)
        return PendingIntent.getBroadcast(
            appContext,
            REQUEST_FADE_ALARM,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private companion object {
        const val REQUEST_FADE_ALARM = 1
    }
}
