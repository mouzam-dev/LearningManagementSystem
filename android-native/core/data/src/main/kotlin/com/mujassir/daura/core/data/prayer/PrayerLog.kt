package com.mujassir.daura.core.data.prayer

import com.mujassir.daura.core.data.db.PrayerDao
import com.mujassir.daura.core.data.db.PrayerDayEntity
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.place.PlaceStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What one person ticked: for each day the names of prayers, and "excused". */
data class PrayerHistory(private val days: Map<LocalDate, List<String>> = emptyMap()) {
    fun isPrayed(kind: PrayerKind, day: LocalDate) = days[day]?.contains(kind.key) == true
    fun count(day: LocalDate) = PrayerKind.daily.count { isPrayed(it, day) }
    fun isComplete(day: LocalDate) = count(day) == PrayerKind.daily.size
    /** An excused day keeps the streak going and adds nothing to it. */
    fun isExcused(day: LocalDate) = days[day]?.contains(EXCUSED) == true

    /** Days in a row with all five prayed, up to [today]. Today only adds to it once complete, and never breaks it. */
    fun streak(today: LocalDate): Int {
        var total = if (isComplete(today) && !isExcused(today)) 1 else 0
        var day = today.minusDays(1)
        while (true) {
            if (!isExcused(day)) if (isComplete(day)) total++ else return total
            day = day.minusDays(1)
        }
    }

    companion object { const val EXCUSED = "excused" }
}

/**
 * The day whose prayers are being offered. It turns over at Fajr, not at midnight, so Isha prayed late at night still
 * belongs to the day before.
 */
data class PrayerDay(val day: LocalDate, val isLastNight: Boolean, private val opens: Map<PrayerKind, Instant>) {
    /** Whether [kind] has come in on [on], this day or an earlier one. */
    fun isOpen(kind: PrayerKind, now: Instant, on: LocalDate = day) = on < day || on == day && opens.getValue(kind) <= now

    companion object {
        fun at(now: Instant, place: Place, zone: ZoneId = ZoneId.systemDefault()): PrayerDay {
            val today = now.atZone(zone).toLocalDate()
            val times = PrayerTimes.on(today, place, zone)
            return if (now >= times.first().at) PrayerDay(today, false, times.associate { it.kind to it.at })
            else PrayerDay(today.minusDays(1), true, PrayerTimes.on(today.minusDays(1), place, zone).associate { it.kind to it.at })
        }
    }
}

/**
 * Which prayers each person ticked (agreed rule A1). Kept on this phone and never synced. A person is
 * [com.mujassir.daura.core.data.people.Who.person].
 */
@Singleton
class PrayerLog @Inject constructor(private val dao: PrayerDao, private val places: PlaceStore) {
    private val lock = Mutex()

    fun history(person: String): Flow<PrayerHistory> = dao.days(person).map { rows ->
        PrayerHistory(rows.mapNotNull { row -> runCatching { LocalDate.parse(row.day) to row.prayers.split(',') }.getOrNull() }.toMap())
    }.distinctUntilChanged()

    /**
     * Ticks a prayer, or takes the tick back. false: refused, because its time has not come in or the day is no longer
     * shown. A tick that is there can always be taken back.
     */
    suspend fun toggle(person: String, kind: PrayerKind, day: LocalDate, now: Instant = Instant.now()): Boolean {
        if (!kind.isPrayer) return false
        val current = PrayerDay.at(now, places.current())
        return change(person, day, kind.key) { day in current.shown() && current.isOpen(kind, now, day) }
    }

    /** Marks a day as excused, or takes that back. Its ticks are kept. */
    suspend fun toggleExcused(person: String, day: LocalDate, now: Instant = Instant.now()): Boolean {
        val current = PrayerDay.at(now, places.current())
        return change(person, day, PrayerHistory.EXCUSED) { day in current.shown() }
    }

    private suspend fun change(person: String, day: LocalDate, mark: String, mayAdd: () -> Boolean): Boolean = lock.withLock {
        val marks = dao.day(person, day.toString())?.prayers?.split(',').orEmpty()
        if (mark !in marks && !mayAdd()) return false
        val left = if (mark in marks) marks - mark else marks + mark
        if (left.isEmpty()) dao.delete(person, day.toString()) else dao.put(PrayerDayEntity(person, day.toString(), left.joinToString(",")))
        true
    }

    private fun PrayerDay.shown() = day.minusDays(SHOWN_DAYS - 1L)..day

    companion object { const val SHOWN_DAYS = 14 }
}
