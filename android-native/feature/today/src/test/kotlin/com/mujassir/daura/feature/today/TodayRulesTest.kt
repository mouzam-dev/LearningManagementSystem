package com.mujassir.daura.feature.today

import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.feature.prayer.PrayerCardSize
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TodayRulesTest {
    private fun keys(layout: TodayLayout) = layout.order.joinToString(",") { it.key }

    @Test fun `reading a layout`() {
        val layout = TodayLayout.of("verse,-prayer,quran")
        assertEquals("verse,prayer,tracker,quran,children,qaida,nazra,hifz,arabic,shortcuts", keys(layout))
        assertEquals(setOf(TodayCard.Prayer), layout.hidden)
        assertEquals("verse,-prayer,tracker,quran,children,qaida,nazra,hifz,arabic,shortcuts", layout.toString())
        assertEquals(layout, TodayLayout.of(layout.toString()))
        assertEquals(TodayLayout(), TodayLayout.of(""))
        assertEquals("prayer,tracker,quran,children,qaida,nazra,hifz,arabic,shortcuts,verse", TodayLayout().toString())
        // Unknown and repeated names; the first card missing.
        assertEquals("prayer,tracker,hifz,arabic,shortcuts,verse,quran,children,qaida,nazra", keys(TodayLayout.of("tracker,moon,-hifz,hifz,quran")))
    }

    @Test fun `what shows for whom`() {
        val all = TodayLayout()
        assertEquals(listOf("prayer", "tracker", "quran", "nazra", "hifz", "shortcuts", "verse"), all.visible(false, false, Stage.entries, false).map { it.key })
        assertEquals(listOf("prayer", "tracker", "quran", "children", "qaida", "shortcuts", "verse"), all.visible(true, true, listOf(Stage.Qaida), false).map { it.key })
        assertEquals(listOf("prayer", "tracker", "quran", "nazra", "hifz", "arabic", "shortcuts", "verse"), all.visible(false, false, Stage.entries, true).map { it.key })
        assertFalse(TodayCard.Verse in all.show(TodayCard.Verse, false).visible(true, true, Stage.entries, true))
    }

    @Test fun `cards that do not show keep their place`() {
        val layout = TodayLayout()
        // Children and the Qaida do not show, and stay between the Qur'an's and Nazra's places.
        val moved = layout.arranged(listOf(TodayCard.Verse, TodayCard.Prayer, TodayCard.Tracker, TodayCard.Quran, TodayCard.Nazra, TodayCard.Hifz, TodayCard.Shortcuts))
        assertEquals("verse,prayer,tracker,children,qaida,quran,nazra,arabic,hifz,shortcuts", keys(moved))
        assertEquals(listOf(TodayCard.Tracker, TodayCard.Prayer), layout.move(TodayCard.Prayer, 1).order.take(2))
        assertEquals(layout, layout.move(TodayCard.Prayer, -1))
    }

    @Test fun `the verse of the day`() {
        assertEquals("Al-Baqarah 2:286", DailyVerse.on(LocalDate.parse("2026-12-22")).reference)
        assertEquals("Az-Zumar 39:53", DailyVerse.on(LocalDate.parse("2026-12-23")).reference)
        assertEquals("Al-Baqarah 2:152", DailyVerse.on(LocalDate.parse("2026-12-24")).reference)
    }

    @Test fun `the verse in Urdu, as in the iPhone app`() {
        val ios = java.io.File("../../../ios/Shared/DailyVerse.swift").readText()
        val listed = Regex("""Verse\(arabic: "([^"]*)", english: "([^"]*)",\s*urdu: "([^"]*)", reference: "([^"]*)", surah: "([^"]*)"\)""").findAll(ios)
            .map { it.destructured.let { (arabic, english, urdu, reference, surah) -> DailyVerse(arabic, english, urdu, reference, surah) } }.toList()
        assertEquals(listed, DailyVerse.all)
        val verse = DailyVerse.all.first()
        assertEquals("سورۃ البقرہ \u20682:152\u2069", verse.urduReference)
        assertEquals("${verse.arabic}\n\n${verse.urdu}\n— ${verse.urduReference}", verse.shared(SupportLanguage.Urdu))
        assertEquals("${verse.arabic}\n\n“${verse.english}”\n— Al-Baqarah 2:152", verse.shared(SupportLanguage.English))
    }

    @Test fun `a child's row`() {
        val child = UUID.randomUUID()
        val today = LocalDate.parse("2026-12-22")
        fun attempt(day: LocalDate, level: WordLevel) = QuranAttempt(date = day.noon(), seconds = 100.0, ayat = (1..5).map { QuranAyahOutcome(it, listOf(level), tries = 1) })
        fun lesson(day: LocalDate, vararg attempts: QuranAttempt) =
            QuranLessonPlan(practice = QuranPractice.Nazra, childID = child, surah = 67, surahName = "Al-Mulk", from = 1, to = 5, due = day.noon(), attempts = attempts.toList())
        fun row(vararg lessons: QuranLessonPlan) = ChildRows.quran(QuranLessonStore.State(lessons.toList()), QuranPractice.Nazra, child, today) { it.toString() }

        assertEquals("No lessons planned", row().plan)
        val open = row(lesson(today), lesson(today.minusDays(1), attempt(today.minusDays(1), WordLevel.Ok)))
        assertEquals("Today: Al-Mulk · Ayat 1–5", open.plan)
        assertEquals("Nazra Quran · 5 ayat passed", open.progressText)
        assertEquals(1, open.streak)
        assertEquals(0.0, open.secondsToday, 0.0)
        val done = row(lesson(today, attempt(today, WordLevel.Ok)), lesson(today.plusDays(1)))
        assertEquals("Done today · Al-Mulk · Ayat 1–5", done.plan)
        assertEquals(100.0, done.secondsToday, 0.0)
        assertEquals("Day off · next tomorrow", row(lesson(today.plusDays(1))).plan)
        assertEquals("Day off · next 2026-12-25", row(lesson(today.plusDays(3))).plan)
        // Not passed: still today's.
        assertEquals("Today: Al-Mulk · Ayat 1–5", row(lesson(today, attempt(today, WordLevel.Likely))).plan)
    }

    @Test fun `the cards of a wide window go into the shorter column, in their order`() {
        val cards = listOf(TodayCard.Prayer, TodayCard.Tracker, TodayCard.Quran, TodayCard.Nazra, TodayCard.Hifz, TodayCard.Shortcuts, TodayCard.Verse)
        assertEquals(listOf(cards), TodayColumns.of(cards, 1, PrayerCardSize.Big, 0))
        val (left, right) = TodayColumns.of(cards, 2, PrayerCardSize.Big, 0)
        assertEquals(listOf(TodayCard.Prayer, TodayCard.Nazra, TodayCard.Shortcuts), left)
        assertEquals(listOf(TodayCard.Tracker, TodayCard.Quran, TodayCard.Hifz, TodayCard.Verse), right)
    }
}
