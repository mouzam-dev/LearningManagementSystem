package com.mujassir.daura.core.audio.mic

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Recordings as 16 kHz mono sound, -1 to 1, and as WAV files. They sound the same as those the iPhone app makes. */
object Wave {
    const val RATE = Microphone.RATE
    /** Samples over which sound is faded in and out: 10 ms. */
    internal const val EDGE = 160
    private const val HEAD = 44

    /** Without the quiet before and after the voice, keeping 0.2 s of each. Unchanged when no voice stands out. */
    fun trimmed(sound: FloatArray): FloatArray {
        val kept = kept(sound)
        return if (kept.last - kept.first + 1 == sound.size) sound else sound.copyOfRange(kept.first, kept.last + 1)
    }

    /** How many samples [trimmed] takes off the start. */
    fun lead(sound: FloatArray): Int = kept(sound).first

    private fun kept(sound: FloatArray): IntRange {
        val frame = 320 // 20 ms
        if (sound.size <= frame * 3) return sound.indices
        fun loud(index: Int): Boolean {
            var energy = 0f
            for (i in index * frame until (index + 1) * frame) energy += sound[i] * sound[i]
            return sqrt(energy / frame) > 0.02f
        }
        val frames = 0 until sound.size / frame
        val first = frames.firstOrNull(::loud) ?: return sound.indices
        val last = frames.last(::loud)
        val pad = RATE / 5
        return max(0, first * frame - pad) until min(sound.size, (last + 1) * frame + pad)
    }

    /** Quiet, for between pieces. */
    fun silence(seconds: Double) = FloatArray(max(0, (seconds * RATE).toInt()))

    /** Louder when quiet, faded in and out so it does not click. */
    fun normalized(sound: FloatArray): FloatArray {
        val peak = sound.fold(0.001f) { most, value -> max(most, abs(value)) }
        val gain = min(8f, 0.9f / peak)
        return FloatArray(sound.size) { sound[it] * gain * min(1f, min(it, sound.size - 1 - it).toFloat() / EDGE) }
    }

    /** A WAV file (16-bit mono), or null when it is shorter than 0.05 s. */
    fun bytes(sound: FloatArray): ByteArray? =
        if (sound.size <= 800) null else file(ShortArray(sound.size) { (sound[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() })

    /** 16-bit sound as a WAV file. */
    fun file(sound: ShortArray): ByteArray {
        val length = sound.size * 2
        val out = ByteBuffer.allocate(HEAD + length).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + length).put("WAVEfmt ".toByteArray()).putInt(16)
        out.putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(length)
        out.asShortBuffer().put(sound)
        return out.array()
    }

    /** The sound of a WAV file this app wrote, or null. Not on the main thread. */
    fun read(file: File): FloatArray? = runCatching { file.readBytes() }.getOrNull()?.let(::read)

    fun read(bytes: ByteArray): FloatArray? {
        if (bytes.size <= HEAD) return null
        val samples = ByteBuffer.wrap(bytes, HEAD, bytes.size - HEAD).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(samples.remaining()) { samples[it] / 32768f }
    }
}
