package com.mujassir.daura.reciteengine

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reference values of docs/features/05-recitation-engine.md, section 19: made with the iPhone's engine. */
class ReferenceTest {
    private fun s(text: String) = Alphabet.sounds(text)

    @Test fun mel() {
        val audio = FloatArray(16000) { (0.5 * sin(2 * PI * 440 * it / 16000) + 0.25 * sin(2 * PI * 1000 * it / 16000)).toFloat() }
        val picture = MelPicture()
        assertEquals(180, picture.draw(audio))
        fun value(band: Int, frame: Int) = picture.values[band * 180 + frame]
        val want = listOf(
            Triple(0, 0, -0.56180f), Triple(10, 90, 1.34874f), Triple(11, 90, 1.43820f), Triple(24, 90, 0.99167f), Triple(25, 90, 1.19061f),
            Triple(40, 90, -0.56180f), Triple(11, 39, 0.37062f), Triple(11, 40, 1.29267f), Triple(11, 139, 1.43690f),
        )
        for ((band, frame, number) in want) assertEquals("band $band, frame $frame", number, value(band, frame), 0.0005f)
        val all = picture.values.take(80 * 180)
        assertEquals(-0.56180f, all.min(), 0.0005f)
        assertEquals(1.43820f, all.max(), 0.0005f)
    }

    @Test fun `the longest picture is quick`() {
        val audio = FloatArray(28 * 16000) { sin(it * 0.1).toFloat() / 2 }
        val picture = MelPicture()
        val best = (1..10).minOf { System.nanoTime().let { from -> picture.draw(audio); (System.nanoTime() - from) / 1e6 } }
        println("28 s of sound: %.1f ms".format(best))
        assertEquals(2880, picture.width)
        assertTrue("$best ms", best < 100)
    }

    @Test fun `mel mirrors the edges`() {
        // Without silence around it, against the plain sum of the definition.
        val audio = FloatArray(1600) { ((it * 7919 % 2001) - 1000) / 1000f }
        val picture = MelPicture()
        assertEquals(10, picture.draw(audio, lead = 0))
        val loud = Array(80) { b -> DoubleArray(10) { t -> slowMel(audio, b, t) } }
        val floor = loud.maxOf { it.max() } - 8
        for (b in 0 until 80) for (t in 0 until 10) assertEquals((maxOf(loud[b][t], floor) + 4) / 4, picture.values[b * 10 + t].toDouble(), 0.0005)
    }

    private fun slowMel(audio: FloatArray, b: Int, t: Int): Double {
        val hz = DoubleArray(82) { (45.245640471924965 * it / 81).let { m -> if (m < 15) m * 200 / 3 else 1000 * Math.exp(ln(6.4) / 27 * (m - 15)) } }
        var sum = 0.0
        for (k in 0..200) {
            val f = k * 40.0
            val weight = maxOf(0.0, minOf((f - hz[b]) / (hz[b + 1] - hz[b]), (hz[b + 2] - f) / (hz[b + 2] - hz[b + 1]))) * 2 / (hz[b + 2] - hz[b])
            if (weight == 0.0) continue
            var re = 0.0
            var im = 0.0
            for (i in 0 until 400) {
                var at = t * 160 - 200 + i
                if (at < 0) at = -at else if (at >= audio.size) at = 2 * audio.size - 2 - at
                val x = audio[at] * (0.5 - 0.5 * Math.cos(2 * PI * i / 400))
                re += x * Math.cos(2 * PI * i * k / 400)
                im -= x * sin(2 * PI * i * k / 400)
            }
            sum += weight * (re * re + im * im)
        }
        return Math.log10(maxOf(sum, 1e-10))
    }

    @Test fun likelihood() {
        val h = Heard(ByteArray(0), FloatArray(0), DoubleArray(1), FloatArray(4 * 43) { ln(1f / 43) }, 4)
        assertEquals(-12.336751, h.likelihood(byteArrayOf(1, 2)), 1e-5)
        assertEquals(-13.435363, h.likelihood(byteArrayOf(1, 1)), 1e-5)
        assertEquals(-15.044801, h.likelihood(byteArrayOf()), 1e-5)
    }

    @Test fun `changes, places and apart`() {
        fun check(a: String, b: String, blocks: String, places: List<Int>, apart: Int) {
            val diff = changes(s(a), s(b))
            assertEquals(blocks, diff.joinToString("; "))
            assertEquals(places, Teacher.places(a.length, b.length, diff).toList())
            assertEquals(apart, apart(s(a), s(b)))
        }
        check("كتب", "كبت", "Equal 0-1 0-1; Insert 1-1 1-2; Equal 1-2 2-3; Delete 2-3 3-3", listOf(0, 2, 3, 3), 2)
        check("سمن", "لسم", "Insert 0-0 0-1; Equal 0-2 1-3; Delete 2-3 3-3", listOf(1, 2, 3, 3), 2)
        check("بتثج", "جثتب", "Insert 0-0 0-1; Replace 0-1 1-2; Equal 1-2 2-3; Replace 2-3 3-4; Delete 3-4 4-4", listOf(1, 2, 3, 4, 4), 4)
    }

