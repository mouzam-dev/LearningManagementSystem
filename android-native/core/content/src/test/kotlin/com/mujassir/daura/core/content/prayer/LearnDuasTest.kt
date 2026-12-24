package com.mujassir.daura.core.content.prayer

import com.mujassir.daura.core.content.arabic.ArabicSound
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnDuasTest {
    private val resources = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "ios/Daura/Resources") }.first { it.exists() }
    private val duas = Json { ignoreUnknownKeys = true }.decodeFromString(LearnDuas.serializer(), File(resources, "learn-duas.json").readText())

    @Test fun `eighty duas, each in a set, with its source and its sound`() {
        assertEquals(80, duas.duas.map { it.id }.distinct().size)
        assertEquals(19, duas.sets.size)
        assertEquals(duas.duas, duas.sets.flatMap { duas.of(it.id) })
        assertEquals(54, duas.of(LearnDuas.QURAN).size)
        assertTrue(duas.duas.none { ',' in it.id || it.id.isEmpty() })
        for (dua in duas.duas) {
            assertTrue(dua.id, dua.lines.isNotEmpty() && dua.source.isNotEmpty() && dua.sourceUr.size == dua.source.size && dua.gradesUr.size == dua.grades.size && dua.gradesRo.size == dua.grades.size)
            for (index in dua.lines.indices) for (voice in DuaVoice.entries) {
                val sound = dua.sound(index, voice)
                // The Qur'an is only ever a reciter's; the rest comes with the app.
                if (dua.quran != null) { assertNull(sound.audio); assertEquals(listOf(dua.quran), sound.quran) }
                else assertTrue(sound.audio, File(resources, ArabicSound.asset(sound.audio!!)!!).exists())
            }
        }
        // Several parts of an ayah would all play the whole of it.
        assertTrue(duas.of(LearnDuas.QURAN).all { it.lines.size == 1 })
    }

    @Test fun `finding a dua in any of the languages`() {
        fun find(query: String) = duas.find(query).map { it.id }
        assertEquals("morning", find("in the morning").first())
        assertTrue("morning" in find("subah ki dua") && "morning" in find("صبح کی دعا"))
        // Without vowels, as on a keyboard, and without the marks over Latin letters.
        assertTrue("morning" in find("اللهم بك اصبحنا") && "morning" in find("allahumma bika asbahna"))
        assertTrue(find("ربنا").size > 15)
        assertTrue(find("Muslim 1342").contains("riding"))
        assertEquals(emptyList<String>(), find("xyzzy"))
    }

    @Test fun `where to go on, and what is shared`() {
        val (first, second) = duas.duas
        assertEquals(first, duas.next("", SalahRead()))
        assertNull(duas.current("", SalahRead()))
        assertEquals(second, duas.current(first.id, SalahRead(setOf(first.id))))
        assertNull(duas.next("", SalahRead(duas.duas.map { it.id }.toSet())))
        assertEquals("1.1", duas.number(first))
        assertEquals(listOf("In the morning", first.lines[0].ar + "\n" + first.lines[0].en, "— Tirmidhi 3391"), first.shared(SalahLanguage.English).split("\n\n"))
    }
}
