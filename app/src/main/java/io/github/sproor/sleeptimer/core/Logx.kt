package io.github.sproor.sleeptimer.core

import android.util.Log
import io.github.sproor.sleeptimer.BuildConfig

/**
 * The only logging entry point of the app.
 *
 * Writes with the tag `SleepTimer` in the format `[Class.method] message {key=value, ...}`.
 * The minimum level comes from `BuildConfig.LOG_LEVEL` (`DEBUG` in debug builds, `WARN` in release builds),
 * set by the Gradle properties `sleeptimer.logLevel` and `sleeptimer.releaseLogLevel`.
 * View the log with `adb logcat -s SleepTimer:V`.
 *
 * Never pass personal data, other apps' media metadata or secrets as fields.
 */
object Logx {
    const val TAG = "SleepTimer"

    private val minPriority: Int = parsePriority(BuildConfig.LOG_LEVEL)

    fun v(where: String, message: String, vararg fields: Pair<String, Any?>) =
        write(Log.VERBOSE, where, message, fields, null)

    fun d(where: String, message: String, vararg fields: Pair<String, Any?>) =
        write(Log.DEBUG, where, message, fields, null)

    fun i(where: String, message: String, vararg fields: Pair<String, Any?>) =
        write(Log.INFO, where, message, fields, null)

    fun w(where: String, message: String, vararg fields: Pair<String, Any?>, throwable: Throwable? = null) =
        write(Log.WARN, where, message, fields, throwable)

    fun e(where: String, message: String, vararg fields: Pair<String, Any?>, throwable: Throwable? = null) =
        write(Log.ERROR, where, message, fields, throwable)

    /** True when a message at [priority] (an `android.util.Log` constant) would be written. */
    fun isLoggable(priority: Int): Boolean = priority >= minPriority

    val levelName: String get() = BuildConfig.LOG_LEVEL

    private fun write(
        priority: Int,
        where: String,
        message: String,
        fields: Array<out Pair<String, Any?>>,
        throwable: Throwable?,
    ) {
        if (!isLoggable(priority)) return
        val text = format(where, message, fields)
        if (throwable == null) {
            Log.println(priority, TAG, text)
        } else {
            Log.println(priority, TAG, text + '\n' + Log.getStackTraceString(throwable))
        }
    }

    private fun format(where: String, message: String, fields: Array<out Pair<String, Any?>>): String {
        if (fields.isEmpty()) return "[$where] $message"
        return fields.joinToString(prefix = "[$where] $message {", postfix = "}", separator = ", ") { (key, value) ->
            "$key=$value"
        }
    }

    private fun parsePriority(level: String): Int = when (level.trim().uppercase()) {
        "VERBOSE" -> Log.VERBOSE
        "DEBUG" -> Log.DEBUG
        "INFO" -> Log.INFO
        "WARN" -> Log.WARN
        "ERROR" -> Log.ERROR
        else -> Log.DEBUG
    }
}
