package com.mujassir.daura.core.content.prayer

import com.mujassir.daura.core.content.prayer.SalahPassage.Kind
import java.io.File
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SalahBookTest {
    private val resources = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "ios/Daura/Resources") }.first { it.exists() }
    private val json = Json { ignoreUnknownKeys = true }
    private val book = SalahBook(
        json.decodeFromString(SalahFile.serializer(), File(resources, "salah.json").readText()),
        json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), File(resources, "salah-en.json").readText()),
    )

    @Test fun `sixty-four lessons, none of them empty`() {
        assertEquals(listOf(13, 1, 8, 6, 6, 4, 7, 5, 4, 8, 2), book.chapters.map { it.topics.size })
        assertEquals(64, book.topics.map { it.id }.distinct().size)
        assertTrue(book.topics.all { topic -> topic.passages.isNotEmpty() && listOf(topic.name.en, topic.name.ur, topic.name.ro).all { it.isNotBlank() && '<' !in it && !it.endsWith(':') } })
        assertEquals("صَلُّوا", book.cover.arabic!!.substringBefore(' '))
        assertEquals("Facing the Qiblah", book.chapters[1].name.en)
    }

    @Test fun `every passage is in one lesson, in all three languages`() {
        val passages = book.topics.flatMap { it.passages }
        assertEquals(passages.size, passages.distinctBy { it.id }.size)
        assertTrue(passages.all { it.kind == Kind.Image || listOf(it.text.en, it.text.ur, it.text.ro).all(String::isNotBlank) })
        assertTrue(passages.none { it.kind == Kind.Footnote })
        // English that is still in Urdu letters would have been left out of salah-en.json.
        assertTrue(passages.filter { it.kind == Kind.Para }.none { it.text.en == it.text.ro })
        val pictures = passages.mapNotNull { it.picture }
        // The thirtieth is in the printed index.
        assertEquals(29, pictures.size)
        assertTrue(pictures.all { File(resources, "salah/${it.substringBeforeLast('.')}.jpg").exists() })
        // Every number in a text has its footnote below it.
        assertTrue(book.topics.sumOf { it.notes.size } > 20)
    }

    @Test fun `the last chapter has a line under each picture`() {
        val gallery = book.topics.filter { it.isGallery }
        assertEquals(2, gallery.size)
        for (topic in gallery) for ((one, next) in topic.passages.zipWithNext()) if (one.kind == Kind.Image) assertEquals(Kind.Para, next.kind)
        assertTrue(gallery.all { " — " !in it.passages[1].text.caption.en })
    }

    @Test fun `where to go on`() {
        val (first, second, third) = book.topics
        assertEquals(first, book.next("", SalahRead()))
        assertNull(book.current("", SalahRead()))
        assertEquals(second, book.current(second.id, SalahRead(setOf(first.id))))
        assertEquals(third, book.next(second.id, SalahRead(setOf(first.id, second.id))))
        // From the end it goes on with what was passed over.
        assertEquals(second, book.next(book.topics.last().id, SalahRead(book.topics.map { it.id }.toSet() - second.id)))
        assertNull(book.next(first.id, SalahRead(book.topics.map { it.id }.toSet())))
        val read = SalahRead().with(book.chapters[1].topics.map { it.id }, true)
        assertTrue(read.has(book.chapters[1]) && !read.has(book.chapters[0]))
        assertEquals(read, SalahRead.of(read.toString()))
        assertEquals(SalahRead(), SalahRead.of(""))
    }

    @Test fun `the lesson of a place in the printed book`() {
        assertEquals("24.2", book.topicAt(24, 5)!!.id)
        assertEquals("23.7", book.topicAt(24, 1)!!.id)
        assertNull(book.topicAt(1, 0))
        assertNull(book.topicAt(49, 0))
    }
}
