package com.mujassir.daura.feature.practice

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.tajweed.ruleGroups
import com.mujassir.daura.core.content.tajweed.text
import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.QuranTrack
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.lessons.WordLevel.Likely
import com.mujassir.daura.core.data.lessons.WordLevel.Maybe
import com.mujassir.daura.core.data.lessons.WordLevel.Ok
import com.mujassir.daura.core.data.lessons.WordLevel.Tip
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.reciteengine.Follower
import com.mujassir.daura.reciteengine.Rule
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rules of document 04, with the bundled Qur'an. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PracticeRulesTest {
    companion object {
        private val quran by lazy { QuranContent(ContentFiles(ApplicationProvider.getApplicationContext()), CoroutineScope(Dispatchers.Default)) }
        private val text by lazy { runBlocking { quran.text() } }
        private val nazra by lazy { runBlocking { LineBook(quran).lines(QuranPractice.Nazra) } }
        private val hifz by lazy { nazra.memorising() }
        private fun name(surah: Int) = text.chapter(surah)!!.name
    }

    private val today = LocalDate.of(2026, 12, 22)
    private fun attempt(vararg levels: WordLevel, day: LocalDate = today, kind: PracticeKind = PracticeKind.Full, ayah: Int = 1, seconds: Double = 60.0) =
        QuranAttempt(date = day.noon(), kind = kind, seconds = seconds, ayat = listOf(QuranAyahOutcome(ayah, levels.toList(), tries = 1)))
    private fun lesson(due: LocalDate? = null, vararg attempts: QuranAttempt, from: Int = 1, to: Int = from, surah: Int = 67, practice: QuranPractice = QuranPractice.Nazra, child: UUID? = null) =
        QuranLessonPlan(practice = practice, surah = surah, surahName = name(surah), from = from, to = to, due = due?.noon(), attempts = attempts.toList(), childID = child)
    private val good = arrayOf(Ok, Tip)
    private fun mark(level: WordLevel, from: Double? = null, to: Double? = null, take: Int = 0) = Mark(level, from = from, to = to, take = take)

    // Ranges and titles

    @Test fun ayatAreWrittenAsRanges() {
        assertEquals("1–3, 7", ranges(listOf(1, 2, 3, 7)))
        assertEquals("Ayah 4", ayatTitle(listOf(4)))
        assertEquals("Al-Mulk · Ayat 1–5", lesson(from = 5, to = 1).title)
        assertEquals("Ayat 1, 3, 5", lesson(from = 1, to = 5).copy(picked = listOf(1, 3, 5)).range)
        assertEquals("Ayat 2–4", lesson(from = 2, to = 4).copy(picked = listOf(2, 3, 4)).range)
        assertEquals("5 lines · 2 times each ayah", lesson().copy(lines = 5.1, repeats = 2).length)
        assertEquals("1.5 lines · from memory", lesson(practice = QuranPractice.Hifz).copy(lines = 1.4).length)
        assertEquals("3 min 20 s", duration(200.0))
        assertEquals("tomorrow", dayName(today.plusDays(1), today))
        assertEquals("Fri 25 Dec", dayName(today.plusDays(3), today))
    }

    @Test fun aLessonSavedByTheIphoneHasTheSameAyatAndScore() {
        val saved = """{"id":"0A000000-0000-4000-8000-000000000020","created":"2026-12-20T19:30:15Z","practice":"hifz","child":"Sara Khan","surah":114,"surahName":"An-Nas",
            "from":3,"to":1,"lines":1.5,"repeats":1,"minimum":0.7,"due":"2026-12-22T12:00:00Z","attempts":[{"id":"0A000000-0000-4000-8000-000000000021","date":"2026-12-21T08:00:00Z",
            "kind":"full","seconds":42.5,"flow":true,"tajweed":true,"ayat":[{"ayah":1,"levels":["ok","tip","ok","ok"],"tips":{"1":["ghunnah"]},"tries":1,"recording":"001.wav","starts":[0.3,1.1,null,2.0],"at":820000000.5},
            {"ayah":2,"levels":["ok","maybe"],"tries":1},{"ayah":3,"levels":["likely","ok"],"tries":0}]}]}"""
        val plan = DauraJson.decodeFromString(QuranLessonPlan.serializer(), saved)
        assertEquals(listOf(1, 2, 3), plan.ayat)
        assertEquals("An-Nas · Ayat 1–3", plan.title)
        assertEquals(12, plan.setup.reciter)
        assertEquals(listOf(2, 3), plan.missed)
        assertEquals("75%", percent(plan.best!!.score))
        assertTrue(plan.passed)
        assertTrue(plan.isFlow(plan.attempts[0]))
        val report = PracticeReport.of(plan, plan.attempts[0], words = { text.uthmani(text.verse(114, it)!!) }) { _, words -> words }
        assertEquals("Hifz Lesson – An-Nas Ayat 1–3", report.fileName)
        assertEquals(listOf("Sara Khan", "6 of 8 words correct", "Passed · 70% passes", "Attempt 1 · 43 s"), report.lines)
        assertEquals(listOf(5, 1, 1, 1), report.tallies.map { it.count })
        assertEquals(Rule.Ghunnah, report.tajweed.single().rule)
    }

    // Length and place

    @Test fun lengthsFollowTheMushaf() {
        assertEquals(6236, nazra.count)
        // 604 pages of 15 lines at most, less the titles.
        assertTrue(nazra.weights.sum() / 10 in 8500..9200)
        assertEquals(4, nazra.words[0])
        assertEquals(114 to 1, hifz.surahs[0] to hifz.ayahs[0])
        assertEquals(113 to 1, hifz.surahs[6] to hifz.ayahs[6])
        assertEquals(1 to 7, hifz.surahs.last() to hifz.ayahs.last())
        assertEquals(text.verse(67, 5), nazra.place(67, 5))
        assertEquals("0.5 lines", QuranLines.describe(0.1))
        assertEquals("1 line", QuranLines.describe(0.9))
        assertEquals("2.5 lines", QuranLines.describe(2.4))
    }

    @Test fun lessonsStayInASurahAndDoNotLeaveScraps() {
        fun end(vararg weights: Int): Int = QuranLines(weights.toList() + 5, weights.map { 1 } + 2, weights.indices.map { it + 1 } + 1, weights.map { 1 } + 1).let { Planning.lesson(it, 0, 50).last + 1 }
        assertEquals(2, end(20, 20, 20, 10))
        assertEquals(3, end(20, 20, 15))
        val days = Planning.days(hifz, 0, 14, today, 20, emptyMap(), setOf(1), setOf(today.plusDays(1)), setOf(today.plusDays(2)))
        val lessons = days.mapNotNull { it.items }
        assertEquals(14, lessons.size)
        lessons.forEach { places -> assertEquals(1, places.map { hifz.surahs[it] }.distinct().size) }
        lessons.zipWithNext { a, b -> assertEquals(a.last + 1, b.first) }
        assertFalse(days.any { it.date == today.plusDays(1) })
        assertNull(days.first { it.date == today.plusDays(2) }.items)
        assertTrue(Planning.days(hifz, 0, 5, today, 20, emptyMap(), (1..7).toSet(), emptySet(), emptySet()).isEmpty())
    }

    @Test fun thePlaceIsAfterTheFurthestLesson() {
        val track = QuranTrack(surah = 67, ayah = 3, startSet = today.noon())
        assertEquals(nazra.place(67, 3), Planning.position(nazra, emptyList(), track, null))
        val before = lesson(from = 20, to = 25).copy(created = today.minusDays(1).noon())
        val after = lesson(from = 3, to = 6).copy(created = today.plusDays(1).noon())
        assertEquals(nazra.place(67, 7), Planning.position(nazra, listOf(before, after), track, null))
        val last = lesson(surah = 114, to = 6, practice = QuranPractice.Hifz)
        assertEquals(hifz.place(113, 1), Planning.position(hifz, listOf(last), QuranTrack(), null))
        assertEquals(6235, Planning.position(nazra, listOf(lesson(surah = 114, to = 6)), QuranTrack(), null))
    }

    // Today, revision, progress

    @Test fun todaysLesson() {
        val late = lesson(today.minusDays(2))
        val now = lesson(today)
        val next = lesson(today.plusDays(3))
        fun at(vararg lessons: QuranLessonPlan, practice: QuranPractice = QuranPractice.Nazra) = Planning.today(lessons.toList(), practice, null, today)
        assertEquals(QuranToday.Lesson(late, 1), at(next, now, late))
        assertEquals(QuranToday.Free(next), at(next))
        assertEquals(QuranToday.Nothing, at())
        val done = lesson(today, attempt(*good))
        assertEquals(QuranToday.Done(done), at(done, next))
        // Learnt before and recited again today is revision in Hifz, and not today's lesson.
        val again = lesson(today.minusDays(4), attempt(*good, day = today.minusDays(4)), attempt(*good), practice = QuranPractice.Hifz)
        assertEquals(QuranToday.Nothing, at(again, practice = QuranPractice.Hifz))
        assertEquals(today.plusDays(4), Planning.firstDay(listOf(next), QuranPractice.Nazra, null, today))
        assertEquals(today.plusDays(1), Planning.firstDay(listOf(done), QuranPractice.Nazra, null, today))
    }

    @Test fun revisionTurnsThroughTheOlderOnes() {
        assertEquals(739_972, today.toEpochDay() + 719_163)
        val learnt = (1..6).map { lesson(null, attempt(*good, day = today.minusDays(10L - it)), from = it, practice = QuranPractice.Hifz) }
        val fresh = lesson(null, attempt(*good), from = 9, practice = QuranPractice.Hifz)
        val revision = Planning.revision(learnt.shuffled(Random(1)) + fresh, today)
        assertEquals(listOf(6, 5, 4), revision.recent.map { it.from })
        assertEquals(739_972 % 3 + 1, revision.older!!.from)
        assertNull(Planning.revision(learnt.take(3), today).older)
    }

    @Test fun progressCountsDifferentAyatAndDaysInARow() {
        val one = lesson(null, attempt(*good, day = today.minusDays(1), seconds = 61.0), attempt(Ok, Likely, day = today.minusDays(2)), from = 1, to = 5)
        val two = lesson(null, attempt(*good, day = today.minusDays(8), seconds = 500.0), from = 4, to = 7)
        val open = lesson(null, attempt(Likely, day = today.minusDays(4)), from = 20, to = 29)
        val progress = Planning.progress(listOf(one, two, open), today)
        assertEquals(7, progress.ayat)
        assertEquals(2, progress.streak)
        assertEquals(4, progress.minutes) // 181 s
        assertEquals(today, progress.week.last().first)
    }

    @Test fun historyHasItsTabs() {
        val passed = lesson(today, attempt(*good))
        val due = lesson(today.minusDays(1), attempt(Likely))
        val open = lesson(null)
        val history = Planning.history(listOf(passed, due, open, lesson(today.plusDays(1))), today)
        assertEquals(listOf(passed), history[HistoryTab.Passed])
        assertEquals(listOf(due), history[HistoryTab.Due])
        assertEquals(listOf(open), history[HistoryTab.ToDo])
        val ahead = Planning.ahead(Planning.planned(listOf(due, lesson(today.plusDays(3))), null), due.id, today)
        assertEquals(listOf(1L, 2L, 3L).map(today::plusDays), ahead.map { it.day })
        assertEquals(listOf(false, false, true), ahead.map { it.lesson != null })
    }

    @Test fun paceIsSuggestedFromResultsOrAge() {
        fun three(vararg levels: WordLevel) = listOf(lesson(null, *Array(3) { attempt(*levels) }))
        assertEquals(Planning.Pace.Easy to "the last lessons were hard", Planning.suggestion(three(Ok, Likely), null))
        assertEquals(Planning.Pace.More to "the last lessons went very well", Planning.suggestion(three(Ok), null))
        assertEquals(Planning.Pace.Steady to "the last lessons went well", Planning.suggestion(three(Ok, Ok, Likely), null))
        assertEquals(Planning.Pace.Easy to "age 6", Planning.suggestion(emptyList(), Child(name = "A", age = 6)))
        assertEquals(Planning.Pace.More to "age 11", Planning.suggestion(emptyList(), Child(name = "A", age = 11)))
        assertEquals("a good start for most", Planning.suggestion(emptyList(), null).second)
    }

    // Scoring

    @Test fun nazraKeepsTheFirstBestTry() = runBlocking {
        val tries = listOf(
            Try(1, 1, 1, mapOf(0 to mark(Ok, 1.0, 1.5), 1 to mark(Likely)), 0, 100.0),
            Try(2, 1, 2, mapOf(0 to mark(Likely), 1 to Mark(Tip, listOf("ghunnah"), from = 0.1, to = 0.9)), 1, 200.0),
        )
        val outcomes = nazraOutcomes(listOf(1, 2), { 2 }, tries) { best, span ->
            assertEquals(1, best.id)
            assertEquals(0.7, span.start, 1e-9)
            assertEquals(2.1, span.endInclusive, 1e-9)
            "001.wav"
        }
        assertEquals(listOf(Ok, Likely), outcomes[0].levels)
        assertEquals(2, outcomes[0].tries)
        assertEquals(100.7, outcomes[0].at!!, 1e-9)
        // Passed over with the arrows.
        assertEquals(QuranAyahOutcome(2, listOf(Likely, Likely), tries = 0), outcomes[1])
    }

    @Test fun hifzCountsHalfForNearlyRight() {
        val passage = Passage(listOf(3, 5), listOf(List(6) { "a" }, List(6) { "b" }))
        val marks = (0..9).associateWith { mark(if (it == 4) Maybe else if (it == 7) Likely else Ok) }
        assertEquals("85%", percent(Remembered(passage, marks, emptySet()).score))
        val hinted = Remembered(passage, marks, setOf(2, 10))
        assertEquals(11, hinted.asked)
        assertEquals(8, hinted.right)
        assertEquals(listOf(3, 5), hinted.weak)
        assertEquals(listOf(Maybe, Maybe, Likely), listOf(2, 10, 11).map(hinted::level))
        assertEquals(0.0, Remembered(passage, emptyMap(), emptySet()).score, 0.0)
    }

    @Test fun hifzIsCutBetweenTheAyat() = runBlocking {
        val passage = Passage(listOf(1, 2, 3), listOf(listOf("a", "b"), listOf("c"), listOf("d")))
        // Paused after the first ayah: the second recording begins at 5 s of the whole.
        val takes = Takes(listOf(5.0, 4.0), listOf(1000.0, 2000.0))
        val marks = mapOf(0 to mark(Ok, 1.0, 2.0), 1 to mark(Ok, 2.0, 3.0), 2 to mark(Ok, 2.0, 3.8, take = 1))
        val cuts = takes.cuts(passage, marks)
        assertEquals(0.7, cuts[0]!!.start, 1e-9)
        assertEquals(5.0, cuts[0]!!.endInclusive, 1e-9) // halfway between 3 and 7
        assertEquals(9.0, cuts[1]!!.endInclusive, 1e-9) // not past the end
        val outcomes = hifzOutcomes(Remembered(passage, marks, emptySet()), takes) { ayah, _ -> "%03d.wav".format(ayah) }
        assertEquals(1000.7, outcomes[0].at!!, 1e-9)
        assertEquals(2000.0, outcomes[1].at!!, 1e-9)
        assertEquals(1.3, outcomes[0].starts!![1]!!, 1e-9)
        assertEquals(QuranAyahOutcome(3, listOf(Likely), tries = 0), outcomes[2])
        // A word after the recording was full has no sound.
        assertNull(takes.span(mark(Ok, 5.5, 6.0)))
    }

    @Test fun tipsNeverChangeAScore() {
        val word = Follower.Word(0, Follower.Level.Tip, listOf("a", "b"), listOf(Rule.Ghunnah, Rule.Qalqalah), 1.0..2.0)
        assertEquals(Ok, Checks(CheckMode.Basic, emptySet()).judge(word).level)
        val some = Checks(CheckMode.Tajweed, setOf(Rule.Ghunnah.key)).judge(word)
        assertEquals(Tip to listOf(Rule.Qalqalah.key), some.level to some.rules)
        assertEquals(Ok, Checks(CheckMode.Tajweed, setOf(Rule.Ghunnah.key, Rule.Qalqalah.key)).judge(word).level)
        val wrong = Follower.Word(0, Follower.Level.Likely, listOf("a"), listOf(Rule.Letter), null)
        assertEquals(Likely, Checks(CheckMode.Basic, emptySet()).judge(wrong).level)
        val madd = Rule.tajweed.first { it.key.startsWith("madd") }
        assertEquals("Held for about 1 count instead of 4", heardInstead(madd, "1 counts instead of 4 counts")?.english)
        assertNull(heardInstead(Rule.Ghunnah, "1 counts instead of 4 counts"))
        assertTrue(Rule.entries.all { rule -> rule.text.let { it.title.isNotEmpty() && it.meaning.urdu.isNotEmpty() && it.tip.urdu.count { mark -> mark == '{' } == it.tip.urdu.count { mark -> mark == '}' } } })
        assertEquals(Rule.tajweed.toSet(), ruleGroups.flatMap { it.rules }.toSet())
    }

    // Turns

    @Test fun aTurnEndsBySilence() {
        val loud = ShortArray(Wave.RATE / 2) { if (it % 2 == 0) 8000 else -8000 }
        val still = ShortArray(Wave.RATE / 2)
        fun quietUntil(silence: Silence, begun: Boolean): Double { var time = 0.0; while (!silence.ended(still, 0, begun)) time += 0.5; return time + 0.5 }
        assertEquals(2.5, quietUntil(Silence(2.5).also { it.ended(loud, 0, true) }, true), 0.0)
        assertEquals(5.0, quietUntil(Silence(Silence.patience(11)).also { it.ended(loud, 0, true) }, true), 0.0)
        assertEquals(11.5, quietUntil(Silence(2.5).also { it.ended(loud, 0, false) }, false), 0.0) // 12 s in all
        val noisy = Silence(2.5)
        assertEquals(24, generateSequence { noisy.ended(loud, 3, true) }.takeWhile { !it }.count())
        val never = Silence(2.5)
        assertEquals(39, generateSequence { never.ended(loud, 0, false) }.takeWhile { !it }.count())
    }

    // Quizzes

    @Test fun questionsDoNotOverlapOrLeaveTheSurah() {
        for (practice in QuranPractice.entries) for (seed in 1..30) {
            val quiz = QuranQuiz(practice = practice, from = nazra.place(78, 1), to = nazra.count - 1, name = "", ask = 20, carry = if (practice == QuranPractice.Hifz) 5 else 3)
            val questions = Quizzes.questions(quiz, nazra, ::name, Random(seed)).map { it.lesson }
            assertTrue(questions.sumOf { it.ayat.size } >= 20)
            val asked = questions.flatMap { one -> (listOfNotNull(one.lead) + one.ayat).map { one.surah to it } }
            assertEquals(asked.size, asked.distinct().size)
            for (one in questions) {
                assertTrue(one.surah >= 78 && one.ayat.last() <= text.chapter(one.surah)!!.ayat)
                if (practice == QuranPractice.Hifz) assertEquals(one.ayat.first() - 1, one.lead) else assertNull(one.lead)
                assertEquals(quiz.id, one.quiz)
            }
        }
    }

    @Test fun aSmallQuizAsksOneQuestion() {
        val quiz = QuranQuiz(practice = QuranPractice.Hifz, from = nazra.place(112, 1), to = nazra.place(112, 4), name = "", ask = 10, carry = 10)
        val only = Quizzes.questions(quiz, nazra, ::name).single()
        assertEquals(1, only.lesson.lead)
        assertEquals(listOf(2, 3, 4), only.lesson.ayat)
        assertEquals((2..4).sumOf { text.uthmani(text.verse(112, it)!!).size }, only.words)
        assertTrue(Quizzes.questions(quiz.copy(to = quiz.from), nazra, ::name).isEmpty())
    }

    @Test fun whatIsKnownAlready() {
        fun earlier(practice: QuranPractice, surah: Int, ayah: Int) = Quizzes.earlier(practice, surah, ayah, nazra, ::name)
        assertNull(earlier(QuranPractice.Nazra, 1, 1))
        assertNull(earlier(QuranPractice.Hifz, 114, 1))
        assertNull(earlier(QuranPractice.Hifz, 114, 2))
        earlier(QuranPractice.Nazra, 2, 21)!!.let {
            assertEquals("Al-Fatihah – Al-Baqarah, to ayah 20", it.name)
            assertEquals(listOf(27, 5, 3), listOf(it.count, it.ask, it.carry))
        }
        assertEquals("Al-Fatihah", earlier(QuranPractice.Nazra, 2, 1)!!.name)
        earlier(QuranPractice.Hifz, 112, 3)!!.let {
            assertEquals("${name(114)} – ${name(112)}, to ayah 2", it.name)
            assertEquals(listOf(nazra.place(112, 1), nazra.place(112, 2)), it.also)
            assertEquals(13, it.count)
            assertEquals(4, it.carry) // the middle of 2, 5 and 6 ayat, less the one recited to the child
            val quiz = it.quiz(QuranPractice.Hifz, Child(name = "Sara"))
            repeat(20) { assertTrue(Quizzes.questions(quiz, nazra, ::name).isNotEmpty()) }
        }
    }

    // Reports

    @Test fun reportsRoundDownAndGoByTheLastTry() {
        val state = AyahState(
            name = "Al-Mulk", words = listOf(listOf("a", "b", "c")), mode = CheckMode.Tajweed,
            tries = listOf(
                Try(1, 1, 1, mapOf(0 to Mark(Tip, listOf("ghunnah")), 1 to Mark(Tip, listOf("ghunnah")), 2 to mark(Likely)), 0, 0.0),
                Try(2, 1, 2, mapOf(0 to Mark(Tip, listOf("ghunnah")), 1 to mark(Ok), 2 to mark(Maybe)), 1, 0.0),
            ),
        )
        val report = PracticeReport.of(state) { _, words -> words }
        assertEquals("66%", percent(report.score))
        assertEquals("Good, keep going", report.headline)
        assertEquals("2 → 1 word", report.tajweed.single().progress)
        assertEquals(listOf(1 to PracticeReport.Outcome.Improve), report.outcomes)
        assertEquals(listOf("c"), report.focus.map { it.word })
        assertEquals("Nazra Quran – Al-Mulk Ayah 1", report.fileName)
    }

    @Test fun aSurahLeftEarlyIsScoredByWhatWasChecked() {
        val passage = Passage(listOf(1, 2), listOf(listOf("a", "b"), listOf("c", "d")))
        val state = SurahState(name = "X", passage = passage, heard = mapOf(0 to mark(Ok), 1 to mark(Ok), 2 to mark(Likely)), stops = 1)
        val report = PracticeReport.of(state) { _, words -> words }
        assertEquals("66%", percent(report.score))
        assertEquals(listOf("2 of 3 words correct", "Recited up to ayah 2 of 2", "Stopped once at a mistake"), report.lines)
        assertEquals(PracticeReport.Outcome.Missed, report.outcomes.last().second)
    }

    @Test fun singleWordsHaveTheNumbersOfTheRecordings() {
        val joined = text.verse("2:181")!!
        assertEquals(2, text.clearNumber(joined, 1))
        assertNull(text.clearNumber(joined, 2))
        assertNull(text.clearNumber(joined, 3))
        assertEquals(4, text.clearNumber(joined, 4))
        assertNull(text.clearNumber(text.verse("37:130")!!, 0))
        assertEquals(4, text.clearNumber(0, 3))
    }
}
