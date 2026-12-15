package io.github.sproor.sleeptimer.setup

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.sproor.sleeptimer.core.Logx

enum class SetupItemId { NOTIFICATIONS, EXACT_ALARMS, LOCK_SERVICE, BATTERY }

/** One requirement on the Setup screen, only listed when it applies to this device. */
data class SetupItem(
    val id: SetupItemId,
    val done: Boolean,
    /** Required items (1–3) count in the "Finish setup (N)" banner; battery optimization is recommended. */
    val required: Boolean,
    /** For battery optimization on makers known to stop background apps. */
    val vendor: Vendor? = null,
    val helpUrl: String? = null,
    /** Show the "Allow restricted settings" steps (API 33+, accessibility service). */
    val showRestrictedHelp: Boolean = false,
)

/**
 * Everything that depends on the Android version or the phone maker, in one place: which Setup items apply,
 * their status and the screens that fix them. The UI asks this class instead of checking `SDK_INT` itself.
 *
 * The accessibility service lives in `endgame`, which this package must not import, so the composition root
 * passes its status and settings screens in as functions.
 */
class SystemStatus(
    context: Context,
    private val isLockServiceEnabled: () -> Boolean,
    private val openLockServiceSettings: (Context) -> Boolean,
    private val openAppInfoScreen: (Context) -> Boolean,
) {
    private val appContext = context.applicationContext
    private val packageName = appContext.packageName

    /** Items that apply to this device, with their current status. */
    fun items(): List<SetupItem> {
        val items = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(SetupItem(SetupItemId.NOTIFICATIONS, done = hasNotificationPermission(), required = true))
            }
            // API 31–32: SCHEDULE_EXACT_ALARM can be revoked. API 33+ uses USE_EXACT_ALARM, still checked here.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms()) {
                add(SetupItem(SetupItemId.EXACT_ALARMS, done = false, required = true))
            }
            add(
                SetupItem(
                    SetupItemId.LOCK_SERVICE,
                    done = isLockServiceEnabled(),
                    required = true,
                    showRestrictedHelp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                ),
            )
            val vendor = VendorHelp.vendorOf(Build.MANUFACTURER)
            add(
                SetupItem(
                    SetupItemId.BATTERY,
                    done = isIgnoringBatteryOptimizations(),
                    required = false,
                    vendor = vendor,
                    helpUrl = VendorHelp.urlFor(Build.MANUFACTURER),
                ),
            )
        }
        Logx.d(
            "SystemStatus.items",
            "statuses",
            "sdkInt" to Build.VERSION.SDK_INT,
            "manufacturer" to Build.MANUFACTURER,
            "items" to items.joinToString { "${it.id}=${if (it.done) "done" else "pending"}" },
        )
        return items
    }

    /** Number of unfinished required items, shown as "Finish setup (N)". */
    fun pendingRequiredCount(items: List<SetupItem> = items()): Int = items.count { it.required && !it.done }

    /** The runtime permission to request before the first Start, or null when none is needed. */
    fun notificationPermissionToRequest(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return if (hasNotificationPermission()) null else Manifest.permission.POST_NOTIFICATIONS
    }

    fun openNotificationSettings(activity: Activity): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        return start(activity, intent, "notificationSettings")
    }

    fun openExactAlarmSettings(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$packageName".toUri())
        return start(activity, intent, "exactAlarms")
    }

    fun openLockServiceSettings(activity: Activity): Boolean {
        Logx.i("SystemStatus.openLockServiceSettings", "action tapped")
        return openLockServiceSettings.invoke(activity)
    }

    fun openAppInfo(activity: Activity): Boolean {
        Logx.i("SystemStatus.openAppInfo", "action tapped")
        return openAppInfoScreen.invoke(activity)
    }

    // The app is published on GitHub, not Google Play: asking for the exemption directly is the point of this item.
    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(activity: Activity): Boolean {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
        if (start(activity, intent, "batteryRequest")) return true
        return start(activity, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "batteryList")
    }

    /** Opens [url] in the user's browser. The app itself has no INTERNET permission. */
    fun openUrl(activity: Activity, url: String): Boolean =
        start(activity, Intent(Intent.ACTION_VIEW, url.toUri()), "browser")

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return appContext.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    private fun isIgnoringBatteryOptimizations(): Boolean =
        appContext.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun start(activity: Activity, intent: Intent, screen: String): Boolean = try {
        activity.startActivity(intent)
        Logx.i("SystemStatus.start", "opened", "screen" to screen)
        true
    } catch (e: ActivityNotFoundException) {
        Logx.w("SystemStatus.start", "screen not available", "screen" to screen, throwable = e)
        false
    } catch (e: SecurityException) {
        Logx.w("SystemStatus.start", "screen not allowed", "screen" to screen, throwable = e)
        false
    }
}
