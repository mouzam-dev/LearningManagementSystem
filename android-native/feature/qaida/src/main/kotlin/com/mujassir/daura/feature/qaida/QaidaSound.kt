package com.mujassir.daura.feature.qaida

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.MicrophoneTrouble
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.audio.mic.toFloats
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.net.BadDownload
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.media.SoundFiles
import com.mujassir.daura.reciteengine.Likeness
import com.mujassir.daura.reciteengine.Listening
import com.mujassir.daura.reciteengine.VoiceGate
import com.mujassir.daura.recitemodel.RecitationChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The teacher's recitation, one file for each book lesson, kept after it was played the first time. */
@Singleton
internal class QaidaSounds @Inject constructor(@ApplicationContext context: Context, private val downloader: Downloader, @AppScope private val scope: CoroutineScope) {
    private val folder = File(context.noBackupFilesDir, "qaida-audio")
    private val running = HashMap<String, Deferred<Result<File>>>()
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** How much of each file being downloaded is here, 0 to 1. */
    val progress: StateFlow<Map<String, Float>> = _progress

    fun saved(video: String): File? = File(folder, "$video.m4a").takeIf { it.exists() }

    /** The file, downloaded if need be. The download goes on when the screen is left. */
    suspend fun fetch(video: String): File = saved(video) ?: synchronized(running) {
        running.getOrPut(video) {
            scope.async(Dispatchers.IO) {
                val answer = runCatching {
                    downloader.download("https://audio.mujassir.com/qaida/$video.m4a", File(folder, "$video.m4a"), accept = ::isMp4) { part -> _progress.update { it + (video to part) } }
                }
                synchronized(running) { running.remove(video) }
                _progress.update { it - video }
                answer
            }
        }
    }.await().getOrThrow()

    companion object {
        fun isMp4(head: ByteArray) = head.size >= 8 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp"

        /** What to say when a recitation could not be played. */
        fun message(reason: Throwable): String = when (reason) {
            is BadDownload -> "This lesson could not be downloaded. Please try again later."
            is IOException -> "This lesson needs internet the first time it is played. Check your connection and try again."
            else -> "This recitation could not be played."
        }
    }
}

/**
 * The phone's sound while the Qaida plays or listens: other apps are quiet, and [onLost] is told when a call takes over or
 * the headphones are unplugged.
 */
internal class SoundHold(private val context: Context, private val onLost: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = onLost() }

    /** false: something else, such as a call, has the sound. */
    fun take(): Boolean {
        if (request != null) return true
        val made = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost() }.build()
        if (audio.requestAudioFocus(made) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        request = made
        ContextCompat.registerReceiver(context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        return true
    }

    fun leave() {
        request?.let { audio.abandonAudioFocusRequest(it); context.unregisterReceiver(unplugged) }
        request = null
    }
}

/** The sound could not be had, or the player gave up. */
internal class CannotPlay(cause: Throwable? = null) : Exception(cause)

/**
 * Plays parts of the teacher's files exactly. The file stays open, so that a tap on a letter sounds at once. For the main
 * thread; one for each screen, [release] it at the end.
 */
@OptIn(UnstableApi::class)
internal class QaidaPlayer @Inject constructor(@ApplicationContext private val context: Context, private val sounds: QaidaSounds) {
    /** Told when a call or another app took the sound. What plays is stopped by whoever asked for it. */
    var onLost: () -> Unit = {}
    private val hold = SoundHold(context) { onLost() }
    private var made: ExoPlayer? = null
    private var file: File? = null
    private var over: CompletableDeferred<Long>? = null

    private fun player(): ExoPlayer = made ?: ExoPlayer.Builder(context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), false).build().also { made ->
            made.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) over?.complete(System.nanoTime()) }
                override fun onPlayerError(error: PlaybackException) { file = null; over?.completeExceptionally(CannotPlay(error)) }
            })
            this.made = made
        }

    private fun open(file: File, at: Double) {
        val player = player()
        if (this.file == file) { player.seekTo(ms(at)); if (player.playbackState == Player.STATE_IDLE) player.prepare(); return }
        this.file = file
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), ms(at))
        player.prepare()
    }

    /** Opens a file that is on the phone already, so that it plays without a wait. */
    fun ready(video: String, at: Double) {
        if (over != null) return
        val saved = sounds.saved(video) ?: return
        if (saved != file) { player().playWhenReady = false; open(saved, at) }
    }

    /** Takes the sound for itself until [quiet]. */
    fun take() { if (!hold.take()) throw CannotPlay() }

    /**
     * Plays [video] from [from] to [to] seconds, and gives the moment it ended, on the clock of [System.nanoTime]. [moves] are
     * called as the sound reaches each place. Cancelling stops it at once.
     */
    suspend fun play(video: String, from: Double, to: Double, speed: Double, moves: List<Pair<Double, () -> Unit>> = emptyList()): Long = withContext(Dispatchers.Main.immediate) {
        val saved = sounds.fetch(video)
        take()
        over?.cancel()
        val done = CompletableDeferred<Long>()
        over = done
        open(saved, from)
        val player = player()
        player.setPlaybackSpeed(speed.toFloat())
        val calls = (moves + (to to { player.pause(); done.complete(System.nanoTime()); Unit })).map { (at, call) ->
            player.createMessage { _, _ -> if (over === done) call() }.setLooper(Looper.getMainLooper()).setPosition(ms(at)).send()
        }
        player.play()
        try {
            done.await()
        } finally {
            calls.forEach { it.cancel() }
            if (over === done) { over = null; player.pause() }
        }
    }

    fun speed(value: Double) { made?.setPlaybackSpeed(value.toFloat()) }

    /** Lets other apps play again. */
    fun quiet() { made?.pause(); hold.leave() }

    fun release() {
        over?.cancel()
        quiet()
        made?.release()
        made = null
        file = null
    }

    private fun ms(seconds: Double) = Math.round(seconds * 1000)
}

