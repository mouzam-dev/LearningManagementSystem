package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.day
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// How ayat, lessons and days are written.

/** 1, 2, 3, 7 as "1–3, 7". */
fun ranges(ayat: Collection<Int>): String {
    val parts = mutableListOf<IntRange>()
    for (ayah in ayat) {
        val last = parts.lastOrNull()
        if (last != null && last.last == ayah - 1) parts[parts.size - 1] = last.first..ayah else parts += ayah..ayah
    }
    return parts.joinToString { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
}

/** Such as "Ayah 3" or "Ayat 1–5, 8". */
fun ayatTitle(ayat: Collection<Int>) = "${if (ayat.size == 1) "Ayah" else "Ayat"} ${ranges(ayat)}"
/** Such as "1 ayah" or "5 ayat". */
fun ayatCount(count: Int) = if (count == 1) "1 ayah" else "$count ayat"
fun times(count: Int) = if (count == 1) "1 time" else "$count times"
fun retriesLeft(count: Int) = if (count == 1) "1 retry" else "$count retries"

/** Such as "Ayat 1–5". */
val QuranLessonPlan.range: String get() {
    val (first, last) = minOf(from, to) to maxOf(from, to)
    val own = picked
    if (own != null && own.size > 1 && own != (first..last).toList()) return "Ayat ${own.joinToString()}"
    return if (first == last) "Ayah $first" else "Ayat $first–$last"
}
/** Such as "Al-Mulk · Ayat 1–5". */
val QuranLessonPlan.title get() = "$surahName · $range"
/** Such as "5 lines · 1 time each ayah". */
val QuranLessonPlan.length: String get() {
    val size = lines?.let(QuranLines::describe) ?: ayatCount(ayat.size)
    return if (practice == QuranPractice.Hifz) "$size · from memory" else "$size · ${times(repeats)} each ayah"
}
val QuranLessonPlan.status get() = if (passed) "Passed" else if (attempts.isEmpty()) "To do" else "In progress"

/** The ayat that still had a mistake after the last attempt, with the missed ones practised after it. */
val QuranLessonPlan.missed: List<Int> get() = attempts.lastOrNull()?.let { last -> complete(last).ayat.filter { !it.isRight }.map { it.ayah } }.orEmpty()

/** Such as "Attempt 2 + missed ayat". */
fun QuranLessonPlan.titleOf(attempt: QuranAttempt) = "Attempt ${number(attempt)}" + if (attempt.kind == PracticeKind.Missed) " + missed ayat" else ""

/** Whether an attempt's recordings are still one take: recited in one go, with no ayah recited again afterwards. */
fun QuranLessonPlan.isFlow(attempt: QuranAttempt): Boolean {
    val kept = complete(attempt).ayat.filter { it.recording != null }.map { it.attempt ?: attempt.id }.toSet()
    return kept.size == 1 && attempts.firstOrNull { it.id == kept.single() }?.flow == true
}

val QuranAttempt.hasRecordings get() = ayat.any { it.recording != null }

/** The best attempt, the latest of equals: the one to watch again. */
val QuranLessonPlan.shownBest: QuranAttempt? get() = attempts.reversed().maxByOrNull { complete(it).score }

/** Such as "3 min 20 s". */
fun duration(seconds: Double): String {
    val total = seconds.roundToInt()
    return if (total < 60) "$total s" else if (total % 60 == 0) "${total / 60} min" else "${total / 60} min ${total % 60} s"
}

private val shortDay = DateTimeFormatter.ofPattern("EEE d MMM")
/** "today", "tomorrow", "yesterday" or "Tue 22 Dec". */
fun dayName(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> "today"
    today.plusDays(1) -> "tomorrow"
    today.minusDays(1) -> "yesterday"
    else -> day.format(shortDay)
}
fun dayName(due: Instant?, today: LocalDate = LocalDate.now()) = due?.let { dayName(it.day(), today) }.orEmpty()
fun shortDate(day: LocalDate): String = day.format(shortDay)
