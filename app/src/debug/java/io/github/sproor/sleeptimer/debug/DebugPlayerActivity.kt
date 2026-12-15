package io.github.sproor.sleeptimer.debug

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.ui.theme.SleepTimerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.sin

/**
 * Debug build only. Plays a synthesized tone through the media stream so the end of the timer can be checked on
 * emulators without YouTube or Spotify. In "ignore" mode it skips audio focus and media keys, which drives the
 * "Restore volume" branch.
 */
class DebugPlayerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val player = TonePlayer.get(this)
        Logx.d("DebugPlayerActivity.onCreate", "created", "playing" to player.playing.value)
        setContent {
            SleepTimerTheme {
                DebugPlayerScreen(player = player, onLock = ::lockNow)
            }
        }
    }

    private fun lockNow() {
        val locked = (application as SleepTimerApp).screenLocker.lock()
        Logx.i("DebugPlayerActivity.lockNow", "lock result", "locked" to locked)
        if (!locked) Toast.makeText(this, R.string.debug_player_lock_failed, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun DebugPlayerScreen(player: TonePlayer, onLock: () -> Unit) {
    val playing by player.playing.collectAsStateWithLifecycle()
    val respectFocus by player.respectFocus.collectAsStateWithLifecycle()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.debug_player_title), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.debug_player_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(if (playing) R.string.debug_player_playing else R.string.debug_player_paused),
                style = MaterialTheme.typography.titleLarge,
            )
            Button(onClick = { if (playing) player.pause("button") else player.play() }) {
                Text(stringResource(if (playing) R.string.debug_player_pause else R.string.debug_player_play))
            }
            ModeOption(stringResource(R.string.debug_player_respect), selected = respectFocus) {
                player.setRespectFocus(true)
            }
            ModeOption(stringResource(R.string.debug_player_ignore), selected = !respectFocus) {
                player.setRespectFocus(false)
            }
            Text(
                stringResource(R.string.debug_player_ignore_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onLock) { Text(stringResource(R.string.debug_player_lock)) }
        }
    }
}

@Composable
private fun ModeOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** A looping sine tone on `USAGE_MEDIA`. One per process, so rotation and screen lock do not stop it. */
private class TonePlayer private constructor(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _respectFocus = MutableStateFlow(true)
    val respectFocus: StateFlow<Boolean> = _respectFocus.asStateFlow()

    @Volatile
    private var writer: Thread? = null

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change -> onFocusChange(change) }, mainHandler)
        .build()

    private val session = MediaSession(context, "SleepTimerDebugPlayer").apply {
        setCallback(
            object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val key = IntentCompat.getParcelableExtra(mediaButtonIntent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    val respect = _respectFocus.value
                    Logx.d(
                        "TonePlayer.mediaButton",
                        if (respect) "media key" else "media key ignored",
                        "keyCode" to key?.keyCode,
                        "action" to key?.action,
                    )
                    // The system keeps routing keys to the app that played last, even to an inactive session.
                    if (!respect) return true
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }

                override fun onPlay() = play()

                override fun onPause() = pause("media key")

                override fun onStop() = pause("media key stop")
            },
            mainHandler,
        )
    }

    fun play() {
        if (_playing.value) return
        if (_respectFocus.value) {
            val result = audioManager.requestAudioFocus(focusRequest)
            Logx.d("TonePlayer.play", "audio focus requested", "result" to result)
        }
        _playing.value = true
        updateSession()
        writer = Thread(::writeLoop, "DebugTone").apply { start() }
        Logx.d("TonePlayer.play", "playing", "respectFocus" to _respectFocus.value)
    }

    fun pause(reason: String) {
        if (!_playing.value) return
        _playing.value = false
        writer?.join(JOIN_TIMEOUT_MS)
        writer = null
        audioManager.abandonAudioFocusRequest(focusRequest)
        updateSession()
        Logx.d("TonePlayer.pause", "paused", "reason" to reason)
    }

    fun setRespectFocus(respect: Boolean) {
        if (_respectFocus.value == respect) return
        _respectFocus.value = respect
        if (_playing.value) {
            if (respect) audioManager.requestAudioFocus(focusRequest) else audioManager.abandonAudioFocusRequest(focusRequest)
        }
        updateSession()
        Logx.d("TonePlayer.setRespectFocus", "mode changed", "respectFocus" to respect)
    }

    private fun onFocusChange(change: Int) {
        Logx.d("TonePlayer.onFocusChange", "focus changed", "change" to change, "respectFocus" to _respectFocus.value)
        if (!_respectFocus.value) return
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause("focus loss $change")
        }
    }

    /** Media keys reach the session only while it is active, so "ignore" mode deactivates it. */
    private fun updateSession() {
        val state = if (_playing.value) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
                .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
        session.isActive = _respectFocus.value && _playing.value
    }

    private fun writeLoop() {
        val minBuffer = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuffer, CHUNK_SAMPLES * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        val chunk = ShortArray(CHUNK_SAMPLES)
        var phase = 0.0
        val step = 2 * PI * TONE_HZ / SAMPLE_RATE
        try {
            track.play()
            while (_playing.value) {
                for (i in chunk.indices) {
                    chunk[i] = (sin(phase) * AMPLITUDE * Short.MAX_VALUE).toInt().toShort()
                    phase += step
                    if (phase > 2 * PI) phase -= 2 * PI
                }
                track.write(chunk, 0, chunk.size)
            }
        } catch (e: IllegalStateException) {
            Logx.e("TonePlayer.writeLoop", "audio track failed", throwable = e)
            _playing.value = false
        } finally {
            track.pause()
            track.flush()
            track.release()
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val CHUNK_SAMPLES = 4_410
        private const val TONE_HZ = 330.0
        private const val AMPLITUDE = 0.2
        private const val JOIN_TIMEOUT_MS = 500L

        @Volatile
        private var instance: TonePlayer? = null

        fun get(context: Context): TonePlayer =
            instance ?: synchronized(this) { instance ?: TonePlayer(context.applicationContext).also { instance = it } }
    }
}
