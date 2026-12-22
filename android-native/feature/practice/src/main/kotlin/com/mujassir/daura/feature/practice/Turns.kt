package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.audio.mic.Wave
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Notices when the student has stopped reciting. [patience]: seconds of silence that end a recitation. */
class Silence(private val patience: Double) {
    private var loud = 0.0
    private var quiet = 0.0
    private var waited = 0.0
    private var stuck = 0.0
    private var place = -1

    /** [piece]: the newest sound. [at]: the word being recited. [begun]: whether any word was recognised. */
    fun ended(piece: ShortArray, at: Int, begun: Boolean): Boolean {
        val seconds = piece.size.toDouble() / Wave.RATE
        // By the loudest tenth of a second, so that one quiet letter in the piece is not silence.
        val level = loudest(piece)
        loud = max(loud, level)
        quiet = if (level < loud * 0.15) quiet + seconds else 0.0
        stuck = if (at == place) stuck + seconds else 0.0
        place = at
        waited += seconds
        // A pause for breath, or to think, is shorter than this. In a noisy room it is never quiet: go by the words.
        return if (begun) quiet >= patience || stuck >= 12 else waited >= 12 && quiet >= 2.5 || waited >= 20
    }

    companion object {
        /** In a long ayah even reciters pause for 4 s. */
        fun patience(words: Int) = if (words > 10) 5.0 else 2.5

        private fun loudest(piece: ShortArray): Double {
            val tenth = Wave.RATE / 10
            var most = 0.0
            for (from in piece.indices step tenth) {
                val to = min(piece.size, from + tenth)
                var power = 0.0
                for (i in from until to) power += piece[i].toDouble() * piece[i]
                most = max(most, sqrt(power / (to - from)))
            }
            return most
        }
    }
}
