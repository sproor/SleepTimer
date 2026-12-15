package io.github.sproor.sleeptimer.endgame

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import io.github.sproor.sleeptimer.core.Logx

/** Facade over [LockAccessibilityService]: status, locking and the settings screens to turn it on. */
class ScreenLocker(context: Context) {

    private val appContext = context.applicationContext
    private val accessibilityManager = appContext.getSystemService(AccessibilityManager::class.java)
    private val component = ComponentName(appContext, LockAccessibilityService::class.java)

    /** True when the user turned the service on in the accessibility settings. */
    fun isEnabled(): Boolean = accessibilityManager
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { info ->
            val service = info.resolveInfo?.serviceInfo ?: return@any false
            service.packageName == component.packageName && service.name == component.className
        }

    /** Turns the screen off. Returns false when the service is not connected or the action failed. */
    fun lock(): Boolean {
        val service = LockAccessibilityService.instance
        if (service == null) {
            Logx.w("ScreenLocker.lock", "service is not connected", "enabled" to isEnabled())
            return false
        }
        val locked = service.lockScreen()
        Logx.i("ScreenLocker.lock", "lock requested", "result" to locked)
        return locked
    }

    /**
     * Opens the accessibility settings list with Sleep Timer highlighted where the Settings app supports it.
     * The service's own details page (`ACTION_ACCESSIBILITY_DETAILS_SETTINGS`) is a system API that needs a
     * signature permission, so third-party apps cannot open it. Returns false when nothing could be opened.
     */
    fun openAccessibilitySettings(context: Context): Boolean {
        val key = component.flattenToString()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .putExtra(EXTRA_FRAGMENT_ARG_KEY, key)
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGUMENTS, Bundle().apply { putString(EXTRA_FRAGMENT_ARG_KEY, key) })
        return tryStart(context, intent, "accessibility")
    }

    /** Opens App info, where "Allow restricted settings" lives on Android 13+. */
    fun openAppInfo(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", appContext.packageName, null))
        return tryStart(context, intent, "appInfo")
    }

    private fun tryStart(context: Context, intent: Intent, screen: String): Boolean {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Logx.i("ScreenLocker.openSettings", "opened", "screen" to screen)
            true
        } catch (e: ActivityNotFoundException) {
            Logx.w("ScreenLocker.openSettings", "screen not available", "screen" to screen, throwable = e)
            false
        }
    }

    private companion object {
        // Settings app extras that scroll to and highlight a preference; ignored where unsupported.
        const val EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
        const val EXTRA_SHOW_FRAGMENT_ARGUMENTS = ":settings:show_fragment_args"
    }
}
