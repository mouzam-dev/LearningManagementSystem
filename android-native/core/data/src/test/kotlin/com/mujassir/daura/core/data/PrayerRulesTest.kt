package com.mujassir.daura.core.data

import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.place.ZonePlaces
import com.mujassir.daura.core.data.prayer.Hijri
import com.mujassir.daura.core.data.prayer.PrayerDay
import com.mujassir.daura.core.data.prayer.PrayerHistory
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.data.prayer.Qibla
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reference values come from the iPhone app's own calculator (document 01, sections 5 and 10). */
class PrayerRulesTest {
    private class City(lat: Double, lng: Double, zone: String) {
        val place = Place(lat, lng, "")
        val zone: ZoneId = ZoneId.of(zone)
        fun at(text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()
    }
    private val makkah = City(21.4225, 39.8262, "Asia/Riyadh")
    private val karachi = City(24.8607, 67.0011, "Asia/Karachi")
    private val london = City(51.5074, -0.1278, "Europe/London")
    private val newYork = City(40.7128, -74.0060, "America/New_York")
    private val jakarta = City(-6.2088, 106.8456, "Asia/Jakarta")
    private val oslo = City(59.9139, 10.7522, "Europe/Oslo")

    private fun check(city: City, day: String, times: String) {
        val date = LocalDate.parse(day)
        val found = PrayerTimes.on(date, city.place, city.zone).map { it.at.atZone(city.zone) }
        assertEquals("$day", times, found.joinToString(" ") { "%02d:%02d:%02d".format(it.hour, it.minute, it.second) })
        assertTrue(found.dropLast(1).all { it.toLocalDate() == date })
    }

    @Test fun `times match the iPhone to the second`() {
        check(makkah, "2026-03-20", "05:09:05 06:25:12 12:28:20 15:53:03 18:31:28 20:01:28")
        check(makkah, "2026-06-21", "04:11:13 05:39:15 12:22:23 15:42:12 19:05:31 20:35:31")
        check(makkah, "2026-12-22", "05:32:28 06:54:09 12:18:57 15:22:56 17:43:44 19:13:44")
        check(karachi, "2026-06-21", "04:11:18 05:43:14 12:33:40 15:55:05 19:24:06 20:54:06")
        check(karachi, "2026-12-22", "05:48:39 07:12:28 12:30:12 15:28:20 17:47:56 19:17:56")
        check(london, "2026-03-29", "04:42:44 06:43:25 13:05:25 16:33:47 19:27:25 20:57:25")
        check(london, "2026-06-21", "01:02:13 04:43:04 13:02:13 17:25:02 21:21:22 22:51:22")
        check(london, "2026-12-22", "05:56:24 08:04:03 11:58:49 13:37:46 15:53:35 17:23:35")
        check(newYork, "2026-06-21", "03:13:41 05:24:59 12:57:47 16:58:02 20:30:34 22:00:34")
        check(jakarta, "2026-12-22", "04:17:42 05:36:18 11:50:46 15:18:05 18:05:15 19:35:15")
        check(oslo, "2026-06-21", "01:18:42 03:53:44 13:18:42 18:00:18 22:43:40 00:13:40")
        assertEquals(oslo.at("2026-06-22T00:13:40"), PrayerTimes.on(LocalDate.parse("2026-06-21"), oslo.place, oslo.zone).last().at)
    }

    @Test fun `hijri days`() {
        assertEquals("1 Shawwal 1447 AH", Hijri.english(LocalDate.parse("2026-03-20")))
        assertEquals("6 Muharram 1448 AH", Hijri.english(LocalDate.parse("2026-06-21")))
        assertEquals("13 Rajab 1448 AH", Hijri.english(LocalDate.parse("2026-12-22")))
        assertEquals("13 رجب، 1448 هـ", Hijri.arabic(LocalDate.parse("2026-12-22")))
        assertEquals("", Hijri.english(LocalDate.parse("2400-01-01")))
    }

    private fun span(city: City, at: String) = PrayerTimes.span(city.at(at), city.place, city.zone).let { it.from.kind to it.to.kind }
    private fun next(city: City, at: String) = PrayerTimes.next(city.at(at), city.place, city.zone)

    @Test fun `the card counts sunrise and the list does not`() {
        assertEquals(PrayerKind.Fajr to PrayerKind.Sunrise, span(makkah, "2026-12-22T06:44:00"))
        assertEquals(PrayerKind.Dhuhr, next(makkah, "2026-12-22T06:44:00").kind)
        assertEquals(PrayerKind.Isha to PrayerKind.Fajr, span(makkah, "2026-12-22T23:00:00"))
        assertEquals(LocalDate.parse("2026-12-23"), next(makkah, "2026-12-22T23:00:00").at.atZone(makkah.zone).toLocalDate())
        assertEquals(PrayerKind.Isha to PrayerKind.Fajr, span(makkah, "2026-12-22T03:00:00"))
        // Isha after midnight belongs to the day before, and is still to come.
        assertEquals(PrayerKind.Maghrib to PrayerKind.Isha, span(oslo, "2026-06-22T00:05:00"))
        assertEquals(PrayerKind.Isha, next(oslo, "2026-06-22T00:05:00").kind)
        val half = PrayerTimes.span(makkah.at("2026-12-22T06:13:18"), makkah.place, makkah.zone)
        assertEquals(0.5f, half.progress(makkah.at("2026-12-22T06:13:18")), 0.001f)
        assertEquals(1f, half.progress(makkah.at("2026-12-22T09:00:00")), 0f)
    }

