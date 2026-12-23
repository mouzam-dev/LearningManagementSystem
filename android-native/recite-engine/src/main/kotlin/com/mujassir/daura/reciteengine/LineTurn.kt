package com.mujassir.daura.reciteengine

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Notices when someone has said their line of a dialogue. [VoiceGate] hears that there is a voice and that it stopped, also
 * next to a fan. With the speech model, what was said counts as well: a pause before the last word is not the end, and
 * people talking nearby are not the learner. 16 kHz mono sound, in pieces of any size. For one thread.
 *
 * The same as the iPhone app's `LineTurn.swift`: change both. Measured with the course's own clips in made-up rooms;
 * learners' voices were not measured. [room]: how loud it was in the last turn.
 */
class LineTurn(private val words: List<String>, room: Float? = null) {
    /** About how many sounds the line has, and how long it takes to say. */
    private val full = max(3, words.sumOf { Talk.forms(it).firstOrNull()?.size ?: 0 }).toDouble()
    private val length = max(0.6, full * 0.075)
    private var gate = VoiceGate(length, room)
    private var isVoice = false
    private var heard = 0 // sounds, at the last check
    /** Seconds: heard so far, at the last check, and when the voice last stopped. */
    private var time = 0.0
    private var checked = 0.0
    private var stopped: Double? = null
    /** Other words than the line's were said, by someone who may not be the learner. */
    private var tries = 0
    /** How far each piece of sound was above the room, in decibels. */
    private var above = ArrayList<Double>()
    /** Whether there was a voice at all: next to a loud fan the model may hear words in the noise. */
    private var hadVoice = false
    private val samples = Samples()
    /** The sound of this turn, with a second or so before the voice began. A copy. */
    val sound: FloatArray get() = samples.values.copyOf(samples.size)
    /** How loud the voice is, from 0 to 1, for an animation. */
    var level = 0.0
        private set
    /** Which words were said so far, once the model has listened. */
    var progress = LineProgress()
        private set
    /** When each word had been said, in seconds of [sound]; null for one that was not followed. */
    var ends: List<Double?> = emptyList()
        private set
    /** When the first and the last thing was said, in seconds of [sound]; null without the model. */
    var voice: ClosedFloatingPointRange<Double>? = null
        private set

    val room: Float get() = gate.room
    val hasStarted: Boolean get() = isVoice || stopped != null || heard >= 3

    /** Takes in the next piece. True once a voice has come and gone, for when there is no model. */
    fun add(piece: FloatArray): Boolean {
        if (piece.isEmpty()) return false
        time += piece.size.toDouble() / Ear.RATE
        samples.add(piece)
        // The model takes in 28 s at most.
        if (samples.size > MOST) {
            val extra = samples.size - MOST
            val seconds = extra.toDouble() / Ear.RATE
            samples.dropFirst(extra)
            ends = ends.map { end -> end?.let { max(0.0, it - seconds) } }
            voice = voice?.let { max(0.0, it.start - seconds)..max(0.0, it.endInclusive - seconds) }
        }
        when (val event = gate.add(piece)) {
            VoiceGate.Event.Began -> { isVoice = true; hadVoice = true; stopped = null }
            VoiceGate.Event.Finished, VoiceGate.Event.Silent -> {
                isVoice = false
                if (event == VoiceGate.Event.Finished) stopped = time
                gate = VoiceGate(length, gate.room)
            }
            null -> {}
        }
        var energy = 0.0
        for (x in piece) energy += x * x
        val over = 20 * log10(sqrt(energy / piece.size) / gate.room + 1e-6)
        level = if (over > 6) min(1.0, max(0.12, over / 32)) else level * 0.6
        above += over
        // Without the model, a little longer: it may only have been a pause.
        return stopped?.let { time - it >= 0.45 } ?: false
    }

    /** Whether the model should listen again, to [sound]. */
    val isDue: Boolean get() = time - checked >= 0.2 && samples.size >= 8000
    fun willCheck() { checked = time }

    /** What the model heard, compared with the line. */
    class Reading internal constructor(internal val sounds: ByteArray, internal val times: DoubleArray, internal val fit: Talk.Fit, internal val distances: List<Float?>)

    /** Takes a moment for a long line. It changes nothing, so another thread may do it. */
    fun read(listening: Listening): Reading = Talk.simple(listening.heard.sounds).let { Reading(it, listening.heard.times, Talk.follow(words, it), Talk.distances(words, it)) }

    fun check(listening: Listening, count: Int) = check(read(listening), count)

    /** Takes in what the model heard in [sound] when it had [count] samples. True once the line has been said. */
    fun check(reading: Reading, count: Int): Boolean {
        val sounds = reading.sounds
        val end = count.toDouble() / Ear.RATE
        heard = sounds.size
        if (sounds.size >= 3) follow(reading.fit, end)
        if (sounds.size < 3) {
            // Only a noise. A little of it is kept, as a voice may just have begun.
            voice = null
            forget(count - 24000)
            return false
        }
        val times = reading.times
        voice = times.first()..max(times.first(), times.last())
        val quiet = end - times.last()
        val known = reading.distances.filterNotNull().map { it <= Talk.DOUBTFUL }
        val share = known.count { it }.toDouble() / max(1, known.size)
        // Said to its last word.
        if (share >= 0.6 && known.lastOrNull() != false && quiet >= 0.7) return true
        if (!hadVoice) return false
        // Not all of it, or not clearly: whoever is only pausing gets more time.
        val rest = max(quiet, stopped?.let { time - it + 0.7 } ?: 0.0)
        val isMine = share >= 0.3
        val isEnough = sounds.size >= full * 0.5
        if (isMine && rest >= if (isEnough) 1.7 else 2.6) return true
        if (!isMine && rest >= 2) {
            // A learner who says it very differently is not held up. People talking further away do not stand out as much.
            if (isEnough) tries++
            if ((isEnough || sounds.size >= 5) && (isNear || tries >= 3)) return true
            forget(count)
            heard = 0
            stopped = null
            above = ArrayList()
            hadVoice = false
            progress = LineProgress()
            ends = emptyList()
            voice = null
        }
        return false
    }

    /** Goes on word by word, and never back: a word does not lose its colour when the next one is heard. */
    private fun follow(now: Talk.Fit, end: Double) {
        if (now.said < progress.said) return
        ends = List(words.size) { if (it in progress.said until now.said) end else ends.getOrNull(it) }
        // The last word may only be half said, so it is not marked as different yet.
        val last = now.distances.indexOfLast { it != null }
        progress = LineProgress(now.said, now.distances.mapIndexed { index, distance -> Talk.mark(distance).takeIf { index != last || it == SaidWord.Right } })
    }

    /** Whether the voice stood out clearly from the room, as one next to the phone does. */
    private val isNear: Boolean get() = above.sorted().takeLast(5).let { it.isNotEmpty() && it.average() >= NEAR }

    private fun forget(before: Int) { if (before > 0) samples.dropFirst(min(before, samples.size)) }

    private companion object {
        const val NEAR = 14.0
        const val MOST = 27 * Ear.RATE
    }
}
