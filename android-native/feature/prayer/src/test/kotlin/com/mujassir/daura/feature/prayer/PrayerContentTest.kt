package com.mujassir.daura.feature.prayer

import com.mujassir.daura.core.data.json.DauraJson
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerContentTest {
    private val resources = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "ios/Daura/Resources") }.first { it.exists() }
    private val duas = DauraJson.decodeFromString(ListSerializer(Dua.serializer()), File(resources, "duas.json").readText())
    private val book = DauraJson.decodeFromString(SalahBook.serializer(), File(resources, "salah.json").readText())

    @Test fun `every dua has a chip`() {
        assertEquals(listOf(4, 3, 2, 3, 3, 1, 2, 2, 2), Dua.categories.map { duas.search("", it).size })
        assertEquals(22, duas.search("", null).size)
        assertEquals(22, duas.map { it.title }.distinct().size)
        assertEquals(2, duas.count { it.times != null })
    }

    @Test fun `search looks in title and meaning, inside the category`() {
        assertTrue(duas.search("EATING ", null).isNotEmpty())
        assertEquals(emptyList<Dua>(), duas.search("eating", "Travel"))
        val dua = duas.first()
        assertEquals("${dua.title}\n\n${dua.arabic}\n\n${dua.meaning}\n— ${dua.source}", dua.shared)
    }

    @Test fun `the prayer book opens whole`() {
        assertEquals(11, book.chapters.size)
        val blocks = book.chapters.map(book::blocks)
        assertTrue(blocks.all { it.isNotEmpty() })
        assertEquals(book.pages.getValue("15").roman.last(), blocks[1].last())
        assertEquals(book.pages.getValue("15").roman.first(), blocks[2].first())
        val all = book.pages.values.flatMap { it.roman }
        val pictures = all.mapNotNull { it.file }
        assertEquals(30, pictures.size)
        assertTrue(pictures.all { File(resources, "salah/${it.substringBeforeLast('.')}.jpg").exists() })
        assertFalse(all.any { block -> listOfNotNull(block.ur, block.ar, block.roman).any { '<' in plain(it) } })
    }

    @Test fun `the countdown`() {
        assertEquals("1:23:45", countdown(5025))
        assertEquals("0:00:00", countdown(0))
        assertEquals("in 1 hour 23 minutes", spoken(5025))
    }
}
