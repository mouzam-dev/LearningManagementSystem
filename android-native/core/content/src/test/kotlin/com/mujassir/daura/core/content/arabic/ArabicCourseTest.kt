package com.mujassir.daura.core.content.arabic

import java.io.File
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of Learn Arabic, with the course the iPhone app has. */
class ArabicCourseTest {
    @Serializable private class Whole(val lessons: List<ArabicLesson>)
    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val folder = File("../../../ios/Daura/Resources/arabic")
        val course = ArabicCourse(json.decodeFromString(ListSerializer(ArabicUnit.serializer()), folder.resolve("index.json").readText()))
        val lessons = course.units.associate { it.id to json.decodeFromString(Whole.serializer(), folder.resolve("${it.id}.json").readText()).lessons }
        val search by lazy { ArabicSearch.of(course) { lessons.getValue(it) } }
    }
    private val day = LocalDate.of(2026, 12, 23)

    @Test fun `the whole course is there`() {
        val all = lessons.values.flatten()
        assertEquals(listOf(1, 2, 3, 4), course.books)
        assertEquals(65, course.units.size)
        assertEquals(588, all.size)
        assertEquals(2993, all.sumOf { it.dialogue.size })
        assertEquals(8169, all.sumOf { it.words.size })
        assertEquals(2662, all.sumOf { it.quiz.size })
        assertTrue(all.all { lesson -> lesson.quiz.isNotEmpty() && lesson.quiz.all { it.options.size == 4 && it.answer in 0..3 && it.options.distinct().size == 4 } })
        for (unit in course.units) assertEquals(unit.lessons.map { listOf(it.n, it.lines, it.words, it.questions) },
            lessons.getValue(unit.id).map { listOf(it.n, it.dialogue.size, it.words.size, it.quiz.size) })
    }

    @Test fun `every line has a sound, and the clips that come with the app are there`() {
        val lines = lessons.values.flatten().flatMap { it.dialogue + it.words }
        assertTrue(lines.all { it.audio != null || it.quran != null })
        val own = lines.mapNotNull { line -> line.audio?.let(ArabicSound::asset) }
        assertTrue(own.isNotEmpty() && own.all { folder.parentFile!!.resolve(it).exists() })
        assertEquals("https://duare-shariye.fly.dev/learn-arabic/audio/b1u01-1.mp3", ArabicSound.address("b1u01-1"))
        assertEquals("https://audio.mujassir.com/arabic/b1u01/x.mp3", ArabicSound.address("b1u01/x"))
        assertEquals("b1u01-x.mp3", ArabicSound.file("b1u01/x"))
        // Two clips never share a file.
        val names = lines.mapNotNull { it.audio }.toSet()
        assertEquals(names.size, names.mapTo(HashSet(), ArabicSound::file).size)
    }

    @Test fun `every meaning is there in Urdu letters`() {
        val all = lessons.values.flatten()
        val words = course.units.map { it.title } + all.flatMap { lesson -> listOf(lesson.title, lesson.intro) + lesson.quiz.map { it.q } + (lesson.dialogue + lesson.words).map { it.meaning } }
        assertTrue(words.all { !it.urdu.isNullOrBlank() })
        // The Arabic words in it are marked in pairs.
        assertTrue(words.all { word -> word.urdu!!.filter { it in "{}" }.chunked(2).all { it == "{}" } })
        val questions = all.flatMap { it.quiz }
        assertTrue(questions.all { it.urduOptions == null || it.urduOptions!!.size == it.options.size })
        // What is not in Urdu letters is Arabic: no option is left in Latin letters.
        assertTrue(questions.all { question -> question.options.indices.all { question.urdu(it) != null || question.options[it].none { letter -> letter in 'a'..'z' } } })
        val question = ArabicQuestion(ArabicWords("", ""), listOf("Fine / Theek", "بخير"), 0, listOf("ٹھیک", null))
        assertEquals(listOf("Fine", "بخير", "ٹھیک", null, null), listOf(question.english(0), question.english(1), question.urdu(0), question.urdu(1), question.urdu(9)))
    }

    @Test fun `who says which line`() {
        val all = lessons.values.flatten().map { it.dialogue }.filter { it.isNotEmpty() }
        assertEquals(32, all.count(ArabicRoles::canShare))
        fun line(part: ArabicPart?) = ArabicLine("", "", "", part = part)
        val parts = listOf(ArabicPart.Male, ArabicPart.Female, ArabicPart.Everyone, null).map(::line)
        assertEquals(List(4) { ArabicPart.Everyone }, parts.map(ArabicRoles.Myself::speaker))
        assertEquals(listOf(null, ArabicPart.Female, ArabicPart.Female, null), parts.map(ArabicRoles.Part(ArabicPart.Female)::speaker))
        assertEquals(parts.map { it.part }, parts.map(ArabicRoles.Partners::speaker))
    }

    @Test fun `a turn ends when the voice does`() {
        val line = "السَّلامُ عَلَيْكُمْ"
        /** Seconds until it says the line is done, for a voice between [from] and [to]. */
        fun ends(from: Double, to: Double, voice: Double = -24.0, room: Double = -58.0, until: Double = 12.0): Double? {
            val turn = ArabicTurnTaking(line)
            var time = 0.0
            while (time < until) { time += 0.04; if (turn.hear(if (time > from && time < to) voice else room, 0.04)) return time }
            return null
        }
        assertEquals(3.1, ends(1.0, 2.0)!!, 0.1)
        // Only part of the line: it waits longer.
        assertEquals(1.4 + 2.4, ends(1.0, 1.4)!!, 0.1)
        // A knock, silence, and a loud room are not a voice.
        assertNull(ends(1.0, 1.15))
        assertNull(ends(0.0, 0.0))
        assertNull(ends(0.0, 0.0, room = -35.0))
        assertNull(ends(0.0, 0.0, room = -100.0))
        // Speaking at once, and in a loud room.
        assertEquals(2.1, ends(0.0, 1.0)!!, 0.1)
        assertEquals(6.1, ends(4.0, 5.0, voice = -14.0, room = -40.0)!!, 0.2)
        assertEquals(0.6, ArabicTurnTaking("").expected, 0.0)
    }

    @Test fun scores() {
        assertEquals(listOf(0, 33, 67, 100, 0), listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3, 0 to 0).map { (right, all) -> ArabicScore.percent(right, all) })
        assertEquals(listOf(0, 1, 1, 2, 2, 3, 3), listOf(null, 0, 59, 60, 89, 90, 100).map(ArabicScore::stars))
        val place = ArabicPlace("b1u01", 1)
        val progress = ArabicProgress().record(80, place, day).record(40, place, day).record(60, ArabicPlace("b1u01", 0), day)
        // The best one stays.
        assertEquals(mapOf("b1u01-1" to 80, "b1u01-test" to 60), progress.scores)
        assertEquals(4, progress.stars)
        assertEquals(setOf("2026-12-23"), progress.days)
        assertTrue(progress.isDone(place))
        val unit = course.unit("b1u01")!!
        assertEquals(1, progress.done(unit))
        assertEquals(unit.lessons.first().words, progress.words(course.units))
        assertEquals(ArabicPlace("b1u01", 2), progress.next(unit))
    }

    @Test fun `a streak stands until today is over`() {
        fun streak(vararg ago: Long) = ArabicProgress(days = ago.mapTo(HashSet()) { day.minusDays(it).toString() }).streak(day)
        assertEquals(listOf(0, 1, 3, 2, 0), listOf(streak(), streak(0), streak(0, 1, 2, 4), streak(1, 2), streak(2, 3)))
    }

    @Test fun `where it goes on`() {
        val first = course.units.first()
        val last = ArabicPlace(first.id, first.lessons.last().n)
        val test = ArabicPlace(first.id, 0)
        assertEquals(ArabicPlace(first.id, 2), course.next(ArabicPlace(first.id, 1)))
        assertEquals(test, course.next(last))
        assertEquals(ArabicPlace(course.units[1].id, 1), course.next(test))
        assertNull(course.next(ArabicPlace(course.units.last().id, 0)))
        assertNull(course.next(ArabicPlace("gone", 1)))

        assertEquals(ArabicPlace("b1u01", 1), ArabicProgress().resume(course))
        assertEquals(last, ArabicProgress(last = last).resume(course))
        assertEquals(test, ArabicProgress(last = last).record(60, last, day).resume(course))
        assertEquals(ArabicPlace("b1u01", 1), ArabicProgress(last = ArabicPlace("gone", 3)).resume(course))
        val end = ArabicPlace(course.units.last().id, 0)
        assertEquals(end, ArabicProgress(last = end).record(100, end, day).resume(course))
    }

    @Test fun questions() {
        val unit = lessons.getValue("b1u01")
        val own = ArabicCourse.questions(unit, ArabicPlace("b1u01", 2), Random(1))
        assertEquals(unit.first { it.n == 2 }.quiz.toSet(), own.toSet())
        val test = ArabicCourse.questions(unit, ArabicPlace("b1u01", 0), Random(1))
        assertEquals(10, test.size)
        assertEquals(10, test.toSet().size)
        assertTrue(unit.flatMap { it.quiz }.containsAll(test))
    }

    @Test fun `search in every way of writing`() {
        assertEquals("السلام عليكم", ArabicSearch.plain("السَّلامُ عَلَيْكُم"))
        assertEquals("as-salamu alaykum", ArabicSearch.plain("as-salāmu ʿalaykum"))
        assertEquals(ArabicSearch.plain("الى مدرسه"), ArabicSearch.plain("إلى مدرسة"))
        assertEquals(11_815, search.hits.size)
        for (query in listOf("السلام عليكم", "salamu", "peace be upon you", "kitaab")) assertTrue(query, search.find(query).isNotEmpty())
        // In Urdu letters, and Arabic as an Urdu keyboard writes it.
        for (query in listOf("ٹھیک", "کتاب", "مدرسہ")) assertTrue(query, search.find(query).isNotEmpty())
        assertEquals(ArabicSearch.plain("كتابي"), ArabicSearch.plain("کتابی"))
        assertEquals(80, search.find("a").size)
        assertTrue(search.find("  ").isEmpty() && search.find("zzzz").isEmpty())
    }

    /** The names are the iPhone app's. */
    @Test fun `progress is kept as text`() {
        val text = """{"scores":{"b1u01-1":80},"days":["2026-12-23"],"last":{"unit":"b1u01","lesson":1},"opened":true}"""
        val progress = ArabicProgress(mapOf("b1u01-1" to 80), setOf("2026-12-23"), ArabicPlace("b1u01", 1), true)
        assertEquals(progress, json.decodeFromString(ArabicProgress.serializer(), text))
        assertEquals(text, json.encodeToString(ArabicProgress.serializer(), progress))
    }
}
