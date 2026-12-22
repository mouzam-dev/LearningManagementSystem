package com.mujassir.daura.core.data

import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.lessons.*
import java.time.LocalDate
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonRulesTest {
    private fun json(text: String) = DauraJson.parseToJsonElement(text).jsonObject
    private fun item(mark: String, result: QaidaItemResult, file: String? = null) = QaidaItemOutcome(mark, result, 1, file)

    @Test fun aNewLessonHasEveryFieldIosNeeds() {
        val written = encodeKeeping(QaidaLessonPlan.serializer(), QaidaLessonPlan(from = "a", to = "b"))
        for (field in listOf("id", "created", "child", "from", "to", "repeats", "tries", "minimum", "speed", "attempts")) assertTrue(field, field in written)
        for (field in listOf("childID", "quiz", "due", "raw", "started", "turns")) assertFalse(field, field in written)
        assertEquals("\"normal\"", written["speed"].toString())
        assertEquals("[]", written["attempts"].toString())
    }

    @Test fun iosRecordsComeBackUnchanged() {
        val lesson = json(
            """{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","created":"2026-12-22T10:00:00Z","child":"Ali","childID":"7F9619FF-8B86-D011-B42D-00C04FC964FF",
            "from":"1-30.45-ا","to":"1-33.1-ب","repeats":1,"tries":2,"minimum":0.7,"speed":"slower","attempts":[],"due":"2026-12-23T09:00:00Z",
            "quiz":{"ask":10,"retries":2,"camera":true,"later":5},"newField":{"x":1}}""",
        )
        assertEquals(lesson, encodeKeeping(QaidaLessonPlan.serializer(), decodeKeeping(QaidaLessonPlan.serializer(), lesson)))
        val track = json("""{"marked":{"17":"2026-12-22T09:00:00Z"},"page":4,"daysOff":[1,6]}""")
        assertEquals(track, encodeKeeping(QaidaTrack.serializer(), decodeKeeping(QaidaTrack.serializer(), track)))
        val attempt = json(
            """{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","date":"2026-12-22T10:00:00Z","kind":"full","seconds":12.5,
            "ayat":[{"ayah":1,"levels":["ok","tip","likely"],"tries":1,"tips":{"1":["madd"]},"starts":[0.5,null,1.25],"at":7880.5}],"flow":true}""",
        )
        assertEquals(attempt, encodeKeeping(QuranAttempt.serializer(), decodeKeeping(QuranAttempt.serializer(), attempt)))
    }

    @Test fun aClearedFieldIsNotBroughtBackByTheOldRecord() {
        val old = decodeKeeping(QaidaLessonPlan.serializer(), json(
            """{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","created":"2026-12-22T10:00:00.250Z","child":"","from":"a","to":"b","repeats":1,"tries":2,"minimum":0.7,"speed":"normal","attempts":[],"due":"2026-12-23T09:00:00Z","extra":1}"""))
        val written = encodeKeeping(QaidaLessonPlan.serializer(), old.copy(due = null))
        assertFalse("due" in written)
        assertTrue("extra" in written)
    }

    @Test fun missedOnesCompleteTheAttemptBefore() {
        val full = QaidaAttempt(seconds = 10.0, items = listOf(item("a", QaidaItemResult.Right), item("b", QaidaItemResult.Missed), item("c", QaidaItemResult.Close, "2.wav")))
        val round = QaidaAttempt(kind = PracticeKind.Missed, seconds = 4.0, items = listOf(item("b", QaidaItemResult.Right), item("c", QaidaItemResult.Close)))
        val lesson = QaidaLessonPlan(from = "a", to = "c", attempts = listOf(full, round))
        val whole = lesson.complete(round)
        assertEquals(14.0, whole.seconds, 0.0)
        assertEquals(2.5 / 3, whole.score, 1e-9)
        assertEquals(full.id, whole.items[2].attempt) // as good, but only the earlier has a recording
        assertTrue(lesson.passed)
        assertEquals(listOf(round), lesson.rounds(full))
    }

    @Test fun aQuizTurnIsUsedWhenItBegins() {
        val quiz = QaidaLessonPlan(from = "a", to = "b", quiz = QaidaQuiz(retries = 1))
        assertEquals(2, quiz.quizLeft)
        assertEquals(1, quiz.copy(turns = 1).quizLeft)
        assertEquals(0, quiz.copy(turns = 2).quizLeft)
    }

    @Test fun percentagesAreRoundedDown() {
        assertEquals("69%", percent(0.696))
        assertEquals("70%", percent(0.7))
        assertEquals("100%", percent(1.0))
    }

    @Test fun plannerKeepsLessonsTogetherAndSkipsDaysOff() {
        // Ten of one group, then five of another, four a day: the last scrap goes along.
        val groups = List(9) { 1 } + List(5) { 2 }
        val weights = List(14) { 1 }
        assertEquals(4, LessonPlanner.end(0, 4, weights, groups))
        assertEquals(9, LessonPlanner.end(4, 4, weights, groups))
        val friday = LocalDate.of(2026, 12, 25)
        assertEquals(6, LessonPlanner.weekday(friday))
        val days = LessonPlanner.days(2, friday, weights, groups, 4, daysOff = setOf(7))
        assertEquals(listOf(friday, friday.plusDays(2)), days.map { it.date })
        // Saturday is planned already; Sunday to Tuesday are off, so the second goes to Wednesday (weekday 4).
        assertEquals(listOf(friday.plusDays(1), friday.plusDays(5)), LessonPlanner.slots(2, friday, false, listOf(friday, friday.plusDays(1)), setOf(1, 2, 3)))
    }
}
