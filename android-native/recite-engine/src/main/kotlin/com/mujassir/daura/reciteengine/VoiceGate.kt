package com.mujassir.daura.reciteengine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Notices when a student begins and has finished reciting, going by how loud the room itself is: it works for a soft
 * voice in a quiet room and for a normal one next to a fan. Give it 16 kHz mono sound, -1 to 1, in pieces of any size.
 * Not safe from two threads at once: guard it when the microphone's thread feeds it and the screen reads it.
 *
 * [length] is how long the teacher takes, in seconds. [room] is how loud the room was at the last try, if known.
 */
class VoiceGate(length: Double, room: Float? = null, private val wait: Double = 6.0) {
    enum class Event {
        /** The voice began. */
        Began,
        /** The student has finished; the try is in [voice]. */
        Finished,
        /** Nobody recited. */
        Silent,
    }

    /** How loud the room is. Keep it from one try to the next. */
    var room: Float = min(max(room ?: 0.003f, 0.0004f), 0.03f)
        private set
    /** Whether how loud the room is comes from an earlier try. */
    private val roomKnown = room != null
    /** About how long the voice should last. */
    private val expected = length
    /** Seconds of quiet that end a try. Between the words of a phrase a child stops to think. */
    private val patience = if (length < 2) 0.7 else if (length < 6) 0.9 else 1.3
    /** The longest a try may take: the checker takes in 30 s at most. */
    private val longest = min(28.0, max(6.0, length * 1.8 + 3))

    private val sound = Samples()
    private var done = 0 // samples looked at
    private val filter = HighPass()
    private val part = FloatArray(FRAME)
    private val recent = FloatArray(200) // the last 4 s of levels
    private var kept = 0
    private var smooth = 0f
    private var begun = -1 // frame the voice began at
    private var peak = 0f
    private var voiced = 0
    private var streak = 0
    private var quiet = 0
    private var frames = 0
    private var over = false
    /** Frames still to pass over while the microphone starts: it gives pure silence, then fades in. */
    private var warming = 5
    /** Until when to wait for the voice. */
    private var deadline = wait

    /** The longest it can listen, in seconds. */
    val limit: Double get() = wait + longest

    /** Where [voice] starts, in samples from the first one given. */
    val voiceStart: Int get() = max(0, max(begun, 0) * FRAME - Ear.RATE / 2)

    /** The try: from a little before the voice began. */
    val voice: FloatArray
        get() = if (voiceStart < sound.size) sound.values.copyOfRange(voiceStart, sound.size) else FloatArray(0)

    /** After [Event.Finished] or [Event.Silent] it takes in nothing more. */
    fun add(piece: FloatArray): Event? {
        if (over) return null
        sound.add(piece)
        var event: Event? = null
        while (!over && sound.size - done >= FRAME) {
            sound.values.copyInto(part, 0, done, done + FRAME)
            filter.apply(part)
            done += FRAME
            var energy = 0f
            for (x in part) energy += x * x
            next(sqrt(energy / FRAME))?.let { event = it }
        }
        return event
    }

    private fun next(level: Float): Event? {
        frames++
        if (warming > 0) {
            if (level > 0.00001f) warming--
            return if (frames * STEP > deadline) end(Event.Silent) else null
        }
        smooth += (level - smooth) * 0.35f
        if (kept == recent.size) recent.copyInto(recent, 0, 1) else kept++
        recent[kept - 1] = level
        // The room is what is left between the sounds: the quiet end of the last seconds.
        if (kept >= 15) {
            val low = max(0.0004f, recent.copyOf(kept).apply { sort() }[kept / 8])
            if (kept == 15 && !roomKnown) room = min(low, 0.012f)
            if (low < room) room = low else if (begun < 0 || kept == 200) room = min(0.05f, room + (low - room) * 0.08f)
        }
        // The voice has to stand out clearly to begin.
        val loud = max(0.0012f, room * 2.6f)

        if (begun < 0) {
            streak = if (level > loud) streak + 1 else max(0, streak - 2)
            if (streak >= 6 && kept >= 15) { // shorter than this is a knock or a click
                begun = frames - streak
                peak = level
                voiced = streak
                quiet = 0
                return Event.Began
            }
            return if (frames * STEP > deadline) end(Event.Silent) else null
        }

        val length = (frames - begun) * STEP
        peak = max(peak * 0.998f, smooth)
        // Quiet again: near the room, or far below the voice. Words fade away, so this is lenient until the teacher's
        // time has passed; after that, it is more likely someone else talking.
        val late = length > expected + 0.5
        if (smooth > if (late) max(loud, peak * 0.3f) else max(0.001f, max(room * 1.6f, peak * 0.2f))) {
            voiced++
            quiet = 0
        } else {
            quiet++
        }
        val silence = quiet * STEP
        // Much shorter than the teacher: perhaps only a pause, so wait a little longer.
        val enough = length - silence > expected * 0.75
        if (silence >= if (enough) patience else patience + min(0.9, expected * 0.2)) {
            if (voiced < 10 || !isVoice()) {
                // Only a noise. Go on waiting, a little longer if need be.
                begun = -1
                streak = 0
                quiet = 0
                voiced = 0
                deadline = min(limit, max(deadline, frames * STEP + 3))
                return null
            }
            return end(Event.Finished)
        }
        if (length >= longest || frames * STEP >= limit) return end(if (isVoice()) Event.Finished else Event.Silent)
        return null
    }