/** A try as it was heard. [start]: when its first sample was, on the clock of [System.nanoTime]. */
internal class Heard(val sound: FloatArray, val start: Long)

/** Listens for one try after another, with the microphone on all the time so that a quick child is not cut off. */
internal class QaidaEar @Inject constructor(private val microphone: Microphone) {
    private val lock = Any()
    private var gate: VoiceGate? = null
    private var from = 0L
    private var first = 0L
    private var answer: CompletableDeferred<Heard?>? = null
    /** How loud the room is goes from one try to the next. */
    private var room: Float? = null

    val trouble: Flow<MicrophoneTrouble> get() = microphone.trouble
    val isAllowed get() = microphone.isAllowed

    /** Turns the microphone on. Before the teacher plays, since it takes a moment. */
    suspend fun on() { if (!microphone.isRunning) microphone.start(takeSound = false, onSound = ::take) }

    private fun take(sound: ShortArray, nanos: Long) = synchronized(lock) {
        val gate = gate ?: return@synchronized
        // What was heard before this is still the teacher.
        val early = ((from - nanos) * Wave.RATE / 1_000_000_000).coerceIn(0, sound.size.toLong()).toInt()
        if (early == sound.size) return@synchronized
        if (first == 0L) first = nanos + early * 1_000_000_000L / Wave.RATE
        when (gate.add(sound.toFloats().let { if (early == 0) it else it.copyOfRange(early, it.size) })) {
            VoiceGate.Event.Finished -> answer?.complete(Heard(gate.voice, first + gate.voiceStart * 1_000_000_000L / Wave.RATE))
            VoiceGate.Event.Silent -> answer?.complete(null)
            else -> {}
        }
    }

    /** One try, or null when nobody recited. [length]: how long the teacher takes. [from]: sound before this moment is not the child's. */
    suspend fun listen(length: Double, from: Long): Heard? {
        on()
        val done = CompletableDeferred<Heard?>()
        val made = VoiceGate(length, room)
        synchronized(lock) { this.from = from; first = 0; gate = made; answer = done }
        try {
            return withTimeoutOrNull(((made.limit + 2) * 1000).toLong()) { done.await() }
        } finally {
            synchronized(lock) { if (gate === made) { gate = null; answer = null; if (first != 0L) room = made.room } }
        }
    }

    fun off() {
        synchronized(lock) { gate = null }
        microphone.stop()
    }
}

/** Nothing can be said about a try at this item: the checker hears nothing in the teacher's own recording. */
internal class CannotCheck : Exception()

/** Checks tries against the teacher's recording and the other items of the page. All on the phone. */
@Singleton
internal class QaidaCheck @Inject constructor(private val sounds: QaidaSounds, private val checker: RecitationChecker, private val content: QaidaContent) {
    private val teachers = LruCache<String, Listening>(400)

    private suspend fun teacher(mark: QaidaMark): Listening? {
        teachers[mark.id]?.let { return it }
        val file = sounds.fetch(mark.video)
        // The checker takes in 28 s at most.
        val sound = SoundFiles.read(file, mark.start, minOf(mark.end, mark.start + 27.9)) ?: return null
        return checker.listen(sound).also { teachers.put(mark.id, it) }
    }

    /** Whether a try at it can be checked. It downloads what that needs. Throws when it cannot be found out now. */
    suspend fun canCheck(mark: QaidaMark): Boolean = teacher(mark)?.isEmpty == false

    /** The other items a try is compared with. What is on the page but in a file that was never played is left out. */
    private suspend fun others(mark: QaidaMark) = content.book().onPage(mark.page)
        .filter { it.label != mark.label && it.seconds < 30 && (it.video == mark.video || sounds.saved(it.video) != null) }

    /** Listens to the page's recordings beforehand, so that the first answer is quick. */
    suspend fun prepare(mark: QaidaMark) {
        checker.prepare()
        teacher(mark)
        others(mark).forEach { teacher(it) }
    }

    /** Throws [CannotCheck], or what went wrong. A try that could not be checked is never scored. */
    suspend fun judge(attempt: FloatArray, mark: QaidaMark): Likeness {
        val teacher = teacher(mark)
        if (teacher == null || teacher.isEmpty) throw CannotCheck()
        return checker.compare(attempt, teacher, others(mark).mapNotNull { teacher(it) })
    }
}
