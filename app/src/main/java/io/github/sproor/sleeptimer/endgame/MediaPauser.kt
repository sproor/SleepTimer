package io.github.sproor.sleeptimer.endgame

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import io.github.sproor.sleeptimer.core.Logx
import kotlinx.coroutines.delay

/**
 * Pauses whatever plays in any app: takes permanent audio focus (most players pause on focus loss), sends a
 * media pause key, checks `isMusicActive()` and retries once.
 */
class MediaPauser(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null

    /** Returns true when nothing plays any more (the pause is confirmed). */
    suspend fun pause(): Boolean {
        val activeBefore = audioManager.isMusicActive
        val focusResult = requestFocus()
        Logx.i("MediaPauser.pause", "audio focus requested", "result" to focusResult, "musicActiveBefore" to activeBefore)

        sendPauseKey()
        delay(CHECK_DELAY_MS)
        var active = audioManager.isMusicActive
        if (active) {
            Logx.w("MediaPauser.pause", "still playing, retrying the pause key")
            sendPauseKey()
            delay(CHECK_DELAY_MS)
            active = audioManager.isMusicActive
        }
        Logx.i("MediaPauser.pause", "result", "musicActiveBefore" to activeBefore, "musicActiveAfter" to active)
        return !active
    }

    fun releaseFocus() {
        val request = focusRequest ?: return
        val result = audioManager.abandonAudioFocusRequest(request)
        focusRequest = null
        Logx.d("MediaPauser.releaseFocus", "audio focus released", "result" to result)
    }

    private fun requestFocus(): Int {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                Logx.d("MediaPauser.onAudioFocusChange", "focus changed", "change" to change)
            }
            .build()
        focusRequest = request
        return audioManager.requestAudioFocus(request)
    }

    private fun sendPauseKey() {
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        Logx.d("MediaPauser.sendPauseKey", "media pause key sent")
    }

    private companion object {
        const val CHECK_DELAY_MS = 1_500L
    }
}
