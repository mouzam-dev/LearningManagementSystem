package com.mujassir.daura.core.data.prayer

import com.mujassir.daura.core.data.place.Place
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** The six times of a day. [key] is what the prayer log keeps. */
enum class PrayerKind(val key: String, val title: String, val arabic: String) {
    Fajr("fajr", "Fajr", "الفجر"),
    Sunrise("sunrise", "Sunrise", "الشروق"),
    Dhuhr("dhuhr", "Dhuhr", "الظهر"),
    Asr("asr", "Asr", "العصر"),
    Maghrib("maghrib", "Maghrib", "المغرب"),
    Isha("isha", "Isha", "العشاء");

    val isPrayer get() = this != Sunrise

    companion object {
        /** The five daily prayers, without sunrise. */
        val daily = entries.filter { it.isPrayer }
        fun of(key: String?) = entries.firstOrNull { it.key == key }
    }
}

data class PrayerMoment(val kind: PrayerKind, val at: Instant)

/** A way to work out the six times of a day, in the order of [PrayerKind]. */
fun interface PrayerMethod {
    fun times(latitude: Double, longitude: Double, day: LocalDate, zone: ZoneId): List<PrayerMoment>
}

/**
 * Umm al-Qura as the iPhone app has it: Fajr at 18.5°, Asr at one shadow length, Isha 90 minutes after Maghrib, also in
 * Ramadan. Both apps must agree to the second, so nothing here is rounded or refined.
 */
object UmmAlQura : PrayerMethod {
    override fun times(latitude: Double, longitude: Double, day: LocalDate, zone: ZoneId): List<PrayerMoment> {
        val offset = day.atTime(LocalTime.NOON).atZone(zone).offset.totalSeconds / 3600.0
        val sun = Sun(julian(day) - longitude / 360)
        fun clock(hours: Double): Instant {
            val local = fixHour(hours + offset - longitude / 15)
            val hour = local.toInt()
            val minutes = (local - hour) * 60
            val minute = minutes.toInt()
            return day.atTime(hour, minute, ((minutes - minute) * 60).toInt()).atZone(zone).toInstant()
        }
        fun away(angle: Double) =
            deg(acos(((-sin(rad(angle)) - sin(sun.declination) * sin(rad(latitude))) / (cos(sun.declination) * cos(rad(latitude)))).coerceIn(-1.0, 1.0))) / 15

        val noon = sun.noon
        val maghrib = clock(noon + away(HORIZON))
        val asr = -deg(atan(1 / (SHADOW + tan(rad(abs(latitude - deg(sun.declination)))))))
        return listOf(
            PrayerMoment(PrayerKind.Fajr, clock(noon - away(FAJR))),
            PrayerMoment(PrayerKind.Sunrise, clock(noon - away(HORIZON))),
            PrayerMoment(PrayerKind.Dhuhr, clock(noon)),
            PrayerMoment(PrayerKind.Asr, clock(noon + away(asr))),
            PrayerMoment(PrayerKind.Maghrib, maghrib),
            PrayerMoment(PrayerKind.Isha, maghrib + ISHA),
        )
    }

    private const val FAJR = 18.5
    private const val HORIZON = 0.833
    private const val SHADOW = 1.0
    private val ISHA = Duration.ofMinutes(90)

    /** Where the sun is on a Julian day: its declination in radians, and solar noon in hours. */
    private class Sun(jd: Double) {
        val declination: Double
        val noon: Double

        init {
            val d = jd - 2451545.0
            val g = rad(fixAngle(357.529 + 0.98560028 * d))
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = rad(fixAngle(q + 1.915 * sin(g) + 0.020 * sin(2 * g)))
            val e = rad(23.439 - 0.00000036 * d)
            declination = asin((sin(e) * sin(l)).coerceIn(-1.0, 1.0))
            noon = fixHour(12 - (q / 15 - fixHour(deg(atan2(cos(e) * sin(l), cos(l))) / 15)))
        }
    }

    private fun julian(day: LocalDate): Double {
        val early = day.monthValue <= 2
        val y = if (early) day.year - 1 else day.year
        val m = if (early) day.monthValue + 12 else day.monthValue
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day.dayOfMonth + b - 1524.5
    }

