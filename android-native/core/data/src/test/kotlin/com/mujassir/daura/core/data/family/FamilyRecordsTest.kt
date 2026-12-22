package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.InstantSerializer
import com.mujassir.daura.core.data.json.encodeKeeping
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.Relation
import com.mujassir.daura.core.data.people.Stage
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class FamilyRecordsTest {
    private val child = Child(UUID.fromString("0a000000-0000-4000-8000-000000000001"), "Sara Khan", 7, Relation.Daughter).withPlaces(setOf(Stage.Hifz, Stage.Qaida))
    private fun id(last: Int) = UUID.fromString("0a000000-0000-4000-8000-%012d".format(Locale.ROOT, last))
    private val time = Instant.parse("2026-12-20T19:30:15Z")
    private val zone = ZoneId.of("Asia/Riyadh")
    private fun <T : com.mujassir.daura.core.data.json.KeepsUnknown<T>> json(serializer: kotlinx.serialization.KSerializer<T>, value: T) = encodeKeeping(serializer, value)

    @Test fun theDayIsGregorianWithPlainDigitsWhateverThePhoneShows() {
        val before = Locale.getDefault()
        try {
            for (tag in listOf("ar-SA-u-ca-islamic-umalqura-nu-arab", "fa-IR", "th-TH-u-ca-buddhist-nu-thai", "en-US")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                val data = quran().second
                // 22:30 in Riyadh.
                assertEquals("2026-12-20", data["day"]!!.jsonPrimitive.content)
                assertEquals("2026-12-20T19:30:15.000Z", data["practisedAt"]!!.jsonPrimitive.content)
                assertEquals("000.wav", Recordings.wave(0))
            }
            assertEquals("2026-12-21", quran(ZoneId.of("Asia/Karachi")).second["day"]!!.jsonPrimitive.content)
        } finally { Locale.setDefault(before) }
    }

    private fun quran(zone: ZoneId = this.zone): Pair<JsonObject, JsonObject> {
        val attempt = QuranAttempt(id(21), time, seconds = 90_000.0, tajweed = true, ayat = listOf(
            QuranAyahOutcome(1, listOf(WordLevel.Ok, WordLevel.Tip), mapOf(1 to listOf("madd")), 1, "001.wav", at = 788124615.5, starts = listOf(0.5, null)),
            QuranAyahOutcome(2, listOf(WordLevel.Ok, WordLevel.Likely), null, 2, "002.wav"),
        ))
        val plan = QuranLessonPlan(id(20), time, QuranPractice.Hifz, "Sara Khan", child.id, 114, "An-Nas", 1, 2, lines = 1.5, minimum = 0.75, due = time)
        val row = json(QuranLessonPlan.serializer(), plan)
        return FamilyRecords.lesson(row, FamilyRecords.childOf(row)!!) to
            FamilyRecords.attempt(row, listOf(json(QuranAttempt.serializer(), attempt)), "0a000000-0000-4000-8000-000000000021", zone)!!
    }

    @Test fun aQuranAttemptCountsWords() {
        val (lesson, attempt) = quran()
        assertEquals("hifz", lesson["kind"]!!.jsonPrimitive.content)
        assertEquals(0.75, attempt["score"]!!.jsonPrimitive.double, 0.0)
        assertTrue(attempt["passed"]!!.jsonPrimitive.boolean)
        assertEquals(3, attempt["right"]!!.jsonPrimitive.int)
        assertEquals(4, attempt["total"]!!.jsonPrimitive.int)
        assertEquals("[\"114:2\"]", attempt["missed"].toString())
        assertEquals("seconds are limited to a day", 86400.0, attempt["seconds"]!!.jsonPrimitive.double, 0.0)
    }

    @Test fun aStampFollowsTheContentAndNothingElse() {
        val (lesson) = quran()
        val plan = lesson["plan"]!!.jsonObject
        val turned = JsonObject(lesson.entries.reversed().associate { it.key to it.value })
        val renamed = JsonObject(lesson + ("plan" to JsonObject(plan + ("child" to JsonPrimitive("Sara K.")))))
        val changed = JsonObject(lesson + ("plan" to JsonObject(plan + ("repeats" to JsonPrimitive(3)))))
        assertEquals(FamilyRecords.stamp("lesson", lesson), FamilyRecords.stamp("lesson", turned))
        assertEquals(FamilyRecords.stamp("lesson", lesson), FamilyRecords.stamp("lesson", renamed))
        assertNotEquals(FamilyRecords.stamp("lesson", lesson), FamilyRecords.stamp("lesson", changed))
    }

    @Test fun aLongNameIsShortenedInsteadOfRefused() {
        val data = FamilyRecords.child(json(Child.serializer(), child.copy(name = "a".repeat(100))))!!
        assertEquals(80, data["name"]!!.jsonPrimitive.content.length)
        assertNull(data["id"])
    }

    @Test fun codesAreReadFromLinksAndLetters() {
        assertEquals("ABCD2345", PairingCode.find("daura://pair?code=ABCD2345"))
        assertEquals("ABCD2345", PairingCode.find(" abcd 2345 "))
        assertNull(PairingCode.find("https://example.com/12345678"))
        assertNull(PairingCode.find("ABCD234"))
        assertEquals("ABCD2345", PairingCode.typed("daura://pair?code=ABCD2345"))
        assertEquals("ABCD23", PairingCode.typed("ab-cd 23"))
        assertEquals("ABCD 2345", PairingCode.spaced("ABCD2345"))
        assertEquals("ABCD", PairingCode.spaced("ABCD"))
    }

    /** The records this app writes, kept beside the service's tests, which send them through the service itself. */
    @Test fun theServicesTestsHaveTheRecordsAsTheyAreWrittenNow() {
        val qaida = json(QaidaLessonPlan.serializer(), QaidaLessonPlan(id(10), time, "Sara Khan", child.id, "1-30.45-ا", "1-33.1-ب", camera = true, due = time, own = true))
        val quick = json(QaidaLessonPlan.serializer(), QaidaLessonPlan(id(11), time, "Sara Khan", child.id, "1-30.45-ا", "1-30.45-ا", quick = "Page 1", chosen = listOf("1-30.45-ا")))
        val quiz = json(QaidaLessonPlan.serializer(), QaidaLessonPlan(id(12), time, "Sara Khan", child.id, "1-30.45-ا", "1-33.1-ب", quiz = QaidaQuiz()))
        val full = json(QaidaAttempt.serializer(), QaidaAttempt(id(13), time, PracticeKind.Full, 61.25, listOf(
            QaidaItemOutcome("1-30.45-ا", QaidaItemResult.Right, 1, "000.wav", clip = "000.mp4", clipStart = 0.25), QaidaItemOutcome("1-33.1-ب", QaidaItemResult.Close, 2, "001.wav"))))
        val round = json(QaidaAttempt.serializer(), QaidaAttempt(id(14), time.plusSeconds(60), PracticeKind.Missed, 12.0, listOf(QaidaItemOutcome("1-33.1-ب", QaidaItemResult.Right, 1))))
        val quickResult = json(QaidaAttempt.serializer(), QaidaAttempt(id(15), time, PracticeKind.Full, 3.0, listOf(QaidaItemOutcome("1-30.45-ا", QaidaItemResult.Skipped, 0))))
        val key = child.id.toString()
        val (hifz, hifzResult) = quran()
        fun change(type: String, id: String, data: JsonObject) = FamilyChange(type, id, FamilyTime.text(time), data = data)
        val changes = listOf(
            change("child", key, FamilyRecords.child(json(Child.serializer(), child))!!),
            change("lesson", id(10).toString(), FamilyRecords.lesson(qaida, key)),
            change("lesson", id(11).toString(), FamilyRecords.lesson(quick, key)),
            change("lesson", id(12).toString(), FamilyRecords.lesson(quiz, key)),
            change("lesson", id(20).toString(), hifz),
            change("attempt", id(13).toString(), FamilyRecords.attempt(qaida, listOf(full, round), id(13).toString(), zone)!!),
            change("attempt", id(14).toString(), FamilyRecords.attempt(qaida, listOf(full, round), id(14).toString(), zone)!!),
            change("attempt", id(15).toString(), FamilyRecords.attempt(quick, listOf(quickResult), id(15).toString(), zone)!!),
            change("attempt", id(21).toString(), hifzResult),
            change("track", "$key:qaida", FamilyRecords.track(json(QaidaTrack.serializer(), QaidaTrack(4, mapOf(17 to time), "1-33.1-ب", time, 12, listOf(1, 6))), key, "qaida", onlyPage = false, page = true)!!),
            change("track", "$key:hifz", FamilyRecords.track(json(QuranTrack.serializer(), QuranTrack(114, 2, time, 15, listOf(6), QuranLessonSetup())), key, "hifz", onlyPage = false, page = true)!!),
            change("comment", id(30).toString(), FamilyRecords.comment(json(FamilyComment.serializer(), FamilyComment(id(30), id(13), child.id, "ما شاء الله 🌙", time)))!!),
        )
        val written = Json { prettyPrint = true; encodeDefaults = true; explicitNulls = false }.encodeToString(FamilySyncRequest.serializer(), FamilySyncRequest(0, changes = changes)) + "\n"
        val file = File("../../../family/test/android-records.json")
        if (!file.exists() || System.getenv("DAURA_WRITE_RECORDS") != null) file.writeText(written)
        assertEquals("Run once with DAURA_WRITE_RECORDS=1, then npm test in family/", DauraJson.parseToJsonElement(file.readText()), DauraJson.parseToJsonElement(written))
    }
}
