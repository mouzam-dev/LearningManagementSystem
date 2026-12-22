package com.mujassir.daura.core.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.mujassir.daura.core.data.net.Downloader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Short sounds for lessons, one at a time: a word read clearly by itself, or the student's own voice. */
@OptIn(UnstableApi::class)
@Singleton
class WordAudio @Inject constructor(@ApplicationContext private val context: Context, private val downloader: Downloader) {
    private var playing: CompletableDeferred<Boolean>? = null

    /**
     * Quran.com's recording of one word, kept after the first time. [number]: its place in the ayah from 1, as Quran.com
     * counts ([com.mujassir.daura.core.content.quran.QuranText.uthmani] in all but 2:181, 8:6, 13:37 and 37:130). null: it could not load.
     */
    suspend fun clear(surah: Int, ayah: Int, number: Int): File? {
        val name = String.format(Locale.ROOT, "%03d_%03d_%03d.mp3", surah, ayah, number)
        return try { downloader.download("https://audio.qurancdn.com/wbw/$name", File(context.cacheDir, "words/$name")) } catch (_: IOException) { null }
    }

    /**
     * Plays a file to its end, at any speed with the same pitch. true: heard. false: it could not be played, or another
     * sound took over. Cancelling the caller stops it.
     */
    suspend fun play(file: File, speed: Float = 1f): Boolean = withContext(Dispatchers.Main.immediate) {
        playing?.complete(false)
        val done = CompletableDeferred<Boolean>()
        playing = done
        val player = ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true).build()
        try {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) done.complete(true) }
                override fun onPlayerError(error: PlaybackException) { done.complete(false) }
                // Paused by a call or unplugged headphones: a word is not worth going on with.
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (!playWhenReady && player.playbackState != Player.STATE_ENDED) done.complete(false) }
            })
            player.playbackParameters = PlaybackParameters(speed)
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.prepare()
            player.play()
            done.await()
        } finally {
            withContext(NonCancellable) {
                player.release()
                if (playing === done) playing = null
            }
        }
    }
}
