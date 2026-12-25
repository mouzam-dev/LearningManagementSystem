package com.mujassir.daura.feature.quran

import kotlin.math.abs

/**
 * Keeps the place while the reader tries words again. Once a couple of words are read, repeating some of them, or the ayah
 * before, leaves the mark where it is. It goes back only with a reader who does: from more than one ayah back, and for some
 * ten words on.
 */
internal class ReadingHold {
    private class Run(val from: Int, val verse: Int) { var last = from }

    private var word: Int? = null
    private var verse = 0
    private var arrived = 0
    /** Where they are reading while the mark is held. */
    private var again: Run? = null

    /** Whether the mark goes to the word heard. Both are numbers in the Qur'an. */
    fun follows(word: Int, verse: Int): Boolean {
        val at = this.word
        if (at == null || word >= at || at - arrived < SETTLED) {
            if (at == null || word < at || word - at > NEAR) arrived = word
        } else {
            val run = again?.takeIf { abs(word - it.last) <= NEAR } ?: Run(word, verse)
            run.last = maxOf(run.last, word)
            again = run
            if (this.verse - run.verse <= 1 || run.last - run.from < SURE) return false
            arrived = run.from
        }
        this.word = word
        this.verse = verse
        again = null
        return true
    }

    private companion object {
        /** Words read on from where the mark came to, before it holds. Until then it may have come to a wrong place. */
        const val SETTLED = 2
        /** Words between one answer and the next that still are reading on. */
        const val NEAR = 5
        /** Words read on from an earlier place, before the mark goes there. */
        const val SURE = 9
    }
}
