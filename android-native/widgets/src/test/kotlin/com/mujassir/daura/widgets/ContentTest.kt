package com.mujassir.daura.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Profile
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.PrayerHistory
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.widgets.PrayerView.When
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentTest {
    private val lahore = Place(31.55, 74.34, "Lahore")
    private val zone = ZoneId.of("Asia/Karachi")
    private val day = LocalDate.of(2026, 12, 22)
    private fun at(hour: Int, minute: Int = 0, on: LocalDate = day, zone: ZoneId = this.zone) = on.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()
    private fun clock(zone: ZoneId) = { at: Instant -> at.atZone(zone).toLocalTime().withSecond(0).toString() }
    private fun prayer(now: Instant, place: Place = lahore, zone: ZoneId = this.zone) = PrayerView.of(now, place, zone, clock(zone))
    private fun time(kind: PrayerKind, on: LocalDate = day) = PrayerTimes.on(on, lahore, zone).first { it.kind == kind }.at

    // Prayer times

    @Test fun `the next prayer passes over sunrise`() {
        val view = prayer(time(PrayerKind.Sunrise).minusSeconds(60))
        assertEquals(PrayerKind.Dhuhr, view.kind)
        assertEquals(listOf(When.Past, When.Next, When.Later, When.Later, When.Later), view.list.map { it.on })
        assertEquals(PrayerKind.daily, view.list.map { it.kind })
    }

    @Test fun `at its very second a prayer is no longer the next`() {
        val asr = time(PrayerKind.Asr)
        assertEquals(PrayerKind.Asr, prayer(asr.minusSeconds(1)).kind)
        assertEquals(PrayerKind.Maghrib, prayer(asr).kind)
    }

    @Test fun `after Isha the list is tomorrow's, with its Fajr next`() {
        val view = prayer(at(23))
        assertTrue(view.isTomorrow)
        assertEquals(PrayerKind.Fajr, view.kind)
        assertEquals(time(PrayerKind.Fajr, day.plusDays(1)), view.at)
        assertEquals(listOf(When.Next) + List(4) { When.Later }, view.list.map { it.on })
        assertEquals(view.time, view.list.first().time)
    }

    @Test fun `before Fajr the list is today's`() {
        val view = prayer(at(1))
        assertFalse(view.isTomorrow)
        assertEquals(time(PrayerKind.Fajr), view.at)
        assertEquals(When.Next, view.list.first().on)
    }

    @Test fun `an Isha after midnight keeps the list of its own day`() {
        val oslo = Place(59.91, 10.75, "Oslo")
        val zone = ZoneId.of("Europe/Oslo")
        val june = LocalDate.of(2026, 6, 21)
        val view = prayer(at(0, 2, june, zone), oslo, zone)
        assertEquals(PrayerKind.Isha, view.kind)
        assertEquals(When.Next, view.list.last().on)
        assertTrue(view.list.dropLast(1).all { it.on == When.Past })
        assertFalse(view.isTomorrow)
    }

    // When they change

    private fun next(now: Instant, vararg turns: Turns) = Turns.next(turns.toList(), now, lahore, zone)

    @Test fun `the alarm is for the next prayer or midnight, whichever is first`() {
        assertEquals(time(PrayerKind.Asr), next(at(14), Turns.Prayers, Turns.Days))
        assertEquals(at(0, on = day.plusDays(1)), next(at(22), Turns.Prayers))
        assertEquals(time(PrayerKind.Fajr), next(at(0), Turns.Prayers))
    }

    @Test fun `each moment leads to a later one`() {
        var now = at(0)
        val moments = generateSequence { next(now, Turns.Prayers)!!.also { assertTrue(it > now); now = it } }.take(12).toList()
        // Five prayers and a midnight on each of two days.
        assertEquals(at(0, on = day.plusDays(2)), moments.last())
    }

    @Test fun `the verse needs only midnight, and the Qibla nothing`() {
        assertEquals(at(0, on = day.plusDays(1)), next(at(14), Turns.Days, Turns.Never))
        assertNull(next(at(14), Turns.Never))
        assertNull(next(at(14)))
    }

    @Test fun `midnight is the start of the day also where the clocks change at midnight`() {
        val beirut = ZoneId.of("Asia/Beirut")
        val eve = LocalDate.of(2026, 3, 28)
        val midnight = Turns.next(listOf(Turns.Days), at(22, on = eve, zone = beirut), Place(33.89, 35.5, "Beirut"), beirut)!!
        assertEquals(eve.plusDays(1), midnight.atZone(beirut).toLocalDate())
        assertEquals(eve, midnight.minusSeconds(1).atZone(beirut).toLocalDate())
    }

    // Tracker

    private val full = PrayerKind.daily.map { it.key }
    private fun tracker(now: Instant, days: Map<LocalDate, List<String>>) = TrackerView.of(now, lahore, zone, "myself", PrayerHistory(days), clock(zone))

    @Test fun `half past midnight still tracks yesterday, all open`() {
        val view = tracker(at(0, 30), mapOf(day.minusDays(1) to full - "isha", day.minusDays(2) to full))
        assertEquals(day.minusDays(1), view.day)
        assertTrue(view.isLastNight)
        assertEquals("4 of 5 prayed", view.status)
        assertEquals("1 day streak", view.streakText)
        assertTrue(view.ticks.all(view::canTap))
        assertTrue(SalahTrackerWidget.spoken(view).contains("until Fajr"))
    }

    @Test fun `a prayer opens at its time, and a tick can always be taken back`() {
        val before = tracker(time(PrayerKind.Asr).minusSeconds(60), mapOf(day to listOf("fajr", "isha")))
        assertEquals(listOf("Prayed", "Not ticked", "Not time yet", "Not time yet", "Prayed"), before.ticks.map { it.state })
        assertEquals(listOf(true, true, false, false, true), before.ticks.map(before::canTap))
        assertTrue(tracker(time(PrayerKind.Asr), emptyMap()).ticks[2].isOpen)
    }

    @Test fun `the fifth tick adds today to the streak`() {
        val past = mapOf(day.minusDays(1) to full, day.minusDays(2) to listOf("excused"), day.minusDays(3) to full)
        assertEquals(2, tracker(at(23), past + (day to full.take(3))).streak)
        val done = tracker(at(23), past + (day to full))
        assertEquals("All five prayed", done.status)
        assertEquals("3 days streak", done.streakText)
    }

    @Test fun `an excused day has nothing to tap`() {
        val view = tracker(at(23), mapOf(day to listOf("fajr", "excused")))
        assertEquals("Excused today", view.status)
        assertTrue(view.ticks.none(view::canTap))
    }

    // Qur'an

    @Test fun `the player goes before the reading place`() {
        val place = ReadingText("15, 1", "15-Line Mushaf", "Page 293 · Al-Kahf 18:10")
        fun view(status: QuranPlayback.Status, reading: ReadingText? = place) = QuranView.of(QuranPlayback.Now(status, "Al-Mulk · Ayah 3", "A reciter"), reading)
        assertEquals(QuranView("15-Line Mushaf", "Page 293 · Al-Kahf 18:10", "A reciter", isOn = false, canPause = false), view(QuranPlayback.Status.Idle))
        assertEquals("Read the Qur'an", view(QuranPlayback.Status.Idle, null).label)
        assertEquals(QuranView("Now Playing", "Al-Mulk · Ayah 3", "A reciter", isOn = true, canPause = true), view(QuranPlayback.Status.Playing))
        assertEquals("Paused", view(QuranPlayback.Status.Paused).label)
        assertFalse(view(QuranPlayback.Status.Paused).canPause)
    }

    // Learning

    @Test fun `only the places somebody learns in show`() {
        val told = Stage.entries.associateWith { LearningTile(it, "Told ${it.key}") }
        assertEquals(listOf("Told nazra"), LearningView.of(listOf(Stage.Nazra), told, 12).tiles.map { it.title })
    }

    @Test fun `without the features the Qaida still has its page`() {
        val view = LearningView.of(Stage.entries, emptyMap(), 12)
        assertEquals("Page 12 of 39", view.lead.title)
        assertEquals(listOf("Page 12 of 39", "Recite with a reciter", "Recite from memory"), view.tiles.map { it.title })
        assertTrue(LearningView.nobody.tiles.none { it.used })
    }

    @Test fun `the small one shows what is late, then what is used`() {
        fun card(stage: Stage, state: LearningCard.State, used: Boolean = true) = LearningTile.of(LearningCard(stage, "T", "D", state, used = used))
        val nazra = card(Stage.Nazra, LearningCard.State.Free)
        val hifz = card(Stage.Hifz, LearningCard.State.Late)
        assertEquals(Stage.Hifz, LearningView(listOf(card(Stage.Qaida, LearningCard.State.Free), nazra, hifz)).lead.stage)
        assertEquals(Stage.Nazra, LearningView(listOf(card(Stage.Qaida, LearningCard.State.Nothing, used = false), nazra)).lead.stage)
    }

    // Whose they are

    private val ali = Child(name = "Ali", stages = listOf(Stage.Nazra))
    private val shared = Who(all = listOf(ali), sharing = true, locked = true, profile = Profile.Choosing)

    @Test fun `nothing personal while the profile screen waits`() {
        assertNull(WidgetPerson.of(shared, isOpened = true, lastChild = ""))
        // Also when a child used it before: somebody chose to leave that profile.
        assertNull(WidgetPerson.of(shared, isOpened = true, lastChild = ali.id.key))
        // Myself behind the lock is not remembered.
        assertNull(WidgetPerson.of(shared, isOpened = false, lastChild = ""))
    }

    @Test fun `a process started for a widget stays with the child`() {
        val person = WidgetPerson.of(shared, isOpened = false, lastChild = ali.id.key)
        assertEquals(WidgetPerson(ali.id.key, listOf(Stage.Nazra), isLive = false), person)
        assertEquals(person, WidgetPerson.of(shared.copy(locked = false, profile = Profile.Myself), isOpened = false, lastChild = ali.id.key))
        // Removed, moved to a phone of their own, or sharing was turned off.
        assertNull(WidgetPerson.of(shared.copy(all = listOf(Child(name = "Sara"))), isOpened = false, lastChild = ali.id.key))
        assertNull(WidgetPerson.of(shared.copy(all = listOf(ali, Child(name = "Sara")), away = setOf(ali.id)), isOpened = false, lastChild = ali.id.key))
        assertEquals("myself", WidgetPerson.of(shared.copy(sharing = false), isOpened = false, lastChild = ali.id.key)?.person)
    }

    @Test fun `each person has their own, and a visit changes nothing`() {
        val child = shared.copy(profile = Profile.OfChild(ali.id))
        assertEquals(WidgetPerson(ali.id.key, listOf(Stage.Nazra), isLive = true), WidgetPerson.of(child, true, ""))
        assertEquals(listOf(Stage.Nazra), WidgetPerson.of(child.copy(visiting = true), true, "")?.places)
        assertEquals(Stage.entries, WidgetPerson.of(shared.copy(profile = Profile.Myself), true, "")?.places)
        val own = Who(all = listOf(ali), role = FamilyRole.OwnDevice(ali.id))
        assertEquals(ali.id.key, WidgetPerson.of(own, false, "")?.person)
        assertEquals(ali.id.key, WidgetPerson.lastChild(child))
        assertEquals("", WidgetPerson.lastChild(shared))
        assertEquals("", WidgetPerson.lastChild(own))
    }

    // The rest

    @Test fun `the Qibla from Lahore and Makkah's north`() {
        assertEquals("260° W", QiblaView.of(lahore).text)
        assertEquals("180° S", QiblaView.of(Place(30.0, 39.826206, "North")).text)
        assertEquals("0° N", QiblaView.of(Place(10.0, 39.826207, "South")).text)
    }

    @Test fun `what looks the same has the same mark in every process`() {
        val view = Shown.Of(prayer(at(14)))
        assertEquals(view.toString(), Shown.Of(prayer(at(14, 5))).toString())
        assertNotEquals(view.toString(), Shown.Of(prayer(at(16))).toString())
        assertFalse(view.toString().contains('@'))
        assertEquals("SetUp", Shown.SetUp.toString())
    }

    @Test fun `every size has a layout that fits, and a wide tracker always has its ticks`() {
        fun size(width: Int, height: Int) = DpSize(width.dp, height.dp)
        assertEquals(PrayerForm.Line, PrayerForm.of(size(160, 80)))
        assertEquals(PrayerForm.Low, PrayerForm.of(size(110, 110)))
        assertEquals(PrayerForm.Small, PrayerForm.of(size(165, 185)))
        assertEquals(PrayerForm.Strip, PrayerForm.of(size(250, 110)))
        assertEquals(PrayerForm.Wide, PrayerForm.of(size(340, 185)))
        assertEquals(PrayerForm.Tall, PrayerForm.of(size(165, 380)))
        assertEquals(TrackerForm.Small, TrackerForm.of(size(165, 185)))
        assertEquals(TrackerForm.Row, TrackerForm.of(size(340, 185)))
        assertEquals(TrackerForm.Large, TrackerForm.of(size(340, 380)))
        assertEquals(TrackerForm.Marks, TrackerForm.of(roomOf(size(340, 185), 2f), size(340, 185)))
        assertEquals(LearningForm.Tiles, LearningForm.of(size(340, 185), 3))
        assertEquals(LearningForm.List, LearningForm.of(size(165, 380), 3))
        assertEquals(LearningForm.Small, LearningForm.of(size(340, 185), 1))
    }
}
