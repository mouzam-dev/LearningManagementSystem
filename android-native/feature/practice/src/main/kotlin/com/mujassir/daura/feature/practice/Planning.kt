package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.HistoryTab
import com.mujassir.daura.core.data.lessons.LessonPlanner
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonSetup
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.QuranTrack
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.people.Child
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** What somebody has to do today. */
sealed interface QuranToday {
    /** Today's lesson, or the first one still open from a day before. [late]: how many are from before today. */
    data class Lesson(val lesson: QuranLessonPlan, val late: Int) : QuranToday
    data class Done(val lesson: QuranLessonPlan) : QuranToday
    /** Nothing today; the next lesson is on another day. */
    data class Free(val next: QuranLessonPlan) : QuranToday
    data object Nothing : QuranToday
}

/** What to go over today in Hifz: the last lessons learnt (sabqi), and an older one (manzil), another each day. */
data class Revision(val recent: List<QuranLessonPlan>, val older: QuranLessonPlan?)

data class QuranProgress(val ayat: Int, /** Seconds on each of the last seven days, today last. */ val week: List<Pair<LocalDate, Double>>, /** Days in a row. */ val streak: Int) {
    val minutes get() = kotlin.math.ceil(week.sumOf { it.second } / 60).toInt()
}

/** One day ahead: with a lesson, or free. */
data class Ahead(val day: LocalDate, val lesson: QuranLessonPlan?)

/** What the lessons of one person in one practice say. No state of its own. */
object Planning {
    /** Myself also keeps the lessons of a child who was removed. */
    fun lessons(state: QuranLessonStore.State, practice: QuranPractice, child: UUID?, known: Set<UUID>): List<QuranLessonPlan> =
        state.lessons.filter { it.quiz == null && it.practice == practice && if (child == null) it.childID !in known else it.childID == child }

    fun quizzes(state: QuranLessonStore.State, practice: QuranPractice, child: UUID?, known: Set<UUID>): List<QuranQuiz> =
        state.quizzes.filter { it.practice == practice && if (child == null) it.childID !in known else it.childID == child }.sortedByDescending { it.created }

    /** With a day and not passed, earliest first. Only these move when a day is taken off, so those of a removed child are not among them. */
    fun planned(lessons: List<QuranLessonPlan>, child: UUID?) = lessons.filter { it.childID == child && it.due != null && !it.passed }.sortedBy { it.due }

    /** The attempt a lesson was first passed with. */
    fun learntWith(lesson: QuranLessonPlan): QuranAttempt? = lesson.attempts.firstOrNull { lesson.passes(lesson.complete(it).score) }

    fun today(lessons: List<QuranLessonPlan>, practice: QuranPractice, child: UUID?, today: LocalDate): QuranToday {
        val planned = planned(lessons, child)
        val open = planned.filter { it.due!!.day() <= today }
        if (open.isNotEmpty()) return QuranToday.Lesson(open.first(), open.count { it.due!!.day() < today })
        lessons.lastOrNull { lesson ->
            // In Hifz a lesson learnt before is recited again on later days, which is revision, not today's lesson.
            val counted = if (practice == QuranPractice.Hifz) learntWith(lesson) else lesson.attempts.lastOrNull()
            lesson.due != null && lesson.passed && counted?.date?.day() == today
        }?.let { return QuranToday.Done(it) }
        return planned.firstOrNull()?.let { QuranToday.Free(it) } ?: QuranToday.Nothing
    }

    fun revision(lessons: List<QuranLessonPlan>, today: LocalDate): Revision {
        val known = lessons.mapNotNull { lesson -> learntWith(lesson)?.let { lesson to it.date } }.filter { it.second.day() != today }.sortedBy { it.second }.map { it.first }
        val older = known.dropLast(RECENT)
        // The days are counted as on the iPhone, from 1 January of year 1, so both show the same lesson.
        return Revision(known.takeLast(RECENT).reversed(), if (older.isEmpty()) null else older[((today.toEpochDay() + 719_163) % older.size).toInt()])
    }
    private const val RECENT = 3

    fun ahead(planned: List<QuranLessonPlan>, /** The lesson on today's card. */ shown: UUID?, today: LocalDate): List<Ahead> {
        val rows = mutableListOf<Ahead>()
        var day = today
        for (lesson in planned) {
            val due = lesson.due!!.day()
            if (due < today) continue
            while (day < due && rows.size < 60) {
                if (day != today) rows += Ahead(day, null)
                day = day.plusDays(1)
            }
            if (lesson.id != shown) rows += Ahead(due, lesson)
            if (day == due) day = day.plusDays(1)
        }
        return rows
    }

