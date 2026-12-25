package com.mujassir.daura.feature.prayer

import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerTimes
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import com.mujassir.daura.core.content.prayer.Dua
import com.mujassir.daura.core.content.prayer.search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerContentTest {
    private val resources = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "ios/Daura/Resources") }.first { it.exists() }
    private val duas = DauraJson.decodeFromString(ListSerializer(Dua.serializer()), File(resources, "duas.json").readText())

    @Test fun `every dua has a chip`() {
        assertEquals(listOf(4, 3, 2, 3, 3, 1, 2, 2, 2), Dua.categories.map { duas.search("", it).size })
        assertEquals(22, duas.search("", null).size)
        assertEquals(22, duas.map { it.title }.distinct().size)
        assertEquals(2, duas.count { it.times != null })
    }

    @Test fun `search looks in title and meaning, inside the category`() {
        assertTrue(duas.search("EATING ", null).isNotEmpty())
        assertEquals(emptyList<Dua>(), duas.search("eating", "Travel"))
        val dua = duas.first()
        assertEquals("${dua.title}\n\n${dua.arabic}\n\n${dua.meaning}\n— ${dua.source}", dua.shared)
    }

    @Test fun `marks in the book's text`() {
        fun run(text: String) = SalahRun.of(text)
        assertEquals(listOf(SalahRun("Say "), SalahRun("“Pray”", isRuling = true, isBold = true), SalahRun("3", note = true), SalahRun("; "), SalahRun("سترہ", isArabic = true)), run("Say <red>“Pray”</red>(3); <ar>سترہ</ar>"))
        // Pages of other books, and a number that stands by itself, are not footnotes.
        assertEquals(listOf(SalahRun("page(123) or (4)")), run("page(123) or (4)"))
        assertEquals(listOf("12"), run("لفظ(۱۲)").filter { it.note }.map { it.text })
        assertEquals(listOf(SalahRun("a", isItalic = true), SalahRun("b", isBold = true, isItalic = true), SalahRun("c")), run("<i>a<b>b</b></i>c"))
    }

    @Test fun `the countdown`() {
        assertEquals("1:23:45", countdown(5025))
        assertEquals("0:00:00", countdown(0))
        assertEquals("in 1 hour 23 minutes", spoken(5025))
    }

    @Test fun `the ring has four other prayers in its corners`() {
        val zone = ZoneId.of("Asia/Riyadh")
        val place = Place(24.7136, 46.6753, "Riyadh")
        val day = LocalDate.of(2026, 12, 24)
        fun corners(time: String) = PrayerTimes.span(day.atTime(LocalTime.parse(time)).atZone(zone).toInstant(), place, zone).let { span ->
            span.to.kind to cornersOf(PrayerTimes.on(day, place, zone), span).map { it.kind }
        }
        val (fajr, dhuhr, asr, maghrib, isha) = PrayerKind.entries.filter { it.isPrayer }
        assertEquals(fajr to listOf(dhuhr, asr, maghrib, isha), corners("02:00"))
        assertEquals(PrayerKind.Sunrise to listOf(dhuhr, asr, maghrib, isha), corners("05:30"))
        assertEquals(dhuhr to listOf(fajr, asr, maghrib, isha), corners("09:00"))
        assertEquals(maghrib to listOf(fajr, dhuhr, asr, isha), corners("16:00"))
        assertEquals(fajr to listOf(dhuhr, asr, maghrib, isha), corners("20:00"))
    }

    @Test fun `what a search for the location found`() {
        assertEquals("Updated to Jeddah.", locationNews(null, "Jeddah"))
        assertEquals("Updated to Jeddah.", locationNews("Riyadh", "Jeddah"))
        assertEquals("You’re still in Riyadh. Prayer times are up to date.", locationNews("Riyadh", "Riyadh"))
        assertEquals("Location updated. Prayer times are for where you are now.", locationNews("Riyadh", ""))
        assertEquals("Location updated. Prayer times are for where you are now.", locationNews("", ""))
    }
}
