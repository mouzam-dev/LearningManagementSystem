package com.mujassir.daura.core.content.prayer

import com.mujassir.daura.core.content.arabic.ArabicSound
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnHadithTest {
    private val resources = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "ios/Daura/Resources") }.first { it.exists() }
    private fun read(book: LearnBook) = Json { ignoreUnknownKeys = true }.decodeFromString(LearnDuas.serializer(), File(resources, book.file).readText())
    private val hadith = read(LearnBook.Hadith)

    @Test fun `every hadith is sahih or hasan, and has its book, its teller and its sound`() {
        assertEquals(100, hadith.duas.map { it.id }.distinct().size)
        assertEquals(hadith.duas, hadith.sets.flatMap { hadith.of(it.id) })
        assertTrue(hadith.sets.all { hadith.of(it.id).size >= 5 })
        // Both books are searched by id.
        assertTrue(read(LearnBook.Duas).duas.none { hadith.dua(it.id) != null })
        for (one in hadith.duas) {
            assertTrue(one.id, one.strength in listOf("Sahih", "Hasan") && one.quran == null && one.lines.size == 1 && one.source.size == 1 && one.`when`.ur.isNotEmpty())
            for (voice in DuaVoice.entries) assertTrue(one.id, File(resources, ArabicSound.asset(one.sound(0, voice, LearnBook.Hadith).audio!!)!!).length() > 5_000)
        }
        // The strongest first in each set.
        for (set in hadith.sets) hadith.of(set.id).map { if (it.isInSahihCollection) 0 else if (it.strength == "Sahih") 1 else 2 }.let { assertEquals(set.id, it.sorted(), it) }
    }

    @Test fun `finding a hadith in any of the languages`() {
        for (query in listOf("intentions", "niyyaton", "نیتوں", "انما الاعمال بالنيات", "innamal", "Bukhari 1")) assertTrue(query, hadith.find(query).any { it.id == "intentions" })
    }
}
