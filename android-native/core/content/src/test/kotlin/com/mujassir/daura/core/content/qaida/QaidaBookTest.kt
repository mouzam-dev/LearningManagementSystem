package com.mujassir.daura.core.content.qaida

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The book against the iPhone app's own data and the reference values of document 03. */
class QaidaBookTest {
    private val book = QaidaBook(Json { ignoreUnknownKeys = true }.decodeFromString(ListSerializer(QaidaMark.serializer()), File("../../../ios/Daura/Resources/qaida-marks.json").readText()))

    @Test fun counts() {
        assertEquals(1384, book.marks.size)
        assertEquals(1136, book.all.size)
        assertEquals(304, book.all.count { it.isPhrase })
        assertEquals(22, book.onPage(1).size)
    }

    /** Made from the file with the iPhone app's rule: saved lessons are found by these. */
    @Test fun ids() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            val again = QaidaBook(book.marks.map { it.copy() })
            val hash = MessageDigest.getInstance("SHA-256").digest(again.marks.joinToString("\n") { it.id }.toByteArray()).joinToString("") { "%02x".format(Locale.ROOT, it) }
            assertEquals("ed0ee03986509ef10313fb0a2cb1a850113fe89c0507b35552bc314eada3c0cb", hash)
        } finally { Locale.setDefault(before) }
        assertEquals("1-5.0-ا", QaidaMark("lesson-01-x", 1, 5.0, 6.0, "ا", emptyList()).id)
        assertEquals("1-30.45-ا", QaidaMark("lesson-01-x", 1, 30.45, 31.0, "ا", emptyList()).id)
        assertEquals(1384, book.marks.mapTo(HashSet()) { it.id }.size)
    }

    @Test fun rangesAndPlaces() {
        val a = book.all[70]
        val b = book.all[82]
        assertEquals(book.all.subList(70, 83), book.range(a.id, b.id))
        assertEquals(book.range(a.id, b.id), book.range(b.id, a.id))
        assertTrue(book.range("nothing", b.id).isEmpty())
        assertEquals(70, book.place(a.id))
        assertNull(book.place("nothing"))
        val title = book.marks.first { !it.practisable }
        assertTrue(book.order(book.all[book.place(title.id)!!].id)!! > book.order(title.id)!!)
        assertEquals(book.all.lastIndex, book.place(book.marks.last { !it.practisable }.id).also { assertTrue(it!! <= book.all.lastIndex) }?.let { book.all.lastIndex })
    }

    @Test fun lessons() {
        assertEquals(27, book.lessons().size)
        assertEquals("Joined letters", book.lessonOn(6)?.english)
        assertEquals("Name of Allah", book.lessonOn(27)?.english)
        assertNull(book.lessonOn(0))
        assertEquals(listOf(17, 20, 22, 23, 24, 26, 27), (1..27).filterNot(book::checkable))
        assertEquals(1136, book.items.values.sumOf { it.size })
        // The order of the recording is the order of the book.
        assertEquals(book.numbers.sorted(), book.numbers)
    }

    private fun QaidaBook.lessons() = QaidaBook.lessons.filter { inLesson(it.number).isNotEmpty() }

    @Test fun words() {
        assertEquals("1 letter", QaidaBook.describe(book.all.take(1)))
        val joined = book.items.getValue(2).filterNot { it.isPhrase }
        assertEquals("2 words", QaidaBook.describe(joined.take(2)))
        assertEquals("2 words · 1 phrase", QaidaBook.describe(joined.take(2) + book.all.first { it.isPhrase }))
        assertEquals("", QaidaBook.describe(emptyList()))
        assertEquals(1, QaidaBook.minutes(emptyList()))
        assertTrue(QaidaBook.minutes(book.all.take(30), 3) > QaidaBook.minutes(book.all.take(30), 1))
        val word = book.marks.first { it.label == "lesson 2, part 3" }
        assertEquals("Word 3", word.title)
        assertEquals("Page 3, Word 3", word.place)
        assertEquals("letter", book.all[0].place.substringAfter(", ").substringBefore(' '))
    }

    @Test fun glyphs() {
        // A black rule along the top goes, a stroke in the middle stays.
        val width = 60; val height = 40
        val pixels = IntArray(width * height) { -1 }
        for (y in 1..3) for (x in 0 until width) pixels[y * width + x] = 0xFF000000.toInt()
        for (y in 15..25) for (x in 25..35) pixels[y * width + x] = 0xFF000000.toInt()
        QaidaGlyph.withoutLines(pixels, width, height)
        assertTrue((0 until width).all { pixels[2 * width + it] == -1 })
        assertEquals(0xFF000000.toInt(), pixels[20 * width + 30])
        val large = QaidaGlyph.enlarged(pixels, width, height)
        assertEquals(width * height * 9, large.size)
        assertEquals(-1, large[0])
        assertEquals(0xFF000000.toInt(), large[60 * 180 + 90])
        assertArrayEquals(intArrayOf(60, 86, 60, 88), QaidaGlyph.place(listOf(120, 173, 240, 347), 600, 869))
        assertNull(QaidaGlyph.place(listOf(5, 5, 5, 5), 1200, 1738))
        assertFalse(book.marks.any { mark -> mark.boxes.any { QaidaGlyph.place(it, 1200, 1738) == null } })
    }
}
