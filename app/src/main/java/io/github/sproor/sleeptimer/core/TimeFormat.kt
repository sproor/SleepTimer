package io.github.sproor.sleeptimer.core

import android.content.Context
import android.text.format.DateFormat
import io.github.sproor.sleeptimer.R
import java.util.Date

/** Formats durations and clock times from string resources. Shared by the UI, notifications and the tile. */
object TimeFormat {

    /** "45 min", "2 h", "1 h 30 min". */
    fun duration(context: Context, minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val rest = safe % 60
        return when {
            hours == 0 -> context.getString(R.string.duration_min, rest)
            rest == 0 -> context.getString(R.string.duration_h, hours)
            else -> context.getString(R.string.duration_h_min, hours, rest)
        }
    }

    /** Wall-clock time in the user's 12/24-hour format. */
    fun clock(context: Context, wallClockMs: Long): String =
        DateFormat.getTimeFormat(context).format(Date(wallClockMs))

    /** "Turns off at 23:41". */
    fun turnsOffAt(context: Context, wallClockMs: Long): String =
        context.getString(R.string.turns_off_at, clock(context, wallClockMs))
}
