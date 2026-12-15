package io.github.sproor.sleeptimer.endgame

import android.os.SystemClock
import io.github.sproor.sleeptimer.core.Logx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** What happened at the end of the timer. `timer` reacts to it; this package never calls back into `timer`. */
data class EndResult(
    val pauseConfirmed: Boolean,
    val screenLocked: Boolean,
    val lockServiceEnabled: Boolean,
    /**
     * Volume to give back from the "Restore volume" notification, or null when the volume is fine:
     * restored after a confirmed pause, or never touched.
     */
    val mutedVolumeToRestore: Int?,
)

/**
 * The end of the timer: fade → pause → lock → restore the volume.
 *
 * `timer` drives the order and the state changes; this class does the platform work. A failing step never
 * stops the others, and the volume always ends up either restored or reported through [EndResult].
 */
class EndSequence(
    private val fader: VolumeFader,
    private val pauser: MediaPauser,
    private val locker: ScreenLocker,
) {

    fun currentVolume(): Int = fader.currentVolume()

    /** Step 3: fade from [fromVolume] to 0 within [durationMs]. Cancellable. */
    suspend fun fade(fromVolume: Int, durationMs: Long) {
        runStep("fade") { fader.fade(fromVolume, durationMs) }
    }

    fun restoreVolume(volume: Int) {
        fader.restore(volume)
    }

    /**
     * Steps 5–7. [originalVolume] is the volume before the fade, or null for the short end without a fade.
     * After a confirmed pause the faded volume comes back; otherwise the volume stays at (or goes to) 0 and the
     * result carries the volume to restore later.
     */
    suspend fun finish(originalVolume: Int?): EndResult = try {
        finishSteps(originalVolume)
    } finally {
        // Also when Stop cancels the sequence half-way: never keep the audio focus.
        pauser.releaseFocus()
    }

    private suspend fun finishSteps(originalVolume: Int?): EndResult {
        val restoreTo = originalVolume ?: fader.currentVolume()
        val paused = runStep("pause") { pauser.pause() } ?: false
        val lockEnabled = locker.isEnabled()
        val locked = if (lockEnabled) {
            runStep("lock") { locker.lock() } ?: false
        } else {
            Logx.w("EndSequence.finish", "screen lock service is off, screen stays on")
            false
        }

        runStep("waitBeforeRestore") { delay(RESTORE_DELAY_MS) }
        val muted: Int? = if (paused) {
            if (originalVolume != null) runStep("restoreVolume") { fader.restore(originalVolume) }
            null
        } else {
            Logx.w("EndSequence.finish", "pause not confirmed, volume stays at 0", "restoreTo" to restoreTo)
            runStep("mute") { fader.mute() }
            restoreTo
        }

        val result = EndResult(
            pauseConfirmed = paused,
            screenLocked = locked,
            lockServiceEnabled = lockEnabled,
            mutedVolumeToRestore = muted,
        )
        Logx.i("EndSequence.finish", "done", "result" to result)
        return result
    }

    /** Runs one step, logs its duration and turns a failure into null so that the next steps still run. */
    private suspend fun <T> runStep(name: String, block: suspend () -> T): T? {
        val startedAt = SystemClock.elapsedRealtime()
        return try {
            val value = block()
            Logx.i("EndSequence.step", "done", "step" to name, "tookMs" to SystemClock.elapsedRealtime() - startedAt)
            value
        } catch (e: CancellationException) {
            Logx.i("EndSequence.step", "cancelled", "step" to name)
            throw e
        } catch (e: Exception) {
            Logx.e("EndSequence.step", "failed", "step" to name, throwable = e)
            null
        }
    }

    private companion object {
        /** Wait after pause and lock before giving the volume back, so that the sound does not come back loud. */
        const val RESTORE_DELAY_MS = 3_000L
    }
}
