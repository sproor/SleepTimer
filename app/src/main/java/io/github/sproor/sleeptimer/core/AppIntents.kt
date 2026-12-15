package io.github.sproor.sleeptimer.core

import android.content.Context
import android.content.Intent

/** Intents shared by packages that must not import each other (for example `timer` and `ui`). */
object AppIntents {
    /** Boolean extra for the main activity: open the Setup screen. */
    const val EXTRA_OPEN_SETUP = "io.github.sproor.sleeptimer.extra.OPEN_SETUP"

    /**
     * Named by class so `timer`, `tile` and `widget` need not import `ui`. A package-manager lookup is not used:
     * the debug build has a second launcher activity (the test player) and could resolve to it.
     */
    private const val MAIN_ACTIVITY = "io.github.sproor.sleeptimer.ui.MainActivity"

    /** Explicit intent for the main activity. */
    fun openApp(context: Context, openSetup: Boolean = false): Intent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(context, MAIN_ACTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_SETUP, openSetup)
}
