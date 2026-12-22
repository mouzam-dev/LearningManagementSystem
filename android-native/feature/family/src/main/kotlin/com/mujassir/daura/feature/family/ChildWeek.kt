package com.mujassir.daura.feature.family

import com.mujassir.daura.core.data.lessons.day
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** [result]: the lesson's score after it, and whether that passed. Asked only of the last one. */
class Practised(val at: Instant, val seconds: Double, val result: () -> Pair<Double, Boolean>)

/** How a child's last seven days went, from what is on this device. */
data class ChildWeek(
    /** Seconds of practice on each day, today last. */
    val days: List<Pair<LocalDate, Double>>,
    /** Days in a row, up to today, or up to yesterday while today has none yet. */
    val streak: Int, val last: Instant?, val score: Double, val passed: Boolean,
) {
    val today get() = days.last().second
    val practised get() = days.count { it.second > 0 }

    companion object {
        fun of(all: List<Practised>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): ChildWeek {
            val byDay = all.groupBy { it.at.day(zone) }
            val from = if (today in byDay) today else today.minusDays(1)
            val streak = generateSequence(from) { it.minusDays(1) }.takeWhile { it in byDay }.count()
            val last = all.maxByOrNull { it.at }
            val (score, passed) = last?.result?.invoke() ?: (0.0 to false)
            // Practice of a second or none still counts as a day.
            return ChildWeek((6L downTo 0L).map { today.minusDays(it) }.map { day -> day to (byDay[day]?.sumOf { it.seconds.coerceAtLeast(1.0) } ?: 0.0) }, streak, last?.at, score, passed)
        }
    }
}
