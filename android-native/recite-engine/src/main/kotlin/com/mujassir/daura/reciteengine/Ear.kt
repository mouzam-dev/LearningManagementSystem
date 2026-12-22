package com.mujassir.daura.reciteengine

import kotlin.math.exp
import kotlin.math.ln1p

/** What the model heard. */
class Heard internal constructor(
    internal val sounds: ByteArray,
    /** Per sound. */
    internal val sure: FloatArray,
    /** Per sound, in seconds, and then the end of the last one. */
    internal val times: DoubleArray,
    /** Log-probabilities: frames × [LABELS]. */
    internal val chances: FloatArray,
    internal val frames: Int,
) {
    /** How well the audio fits what was heard: the best reading there is. */
    internal val reading: Double by lazy(LazyThreadSafetyMode.NONE) { likelihood(sounds) }

    /** CTC forward score: how well the audio fits these sounds. */
    internal fun likelihood(script: ByteArray): Double {
        val n = 2 * script.size + 1
        val labels = IntArray(n)
        for (i in script.indices) labels[2 * i + 1] = script[i].toInt()
        var a = DoubleArray(n) { Double.NEGATIVE_INFINITY }
        var b = DoubleArray(n)
        for (i in 0 until minOf(2, n)) a[i] = chances[labels[i]].toDouble()
        for (t in 1 until frames) {
            val row = t * LABELS
            for (i in 0 until n) {
                var sum = a[i]
                if (i >= 1) sum = add(sum, a[i - 1])
                // A blank may be skipped between two different sounds.
                if (i >= 3 && i and 1 == 1 && labels[i] != labels[i - 2]) sum = add(sum, a[i - 2])
                b[i] = sum + chances[row + labels[i]]
            }
            val swap = a; a = b; b = swap
        }
        return if (n > 1) add(a[n - 1], a[n - 2]) else a[0]
    }

    companion object {
        /** The sounds the model knows, and "nothing". */
        const val LABELS = 43

        private fun add(x: Double, y: Double): Double {
            val high = if (x > y) x else y
            val low = if (x > y) y else x
            // Below this it is too small to change the sum.
            return if (low - high < -40 || low == Double.NEGATIVE_INFINITY) high else high + ln1p(exp(low - high))
        }

        /**
         * Reads the model's output: [chances] holds [frames] × [LABELS] natural-log probabilities, for [samples] of
         * sound with [lead] samples of added silence at each end.
         */
        fun decode(chances: FloatArray, frames: Int, samples: Int, lead: Int = Ear.LEAD): Heard {
            val step = samples.toDouble() / Ear.RATE / frames
            val early = lead.toDouble() / Ear.RATE
            val sounds = ByteArray(frames)
            val sure = FloatArray(frames)
            val times = DoubleArray(frames + 1)
            var n = 0
            var last = 0
            var end = 0.0
            for (t in 0 until frames) {
                val row = t * LABELS
                var best = 0
                for (label in 1 until LABELS) if (chances[row + label] > chances[row + best]) best = label
                if (best != 0) {
                    end = (t + 1) * step - early
                    if (best != last) {
                        sounds[n] = best.toByte()
                        sure[n] = exp(chances[row + best])
                        times[n] = (t + 0.5) * step - early
                        n++
                    }
                }
                last = best
            }
            times[n] = end
            return Heard(sounds.copyOf(n), sure.copyOf(n), times.copyOf(n + 1), chances, frames)
        }
    }
}

/** Turns recited audio into sounds. One piece of work at a time: it is not made for two threads at once. */
interface Ear {
    /** The first [count] of [audio]: 16 kHz mono sound, -1 to 1, at most 28 s. Throws when the model fails. */
    fun hear(audio: FloatArray, count: Int = audio.size): Heard

    companion object {
        const val RATE = 16000
        /** Silence to put before and after the sound: 0.4 s each. */
        const val LEAD = 6400
    }
}
