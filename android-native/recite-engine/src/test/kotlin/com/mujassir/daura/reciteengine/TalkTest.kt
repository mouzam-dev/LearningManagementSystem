package com.mujassir.daura.reciteengine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checking everyday Arabic, with made-up hearing. The real model is in recite-model's TalkClipsTest. */
class TalkTest {
    private fun forms(word: String) = Talk.forms(word).map { Alphabet.text(it) }
    private fun far(words: String, heard: String) = Talk.distances(words.split(' '), Talk.simple(Alphabet.sounds(heard)))

    @Test fun `endings may be dropped`() {
        assertEquals(listOf("كِتَابُن", "كِتَابُ", "كِتَاب"), forms("كِتَابٌ"))
        assertEquals(listOf("كَتَبَ", "كَتَب"), forms("كَتَبَ"))
        // An alif after -an is only written.
        assertEquals(setOf("شُكرَن", "شُكرَ", "شُكر", "شُكرَا"), forms("شُكْرًا").toSet())
        assertTrue(forms("مَدْرَسَةٌ").containsAll(listOf("مَدرَسَه", "مَدرَسَ", "مَدرَسَت", "مَدرَسَتُن")))
    }

    @Test fun `the article joins a sun letter, and a bare alif is silent after another word`() {
        assertTrue(forms("الشَّمْسُ").containsAll(listOf("شَمسُ", "ءَشَمس")))
        assertTrue(forms("القَمَرُ").containsAll(listOf("لقَمَرُ", "ءَلقَمَر")))
        assertTrue("وَسَلَام" in forms("وَالسَّلامُ"))
        assertTrue("ءِجلِس" in forms("اجْلِسْ") && "ءُكتُب" in forms("اكْتُبْ"))
    }

    @Test fun `Allah has its long vowel, and long vowels need no signs`() {
        assertTrue(forms("اللهِ").containsAll(listOf("للَاهِ", "ءَللَاه").map { Alphabet.text(brief(Alphabet.sounds(it))) }))
        assertTrue(forms("نور").contains(Alphabet.text(Alphabet.sounds("نُ\u06E5ر"))))
        assertTrue(forms("كَبير").contains(Alphabet.text(Alphabet.sounds("كَبِ\u06E6ر"))))
    }

    @Test fun `nothing to say in a dash or a number`() {
        for (word in listOf("-", "٣", "!", "")) assertEquals(word, 0, Talk.forms(word).size)
        val far = far("كَتَبَ - زَيْدٌ", "كَتَبَزَيدُن")
        assertEquals(listOf(0f, null, 0f), far)
    }

    @Test fun `only the word that was different is marked`() {
        val far = far("هٰذَا كِتَابٌ جَدِيدٌ", "هَاذَاقَلَمُنجَدِ\u06E6د")
        assertTrue("$far", far[0]!! <= Talk.RIGHT && far[1]!! > Talk.DOUBTFUL && far[2]!! <= Talk.RIGHT)
        // A cough before and a word said again afterwards cost little.
        val again = far("هٰذَا كِتَابٌ", "خهَاذَاكِتَابُنكِتَاب")
        assertTrue("$again", again.all { it!! <= Talk.RIGHT })
    }

    @Test fun `followed while it is said`() {
        val words = "هٰذَا كِتَابٌ - جَدِيدٌ".split(' ')
        fun said(heard: String) = Talk.follow(words, Talk.simple(Alphabet.sounds(heard)))
        assertEquals(0, said("").said)
        assertEquals(1, said("هَاذَا").said)
        assertEquals(1, said("هَاذَاكِ").said)
        // A dash is passed with the word before it.
        assertEquals(3, said("هَاذَاكِتَابُن").said)
        val whole = said("هَاذَاكِتَابُنجَدِ\u06E6د")
        assertEquals(4, whole.said)
        assertEquals(null, whole.spans[2])
        assertEquals(0, whole.spans[0]!!.first)
        assertEquals(whole.spans[1]!!.last + 1, whole.spans[3]!!.first)
    }

    /**
     * Every line of the course said just as written: its words are right. But two of the same letter in a row, as in هَلْ لَدَيْكَ,
     * are heard as one, so a short word may lose its end to the next one.
     */
    @Test fun `every word of the course can be checked`() {
        val lines = File("../../ios/Daura/Resources/arabic").listFiles { file -> file.name.startsWith("b") }!!.sorted().flatMap { file ->
            Regex("\"dialogue\": ?\\[(.*?)]", RegexOption.DOT_MATCHES_ALL).findAll(file.readText()).flatMap { Regex("\"ar\": ?\"([^\"]*)\"").findAll(it.groupValues[1]) }.map { it.groupValues[1].split(' ') }
        }
        assertTrue("${lines.size}", lines.size > 1000)
        var words = 0
        val unsure = ArrayList<String>()
        for (line in lines) {
            val said = line.map { Talk.forms(it).firstOrNull() ?: ByteArray(0) }
            val far = Talk.distances(line, brief(said.fold(ByteArray(0)) { a, b -> a + b }))
            for ((index, distance) in far.withIndex()) {
                assertEquals(line[index], said[index].isEmpty(), distance == null)
                if (distance != null) { words++; if (distance > Talk.RIGHT) unsure += "${line[index]} $distance"; assertTrue("${line[index]} $distance in $line", distance <= Talk.DOUBTFUL) }
            }
        }
        println("$words words of ${lines.size} lines, not right: $unsure")
        assertTrue("$unsure", unsure.size < words / 200)
    }
}
