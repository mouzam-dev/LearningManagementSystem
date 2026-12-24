package com.mujassir.daura.core.audio.mic

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.media.MicrophoneInfo
import android.os.Process
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext

/** The microphone cannot be used now: no permission, or another app has it. The message is for the screen. */
class MicrophoneUnavailable : IOException("The microphone could not start. Please try again.")

/** Something stopped the sound. A screen that listens pauses then, rather than go on saying it is listening. */
enum class MicrophoneTrouble {
    /** A call, the assistant or another app took the sound over. */
    Interrupted,
    /** Headphones were unplugged or went out of reach. */
    Unplugged,
    /** The system gives only silence, as another app is recording or the microphone is switched off. */
    Silenced,
}

/** Where a phone lying on a table hears best. */
enum class PhoneEnd { Top, Bottom }

/**
 * The microphone, for everything in the app that listens: 16 kHz, 16-bit mono, as little changed by the phone as possible.
 * Each screen has its own; only one can be on at a time. The screen asks for the permission (`RECORD_AUDIO`) first.
 *
 * Nazra and Hifz use it through [ReciteSession]. The Qaida gives its sound to a `VoiceGate`.
 */
class Microphone @Inject constructor(@ApplicationContext private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val lock = Any()
    private var running: Run? = null
    private var asked = 0
    private var end: PhoneEnd? = null

    private val _trouble = MutableSharedFlow<MicrophoneTrouble>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Only while it is on. It does not stop by itself: call [stop]. */
    val trouble: SharedFlow<MicrophoneTrouble> = _trouble

    val isRunning: Boolean get() = synchronized(lock) { running != null }
    val isAllowed: Boolean get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Turns it on, or on again. Throws [MicrophoneUnavailable]. If [stop] is called meanwhile it stays off.
     *
     * [takeSound]: other apps are silent meanwhile, and a call gives [trouble]. Say false when the app's own player plays while
     * the microphone is on: the player would lose the sound to it. Then stopping for a call is up to the player.
     *
     * [onSound] is called on the microphone's own thread about 25 times a second, with the sound and when its first sample was
     * heard, on the clock of [System.nanoTime]. The array is a new one each time.
     */
    suspend fun start(takeSound: Boolean = true, onSound: (sound: ShortArray, nanos: Long) -> Unit) {
        stop()
        val turn = synchronized(lock) { ++asked }
        withContext(Dispatchers.IO) {
            val run = Run(takeSound, onSound)
            val wanted = synchronized(lock) { (asked == turn).also { if (it) running = run } }
            if (wanted) run.begin() else run.drop()
        }
    }

    /** Where to listen from now on, where the phone has a microphone at both ends and lets an app choose. Otherwise it changes nothing. */
    fun turnTo(end: PhoneEnd) {
        val run = synchronized(lock) {
            if (this.end == end) return
            this.end = end
            running
        }
        run?.turnTo(end)
    }

    fun stop() {
        val run = synchronized(lock) {
            asked++
            running.also { running = null }
        }
        run?.end()
    }

    /** One time that the microphone is on. */
    private inner class Run(takeSound: Boolean, private val onSound: (ShortArray, Long) -> Unit) {
        private val record = open().also { record -> end?.let { choose(record, it) } }
        @Volatile private var over = false

        private val focus = if (!takeSound) null else AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) report(MicrophoneTrouble.Interrupted)
            }
            .build()

        private val unplugged = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = report(MicrophoneTrouble.Unplugged)
        }

        private val silenced = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                if (configs.any { it.clientAudioSessionId == record.audioSessionId && it.isClientSilenced }) report(MicrophoneTrouble.Silenced)
            }
        }

        init {
            try {
                if (focus != null && audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) throw MicrophoneUnavailable()
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneUnavailable()
            } catch (reason: Exception) {
                focus?.let(audio::abandonAudioFocusRequest)
                record.release()
                throw reason as? MicrophoneUnavailable ?: MicrophoneUnavailable()
            }
            ContextCompat.registerReceiver(context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            record.registerAudioRecordingCallback(context.mainExecutor, silenced)
        }

        private fun report(trouble: MicrophoneTrouble) { if (!over) _trouble.tryEmit(trouble) }

        fun begin() { thread(name = "Microphone") { listen() } }

        // Not while it is let go.
        fun turnTo(end: PhoneEnd) = synchronized(record) { if (!released) choose(record, end) }
        private var released = false

        /** It was turned off before it began. */
        fun drop() {
            end()
            letGo()
        }

        private fun letGo() {
            runCatching { record.stop() }
            synchronized(record) { released = true; record.release() }
        }

        private fun listen() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val piece = ShortArray(PIECE)
            val stamp = AudioTimestamp()
            var heard = 0L
            while (!over) {
                val count = record.read(piece, 0, piece.size)
                if (count <= 0) {
                    if (!over) report(MicrophoneTrouble.Interrupted)
                    break
                }
                val nanos = if (record.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    stamp.nanoTime + (heard - stamp.framePosition) * NANOS
                } else {
                    System.nanoTime() - count * NANOS
                }
                heard += count
                if (!over) onSound(piece.copyOf(count), nanos)
            }
            // Only here: letting go of it while another thread reads from it would crash.
            end()
            letGo()
        }

        private var ended = false

        /** The thread sees it within a piece of sound; everything else ends now. */
        fun end() {
            val first = synchronized(this) { !ended.also { ended = true } }
            over = true
            if (!first) return
            context.unregisterReceiver(unplugged)
            runCatching { record.unregisterAudioRecordingCallback(silenced) }
            focus?.let(audio::abandonAudioFocusRequest)
        }
    }

    /** Without the phone's noise filters and volume control where it can be: they change the voice, which the model was not taught. */
    @SuppressLint("MissingPermission") // looked at first
    private fun open(): AudioRecord {
        if (!isAllowed) throw MicrophoneUnavailable()
        val plain = audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val sources = listOfNotNull(MediaRecorder.AudioSource.UNPROCESSED.takeIf { plain }, MediaRecorder.AudioSource.VOICE_RECOGNITION)
        val smallest = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        for (source in sources) {
            val record = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                    )
                    .setBufferSizeInBytes(maxOf(smallest, RATE)) // half a second, in case the thread is late
                    .build()
            }.getOrNull() ?: continue
            if (record.state == AudioRecord.STATE_INITIALIZED) return record
            record.release()
        }
        throw MicrophoneUnavailable()
    }

    /** The highest or the lowest microphone, going by where the phone says they are. */
    private fun choose(record: AudioRecord, end: PhoneEnd) {
        val places = try { audio.microphones } catch (_: IOException) { return }
            .filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC && it.position != MicrophoneInfo.POSITION_UNKNOWN }
        val devices = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        val found = devices.mapNotNull { device -> places.firstOrNull { it.address == device.address }?.let { device to it.position.y } }
        if (found.size < 2) return
        record.preferredDevice = (if (end == PhoneEnd.Top) found.maxBy { it.second } else found.minBy { it.second }).first
    }

    companion object {
        const val RATE = 16000
        /** 40 ms. */
        private const val PIECE = 640
        /** In one sample. */
        private const val NANOS = 1_000_000_000L / RATE
    }
}

/** 16-bit sound as -1 to 1, which the engine takes in. */
fun ShortArray.toFloats() = FloatArray(size) { this[it] / 32768f }
