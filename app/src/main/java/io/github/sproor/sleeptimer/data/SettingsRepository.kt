package io.github.sproor.sleeptimer.data

import android.content.Context
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.ClearReason
import io.github.sproor.sleeptimer.domain.DialMath
import io.github.sproor.sleeptimer.domain.TimerState
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The timer state saved before the process died, with the boot it was saved in. */
data class SavedRuntime(val state: TimerState, val bootCount: Int?)

/**
 * The only owner of persisted data: the last used time and the running timer, so that the app can recover
 * after its process was killed. Backed by Preferences DataStore.
 */
class SettingsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.settingsDataStore

    /** Last minutes chosen with Start, 30 by default. */
    val lastMinutes: Flow<Int> = safeData()
        .map { prefs -> prefs[KEY_LAST_MINUTES]?.coerceIn(1, DialMath.MAX_MINUTES) ?: DEFAULT_LAST_MINUTES }
        .distinctUntilChanged()

    suspend fun lastMinutesNow(): Int = lastMinutes.first()

    suspend fun saveLastMinutes(minutes: Int) {
        val value = minutes.coerceIn(1, DialMath.MAX_MINUTES)
        safeEdit("saveLastMinutes") { it[KEY_LAST_MINUTES] = value }
        Logx.d("SettingsRepository.saveLastMinutes", "saved", "minutes" to value)
    }

    /** Reads the saved timer, or null when nothing is running or the data cannot be read. */
    suspend fun loadRuntime(): SavedRuntime? {
        val prefs = safeData().first()
        val phase = prefs[KEY_PHASE] ?: return null
        val bootCount = prefs[KEY_BOOT_COUNT]
        val state = decode(phase, prefs)
        if (state == null) {
            Logx.w("SettingsRepository.loadRuntime", "unreadable saved state", "phase" to phase)
            return null
        }
        Logx.d("SettingsRepository.loadRuntime", "loaded", "state" to state, "bootCount" to bootCount)
        return SavedRuntime(state, bootCount)
    }

    /** Saves [state]; idle clears the saved timer. The current boot count is stored with it. */
    suspend fun saveRuntime(state: TimerState) {
        if (state is TimerState.Idle) {
            clearRuntime()
            return
        }
        val bootCount = currentBootCount()
        safeEdit("saveRuntime") { prefs ->
            prefs.clearRuntimeKeys()
            encode(state, prefs)
            if (bootCount != null) prefs[KEY_BOOT_COUNT] = bootCount
        }
        Logx.d("SettingsRepository.saveRuntime", "saved", "state" to state, "bootCount" to bootCount)
    }

    suspend fun clearRuntime() {
        safeEdit("clearRuntime") { it.clearRuntimeKeys() }
        Logx.d("SettingsRepository.clearRuntime", "cleared")
    }

    /** Drops a saved timer that is no longer valid after a reboot or because its end time passed. */
    suspend fun discardStaleRuntime(reason: ClearReason, discarded: TimerState) {
        clearRuntime()
        when (reason) {
            ClearReason.REBOOTED -> Logx.i(
                "SettingsRepository.discardStaleRuntime",
                "device rebooted, saved timer dropped",
                "state" to discarded,
            )
            ClearReason.EXPIRED, ClearReason.INVALID -> Logx.w(
                "SettingsRepository.discardStaleRuntime",
                "saved timer is stale, dropped without a late pause",
                "reason" to reason,
                "state" to discarded,
            )
        }
    }

    /** `Settings.Global.BOOT_COUNT` (API 24+), or null when the device does not report it. */
    fun currentBootCount(): Int? = try {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (e: Settings.SettingNotFoundException) {
        Logx.w("SettingsRepository.currentBootCount", "BOOT_COUNT not available", throwable = e)
        null
    }

    private fun safeData(): Flow<Preferences> = dataStore.data.catch { error ->
        if (error !is IOException) throw error
        Logx.e("SettingsRepository.safeData", "read failed, using defaults", throwable = error)
        emit(emptyPreferences())
    }

    private suspend fun safeEdit(operation: String, block: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { block(it) }
        } catch (e: IOException) {
            Logx.e("SettingsRepository.safeEdit", "write failed", "operation" to operation, throwable = e)
        }
    }

    private fun encode(state: TimerState, prefs: MutablePreferences) {
        when (state) {
            is TimerState.Running -> {
                prefs[KEY_PHASE] = PHASE_RUNNING
                prefs[KEY_END_AT_ELAPSED] = state.endAtElapsedMs
                prefs[KEY_END_AT_WALL_CLOCK] = state.endAtWallClockMs
                prefs[KEY_TOTAL_MINUTES] = state.totalMinutes
            }
            is TimerState.Fading -> {
                prefs[KEY_PHASE] = PHASE_FADING
                prefs[KEY_END_AT_ELAPSED] = state.endAtElapsedMs
                prefs[KEY_END_AT_WALL_CLOCK] = state.endAtWallClockMs
                prefs[KEY_TOTAL_MINUTES] = state.totalMinutes
                prefs[KEY_ORIGINAL_VOLUME] = state.originalVolume
            }
            is TimerState.Finishing -> {
                prefs[KEY_PHASE] = PHASE_FINISHING
                state.originalVolume?.let { prefs[KEY_ORIGINAL_VOLUME] = it }
            }
            TimerState.Idle -> Unit
        }
    }

    private fun decode(phase: String, prefs: Preferences): TimerState? {
        val endAt = prefs[KEY_END_AT_ELAPSED]
        val endAtWall = prefs[KEY_END_AT_WALL_CLOCK]
        val total = prefs[KEY_TOTAL_MINUTES]
        val volume = prefs[KEY_ORIGINAL_VOLUME]
        return when (phase) {
            PHASE_RUNNING -> {
                if (endAt == null || endAtWall == null || total == null) return null
                TimerState.Running(endAt, endAtWall, total)
            }
            PHASE_FADING -> {
                if (endAt == null || endAtWall == null || total == null || volume == null) return null
                TimerState.Fading(endAt, endAtWall, total, volume)
            }
            PHASE_FINISHING -> TimerState.Finishing(volume)
            else -> null
        }
    }

    private fun MutablePreferences.clearRuntimeKeys() {
        remove(KEY_PHASE)
        remove(KEY_END_AT_ELAPSED)
        remove(KEY_END_AT_WALL_CLOCK)
        remove(KEY_TOTAL_MINUTES)
        remove(KEY_ORIGINAL_VOLUME)
        remove(KEY_BOOT_COUNT)
    }

    companion object {
        const val DEFAULT_LAST_MINUTES = 30

        private const val PHASE_RUNNING = "RUNNING"
        private const val PHASE_FADING = "FADING"
        private const val PHASE_FINISHING = "FINISHING"

        private val KEY_LAST_MINUTES = intPreferencesKey("last_minutes")
        private val KEY_PHASE = stringPreferencesKey("runtime_phase")
        private val KEY_END_AT_ELAPSED = longPreferencesKey("runtime_end_at_elapsed")
        private val KEY_END_AT_WALL_CLOCK = longPreferencesKey("runtime_end_at_wall_clock")
        private val KEY_TOTAL_MINUTES = intPreferencesKey("runtime_total_minutes")
        private val KEY_ORIGINAL_VOLUME = intPreferencesKey("runtime_original_volume")
        private val KEY_BOOT_COUNT = intPreferencesKey("runtime_boot_count")
    }
}