    @Test fun `reminders go off at the start of the minute, five a day, one after the other`() {
        var now = makkah.at("2026-12-22T00:00:00")
        val planned = List(40) { PrayerTimes.nextReminder(now, makkah.place, makkah.zone).also { now = it.at } }
        assertEquals(makkah.at("2026-12-22T05:32:00"), planned.first().at)
        assertEquals(PrayerKind.daily, planned.take(5).map { it.kind })
        assertTrue(planned.none { it.kind == PrayerKind.Sunrise })
        assertTrue(planned.all { it.at == it.at.truncatedTo(ChronoUnit.MINUTES) })
        assertEquals(40, planned.map { it.at }.distinct().size)
        // Day 8 and the clock change are nothing special.
        assertEquals(LocalDate.parse("2026-12-29"), planned.last().at.atZone(makkah.zone).toLocalDate())
        assertEquals(london.at("2026-03-29T04:42:00"), PrayerTimes.nextReminder(london.at("2026-03-28T23:30:00"), london.place, london.zone).at)
        // A moment into the minute is too late for that prayer.
        assertEquals(PrayerKind.Dhuhr, PrayerTimes.nextReminder(makkah.at("2026-12-22T05:32:10"), makkah.place, makkah.zone).kind)
    }

    @Test fun `the day turns over at Fajr`() {
        val now = makkah.at("2026-12-22T00:30:00")
        val night = PrayerDay.at(now, makkah.place, makkah.zone)
        assertEquals(LocalDate.parse("2026-12-21"), night.day)
        assertTrue(night.isLastNight)
        assertTrue(night.isOpen(PrayerKind.Isha, now))
        val fajr = PrayerDay.at(makkah.at("2026-12-22T05:32:28"), makkah.place, makkah.zone)
        assertEquals(LocalDate.parse("2026-12-22"), fajr.day)
        assertFalse(fajr.isLastNight)
    }

    @Test fun `a tick opens with its prayer`() {
        val before = makkah.at("2026-12-22T15:21:56")
        val day = PrayerDay.at(before, makkah.place, makkah.zone)
        assertFalse(day.isOpen(PrayerKind.Asr, before))
        assertTrue(day.isOpen(PrayerKind.Asr, makkah.at("2026-12-22T15:22:56")))
        assertTrue(day.isOpen(PrayerKind.Isha, before, day.day.minusDays(1)))
        assertFalse(day.isOpen(PrayerKind.Fajr, before, day.day.plusDays(1)))
    }

    private val today = LocalDate.parse("2026-12-22")
    private val five = PrayerKind.daily.map { it.key }
    private fun history(vararg days: List<String>) = PrayerHistory(days.withIndex().associate { (back, marks) -> today.minusDays(back.toLong()) to marks })

    @Test fun `streak rules`() {
        val excused = listOf(PrayerHistory.EXCUSED)
        val three = five.take(3)
        assertEquals(2, history(three, five, excused, five).streak(today))
        assertEquals(3, history(five, five, excused, five).streak(today))
        assertEquals(0, history().streak(today))
        assertEquals(1, history(five).streak(today))
        // A missed day stops it, and marking it as excused joins both sides.
        assertEquals(1, history(three, five, three, five).streak(today))
        assertEquals(2, history(three, five, three + excused, five).streak(today))
        // An excused day adds nothing, even with all five.
        assertEquals(1, history(five + excused, five + excused, five).streak(today))
    }

    @Test fun `qibla bearings and distances`() {
        fun check(city: City, bearing: Double, km: Double) {
            assertEquals(bearing, Qibla.bearing(city.place.latitude, city.place.longitude), 0.005)
            assertEquals(km, Qibla.distanceKm(city.place.latitude, city.place.longitude), 0.05)
        }
        check(karachi, 267.74, 2800.1)
        check(london, 118.99, 4793.8)
        check(newYork, 58.48, 10306.3)
        check(jakarta, 295.15, 7920.1)
        check(oslo, 139.03, 4850.6)
        assertEquals(2.0, Qibla.turn(1.0, 359.0), 1e-9)
        assertEquals(-2.0, Qibla.turn(359.0, 1.0), 1e-9)
        assertEquals("W", Qibla.compassPoint(267.74))
        assertEquals("N", Qibla.compassPoint(350.0))
    }

    @Test fun `a time zone gives its city, also under its old name`() {
        val lines = listOf("Asia/Karachi 24.87 67.05", "Asia/Kolkata 22.53 88.37", "America/New_York 40.71 -74.01")
        val canonical = { id: String -> if (id == "Asia/Kolkata") "Asia/Calcutta" else id }
        assertEquals(Place(40.71, -74.01, "New York", true), ZonePlaces.find("America/New_York", lines, canonical))
        assertEquals(Place(22.53, 88.37, "Kolkata", true), ZonePlaces.find("Asia/Calcutta", lines, canonical))
        assertEquals(Place(21.42, 75.0, "GMT+05:00", true), ZonePlaces.find("GMT+05:00", lines, canonical))
    }
}
