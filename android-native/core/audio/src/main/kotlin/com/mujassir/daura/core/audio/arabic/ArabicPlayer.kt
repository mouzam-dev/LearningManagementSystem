package com.mujassir.daura.core.audio.arabic

import android.content.Context
import android.net.Uri
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import com.mujassir.daura.core.audio.LessonEnd
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicQuote
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Plays the lines and words of the course, one at a time: a clip, a reciter for words of the Qur'an, or where the clip
 * cannot be had the phone's own Arabic voice. That voice never reads the Qur'an. All functions are for the main thread.
 */
@OptIn(UnstableApi::class)
@Singleton
class ArabicPlayer @Inject constructor(
    @ApplicationContext private val context: Context, private val clips: ArabicClips, private val voice: ArabicVoice,
    private val recitation: RecitationPlayer, private val settings: AppSettings,
) {
    /** One thing to play. Its id says where on the screen it is. */
    data class Item(val id: String, val line: ArabicLine)

    data class State(
        /** What is being said, or is loading. */
        val current: String? = null,
        val isLoading: Boolean = false,
        /** Going through a whole dialogue. */
        val isPlayingAll: Boolean = false,
        /** Why something could not play. It stays until [seen]. */
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null
    private var player: ExoPlayer? = null
    /** Set by tests, which have no sound. */
    internal var renderers: RenderersFactory? = null

    init {
        // A recitation started elsewhere, such as from the notification, takes over.
        scope.launch { recitation.state.collect { if (it.status == Recitation.Status.Playing && !it.lesson && _state.value.current != null) stop() } }
    }

    /** Plays one line, or stops it if it is the one playing. */
    @MainThread
    fun toggle(item: Item) { if (_state.value.let { it.current == item.id && !it.isPlayingAll }) stop() else play(listOf(item), all = false) }

    @MainThread
    fun playAll(items: List<Item>) = play(items, all = true)

    /** Plays one line to its end, for practice. false: it was stopped, or could not play. */
    @MainThread
    suspend fun playToEnd(item: Item): Boolean {
        val heard = CompletableDeferred<Boolean>()
        play(listOf(item), all = false) { heard.complete(it) }
        return heard.await()
    }

    /** [onEnd]: with whether everything was heard. */
    private fun play(items: List<Item>, all: Boolean, onEnd: (Boolean) -> Unit = {}) {
        stop()
        if (items.isEmpty()) return onEnd(false)
        recitation.pause()
        _state.value = State(items.first().id, isPlayingAll = all)
        var whole = false
        val job = scope.launch(start = CoroutineStart.LAZY) {
            for ((index, item) in items.withIndex()) {
                _state.update { it.copy(current = item.id, isLoading = false) }
                // The next clip loads while this one plays.
                items.getOrNull(index + 1)?.line?.takeIf { it.quran == null }?.audio?.let { if (clips.local(it) == null) clips.prefetch(it) }
                // What cannot play ends a dialogue too: it must not go on under the message that says why.
                val heard = say(item.line)
                ensureActive()
                whole = heard == Heard.Whole
                if (!whole) break
                if (all && index < items.lastIndex) delay(350)
            }
            finish()
        }
        this.job = job
        job.invokeOnCompletion { reason -> onEnd(whole && reason == null) }
        job.start()
    }

    @MainThread
    fun stop() {
        job?.cancel()
        voice.stop()
        finish()
    }

    fun seen() = _state.update { it.copy(error = null) }

    private fun finish() {
        job = null
        player?.release()
        player = null
        _state.update { State(error = it.error) }
    }

    private suspend fun say(line: ArabicLine): Heard {
        line.quran?.let { quotes ->
            for (quote in quotes) recite(quote).let { if (it != Heard.Whole) return it }
            return Heard.Whole
        }
        line.audio?.let { name ->
            _state.update { it.copy(isLoading = clips.local(name) == null) }
            val clip = try { clips.fetch(name) } catch (_: IOException) { null }
            _state.update { it.copy(isLoading = false) }
            if (clip != null) clip(clip).let { if (it != Heard.Failed) return it }
        }
        return voice.speak(line.ar).also { if (it == Heard.Failed) _state.update { state -> state.copy(error = "This needs an internet connection.") } }
    }

    /** Plays a clip to its end. */
    private suspend fun clip(uri: Uri): Heard {
        val done = CompletableDeferred<Heard>()
        val player = player ?: ExoPlayer.Builder(context).apply { renderers?.let(::setRenderersFactory) }
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true).build().also { player = it }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) done.complete(Heard.Whole) }
            override fun onPlayerError(error: PlaybackException) { done.complete(Heard.Failed) }
            // A call or unplugged headphones: stop, rather than go on out loud later.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (!playWhenReady) done.complete(Heard.Interrupted) }
            override fun onPlaybackSuppressionReasonChanged(reason: Int) { if (reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) done.complete(Heard.Interrupted) }
        }
        player.addListener(listener)
        return try {
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.play()
            done.await()
        } finally { player.removeListener(listener) }
    }

    /** The quoted words from the chosen reciter's recording of the surah. */
    private suspend fun recite(quote: ArabicQuote): Heard = coroutineScope {
        _state.update { it.copy(isLoading = true) }
        val reciter = Reciter.find(settings[RECITER])
        val watching = launch {
            recitation.state.collect {
                if (it.lesson) _state.update { state -> state.copy(isLoading = it.status == Recitation.Status.Loading) }
                // A call or unplugged headphones.
                if (it.lesson && it.status == Recitation.Status.Paused) recitation.stop()
            }
        }
        val end = try {
            recitation.recite(quote.s, quote.from[0], quote.from[1], quote.to[0], quote.to[1], reciter.id)
        } finally { watching.cancel() }
        _state.update { it.copy(isLoading = false) }
        when (end) {
            LessonEnd.Heard -> Heard.Whole
            LessonEnd.Stopped -> Heard.Interrupted
            is LessonEnd.Failed -> {
                _state.update { it.copy(error = end.reason) }
                Heard.Failed
            }
        }
    }

    companion object {
        /** The reciter of the course's Qur'an lines. The readers' reciter is another setting. */
        val RECITER = setting("arabic.reciter", Reciter.MUALLIM)
    }
}
