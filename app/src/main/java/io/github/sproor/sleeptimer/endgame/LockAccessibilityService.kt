package io.github.sproor.sleeptimer.endgame

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import io.github.sproor.sleeptimer.core.Logx

/**
 * Turns the screen off with `GLOBAL_ACTION_LOCK_SCREEN`, like the power button, so fingerprint and face unlock
 * keep working. It never reads window content: `canRetrieveWindowContent` is false and events are ignored.
 */
class LockAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Logx.i("LockAccessibilityService.onServiceConnected", "screen lock service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        Logx.i("LockAccessibilityService.onUnbind", "screen lock service disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    fun lockScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    companion object {
        /** The connected service, or null when it is turned off. */
        @Volatile
        var instance: LockAccessibilityService? = null
            private set
    }
}
