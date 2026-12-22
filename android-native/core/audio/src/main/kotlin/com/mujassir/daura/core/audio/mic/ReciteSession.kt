package com.mujassir.daura.core.audio.mic

import javax.inject.Inject
import kotlin.math.log10
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Listens to a recitation in Nazra, Hifz and the full surah. Each view model has its own; it calls [stop] in `onCleared`.
 *
 * While reciting, every 50 ms: `take()?.let { checker.feed(it, id) }`, waiting for each answer. When a check is slow the next
 * piece is simply longer. Pause on [trouble].
 */
class ReciteSession @Inject constructor(private val microphone: Microphone) {
    private val lock = Any()
    private var pending = Sound()
    private var loudest = -30.0

    /** Keep the sound, so that the student can hear it. Only in memory, and at most 10 minutes for each start. */
    @Volatile var keeps = false

    /** What was recited since the last start. A new one for every start, so an older one can be kept. */
    @Volatile var recording = Recording()
        private set

    private val _levels = MutableStateFlow<List<Float>>(emptyList())
    /** How loud the last second was, from 0 to 1, for the animation: at most 24 values, the newest last. */
    val levels: StateFlow<List<Float>> = _levels

    /** Something took the sound away while listening: pause. */
    val trouble: SharedFlow<MicrophoneTrouble> get() = microphone.trouble
    val isAllowed: Boolean get() = microphone.isAllowed

    /** Begins afresh. Throws [MicrophoneUnavailable]. */
    suspend fun start() {
        stop()
        val fresh = Recording()
        synchronized(lock) {
            pending = Sound()
            _levels.value = emptyList()
            recording = fresh
        }
        microphone.start { sound, _ -> add(sound, fresh) }
    }

    /** The sound since the last call, once there is at least 0.3 s of it; at most 25 s at once. 16 kHz, 16-bit mono. */
    fun take(): ShortArray? = synchronized(lock) { if (pending.size < RATE * 3 / 10) null else pending.takeFirst(RATE * 25) }

    /** Sound that was not taken yet is dropped; [recording] stays. */
    fun stop() {
        microphone.stop()
        synchronized(lock) { pending = Sound() }
    }

    /** Sound of an earlier start, still on its way when the next one began, is not for this one. */
    internal fun add(sound: ShortArray, of: Recording = recording) {
        synchronized(lock) {
            if (of !== recording) return
            pending.add(sound)
            measure(sound)
            if (keeps) recording.add(sound)
        }
    }

    /** In decibels, measured against the student's loudest voice so far, since some speak softly or sit further away. */
    private fun measure(sound: ShortArray) {
        val power = sound.sumOf { it.toDouble() * it } / max(sound.size, 1)
        val decibels = 10 * log10(power / (32768.0 * 32768) + 1e-9)
        loudest = max(loudest, decibels)
        val level = ((decibels - loudest + 28) / 28).coerceIn(0.0, 1.0).toFloat()
        val before = _levels.value
        _levels.value = (before + max(level, (before.lastOrNull() ?: 0f) * 0.7f)).takeLast(24)
    }

    private companion object {
        const val RATE = Microphone.RATE
    }
}

/** The sound of one recitation, 16 kHz and 16-bit mono, in memory. May be read while it still grows. */
class Recording internal constructor() {
    private val sound = Sound()

    internal fun add(piece: ShortArray) = synchronized(this) { if (sound.size < MOST) sound.add(piece) }

    /** Samples. */
    val size: Int get() = synchronized(this) { sound.size }
    val seconds: Double get() = size.toDouble() / Microphone.RATE
    val isEmpty: Boolean get() = size == 0

    /** The sound from one second to another, cut off at its ends, as it was recorded. */
    fun sound(from: Double = 0.0, to: Double = Double.MAX_VALUE): ShortArray = synchronized(this) {
        val start = place(from)
        sound.values.copyOfRange(start, max(start, place(to)))
    }

    private fun place(seconds: Double) = (max(0.0, seconds) * Microphone.RATE).toLong().coerceAtMost(sound.size.toLong()).toInt()

    /**
     * A part of it as a WAV file to play. Quiet voices are made louder, and it is faded in and out so it does not click. Null when
     * it is shorter than 0.05 s.
     */
    fun part(from: Double, to: Double): ByteArray? {
        val samples = sound(from, to)
        if (samples.size <= 800) return null
        val peak = samples.fold(1f) { most, value -> max(most, kotlin.math.abs(value.toFloat())) }
        val gain = minOf(8f, 29000 / peak)
        for (i in samples.indices) {
            samples[i] = (samples[i] * gain * minOf(1f, minOf(i, samples.size - 1 - i).toFloat() / Wave.EDGE)).toInt().toShort()
        }
        return Wave.file(samples)
    }

    private companion object {
        const val MOST = Microphone.RATE * 600
    }
}

/** Sound that grows at the end. */
internal class Sound {
    var values = ShortArray(Microphone.RATE)
        private set
    var size = 0
        private set

    fun add(piece: ShortArray) {
        if (size + piece.size > values.size) values = values.copyOf(max(values.size * 2, size + piece.size))
        piece.copyInto(values, size)
        size += piece.size
    }

    fun takeFirst(most: Int): ShortArray {
        val count = minOf(most, size)
        val first = values.copyOf(count)
        values.copyInto(values, 0, count, size)
        size -= count
        return first
    }
}
