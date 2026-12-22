package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.json.DauraJson
import com.mujassir.daura.core.data.json.decodeKeeping
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaAttempt
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.people.Child
import java.time.Instant
import java.time.ZoneId
import java.util.TreeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * The records as the service takes them (document 06, section 12). `plan`, `result` and `track` are the app's own JSON as
 * it is in the database, with any field a newer app added.
 */
internal object FamilyRecords {
    private const val NAME_LIMIT = 80

    fun json(text: String): JsonObject? = runCatching { DauraJson.parseToJsonElement(text) as JsonObject }.getOrNull()
    fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    fun child(row: JsonObject): JsonObject? {
        val child = runCatching { DauraJson.decodeFromJsonElement(Child.serializer(), row) }.getOrNull() ?: return null
        // A longer name would be refused, and with it everything about the child.
        val name = child.name.trim().take(NAME_LIMIT).trim().ifEmpty { return null }
        return JsonObject(row.filterKeys { it in listOf("age", "relation", "stage", "stages") } + ("name" to JsonPrimitive(name)))
    }

    /** A Qur'an lesson says which practice it is of; a Qaida lesson does not. */
    fun kind(plan: JsonObject): String = plan.text("practice") ?: "qaida"
    fun childOf(plan: JsonObject): String? = plan.text("childID")?.lowercase()
    fun isQuick(plan: JsonObject): Boolean = kind(plan) == "qaida" && plan.text("quick") != null
    /** The questions of a Nazra or Hifz quiz stay on the phone it was taken on (agreed rule A11). */
    fun staysHere(plan: JsonObject): Boolean = kind(plan) != "qaida" && plan.text("quiz") != null

    fun lesson(plan: JsonObject, child: String): JsonObject = buildJsonObject {
        put("childId", child)
        put("kind", kind(plan))
        put("due", FamilyTime.read(plan.text("due"))?.let { JsonPrimitive(FamilyTime.text(it)) } ?: JsonNull)
        put("quick", isQuick(plan))
        put("plan", JsonObject(plan + ("attempts" to JsonArray(emptyList()))))
    }

    /**
     * An attempt, of a lesson with every attempt it has. The score and whether it passed are the whole lesson's after
     * this attempt; right, total and missed are this attempt's alone. null when it cannot be read.
     */
    fun attempt(plan: JsonObject, all: List<JsonObject>, id: String, zone: ZoneId = ZoneId.systemDefault()): JsonObject? = runCatching {
        val result = all.first { it.text("id").equals(id, ignoreCase = true) }
        if (kind(plan) == "qaida") {
            val lesson = decodeKeeping(QaidaLessonPlan.serializer(), plan)
                .copy(attempts = all.mapNotNull { read { decodeKeeping(QaidaAttempt.serializer(), it) } }.sortedBy { it.date })
            val attempt = lesson.attempts.first { it.id.key == id }
            val whole = lesson.complete(attempt).score
            of(lesson.id.key, lesson.childID!!.key, attempt.kind, attempt.date, attempt.seconds, whole, lesson.passes(whole), attempt.count(QaidaItemResult.Right),
                attempt.items.size, attempt.items.filter { it.result != QaidaItemResult.Right }.map { it.mark }, result, zone)
        } else {
            val lesson = decodeKeeping(QuranLessonPlan.serializer(), plan)
                .copy(attempts = all.mapNotNull { read { decodeKeeping(QuranAttempt.serializer(), it) } }.sortedBy { it.date })
            val attempt = lesson.attempts.first { it.id.key == id }
            val whole = lesson.complete(attempt).score
            of(lesson.id.key, lesson.childID!!.key, attempt.kind, attempt.date, attempt.seconds, whole, lesson.passes(whole), attempt.correct, attempt.words,
                attempt.ayat.filter { !it.isRight }.map { "${lesson.surah}:${it.ayah}" }, result, zone)
        }
    }.getOrNull()

    private fun <T> read(work: () -> T): T? = runCatching(work).getOrNull()

    private fun of(
        lesson: String, child: String, part: PracticeKind, at: Instant, seconds: Double, score: Double, passed: Boolean, right: Int, total: Int,
        missed: List<String>, result: JsonObject, zone: ZoneId,
    ) = buildJsonObject {
        put("lessonId", lesson)
        put("childId", child)
        put("part", if (part == PracticeKind.Missed) "missed" else "full")
        put("practisedAt", FamilyTime.text(at))
        // Always the Gregorian day with the digits 0 to 9, whatever the phone shows.
        put("day", at.day(zone).toString())
        put("seconds", if (seconds.isFinite()) seconds.coerceIn(0.0, 86_400.0) else 0.0)
        put("score", if (score.isFinite()) score.coerceIn(0.0, 1.0) else 0.0)
        put("passed", passed)
        put("right", right)
        put("total", total)
        put("missed", buildJsonArray { missed.forEach { add(JsonPrimitive(it)) } })
        put("result", result)
    }

    /**
     * [page]: whether the open page goes along. A child's device sends only that; a parent's device leaves it out while
     * the child has a device of their own, or the parent's copy would turn the child's book back.
     */
    fun track(track: JsonObject, child: String, kind: String, onlyPage: Boolean, page: Boolean): JsonObject? {
        val sent = when {
            onlyPage -> JsonObject(track.filterKeys { it == "page" }).also { if (it.isEmpty()) return null }
            page -> track
            else -> JsonObject(track - "page")
        }
        return buildJsonObject {
            put("childId", child)
            put("kind", kind)
            put("track", sent)
        }
    }

    fun comment(comment: JsonObject): JsonObject? {
        val attempt = comment.text("attempt") ?: return null
        val child = comment.text("child") ?: return null
        val body = comment.text("body") ?: return null
        return buildJsonObject {
            put("attemptId", attempt.lowercase())
            put("childId", child.lowercase())
            put("body", body)
        }
    }

    /**
     * A short text that changes whenever the record does. The order of fields does not matter, nor the child's name in a
     * lesson: each device writes that itself, and sending every lesson again after a new name could undo a later change.
     */
    fun stamp(type: String, data: JsonObject): String {
        if (type == "attempt") return "1" // never changes
        val plan = data["plan"] as? JsonObject
        val text = sorted(if (plan == null) data else JsonObject(data + ("plan" to JsonObject(plan - "child")))).toString()
        var hash = -0x340d631b7bdddcdbL // FNV-1a
        for (byte in text.encodeToByteArray()) hash = (hash xor (byte.toLong() and 0xff)) * 0x100000001b3L
        return java.lang.Long.toUnsignedString(hash, 16)
    }

    private fun sorted(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValuesTo(TreeMap()) { sorted(it.value) })
        is JsonArray -> JsonArray(value.map(::sorted))
        else -> value
    }
}
