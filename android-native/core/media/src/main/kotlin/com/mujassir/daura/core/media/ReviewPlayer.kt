package com.mujassir.daura.core.media

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the recording of a lesson and says how far it is, with the camera's clips beside it ([ReviewClip]). The clip follows the
 * sound, never the other way round. For the main thread; [release] it at the end.
 */
@OptIn(UnstableApi::class)
class ReviewPlayer(private val context: Context, private val scope: CoroutineScope) {
    /** [clip]: what was filmed from [from] on, for [length] seconds; [clipStart]: where in it that is. */
    class Part(val from: Double, val length: Double, val clip: File? = null, val clipStart: Double = 0.0)
    data class State(val time: Double = 0.0, val duration: Double = 0.0, val playing: Boolean = false, val failed: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var parts = emptyList<Part>()
    private var ticking: Job? = null
    private var clip: File? = null

    private val sound = ExoPlayer.Builder(context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true).build()
    private val filmed = lazy { ExoPlayer.Builder(context).build().apply { volume = 0f } }
    internal val film: ExoPlayer get() = filmed.value

    init {
        sound.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) _state.update { it.copy(duration = maxOf(0L, sound.duration) / 1000.0) }
                if (playbackState == Player.STATE_ENDED) { sound.pause(); _state.update { it.copy(time = it.duration, playing = false) } }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(playing = isPlaying) }
                ticking?.cancel()
                if (isPlaying) ticking = scope.launch { while (isActive) { place(); delay(33) } } else place()
            }
            override fun onPlayerError(error: PlaybackException) = _state.update { it.copy(failed = true, playing = false) }
        })
    }

    /** [parts]: in order of time. */
    fun load(wave: File, parts: List<Part>, play: Boolean = true) {
        this.parts = parts
        sound.setMediaItem(MediaItem.fromUri(Uri.fromFile(wave)))
        sound.prepare()
        sound.playWhenReady = play
        follow()
    }

    fun toggle() {
        val over = sound.playbackState == Player.STATE_ENDED
        if (sound.playWhenReady && !over) { sound.pause(); return }
        if (over || _state.value.time >= _state.value.duration - 0.05) seek(0.0) // again, from the beginning
        sound.play()
    }

    fun pause() = sound.pause()

    fun seek(seconds: Double) {
        val to = seconds.coerceIn(0.0, _state.value.duration)
        sound.seekTo((to * 1000).toLong())
        _state.update { it.copy(time = to) }
        follow()
    }

    private fun place() {
        if (sound.playbackState != Player.STATE_ENDED) _state.update { it.copy(time = sound.currentPosition / 1000.0) }
        follow()
    }

    /** Puts the clip where the sound is. */
    private fun follow() {
        val time = _state.value.time
        val part = parts.lastOrNull { it.from <= time + 0.001 }
        val wanted = part?.clip
        if (wanted == null) { if (filmed.isInitialized()) film.pause(); return }
        if (wanted != clip) {
            clip = wanted
            film.setMediaItem(MediaItem.fromUri(Uri.fromFile(wanted)))
            film.prepare()
        }
        val at = part.clipStart + (time - part.from).coerceIn(0.0, part.length)
        val moving = sound.isPlaying && time < part.from + part.length
        if (abs(film.currentPosition / 1000.0 - at) > if (moving) 0.3 else 0.05) film.seekTo((at * 1000).toLong())
        film.playWhenReady = moving
    }

    fun release() {
        ticking?.cancel()
        sound.release()
        if (filmed.isInitialized()) film.release()
    }
}

/** The camera's clip of what is heard now. Clips are square. Show it only for a part that has one. */
@Composable
fun ReviewClip(player: ReviewPlayer, modifier: Modifier = Modifier) {
    AndroidView({ TextureView(it).also(player.film::setVideoTextureView) }, modifier, onRelease = { player.film.clearVideoTextureView(it) })
}
