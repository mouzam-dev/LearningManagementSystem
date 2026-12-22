package com.mujassir.daura.feature.qaida

import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.lessons.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal val book = QaidaBook(DauraJson.decodeFromString(ListSerializer(QaidaMark.serializer()), File("../../../ios/Daura/Resources/qaida-marks.json").readText()))
private val R = QaidaItemResult.Right
private val C = QaidaItemResult.Close
private val M = QaidaItemResult.Missed

/** The rules of document 03 on the whole book. */
class RulesTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val child = UUID.randomUUID()

    private fun attempt(marks: List<QaidaMark>, result: (Int) -> QaidaItemResult = { R }, day: LocalDate = today, kind: PracticeKind = PracticeKind.Full, seconds: Double = 60.0) =
        QaidaAttempt(date = day.noon(), kind = kind, seconds = seconds, items = marks.mapIndexed { index, mark -> QaidaItemOutcome(mark.id, result(index), 1, recording = "x") })
    private fun lesson(from: Int, to: Int, due: LocalDate? = null, attempts: List<QaidaAttempt> = emptyList(), created: Instant = Instant.now(), quiz: QaidaQuiz? = null) =
        QaidaLessonPlan(created = created, child = "Ali Khan", childID = child, from = book.all[from].id, to = book.all[to].id, due = due?.noon(), attempts = attempts, quiz = quiz)
    private fun progress(vararg attempts: QaidaAttempt, track: QaidaTrack = QaidaTrack()) = QaidaProgress(book, listOf(lesson(0, 9, attempts = attempts.toList())), track, today)

    // Progress

    @Test fun aLessonIsCompleteAtFourFifths() {
        // Lesson 1 has 83 items: 66 are 79.5%, 67 are 80.7%.
        val items = book.items.getValue(1)
        assertEquals(83, items.size)
        assertFalse(progress(attempt(items.take(66))).isDone(1))
        val done = progress(attempt(items.take(67)))
        assertTrue(done.isDone(1))
        assertEquals(today.noon(), done.completed[1])
        assertEquals(2, done.current?.number)
    }

    @Test fun onlyRightCountsAndOnceRightStaysRight() {
        val items = book.items.getValue(1).take(4)
        val progress = progress(attempt(items, { if (it == 0) C else R }, today.minusDays(1)), attempt(items, { if (it == 1) M else R }))
        assertEquals(4, progress.learnt)
        // The last time, item 1 was missed. Item 0 was right.
        assertEquals(listOf(items[1]), progress.weak)
        assertEquals(book.all[4], progress.next(1).first())
    }

    @Test fun daysInARow() {
        val items = book.all.take(1)
        fun on(vararg back: Long) = progress(*back.map { attempt(items, day = today.minusDays(it)) }.toTypedArray())
        assertEquals(3, on(0, 1, 2).streak)
        assertEquals(2, on(1, 2).streak) // today has none yet
        assertEquals(0, on(2, 3).streak)
        assertEquals(1, on(0, 2, 3).streak)
        val week = on(0, 0, 6, 7).week
        assertEquals(7, week.size)
        assertEquals(120.0, week.last().second, 0.0)
        assertEquals(60.0, week.first().second, 0.0)
        assertEquals(0, progress(attempt(items, { QaidaItemResult.Skipped })).days)
    }

    @Test fun whatIsBeforeTheStartIsKnown() {
        val start = book.items.getValue(3).first()
        val progress = progress(track = QaidaTrack(start = start.id, startSet = Instant.now()))
        assertEquals(setOf(1, 2), progress.known)
        assertEquals(3, progress.current?.number)
        assertEquals(2, progress.doneCount)
        assertEquals("Known before", trackDetail(progress, QaidaBook.lessons[0], 83, 83))
        assertEquals(start, progress.next(0).first())
    }

    @Test fun aParentMarksALesson() {
        val progress = progress(track = QaidaTrack(marked = mapOf(1 to today.noon())))
        assertTrue(progress.isDone(1) && progress.isMarked(1))
        assertEquals("Completed 22 Dec 2026", trackDetail(progress, QaidaBook.lessons[0], 0, 83))
    }

    // The plan

    @Test fun lessonsEndWhereABookLessonDoes() {
        fun plan(start: Int, amount: Int, count: Int) = LessonPlanner.days(count, today, book.weights.drop(start), book.numbers.drop(start), amount, daysOff = emptySet()).map { it.items!!.first + start to it.items!!.last + 1 + start }
        assertEquals(listOf(0 to 10, 10 to 20, 20 to 30, 30 to 40, 40 to 50), plan(0, 10, 5))
        assertEquals(listOf(70 to 83, 83 to 93, 93 to 103), plan(70, 10, 3))
        assertEquals(listOf(243 to 258, 258 to 273, 273 to 278, 278 to 287, 287 to 302), plan(243, 15, 5))
    }

    @Test fun todaysLesson() {
        val late = lesson(0, 9, today.minusDays(2))
        val now = lesson(10, 19, today)
        val next = lesson(20, 29, today.plusDays(3))
        fun of(vararg all: QaidaLessonPlan) = todayOf(all.toList(), child, today)
        assertEquals(QaidaToday.Lesson(late, 1), of(next, now, late))
        assertEquals(QaidaToday.Lesson(now, 0), of(next, now))
        assertEquals(QaidaToday.Free(next), of(next))
        assertEquals(QaidaToday.Nothing, of())
        assertEquals(QaidaToday.Nothing, todayOf(listOf(now), null, today))
        val passed = now.copy(attempts = listOf(attempt(book.items(now))))
        assertEquals(QaidaToday.Done(passed), of(next, passed))
        assertEquals(today.plusDays(4), firstFreeDay(listOf(next, passed), child, today))
        assertEquals(today.plusDays(1), firstFreeDay(listOf(passed), child, today))
        assertEquals(QaidaToday.Nothing, of(lesson(0, 9, today, quiz = QaidaQuiz()))) // a quiz has no place in the plan
    }

    @Test fun theDaysAhead() {
        val now = lesson(0, 9, today)
        val next = lesson(10, 19, today.plusDays(3))
        val rows = ahead(listOf(lesson(20, 29, today.minusDays(1)), now, next), now.id, today)
        assertEquals(listOf(today.plusDays(1) to null, today.plusDays(2) to null, today.plusDays(3) to next), rows)
    }

    @Test fun wherePlanningGoesOn() {
        val set = Instant.parse("2026-12-20T10:00:00Z")
        val track = QaidaTrack(start = book.all[100].id, startSet = set)
        assertEquals(0, book.position(emptyList(), QaidaTrack(), child))
        assertEquals(100, book.position(listOf(lesson(200, 209, created = set.minusSeconds(60))), track, child))
        assertEquals(210, book.position(listOf(lesson(200, 209, created = set.plusSeconds(60))), track, child))
        assertEquals(100, book.position(listOf(lesson(200, 209, created = set.plusSeconds(60), quiz = QaidaQuiz())), track, child))
        assertEquals(1135, book.position(listOf(lesson(1130, 1135)), QaidaTrack(), child))
    }

    @Test fun pace() {
        fun lessons(right: Int) = (1L..3L).map { lesson(0, 9, attempts = listOf(attempt(book.all.take(10), { index -> if (index < right) R else M }, today.minusDays(it)))) }
        assertEquals(Pace.Easy, suggestedPace(lessons(6), child, 12).first)
        assertEquals(Pace.Steady, suggestedPace(lessons(8), child, 12).first)
        assertEquals(Pace.More, suggestedPace(lessons(9), child, 4).first)
        assertEquals(Pace.Easy to "age 5", suggestedPace(emptyList(), child, 5))
        assertEquals(Pace.Steady to "age 7", suggestedPace(emptyList(), child, 7))
        assertEquals(Pace.More to "age 10", suggestedPace(emptyList(), child, 10))
        assertEquals(Pace.Steady to "a good start for most", suggestedPace(emptyList(), null, null))
    }

    // Quizzes

    @Test fun aQuizAsksDifferentItemsOfItsRange() {
        val range = book.all.subList(20, 60)
        val asked = quizItems(range, 10, Random(1))
        assertEquals(10, asked.distinct().size)
        assertTrue(range.containsAll(asked))
        assertFalse(asked == quizItems(range, 10, Random(2)))
        assertEquals(40, quizItems(range, 99, Random(1)).size)
    }

    @Test fun aNewQuizIsOnWhatWasLearnt() {
        val quiz = book.newQuiz(listOf(lesson(0, 24)), QaidaTrack(), null.let { com.mujassir.daura.core.data.people.Child(child, "Ali Khan") })
        assertEquals(book.all[0].id to book.all[24].id, quiz.from to quiz.to)
        assertEquals(10, quiz.quiz?.ask)
        // Nothing yet: the book lesson they are in.
        val first = book.newQuiz(emptyList(), QaidaTrack(), null)
        assertEquals(book.items.getValue(1), book.items(first))
    }

    @Test fun earlierContentIsOfferedOnce() {
        val start = book.all[123].id
        val earlier = book.earlier(emptyList(), start, child)!!
        assertEquals(123, earlier.count)
        assertEquals(10, earlier.ask)
        assertNull(book.earlier(listOf(lesson(0, 122, quiz = QaidaQuiz())), start, child))
        assertNotNull(book.earlier(listOf(lesson(0, 122)), start, child))
        assertNull(book.earlier(emptyList(), book.all[0].id, child))
        assertNull(book.earlier(emptyList(), null, child))
    }

    @Test fun turnsOfAQuiz() {
        val quiz = lesson(0, 9, quiz = QaidaQuiz(retries = 2))
        assertEquals("It can be taken 3 times in all.", quizTurns(quiz))
        assertEquals("1 retry left.", quizTurns(quiz.copy(turns = 2)))
        assertEquals("Not passed, and no retries are left.", quizTurns(quiz.copy(turns = 3)))
        assertFalse(book.canStart(quiz.copy(turns = 3)))
        assertEquals("Passed. The quiz is over.", quizTurns(quiz.copy(attempts = listOf(attempt(book.all.take(10))))))
    }

    // Results

    @Test fun scoring() {
        val items = book.all.take(10)
        val seventy = attempt(items, { if (it < 6) R else if (it < 8) C else M })
        val lesson = lesson(0, 9, attempts = listOf(seventy))
        assertEquals(0.7, seventy.score, 1e-9)
        assertTrue(LessonReport(book, lesson, seventy).passed)
        assertEquals(items.drop(6), book.missed(lesson))
        assertEquals(items.subList(8, 10) + items.subList(6, 8), book.weakest(lesson))
    }

    @Test fun missedOnesCompleteTheAttempt() {
        val items = book.all.take(10)
        val full = attempt(items, { if (it < 6) R else M }, today.minusDays(1))
        val round = attempt(items.drop(6), kind = PracticeKind.Missed)
        val lesson = lesson(0, 9, attempts = listOf(full, round))
        val report = LessonReport(book, lesson, round)
        assertEquals(1.0, report.attempt.score, 0.0)
        assertEquals(1.0, report.missedScore!!, 0.0)
        assertEquals("Attempt 1 + missed ones", report.title)
        assertEquals(120.0, report.attempt.seconds, 0.0)
        assertTrue(lesson.passed && book.missed(lesson).isEmpty())
        assertTrue(report.items.all { it.second.attempt != null && it.second.recording != null })
        assertEquals(0.6, LessonReport(book, lesson, full).attempt.score, 1e-9)
    }

    @Test fun wordsAndNames() {
        assertEquals("45 s", duration(45.4))
        assertEquals("3 min", duration(180.0))
        assertEquals("3 min 20 s", duration(200.0))
        assertEquals("tomorrow", dayName(today.plusDays(1), today))
        assertEquals("Plays 1× · 2 tries · pass at 70%", QaidaLessonSetup().summary)
        assertEquals("Plays 2× · 1 try · pass at 65% · slower · camera", QaidaLessonSetup(2, 1, 0.65, LessonSpeed.Slower, true).summary)
        val report = LessonReport(book, lesson(0, 9).copy(child = "A/B"), attempt(book.all.take(10)))
        assertEquals("Qaida – A-B – 2026-12-22", report.fileName)
        // Down, never up: 99.6% is not a full score.
        assertEquals("99%", percent(0.996))
        assertEquals("70%", percent(0.7))
    }

    @Test fun rowsOfTiles() {
        // Nine letters of 48 with 6 between are 480 wide, a tenth does not fit.
        assertEquals(listOf(9, 3), rows(List(12) { 48f }, 523f, 6f) { it }.map { it.size })
        assertEquals(emptyList<List<Float>>(), rows(emptyList<Float>(), 523f, 6f) { it })
    }

    @Test fun findingPages() {
        assertEquals((0..39).toList(), pageGroups().flatMap { it.pages })
        assertEquals(listOf(0), pageGroups("cov").flatMap { it.pages })
        assertEquals(listOf(12), pageGroups(" 12 ").flatMap { it.pages })
        val name = QaidaBook.lessons[4]
        assertTrue(name.page in pageGroups(name.english).flatMap { it.pages })
        assertTrue(name.page in pageGroups(name.arabic).flatMap { it.pages })
        assertTrue(pageGroups("zzz").isEmpty())
        assertTrue(0 !in pageGroups(only = book.pages.toSet()).flatMap { it.pages })
    }

    @Test fun theSmallestBoxIsTouched() {
        fun mark(label: String, vararg box: Int) = book.all.first().copy(label = label, boxes = listOf(box.toList()))
        val marks = listOf(mark("large", 0, 0, 500, 500), mark("small", 100, 100, 200, 200))
        assertEquals("small", markAt(marks, 150f, 150f)?.label)
        assertEquals("large", markAt(marks, 50f, 50f)?.label)
        assertNull(markAt(marks, 600f, 50f))
    }

    @Test fun answersBesideAPage() {
        assertEquals("Good", answer(null, 0).words)
        assertTrue(answer(com.mujassir.daura.reciteengine.Likeness.Different, 1).again)
        val third = answer(com.mujassir.daura.reciteengine.Likeness.Close, 2)
        assertFalse(third.again)
        assertEquals("Let’s go on, and come back to it later", third.words)
    }

    /** As the iPhone app writes one. */
    @Test fun aLessonOfTheIPhoneAppHasTheSameItems() {
        val from = book.all[83]
        val to = book.all[92]
        val json = """{"id":"3F2504E0-4F89-41D3-9A0C-0305E82C3301","created":"2026-12-01T09:30:00Z","child":"Sara","childID":"6BA7B810-9DAD-11D1-80B4-00C04FD430C8",
            "from":${DauraJson.encodeToString(kotlinx.serialization.serializer<String>(), from.id)},"to":${DauraJson.encodeToString(kotlinx.serialization.serializer<String>(), to.id)},
            "repeats":2,"tries":3,"minimum":0.65,"speed":"slower","due":"2026-12-22T12:00:00Z","own":true,"attempts":[],"somethingNew":1}"""
        val lesson = decodeKeeping(QaidaLessonPlan.serializer(), DauraJson.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject)
        assertEquals(book.all.subList(83, 93), book.items(lesson))
        assertEquals(QaidaLessonSetup(2, 3, 0.65, LessonSpeed.Slower), lesson.setup)
        assertEquals("Joined letters", book.topic(lesson).let { if (it.startsWith("Joined")) "Joined letters" else it })
    }
}
