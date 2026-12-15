package io.github.sproor.sleeptimer.endgame

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.domain.FadePlan
import kotlinx.coroutines.delay

/** Steps the media volume (`STREAM_MUSIC`) down following [FadePlan] and puts it back. */
class VolumeFader(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    fun currentVolume(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    /**
     * Fades from [fromVolume] to 0 within [durationMs]. Cancellable between steps: the caller restores the
     * volume after cancelling.
     */
    suspend fun fade(fromVolume: Int, durationMs: Long) {
        val plan = FadePlan.build(fromVolume, durationMs)
        Logx.i("VolumeFader.fade", "start", "fromVolume" to fromVolume, "durationMs" to durationMs, "steps" to plan.size)
        val startedAt = SystemClock.elapsedRealtime()
        for (step in plan) {
            val waitMs = startedAt + step.atOffsetMs - SystemClock.elapsedRealtime()
            if (waitMs > 0) delay(waitMs)
            setVolume(step.volume)
            Logx.d("VolumeFader.fade", "step", "volume" to step.volume, "atOffsetMs" to step.atOffsetMs)
        }
        Logx.i("VolumeFader.fade", "done", "tookMs" to SystemClock.elapsedRealtime() - startedAt)
    }

    fun restore(volume: Int) {
        setVolume(volume)
        Logx.i("VolumeFader.restore", "restored", "volume" to volume)
    }

    fun mute() {
        setVolume(0)
        Logx.i("VolumeFader.mute", "volume set to 0")
    }

    private fun setVolume(volume: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume.coerceIn(0, max), 0)
        } catch (e: SecurityException) {
            // Do Not Disturb can refuse volume changes on some devices.
            Logx.e("VolumeFader.setVolume", "volume change refused", "volume" to volume, throwable = e)
        }
    }
}
