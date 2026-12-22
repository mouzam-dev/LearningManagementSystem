package com.mujassir.daura.core.data.lessons

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.floor

/** What the Qaida's and the Qur'an's lessons have in common. */
interface LessonPlan<A : LessonAttempt> {
    val id: UUID
    val created: Instant
    val child: String
    val childID: UUID?
    val due: Instant?
    /** In the order they were practised. */
    val attempts: List<A>
}

interface LessonAttempt {
    val id: UUID
    val date: Instant
    val kind: PracticeKind
}

/** The rounds of missed ones practised after a full attempt. They complete it, so they mean nothing without it. */
fun <A : LessonAttempt> LessonPlan<A>.rounds(after: LessonAttempt): List<A> {
    val start = attempts.indexOfFirst { it.id == after.id }
    if (after.kind != PracticeKind.Full || start < 0) return emptyList()
    return attempts.drop(start + 1).takeWhile { it.kind == PracticeKind.Missed }
}

internal object QuranCompletion {
    fun complete(lesson: QuranLessonPlan, attempt: QuranAttempt): QuranAttempt {
        if (attempt.kind != PracticeKind.Missed) return attempt
        val attempts = lesson.attempts
        val end = attempts.indexOfFirst { it.id == attempt.id }
        val start = if (end < 0) -1 else attempts.subList(0, end).indexOfLast { it.kind == PracticeKind.Full }
        if (start < 0) return attempt
        val ayat = attempts[start].ayat.map { it.copy(attempt = attempts[start].id) }.toMutableList()
        var seconds = attempts[start].seconds
        for (later in attempts.subList(start + 1, end + 1)) {
            seconds += later.seconds
            for (ayah in later.ayat) {
                val index = ayat.indexOfFirst { it.ayah == ayah.ayah }
                if (index >= 0 && ayah.correct >= ayat[index].correct) ayat[index] = ayah.copy(attempt = later.id)
            }
        }
        return attempt.copy(ayat = ayat, seconds = seconds)
    }
}

/** The day of a moment on this phone. Always the Gregorian day, whatever calendar the phone shows. */
fun Instant.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate = atZone(zone).toLocalDate()

/** Lessons keep noon, so that a change of time zone does not move them to another day. */
fun LocalDate.noon(zone: ZoneId = ZoneId.systemDefault()): Instant = atTime(LocalTime.NOON).atZone(zone).toInstant()

/** Rounded down, so that 69.6% does not show as a passed 70%. */
fun percent(score: Double): String = "${floor(score * 100 + 1e-6).toInt()}%"

/** The tabs of a lesson history. A lesson not passed is due once its day is over; until then it is still to do. */
enum class HistoryTab(val title: String) {
    ToDo("To do"), Due("Due"), Passed("Passed");

    companion object {
        fun of(passed: Boolean, due: Instant?, today: LocalDate = LocalDate.now()): HistoryTab =
            if (passed) Passed else if (due != null && due.day() < today) Due else ToDo
        /** Today's and earlier lessons belong in the history; later ones are "Coming up". */
        fun reached(due: Instant?, today: LocalDate = LocalDate.now()) = due == null || due.day() <= today
    }
}
