package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.WordLevel
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable

// What a recitation comes to, for the screen and for a lesson.

/** One recitation of one ayah in Nazra. */
@Serializable
data class Try(
    val id: Int, val ayah: Int, /** Which try of this ayah. */ val number: Int, val marks: Map<Int, Mark>, /** Its recording; -1 for none. */ val take: Int,
    /** When the microphone opened: seconds since 2001. */ val began: Double,
) {
    val correct get() = marks.values.count { it.isRight }
    /** From its first word to its last, with a little around them; null when no word has a time. */
    val span: ClosedRange<Double>? get() {
        val said = marks.values.filter { it.from != null && it.to != null }
        return if (said.isEmpty()) null else max(0.0, said.minOf { it.from!! } - 0.3)..said.maxOf { it.to!! } + 0.6
    }
}

/** The tips of an ayah as a lesson keeps them. */
private fun tips(levels: List<WordLevel>, marks: Map<Int, Mark>): Map<Int, List<String>>? =
    levels.indices.filter { levels[it] == WordLevel.Tip }.associateWith { marks[it]?.rules.orEmpty() }.ifEmpty { null }

/**
 * A finished Nazra lesson: each ayah by its best recitation, the first of equals. One that was passed over with the arrows counts
 * as wrong. [keep] cuts and saves the recording and gives its file's name.
 */
suspend fun nazraOutcomes(ayat: List<Int>, words: (Int) -> Int, tries: List<Try>, keep: suspend (Try, ClosedRange<Double>) -> String?): List<QuranAyahOutcome> = ayat.map { ayah ->
    val count = words(ayah)
    val own = tries.filter { it.ayah == ayah }
    val best = own.maxByOrNull { it.correct } ?: return@map QuranAyahOutcome(ayah, List(count) { WordLevel.Likely }, tries = 0)
    val levels = List(count) { best.marks[it]?.level ?: WordLevel.Likely }
    val span = best.span
    val file = span?.let { keep(best, it) }
    QuranAyahOutcome(ayah, levels, tips(levels, best.marks), own.size, file, at = if (file == null) null else best.began + span.start)
}

/** The ayat recited one after the other in Hifz. A word's number counts through all of them, from 0. */
class Passage(val ayat: List<Int>, val words: List<List<String>>) {
    val starts: List<Int> = words.runningFold(0) { sum, ayah -> sum + ayah.size }.dropLast(1)
    val total = words.sumOf { it.size }
    /** Which of the ayat a word is in. */
    fun place(word: Int): Int = max(0, starts.indexOfLast { it <= word })
    fun range(place: Int) = starts[place] until starts[place] + words[place].size
}

/** What was remembered. [hints]: words that were asked for. */
class Remembered(val passage: Passage, val marks: Map<Int, Mark>, val hints: Set<Int>) {
    /** Every word that was recited, left out, or asked for. Those never reached do not count. */
    val asked = (marks.keys + hints).size
    /** Right, or nearly, without a hint. */
    val right = marks.count { it.value.level != WordLevel.Likely && it.key !in hints }
    /** A word that was nearly right counts as half, so the score matches the colours. */
    val score: Double get() = if (asked == 0) 0.0 else (right - marks.count { it.value.level == WordLevel.Maybe && it.key !in hints } / 2.0) / asked
    /** Ayat with a missed or asked-for word. */
    val weak: List<Int> = (marks.filterValues { it.level == WordLevel.Likely }.keys + hints).map { passage.ayat[passage.place(it)] }.distinct().sorted()
    /** As a lesson keeps it: a word asked for is not right, and one never reached is missed. */
    fun level(word: Int) = if (word in hints) WordLevel.Maybe else marks[word]?.level ?: WordLevel.Likely
}

/** The recordings of one recitation, one for each time the microphone was opened. [seconds]: how long each is. */
class Takes(val seconds: List<Double>, /** When each began: seconds since 2001. */ val began: List<Double>) {
    /** Where each begins when they are put one after the other. */
    val offsets: List<Double> = seconds.runningFold(0.0, Double::plus).dropLast(1)
    val length = seconds.sum()

    /** When a word was said in the whole; null when it was not heard, or came after a recording was full. */
    fun span(mark: Mark?): ClosedRange<Double>? {
        val from = mark?.from ?: return null
        val to = mark.to ?: return null
        val offset = offsets.getOrNull(mark.take) ?: return null
        return if (from >= seconds[mark.take]) null else offset + from..offset + min(to, seconds[mark.take])
    }

    /** When a moment of the whole was. */
    fun at(moment: Double): Double? {
        val index = offsets.indexOfLast { it <= moment + 0.001 }
        return began.getOrNull(index)?.let { it + moment - offsets[index] }
    }

    /**
     * Where the ayat are cut, by their place in the passage: in the middle between two ayat, with nothing taken out, so that they
     * play back as they were recited.
     */
    fun cuts(passage: Passage, marks: Map<Int, Mark>): Map<Int, ClosedRange<Double>> {
        val said = passage.ayat.indices.mapNotNull { place ->
            val spans = passage.range(place).mapNotNull { span(marks[it]) }
            if (spans.isEmpty()) null else place to spans.minOf { it.start }..spans.maxOf { it.endInclusive }
        }
        var from = max(0.0, (said.firstOrNull()?.second?.start ?: 0.0) - 0.3)
        return said.withIndex().associate { (index, ayah) ->
            val next = said.getOrNull(index + 1)
            val to = max(from, if (next != null) (ayah.second.endInclusive + next.second.start) / 2 else min(length, ayah.second.endInclusive + 0.6))
            (ayah.first to from..to).also { from = to }
        }
    }
}

/** A finished Hifz lesson. [keep] saves one ayah's part of the whole recording and gives its file's name. */
suspend fun hifzOutcomes(result: Remembered, takes: Takes, keep: suspend (ayah: Int, cut: ClosedRange<Double>) -> String?): List<QuranAyahOutcome> {
    val passage = result.passage
    val cuts = takes.cuts(passage, result.marks)
    return passage.ayat.indices.map { place ->
        val range = passage.range(place)
        val levels = range.map(result::level)
        val cut = cuts[place]
        val file = cut?.let { keep(passage.ayat[place], it) }
        QuranAyahOutcome(
            passage.ayat[place], levels, tips(levels, range.associate { it - range.first to (result.marks[it] ?: Checks.skipped) }), if (cut == null) 0 else 1, file,
            starts = if (file == null) null else range.map { word -> takes.span(result.marks[word])?.let { it.start - cut.start } },
            at = if (file == null) null else takes.at(cut.start),
        )
    }
}
