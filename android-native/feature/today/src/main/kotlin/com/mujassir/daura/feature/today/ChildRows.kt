package com.mujassir.daura.feature.today

import com.mujassir.daura.core.data.lessons.ChildRow
import com.mujassir.daura.core.data.lessons.LessonAttempt
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.day
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** What the Children card says of a child, worked out from the lessons alone. */
object ChildRows {
    fun quran(state: QuranLessonStore.State, practice: QuranPractice, child: UUID, today: LocalDate, dayName: (LocalDate) -> String): ChildRow {
        val lessons = state.lessons.filter { it.quiz == null && it.practice == practice && it.childID == child }
        val planned = lessons.filter { it.due != null && !it.passed }.sortedBy { it.due }
        val open = planned.firstOrNull { it.due!!.day() <= today }
        // In Hifz an old lesson is recited again on later days: that is revision, not today's lesson.
        val done = lessons.lastOrNull { lesson ->
            val counted = if (practice == QuranPractice.Hifz) lesson.attempts.firstOrNull { lesson.passes(lesson.complete(it).score) } else lesson.attempts.lastOrNull()
            lesson.due != null && lesson.passed && counted?.date?.day() == today
        }
        val plan = when {
            open != null -> "Today: ${title(open)}"
            done != null -> "Done today · ${title(done)}"
            planned.isNotEmpty() -> "Day off · next ${name(planned.first().due!!, today, dayName)}"
            else -> "No lessons planned"
        }
        val ayat = lessons.filter { it.passed }.flatMap { lesson -> lesson.ayat.map { lesson.surah to it } }.distinct().size
        val passed = "$ayat ${if (ayat == 1) "ayah" else "ayat"} ${if (practice == QuranPractice.Hifz) "memorised" else "passed"}"
        val attempts = lessons.flatMap { it.attempts }
        return ChildRow(plan, "${practice.stage.title} · $passed", null, secondsOn(today, attempts) { it.seconds }, streak(today, attempts))
    }

    /** Without the book: the page, and whether there is a lesson. The Qaida feature says more. */
    fun qaida(state: QaidaLessonStore.State, child: UUID, today: LocalDate, dayName: (LocalDate) -> String): ChildRow {
        val lessons = state.lessons.filter { it.childID == child }
        val made = lessons.filter { it.quick == null && !it.isQuiz && it.due != null }
        val planned = made.filter { !it.passed }.sortedBy { it.due }
        val open = planned.firstOrNull { it.due!!.day() <= today }
        val page = state.track(child).page ?: 0
        val plan = when {
            open?.started != null -> "Not finished: ${open.started!!.progress}"
            open != null -> "Today’s lesson is ready"
            made.any { it.passed && it.attempts.lastOrNull()?.date?.day() == today } -> "Done today"
            planned.isNotEmpty() -> "Day off · next ${name(planned.first().due!!, today, dayName)}"
            else -> "No lessons planned"
        }
        val attempts = lessons.flatMap { it.attempts }.filter { attempt -> attempt.items.any { it.tries > 0 } }
        return ChildRow(plan, if (page > 0) "Page $page of $QAIDA_PAGES" else "Not begun", page / QAIDA_PAGES.toFloat(), secondsOn(today, attempts) { it.seconds }, streak(today, attempts))
    }

    const val QAIDA_PAGES = 39

    /** Such as "Al-Mulk · Ayat 1–5". */
    private fun title(lesson: QuranLessonPlan): String {
        val ayat = lesson.ayat
        val whole = ayat == (ayat.first()..ayat.last()).toList()
        return "${lesson.surahName} · " + if (ayat.size == 1) "Ayah ${ayat.first()}" else if (whole) "Ayat ${ayat.first()}–${ayat.last()}" else "Ayat ${ayat.joinToString()}"
    }

    private fun name(due: Instant, today: LocalDate, dayName: (LocalDate) -> String): String = when (val day = due.day()) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> dayName(day)
    }

    private fun <A : LessonAttempt> secondsOn(day: LocalDate, attempts: List<A>, seconds: (A) -> Double) = attempts.filter { it.date.day() == day }.sumOf(seconds)

    /** Days in a row with practice, up to today, or to yesterday while today has none yet. */
    internal fun streak(today: LocalDate, attempts: List<LessonAttempt>): Int {
        val days = attempts.map { it.date.day() }.toSet()
        var day = if (today in days) today else today.minusDays(1)
        var count = 0
        while (day in days) { count++; day = day.minusDays(1) }
        return count
    }
}