    private fun rad(degrees: Double) = degrees * Math.PI / 180
    private fun deg(radians: Double) = radians * 180 / Math.PI
    private fun fixAngle(a: Double) = (a % 360).let { if (it < 0) it + 360 else it }
    private fun fixHour(a: Double) = (a % 24).let { if (it < 0) it + 24 else it }
}

/** The time that is now, from Fajr, sunrise and the four others, and the one that comes next. */
data class PrayerSpan(val from: PrayerMoment, val to: PrayerMoment) {
    operator fun contains(now: Instant) = now >= from.at && now < to.at
    /** How much of the time between the two has passed, 0 to 1. */
    fun progress(now: Instant): Float {
        val total = Duration.between(from.at, to.at).toMillis()
        return if (total <= 0) 0f else (Duration.between(from.at, now).toMillis().toFloat() / total).coerceIn(0f, 1f)
    }
}

/** Prayer times for the app, the reminders and the widgets. No network and no Android in here. */
object PrayerTimes {
    /** The one place that says how the times are worked out (agreed rule A2). */
    val method: PrayerMethod = UmmAlQura

    fun on(day: LocalDate, place: Place, zone: ZoneId = ZoneId.systemDefault()): List<PrayerMoment> =
        method.times(place.latitude, place.longitude, day, zone)

    fun fajr(day: LocalDate, place: Place, zone: ZoneId = ZoneId.systemDefault()): Instant = on(day, place, zone).first().at

    /** Yesterday, today and tomorrow in order. Isha can fall after midnight, so a day's own times are not enough. */
    private fun around(now: Instant, place: Place, zone: ZoneId): List<PrayerMoment> {
        val today = now.atZone(zone).toLocalDate()
        return (-1L..1L).flatMap { on(today.plusDays(it), place, zone) }.sortedBy { it.at }
    }

    /** The next of the five prayers. Sunrise is passed over. */
    fun next(after: Instant, place: Place, zone: ZoneId = ZoneId.systemDefault()): PrayerMoment =
        around(after, place, zone).first { it.kind.isPrayer && it.at > after }

    /** What is now and next on the card. Sunrise counts here, because Fajr ends with it. */
    fun span(now: Instant, place: Place, zone: ZoneId = ZoneId.systemDefault()): PrayerSpan {
        val moments = around(now, place, zone)
        val index = moments.indexOfLast { it.at <= now }
        return PrayerSpan(moments[index], moments[index + 1])
    }

    /**
     * The next reminder, and the moment it goes off: the start of its minute, as clocks show it. Asked again at that very
     * moment, it gives the prayer after it.
     */
    fun nextReminder(now: Instant, place: Place, zone: ZoneId = ZoneId.systemDefault()): PrayerMoment =
        around(now, place, zone).filter { it.kind.isPrayer }.map { it.copy(at = it.at.truncatedTo(ChronoUnit.MINUTES)) }.first { it.at > now }
}

/** Days of the Umm al-Qura calendar. They change at midnight, as on iOS. */
object Hijri {
    private val months = listOf(
        "Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani", "Jumada al-Ula", "Jumada al-Akhirah", "Rajab", "Sha'ban", "Ramadan", "Shawwal",
        "Dhu al-Qa'dah", "Dhu al-Hijjah",
    )
    private val arabicMonths = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة",
    )

    /** Such as "13 Rajab 1448 AH". */
    fun english(day: LocalDate) = parts(day)?.let { (d, m, y) -> "$d ${months[m - 1]} $y AH" }.orEmpty()
    /** Such as "13 رجب، 1448 هـ". */
    fun arabic(day: LocalDate) = parts(day)?.let { (d, m, y) -> "$d ${arabicMonths[m - 1]}، $y هـ" }.orEmpty()

    /** null outside the years the calendar is known for, which end in 2174. */
    private fun parts(day: LocalDate): Triple<Int, Int, Int>? = runCatching {
        val date = HijrahDate.from(day)
        Triple(date.get(ChronoField.DAY_OF_MONTH), date.get(ChronoField.MONTH_OF_YEAR), date.get(ChronoField.YEAR))
    }.getOrNull()
}
