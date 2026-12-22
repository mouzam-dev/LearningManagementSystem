package com.mujassir.daura.core.data.lessons

import java.time.LocalDate

/** Works out daily lessons: how much goes on each day, and which days those are. No state and no screens. */
object LessonPlanner {
    /** A day of the plan: part of the items, or a day left free. */
    data class Day(val date: LocalDate, val items: IntRange?)

    /** 1 is Sunday, as in the shared records. */
    fun weekday(date: LocalDate): Int = date.dayOfWeek.value % 7 + 1

    /**
     * Where a day's lesson ends (not included) when it starts at [start]. It takes about [amount], stays within one
     * group when it can, and does not leave a scrap of that group for the day after.
     */
    fun end(start: Int, amount: Int, weights: List<Int>, groups: List<Int>, strict: Boolean = false): Int {
        var end = start
        var total = 0
        while (end < weights.size) {
            val scrap = maxOf(1, amount / 3)
            if (end > start && groups[end] != groups[end - 1] && (strict || total > scrap)) break
            if (end > start && total + weights[end] > amount) {
                var rest = 0
                var last = end
                while (last < weights.size && groups[last] == groups[end] && rest <= scrap) { rest += weights[last]; last++ }
                val finished = last == weights.size || groups[last] != groups[end]
                return if (finished && rest <= scrap && groups[end] == groups[end - 1]) last else end
            }
            total += weights[end]
            end++
        }
        return end
    }

    /**
     * [count] lessons from [first] on. Weekly days off and days that already have a lesson are passed over; [skipped]
     * days are listed as free. [amounts] overrides the amount of single days.
     */
    fun days(
        count: Int, first: LocalDate, weights: List<Int>, groups: List<Int>, amount: Int, amounts: Map<LocalDate, Int> = emptyMap(),
        daysOff: Set<Int>, taken: Set<LocalDate> = emptySet(), skipped: Set<LocalDate> = emptySet(), strict: Boolean = false,
    ): List<Day> {
        if (daysOff.size >= 7) return emptyList()
        val result = mutableListOf<Day>()
        var date = first
        var at = 0
        var made = 0
        while (made < count && at < weights.size) {
            if (date in skipped) {
                result += Day(date, null)
            } else if (date !in taken && weekday(date) !in daysOff) {
                val end = end(at, maxOf(1, amounts[date] ?: amount), weights, groups, strict)
                result += Day(date, at until end)
                at = end
                made++
            }
            date = date.plusDays(1)
        }
        return result
    }

    /**
     * The days [count] lessons move to: those they already have after [day] (or on it, when [including]), then the
     * practice days that follow.
     */
    fun slots(count: Int, day: LocalDate, including: Boolean, planned: List<LocalDate>, daysOff: Set<Int>): List<LocalDate> {
        val slots = planned.filter { it > day }.toMutableSet()
        if (including) slots += day
        var date = slots.maxOrNull() ?: day
        while (slots.size < count) {
            date = date.plusDays(1)
            if (daysOff.size >= 7 || weekday(date) !in daysOff) slots += date
        }
        return slots.sorted().take(count)
    }
}
