package com.mujassir.daura.core.audio

import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.Script
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** When a reciter says each word of a surah. Times are milliseconds from the start of the surah's recording. */
class SurahTimings(val url: String, val verses: List<Verse>) {
    /** [position]: the word's place in its ayah, from 1. */
    data class Segment(val position: Int, val from: Double, val to: Double)
    data class Verse(val verse: Int, val from: Double, val to: Double, val segments: List<Segment>)

    /** The ayah heard at a moment: the last that has begun, or the first. */
    fun indexAt(ms: Double): Int {
        var low = 0
        var high = verses.size - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (verses[middle].from <= ms) low = middle else high = middle - 1
        }
        return low
    }

    /**
     * The word heard at a moment of the ayah: the last in the list that has begun, as a reciter may repeat a phrase. It
     * stays until the next begins. null: before the ayah, so nothing changes. 0: the ayah has no word times.
     */
    fun positionAt(index: Int, ms: Double): Int? {
        val verse = verses[index]
        if (ms < verse.from - EARLY) return null
        return (verse.segments.lastOrNull { it.from <= ms } ?: verse.segments.firstOrNull())?.position ?: 0
    }

    /**
     * Where a lesson's ayah ends. Al-Husary's Muallim leaves seconds of silence after each ayah, when the student should
     * already recite. Only there: the last word of others can go on long after its time is said to be over.
     */
    fun endOfLesson(index: Int, reciter: Int, text: QuranText): Double {
        val verse = verses[index]
        val last = verse.segments.lastOrNull() ?: return verse.to
        val whole = text.wordAt(verse.verse, last.position, Script.IndoPak) == text.words(verse.verse).size - 1
        return if (reciter == Reciter.MUALLIM && verse.to - last.to > 1500 && whole) last.to + 900 else verse.to
    }

    /**
     * When some words are said, from a word of one ayah to a word of the same or a later one. null: the reciter's times
     * do not tell. He may say words twice: the first end after the start is the one.
     */
    fun span(fromVerse: Int, fromWord: Int, toVerse: Int, toWord: Int): ClosedFloatingPointRange<Double>? {
        val start = verses.firstOrNull { it.verse == fromVerse }?.segments?.firstOrNull { it.position == fromWord } ?: return null
        val last = verses.firstOrNull { it.verse == toVerse } ?: return null
        val end = last.segments.firstOrNull { it.position == toWord && it.to > start.from } ?: return null
        // The last word of an ayah rings on after its time is said to be over.
        val rings = toWord == last.segments.maxOf { it.position }
        return start.from..if (rings) maxOf(end.to, minOf(last.to, end.to + 700)) else end.to
    }

    companion object {
        /** A word may begin a little before its ayah. */
        private const val EARLY = 50.0

        /** Reads Quran.com's answer, which is untidy: what cannot be used is left out. null when there is no recording. */
        fun parse(answer: String, text: QuranText): SurahTimings? {
            val files = (runCatching { Json.parseToJsonElement(answer) }.getOrNull() as? JsonObject)?.get("audio_files") as? JsonArray
            val file = files?.firstOrNull() as? JsonObject ?: return null
            val url = (file["audio_url"] as? JsonPrimitive)?.contentOrNull ?: return null
            val verses = (file["verse_timings"] as? JsonArray).orEmpty().mapNotNull { row ->
                val timing = row as? JsonObject ?: return@mapNotNull null
                val verse = (timing["verse_key"] as? JsonPrimitive)?.contentOrNull?.let(text::verse) ?: return@mapNotNull null
                val from = timing.number("timestamp_from") ?: return@mapNotNull null
                val to = timing.number("timestamp_to") ?: return@mapNotNull null
                val segments = (timing["segments"] as? JsonArray).orEmpty().mapNotNull { segment ->
                    val numbers = (segment as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull }
                    if (numbers == null || numbers.size < 3 || numbers.any { it == null } || numbers[0]!! < 1) null
                    else Segment(numbers[0]!!.toInt(), numbers[1]!!, numbers[2]!!)
                }
                Verse(verse, from, to, segments)
            }.sortedBy { it.from }
            return if (verses.isEmpty()) null else SurahTimings(url, verses)
        }

        private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.doubleOrNull
    }
}
