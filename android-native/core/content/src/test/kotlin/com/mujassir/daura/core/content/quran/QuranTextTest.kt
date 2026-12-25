package com.mujassir.daura.core.content.quran

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The compact files against the iPhone app's own, and the reference values of document 02. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class QuranTextTest {
    private val content = QuranContent(ContentFiles(ApplicationProvider.getApplicationContext()), CoroutineScope(Dispatchers.Default))
    private val text = runBlocking { content.text() }
    private fun source(name: String) = Json.parseToJsonElement(File("../../../ios/Daura/Resources/$name").readText()).jsonObject
    private fun JsonObject.strings(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.rows(key: String) = getValue(key).jsonArray.map { row -> (row as JsonArray).map { it.jsonPrimitive.int } }

    @Test fun `counts and first words`() {
        assertEquals(114, text.chapters.size)
        assertEquals(6236, text.verseCount)
        assertEquals(83_668, text.wordCount)
        assertEquals("1:1", text.key(text.verseOfWord(1)))
        assertEquals("1:1", text.key(text.verseOfWord(5)))
        assertEquals("2:1", text.key(text.verseOfWord(37)))
        assertEquals("114:6", text.key(text.verseOfWord(83_665)))
        assertEquals(83_668, text.lastWord(6235))
        assertEquals("Al-Baqarah 2:255", text.reference(text.verse("2:255")!!))
        assertNull(text.verse(2, 287))
        assertNull(text.verse(115, 1))
        assertEquals(6236, text.chapters.sumOf { it.ayat })
        assertEquals(28, text.chapters.count { it.inMadinah })
    }

    @Test fun `surah names in Urdu`() {
        val expected = mapOf(2 to "سورۃ البقرہ", 6 to "سورۃ الانعام", 18 to "سورۃ الکہف", 20 to "سورۃ طٰہٰ", 36 to "سورۃ یٰسٓ", 87 to "سورۃ الاعلیٰ", 112 to "سورۃ الاخلاص")
        for ((surah, name) in expected) assertEquals(name, text.chapter(surah)!!.urdu)
        assertEquals("سورۃ البقرہ · آیت 153", text.chapter(2)!!.inUrdu(153))
        // None keeps a letter that Urdu writes differently.
        for (chapter in text.chapters) assertTrue(chapter.urdu, chapter.urdu.none { it in "ةهيىكأإ" })
    }

    @Test fun `every word and row is as in the shared files`() = runBlocking {
        val file = source("mushaf-text.json")
        file.strings("words").forEachIndexed { index, word -> assertEquals(word.replace(' ', '\u00A0'), text.word(index + 1)) }
        file.rows("verses").forEachIndexed { verse, (surah, ayah, first) ->
            assertEquals(listOf(surah, ayah, first), listOf(text.surahOf(verse), text.ayahOf(verse), text.firstWord(verse)))
            assertEquals(verse, text.verse(surah, ayah))
        }
        // The space before a pause mark is only kept from breaking on the screen.
        assertTrue(text.verses.none { '\u00A0' in text.copied(it) || '\u00A0' in text.plain(it) })
        val words = source("mushaf-madinah-words.json")
        val madinah = content.madinah()
        words.strings("hafs").forEachIndexed { index, word -> assertEquals(word.replace(' ', '\u00A0'), madinah.hafs(index + 1)) }
        words.strings("glyphs").forEachIndexed { index, word -> assertEquals(word, madinah.glyph(index + 1)) }
        for (kind in MushafKind.entries) {
            val layout = content.layout(kind)
            val rows = source("mushaf-${kind.key}.json").rows("rows").groupBy { it[0] }
            assertEquals(kind.pages, layout.pages)
            for (page in 1..layout.pages) assertEquals(
                rows.getValue(page).map { listOf(it[2], it[3], it[4], it[5], it[6]) },
                layout.lines(page).map { listOf(it.kind.ordinal, if (it.centered) 1 else 0, it.first, it.last, it.surah) },
            )
            // Every word once, in order.
            assertEquals((1..83_668).toList(), (1..layout.pages).flatMap { page -> layout.lines(page).flatMap { it.words } })
        }
    }

    @Test fun `finds pages`() = runBlocking {
        val expected = mapOf(MushafKind.Fifteen to 293, MushafKind.Sixteen to 264, MushafKind.Madinah to 293)
        for ((kind, page) in expected) assertEquals(page, content.layout(kind).pageOfSurah(18))
        val madinah = content.layout(MushafKind.Madinah)
        // An-Nisa has its title at the foot of the page before its first ayah.
        assertEquals(76, madinah.pageOfSurah(4))
        assertEquals(77, madinah.pageOfWord(text.firstWord(text.verse(4, 1)!!)))
        for (page in 1..madinah.pages) assertEquals(page, madinah.pageOfWord(madinah.firstWord(page)))
        for (kind in MushafKind.entries) {
            val layout = content.layout(kind)
            assertTrue(layout.isShort(1) && layout.isShort(2) && !layout.isShort(3))
            for (page in 1..layout.pages) assertTrue(text.firstWord(layout.firstVerse(page, text)) >= layout.firstWord(page) || page == layout.pages)
        }
        assertEquals(15, text.juzOf(text.verse(18, 1)!!))
        assertEquals(30, text.juzOf(6235))
        assertEquals(1, text.juzOf(0))
    }

    @Test fun `positions in the four ayat counted differently`() {
        val split = text.verse(2, 181)!!
        assertEquals("بَعْدَ", text.words(split)[text.wordAt(split, 3, Script.IndoPak) - 1])
        assertEquals("سَمِعَهٗ", text.words(split)[text.wordAt(split, 4, Script.IndoPak) - 1])
        assertEquals(14, text.wordAt(split, 13, Script.Uthmani))
        assertEquals(4, text.wordAt(split, 4, Script.Madinah))
        val joined = text.verse(37, 130)!!
        assertEquals(3, text.wordAt(joined, 4, Script.IndoPak))
        assertEquals(4, text.wordAt(joined, 4, Script.Uthmani))
        assertEquals(text.lastWord(joined) - 1, text.wordId(joined, 4))
        val other = text.verses.filter { text.words(it).size - 1 != text.uthmani(it).size }
        assertEquals(listOf(joined), other)
        assertEquals(listOf("سَلَـٰمٌ", "عَلَىٰٓ", "إِلْ", "يَاسِينَ"), text.spelled(text.uthmani(joined), joined))
        assertEquals("قُلْ", text.spelled(text.uthmani(text.verse(112, 1)!!), text.verse(112, 1)!!).first())
    }

    @Test fun search() = runBlocking {
        val search = content.search()
        assertEquals("1:1", text.key(search.ayat("الرحمن").first()))
        assertEquals(QuranSearch.LIMIT, search.ayat("الله").size)
        // Written without its long alef in the Qur'an.
        assertTrue(text.verse(1, 2)!! in search.ayat("العالمين"))
        assertTrue(search.ayat("mercy").isEmpty())
        assertTrue(search.ayat("ا").isEmpty())
        assertEquals(listOf(QuranSearch.Jump.Ayah(text.verse(2, 255)!!)), search.jumps("2:255", 610))
        assertEquals(listOf(QuranSearch.Jump.Ayah(text.verse(2, 255)!!)), search.jumps("٢:٢٥٥", 610))
        assertTrue(search.jumps("2:300", 610).isEmpty())
        assertTrue(search.jumps("700", 610).isEmpty())
        assertEquals(listOf(QuranSearch.Jump.Page(18), QuranSearch.Jump.Surah(text.chapter(18)!!, false)), search.jumps("18", 610))
        assertEquals(listOf(QuranSearch.Jump.Surah(text.chapter(18)!!, false)), search.jumps("18", 0))
        assertEquals(7, search.jumps("al", 610).size)
        for (typed in listOf("cow", "baqarah", "2", "البقرة", "البقره")) assertTrue(typed, search.surahs(typed).any { it.id == 2 })
        assertEquals(listOf(1), search.surahs("الفاتحه").map { it.id })
    }
}
