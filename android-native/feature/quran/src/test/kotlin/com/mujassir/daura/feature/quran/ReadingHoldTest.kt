package com.mujassir.daura.feature.quran

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ayat of ten words each: word 34 is in ayah 3. */
class ReadingHoldTest {
    private val hold = ReadingHold()
    private var mark = 0
    private fun hear(vararg words: Int): Int { for (word in words) if (hold.follows(word, word / 10)) mark = word; return mark }
    private fun read(words: IntRange) = hear(*words.toList().toIntArray())

    @Test fun `it follows reading on, fast reading too`() { assertEquals(34, read(30..34)); assertEquals(43, hear(37, 40, 43)) }

    @Test fun `a word or two again leaves it, and it goes on when they pass it`() {
        read(30..38)
        assertEquals(38, hear(36, 37)); assertEquals(38, hear(33, 34, 35, 36, 37, 38)); assertEquals(39, hear(39))
    }

    @Test fun `words of the ayah before, or all of it, leave it`() {
        read(30..45)
        assertEquals(45, hear(32, 33)); assertEquals(45, read(30..45)); assertEquals(46, hear(46))
    }

    @Test fun `a few words from further back leave it`() { read(30..75); assertEquals(75, read(30..36)); assertEquals(76, hear(76)) }

    @Test fun `it goes back with a reader who does`() {
        read(30..75)
        assertEquals(75, read(40..48)); assertEquals(49, hear(49)); assertEquals(52, read(50..52))
        // And holds there again.
        assertEquals(52, hear(50, 51))
    }

    @Test fun `one word tried again on the way back does not start the count anew`() { read(30..75); assertEquals(49, hear(40, 42, 44, 43, 46, 49)) }

    @Test fun `two short tries at different places are not reading on`() { read(30..75); read(40..45); assertEquals(75, read(52..57)) }

    @Test fun `a wrong leap ahead is taken back at once`() {
        read(30..35)
        assertEquals(80, hear(80)); assertEquals(36, hear(36)); assertEquals(38, read(37..38))
    }
}