    @Test fun `apart with kept rows is the same as from the start`() {
        val random = java.util.Random(5)
        repeat(200) {
            val heard = ByteArray(random.nextInt(12)) { (1 + random.nextInt(4)).toByte() }
            val kept = Apart(heard)
            repeat(20) {
                val list = ByteArray(random.nextInt(14)) { (1 + random.nextInt(4)).toByte() }
                kept.clear()
                for (sound in list) kept.add(sound)
                val n = heard.size
                val slow = if (n == 0) { if (list.isEmpty()) 0 else 1 } else
                    minOf(distance(list, heard), (maxOf(0, n - 4)..minOf(list.size, n + 1)).minOfOrNull { distance(list.copyOf(it), heard) + 1 } ?: 99)
                assertEquals(slow, kept.count())
            }
        }
    }

    private fun distance(a: ByteArray, b: ByteArray): Int {
        var row = IntArray(b.size + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.size + 1)
            next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(row[j] + if (a[i] == b[j]) 0 else 1, row[j + 1] + 1, next[j] + 1)
            row = next
        }
        return row[b.size]
    }

    @Test fun passage() {
        val passage = Passage(surah(112), 0)
        assertEquals(9, passage.intro)
        assertEquals(24, passage.count)
        assertArrayEquals(intArrayOf(5, 9, 13, 15, 19, 24), passage.stops)
        val phrase = passage.phrase(9, 13)
        assertEquals(20, phrase.sounds.size)
        assertEquals(listOf(0 to 3, 3 to 7, 7 to 14, 14 to 20), phrase.starts.zip(phrase.ends))
        assertEquals(
            listOf("Shadda 7-9 2 2 None", "Madd 10-12 2 2 Natural", "Qalqalah 19-20 3 0 None"),
            phrase.points.map { "${it.kind} ${it.s}-${it.e} ${it.word} ${it.golden} ${it.rule}" },
        )
        for (a in 0 until 24) for (b in a..24) assertArrayEquals(brief(passage.phrase(a, b).sounds), passage.sounds(a, b))
    }

    @Test fun `no sounds file loses a sound or points nowhere`() {
        var words = 0
        for (number in 1..114) {
            val surah = surah(number)
            words += surah.words
            assertEquals(surah.words, surah.forms.size)
            assertEquals(surah.ayat.size, surah.joins.size)
            assertEquals(9, surah.opening.size)
            for (four in surah.forms + surah.opening + surah.joins) {
                assertEquals(4, four.size)
                assertTrue(four.all { it in surah.pieces.indices })
            }
            // Form 0 alone, 1 with a word after it, 2 with one before it, 3 with both. An idgham counts for the word before
            // it (-1), and a shadda may go on into the next word: only where there is such a word.
            for (four in surah.forms) four.forEachIndexed { form, number ->
                val piece = surah.pieces[number]
                for (p in piece.points) {
                    assertTrue(p.kind != PointKind.Madd || p.rule != Madd.None)
                    assertTrue(p.word == 0 || p.word == -1 && form >= 2)
                    assertTrue(p.s in 0..p.e && (p.e <= piece.sounds.size || form % 2 == 1))
                }
            }
        }
        assertEquals(77433, words)
        // Every sign in a piece is in the alphabet: read as plain text, so that nothing is skipped on the way.
        val piece = Regex("""\["([^"\[\],]*)",\s*\[""")
        for (file in sounds.listFiles()!!.filter { it.name.endsWith(".json") }) {
            val text = file.readText().substringAfter("\"pieces\"")
            assertTrue(file.name, piece.findAll(text).count() > 0)
            for (match in piece.findAll(text)) match.groupValues[1].codePoints().forEach { assertTrue("${file.name} %x".format(it), Alphabet.knows(it)) }
        }
    }

    @Test fun alphabet() {
        assertEquals(42, Alphabet.points.size)
        assertEquals(42, Alphabet.points.distinct().size)
        assertEquals(29, Alphabet.sounds("ا")[0].toInt())
        assertEquals(28, Alphabet.sounds("ي")[0].toInt())
        assertEquals(42, Alphabet.sounds("\u0619")[0].toInt())
        assertEquals("كَ", Alphabet.text(Alphabet.sounds("كَ x")))
    }

    @Test fun `some ayat by themselves`() {
        val some = surah(112).only(listOf(3, 2))
        assertEquals(listOf(4, 2), some.ayat.map { it.size })
        assertArrayEquals(Passage(surah(112), 2).phrase(9, 13).sounds, Passage(some, 0).phrase(9, 13).sounds)
        assertEquals(5, Passage(surah(1).only(1), 0).intro)
        assertEquals(9, Passage(surah(1).only(2), 0).intro)
    }

    @Test fun rules() {
        assertEquals(19, Rule.entries.size)
        assertEquals(15, Rule.tajweed.size)
        assertEquals(Rule.IdghamGhunnah, Rule.of("idghamGhunnah"))
        for (rule in Rule.entries) assertEquals(rule.name.replaceFirstChar { it.lowercase() }, rule.key)
    }
}