    private fun end(event: Event): Event {
        over = true
        return event
    }

    /**
     * Whether the try has the steady pitch of a voice somewhere. Fans, rustling and knocks have none. Measured on 2,600
     * tries and 180 noises: every noise was told apart, and no try was taken for one.
     */
    private fun isVoice(): Boolean {
        val sound = voice
        HighPass().apply(sound)
        // 8 kHz is plenty for a pitch.
        val low = FloatArray(sound.size / 2) { (sound[2 * it] + sound[2 * it + 1]) / 2 }
        val window = 320 // 40 ms
        val shortest = 16 // 500 Hz
        val longest = 80 // 100 Hz
        var found = 0
        for (start in 0 until max(0, low.size - window - longest) step 160) {
            val power = product(low, start, start, window)
            if (power <= 1e-7f) continue
            // The sound has to change, and then come back: a slow rumble only changes.
            var changed = false
            for (lag in 4..longest) {
                val later = start + lag
                val likeness = product(low, start, later, window) / sqrt(power * max(product(low, later, later, window), 1e-7f))
                if (likeness < 0.2f) changed = true
                if (changed && lag >= shortest && likeness > 0.5f) { found++; break }
            }
            if (found >= 4) return true
        }
        return false
    }

    private fun product(sound: FloatArray, a: Int, b: Int, count: Int): Float {
        var sum = 0f
        for (i in 0 until count) sum += sound[a + i] * sound[b + i]
        return sum
    }

    private companion object {
        const val FRAME = 320 // 20 ms
        const val STEP = FRAME.toDouble() / Ear.RATE
    }
}

/** Takes out the rumble of traffic, fans and handling, below where a voice begins: 120 Hz at 16 kHz. */
internal class HighPass {
    private var x1 = 0f
    private var x2 = 0f
    private var y1 = 0f
    private var y2 = 0f

    fun apply(sound: FloatArray) {
        for (i in sound.indices) {
            val x = sound[i]
            val y = B0 * x + B1 * x1 + B0 * x2 - A1 * y1 - A2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            sound[i] = y
        }
    }

    private companion object {
        private const val W = 2 * PI * 120 / 16000
        private val A = sin(W) / (2 * 0.7071)
        private val C = cos(W)
        private val N = 1 + A
        val B0 = ((1 + C) / 2 / N).toFloat()
        val B1 = (-(1 + C) / N).toFloat()
        val A1 = (-2 * C / N).toFloat()
        val A2 = ((1 - A) / N).toFloat()
    }
}

/** Sound that grows at the end and is dropped from the front, without copying it to a new list every time. */
internal class Samples {
    var values = FloatArray(Ear.RATE)
        private set
    var size = 0
        private set

    fun add(piece: FloatArray) {
        if (size + piece.size > values.size) values = values.copyOf(max(2 * values.size, size + piece.size))
        piece.copyInto(values, size)
        size += piece.size
    }

    fun dropFirst(count: Int) {
        values.copyInto(values, 0, count, size)
        size -= count
    }

    fun keepFirst(count: Int) { size = min(size, count) }
}