    fun progress(lessons: List<QuranLessonPlan>, today: LocalDate): QuranProgress {
        val practised = lessons.flatMap { it.attempts }.groupBy { it.date.day() }
        var day = if (today in practised) today else today.minusDays(1)
        var streak = 0
        while (day in practised) { streak++; day = day.minusDays(1) }
        return QuranProgress(
            lessons.filter { it.passed }.flatMap { lesson -> lesson.ayat.map { lesson.surah to it } }.distinct().size,
            (6 downTo 0).map { back -> today.minusDays(back.toLong()).let { date -> date to practised[date].orEmpty().sumOf { it.seconds } } }, streak,
        )
    }

    /** Passed, tried, without a day, or their day has come. Those ahead are under "Coming up". The latest first. */
    fun history(lessons: List<QuranLessonPlan>, today: LocalDate): Map<HistoryTab, List<QuranLessonPlan>> =
        lessons.filter { HistoryTab.reached(it.due, today) || it.attempts.isNotEmpty() }
            .sortedByDescending { it.attempts.lastOrNull()?.date ?: it.due ?: it.created }.groupBy { HistoryTab.of(it.passed, it.due, today) }

    /** Where new lessons go on from: the place set, or after the furthest lesson made since then. */
    fun position(lines: QuranLines, lessons: List<QuranLessonPlan>, track: QuranTrack, child: UUID?): Int {
        val start = track.surah?.let { lines.place(it, track.ayah ?: 1) } ?: 0
        val furthest = lessons.filter { it.childID == child && it.created >= (track.startSet ?: Instant.MIN) }.maxOfOrNull { lines.place(it.surah, maxOf(it.from, it.to)) }
        return minOf(maxOf(start, (furthest ?: -1) + 1), lines.count - 1)
    }

    enum class Pace(val title: String, private val nazra: Int, private val hifz: Int) {
        Easy("Easy", 30, 10), Steady("Steady", 50, 20), More("More", 100, 30);
        /** Tenths of a line a day. Memorising takes far longer than reading. */
        fun amount(practice: QuranPractice) = if (practice == QuranPractice.Hifz) hifz else nazra
    }

    /** How much a day, and why: how the last lessons went, or else the child's age. */
    fun suggestion(lessons: List<QuranLessonPlan>, child: Child?): Pair<Pace, String> {
        val last = lessons.flatMap { it.fullAttempts }.sortedBy { it.date }.takeLast(3)
        if (last.size == 3) {
            val average = last.sumOf { it.score } / 3
            return if (average < 0.65) Pace.Easy to "the last lessons were hard" else if (average >= 0.9) Pace.More to "the last lessons went very well" else Pace.Steady to "the last lessons went well"
        }
        val age = child?.age ?: return Pace.Steady to "a good start for most"
        return (if (age <= 6) Pace.Easy else if (age <= 10) Pace.Steady else Pace.More) to "age $age"
    }

    /** Today; tomorrow once today is done; after the last planned day when there is one. */
    fun firstDay(lessons: List<QuranLessonPlan>, practice: QuranPractice, child: UUID?, today: LocalDate): LocalDate {
        val first = if (today(lessons, practice, child, today) is QuranToday.Done) today.plusDays(1) else today
        val last = planned(lessons, child).lastOrNull()?.due?.day()
        return if (last != null && last >= first) last.plusDays(1) else first
    }

    /** The places of one lesson from [start] that is about [amount] long. */
    fun lesson(lines: QuranLines, start: Int, amount: Int): IntRange =
        start until maxOf(start + 1, LessonPlanner.end(start, amount, lines.weights, lines.surahs, strict = true))

    /** The days of a plan, with places counted from the beginning. */
    fun days(
        lines: QuranLines, start: Int, count: Int, first: LocalDate, amount: Int, amounts: Map<LocalDate, Int>, daysOff: Set<Int>, taken: Set<LocalDate>, skipped: Set<LocalDate>,
    ): List<LessonPlanner.Day> = LessonPlanner.days(
        count, first, lines.weights.subList(start, lines.count), lines.surahs.subList(start, lines.count), amount, amounts, daysOff, taken, skipped, strict = true,
    ).map { day -> day.copy(items = day.items?.let { it.first + start..it.last + start }) }

    fun plan(
        lines: QuranLines, places: IntRange, practice: QuranPractice, child: Child?, name: (Int) -> String, setup: QuranLessonSetup, due: LocalDate?, created: Instant = Instant.now(),
    ): QuranLessonPlan {
        val surah = lines.surahs[places.first]
        return QuranLessonPlan(
            created = created, practice = practice, child = child?.name.orEmpty(), childID = child?.id, surah = surah, surahName = name(surah),
            from = lines.ayahs[places.first], to = lines.ayahs[places.last], lines = lines.lines(places), due = due?.noon(),
        ).with(setup)
    }
}
