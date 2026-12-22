package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.reciteengine.Rule
import java.time.Instant
import kotlin.math.max

/** How a practice went: for the card at its end, and to share. Its words are spelled for the font chosen. */
data class PracticeReport(
    val title: String, val surah: String, val ayat: String, val score: Double, val headline: String, val lines: List<String>, val rows: List<Row>, val mode: CheckMode,
    val date: Instant = Instant.now(),
) {
    /** One recitation of an ayah. [levels] and [tips] by the word's place in it; a word not checked is missing. */
    data class Row(
        val id: Int, val ayah: Int, /** Above it, such as which attempt it was. */ val note: String?, val words: List<String>, val levels: Map<Int, WordLevel>, val tips: Map<Int, List<String>>,
    )
    data class Tally(val title: String, val level: WordLevel, val count: Int)
    enum class Outcome(val spoken: String) {
        Correct("all correct"), Improve("can be improved"), Missed("a mistake or a missed word"), Partial("not recited to the end")
    }
    /** A word to go over: [row] and [index] are where it is. */
    data class FocusWord(val row: Int, val index: Int, val ayah: Int, val word: String, val level: WordLevel)
    /** A rule that came up, by the last recitation of each ayah. [before]: how many words it was in the first time. */
    data class TajweedItem(val rule: Rule, val words: List<FocusWord>, val before: Int) {
        val progress get() = when {
            words.isEmpty() -> "Corrected"
            before > words.size -> "$before → ${words.size} ${if (words.size == 1) "word" else "words"}"
            words.size == 1 -> "1 word"
            else -> "${words.size} words"
        }
    }

    val fileName get() = "$title – $surah $ayat".replace("/", "-")

    val tallies: List<Tally> by lazy {
        val levels = rows.flatMap { it.levels.values }.groupingBy { it }.eachCount()
        listOf("correct" to WordLevel.Ok, "with a tip" to WordLevel.Tip, "to improve" to WordLevel.Maybe, "missed" to WordLevel.Likely)
            .filter { it.second != WordLevel.Tip || mode == CheckMode.Tajweed }
            // Without Tajweed a word with a tip is a correct one.
            .map { (title, level) -> Tally(title, level, (levels[level] ?: 0) + if (level == WordLevel.Ok && mode != CheckMode.Tajweed) levels[WordLevel.Tip] ?: 0 else 0) }
    }

    /** The last recitation of each ayah, in the order of the ayat. */
    private val last by lazy { rows.associateBy { it.ayah }.toSortedMap().values }

    val outcomes: List<Pair<Int, Outcome>> by lazy {
        last.map { row ->
            val levels = row.levels.values
            row.ayah to when {
                WordLevel.Likely in levels -> Outcome.Missed
                row.levels.size < row.words.size -> Outcome.Partial
                WordLevel.Maybe in levels -> Outcome.Improve
                else -> Outcome.Correct
            }
        }
    }

    /** Missed ones first. */
    val focus: List<FocusWord> by lazy {
        last.flatMap { row ->
            row.levels.filter { !it.value.isRight && it.key in row.words.indices }.toSortedMap().map { (index, level) -> FocusWord(row.id, index, row.ayah, row.words[index], level) }
        }.sortedBy { if (it.level == WordLevel.Likely) 0 else 1 }
    }

    /** It is there when it was asked for. */
    val showsTajweed get() = mode == CheckMode.Tajweed || rows.any { it.tips.isNotEmpty() }

    /** The most frequent first, and then those that were put right. */
    val tajweed: List<TajweedItem> by lazy {
        val first = rows.reversed().associateBy { it.ayah }.values
        Rule.tajweed.mapNotNull { rule ->
            val words = last.flatMap { row ->
                row.tips.filter { rule.key in it.value && it.key in row.words.indices }.keys.sorted().map { FocusWord(row.id, it, row.ayah, row.words[it], WordLevel.Tip) }
            }
            val before = first.sumOf { row -> row.tips.values.count { rule.key in it } }
            if (words.isEmpty() && before == 0) null else TajweedItem(rule, words, before)
        }.sortedByDescending { it.words.size }
    }

    companion object {
        private fun levels(marks: Map<Int, Mark>) = marks.mapValues { it.value.level }
        private fun tips(marks: Map<Int, Mark>) = marks.filterValues { it.level == WordLevel.Tip }.mapValues { it.value.rules }
        private fun plainHeadline(score: Double) = if (score >= 0.9) "Very good" else if (score >= 0.6) "Good, keep going" else "Keep practising"

        /** Ayah by Ayah: every try, oldest first. */
        fun of(state: AyahState, spell: (Int, List<String>) -> List<String>): PracticeReport {
            val tries = state.tries
            fun size(ayah: Int) = state.words[ayah - 1].size
            val practised = tries.map { it.ayah }.distinct().sorted()
            val words = tries.sumOf { size(it.ayah) }
            val right = tries.sumOf { it.correct }
            val score = if (words == 0) 0.0 else right.toDouble() / words
            val lines = buildList {
                add("$right of $words words correct")
                add("${tries.size} ${if (tries.size == 1) "attempt" else "attempts"}, ${tries.count { it.correct == size(it.ayah) }} without a mistake")
                // How the ayat recited more than once came along, from the first try to the last.
                for (ayah in practised) {
                    val own = tries.filter { it.ayah == ayah }
                    if (own.last().correct > own.first().correct) add("Ayah $ayah: ${own.first().correct} → ${own.last().correct} of ${size(ayah)} correct")
                }
            }
            return PracticeReport(
                "Nazra Quran", state.name, ayatTitle(practised), score, if (words > 0 && right == words) "Masha'Allah! All correct" else plainHeadline(score), lines.take(5),
                tries.map { Row(it.id, it.ayah, "Ayah ${it.ayah} · Attempt ${it.number}", spell(it.ayah, state.words[it.ayah - 1]), levels(it.marks), tips(it.marks)) }, state.mode,
            )
        }

        /** Full Surah, as far as it was recited. */
        fun of(state: SurahState, spell: (Int, List<String>) -> List<String>): PracticeReport {
            val passage = state.passage
            val last = state.heard.keys.maxOrNull() ?: 0
            val rows = passage.ayat.indices.filter { passage.starts[it] <= last }.map { row(passage, it, state.heard, spell) }
            val checked = state.heard.size
            val right = state.heard.values.count { it.isRight }
            val score = if (checked == 0) 0.0 else right.toDouble() / checked
            val complete = last + 1 >= passage.total
            return PracticeReport(
                "Nazra Quran", state.name, if (rows.size == 1) "Ayah 1" else "Ayat 1–${rows.size}", score,
                if (complete) when {
                    right == checked -> "Masha'Allah! Surah complete"
                    score >= 0.9 -> "Surah complete, very good"
                    score >= 0.6 -> "Surah complete, keep going"
                    else -> "Surah complete, keep practising"
                } else if (score >= 0.9) "Very good so far" else plainHeadline(score),
                buildList {
                    add("$right of $checked words correct")
                    if (!complete) add("Recited up to ayah ${rows.size} of ${passage.ayat.size}")
                    if (state.stops > 0) add(if (state.stops == 1) "Stopped once at a mistake" else "Stopped ${state.stops} times at a mistake")
                },
                rows, state.mode,
            )
        }

        private fun row(passage: Passage, place: Int, marks: Map<Int, Mark>, spell: (Int, List<String>) -> List<String>): Row {
            val range = passage.range(place)
            val own = range.mapNotNull { word -> marks[word]?.let { word - range.first to it } }.toMap()
            return Row(place, passage.ayat[place], null, spell(passage.ayat[place], passage.words[place]), levels(own), tips(own))
        }

        /** Hifz. A word asked for shows as "to improve". In a lesson, [saved] is the score that was kept, so the card and the lesson say the same. */
        fun of(state: HifzState, lesson: QuranLessonPlan?, spell: (Int, List<String>) -> List<String>): PracticeReport {
            val saved = state.saved
            if (lesson != null && saved != null) return of(lesson, saved, spell = spell, words = { state.passage.words.getOrNull(state.passage.ayat.indexOf(it)) }, hints = state.hints.size)
            val result = state.result
            val passage = state.passage
            val last = max(state.heard.keys.maxOrNull() ?: 0, state.hints.maxOrNull() ?: 0)
            val rows = passage.ayat.indices.filter { passage.starts[it] <= last }.map { place ->
                val row = row(passage, place, state.heard, spell)
                val hinted = passage.range(place).filter { it in state.hints }.associate { it - passage.starts[place] to WordLevel.Maybe }
                row.copy(levels = row.levels + hinted, tips = row.tips - hinted.keys)
            }
            val weak = result.weak
            return PracticeReport(
                "Practice Hifz", state.name, state.ayatTitle, result.score,
                when {
                    weak.isEmpty() && result.score >= 1 -> if (state.passed >= state.total) "Masha'Allah! All remembered" else "Masha'Allah! So far, all remembered"
                    weak.isEmpty() -> "Masha'Allah! Remembered, with words to polish"
                    else -> plainHeadline(result.score)
                },
                buildList {
                    add("${result.right} of ${result.asked} words from memory")
                    hintLine(state.hints.size)?.let(::add)
                    if (weak.isNotEmpty()) add("Go over ${if (weak.size == 1) "ayah" else "ayat"} ${ranges(weak)}")
                },
                rows, state.mode,
            )
        }

        private fun hintLine(hints: Int) = if (hints == 0) null else if (hints == 1) "1 hint asked for" else "$hints hints asked for"

        /** One attempt of a lesson, with the missed ayat practised after the one before it. [words]: those of an ayah as they were checked. */
        fun of(lesson: QuranLessonPlan, attempt: QuranAttempt, words: (Int) -> List<String>?, hints: Int = 0, spell: (Int, List<String>) -> List<String>): PracticeReport {
            val whole = lesson.complete(attempt)
            val score = whole.score
            return PracticeReport(
                if (lesson.practice == QuranPractice.Nazra) "Nazra Quran Lesson" else "Hifz Lesson", lesson.surahName, lesson.range, score,
                if (whole.words > 0 && whole.correct == whole.words) "Masha'Allah! All correct" else if (lesson.passes(score)) "Masha'Allah! Lesson passed"
                else if (score >= 0.6) "Good, keep going" else "Keep practising",
                buildList {
                    if (lesson.child.isNotEmpty()) add(lesson.child)
                    add("${whole.correct} of ${whole.words} words correct")
                    hintLine(hints)?.let(::add)
                    add("${if (lesson.passes(score)) "Passed" else "Not passed yet"} · ${percent(lesson.minimum)} passes")
                    add("${lesson.titleOf(attempt)} · ${duration(whole.seconds)}")
                },
                whole.ayat.map { ayah ->
                    val own = words(ayah.ayah)?.let { spell(ayah.ayah, it) }.orEmpty()
                    // Should the words have changed since, the colours still show.
                    Row(ayah.ayah, ayah.ayah, "Ayah ${ayah.ayah}", if (own.size == ayah.levels.size) own else List(ayah.levels.size) { own.getOrNull(it) ?: "…" },
                        ayah.levels.withIndex().associate { it.index to it.value }, ayah.tips.orEmpty())
                },
                CheckMode.of(attempt.tajweed == true), attempt.date,
            )
        }
    }
}
