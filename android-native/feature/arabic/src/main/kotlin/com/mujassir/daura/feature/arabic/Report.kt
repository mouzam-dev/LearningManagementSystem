package com.mujassir.daura.feature.arabic

import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.content.arabic.ArabicWords
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.reciteengine.SaidWord
import java.time.Instant
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** How a practice of a dialogue went, for the screen and for the files to share. */
internal data class DialogueReport(
    val title: String, val position: String, val topic: ArabicWords?, val seconds: Double, /** Two people said it to each other. */ val isTogether: Boolean, val lines: List<Line>,
    val date: Instant = Instant.now(),
) {
    /** [speaker]: which of the learners it belonged to; null for the app. [marks]: how its words were said; null if they were not checked. */
    data class Line(val id: Int, val line: ArabicLine, val speaker: ArabicPart?, val marks: List<SaidWord?>?, val voice: Voice?) {
        val isMine get() = speaker != null
        val words get() = line.spokenWords
        fun count(mark: SaidWord) = marks?.count { it == mark } ?: 0
        val checked get() = marks?.count { it != null } ?: 0
    }

    /** A word to go over: its line in the dialogue, and its place in that line. */
    data class Word(val text: String, val mark: SaidWord, val line: Int, val place: Int)

    val mine = lines.filter { it.isMine }
    fun count(mark: SaidWord) = mine.sumOf { it.count(mark) }
    val checked = mine.sumOf { it.checked }
    /** The share of words said right, from 0 to 1; null if none were checked. */
    val ratio: Double? = if (checked == 0) null else count(SaidWord.Right).toDouble() / checked
    /** It rounds down: 100% is all of them. */
    val score = ratio?.let { "${floor(it * 100 + 1e-6).toInt()}%" }
    /** How many lines the learner said; the others were skipped. */
    val said = mine.count { it.voice != null }

    val headline: String get() {
        if (said == 0) return "Nothing said this time"
        val ratio = ratio ?: return "Well done!"
        return if (ratio == 1.0 && said == mine.size) "Masha'Allah! All right" else if (ratio >= 0.9) "Very good" else if (ratio >= 0.6) "Good, keep going" else "Keep practising"
    }

    val details: List<String> get() = buildList {
        if (checked > 0) add("${count(SaidWord.Right)} of $checked words right")
        add("$said of ${mine.size} ${if (mine.size == 1) "line" else "lines"} said · ${duration(seconds)}")
        if (isTogether && checked > 0) for (part in listOf(ArabicPart.Male, ArabicPart.Female)) {
            val own = mine.filter { it.speaker == part }
            val words = own.sumOf { it.checked }
            if (words > 0) add("${part.title}: ${own.sumOf { it.count(SaidWord.Right) }} of $words words right")
        }
    }

    /** The words to go over: different ones first. Each once. */
    val focus: List<Word> = listOf(SaidWord.Wrong, SaidWord.Doubtful).flatMap { mark ->
        mine.flatMap { line -> line.words.indices.filter { line.marks?.getOrNull(it) == mark }.map { Word(line.words[it].trim { char -> !char.isLetterOrDigit() && char.category != CharCategory.NON_SPACING_MARK }, mark, line.id, it) } }
    }.distinctBy { it.text }

    val fileName get() = "Arabic practice – $position".replace(" · ", ", ")

    companion object {
        fun duration(seconds: Double): String {
            val total = seconds.roundToInt()
            return if (total < 60) "$total s" else if (total % 60 == 0) "${total / 60} min" else "${total / 60} min ${total % 60} s"
        }
    }
}

/** Without the quiet around the voice, and louder if it was soft; the words' times moved with it. */
internal fun Voice.cut(): Pair<FloatArray, List<Double?>> {
    // Next to a fan it is never quiet, so what the speech checker heard counts more than how loud it was.
    val said = said ?: return Wave.trimmed(Wave.normalized(sound)) to emptyList()
    val from = ((said.start - 0.4) * Wave.RATE).toInt().coerceIn(0, sound.size)
    val to = ((said.endInclusive + 0.5) * Wave.RATE).toInt().coerceIn(from, sound.size)
    return Wave.normalized(sound.copyOfRange(from, to)) to ends.map { it?.let { end -> max(0.0, end - from.toDouble() / Wave.RATE) } }
}

/** One word of the Qur'an, for a reciter to read. [number]: its place in the ayah from 1, as Quran.com counts. */
internal data class RecitedWord(val surah: Int, val ayah: Int, val number: Int)

/**
 * Which word of the Qur'an a word of a line is. null if the line counts its words differently, or it is not a quoted one:
 * then it is not read at all, never by a computer voice.
 */
internal fun QuranText.recited(place: Int, line: ArabicLine): RecitedWord? {
    val quote = line.quran?.singleOrNull() ?: return null
    fun letters(word: String) = word.filter { it in '\u0621'..'\u064A' }
    val words = line.spokenWords
    val open = words.indexOfFirst { '﴿' in it }
    val close = words.indexOfFirst { '﴾' in it }
    // A pause sign may stand by itself.
    val quoted = (if (open in 0..close) open..close else words.indices).filter { letters(words[it]).isNotEmpty() }
    val numbers = (quote.from[0]..max(quote.from[0], quote.to[0])).flatMap { ayah ->
        // The last word of the text is the ayah's number.
        val last = if (ayah == quote.to[0]) quote.to[1] else words(verse(quote.s, ayah) ?: return null).size - 1
        (if (ayah == quote.from[0]) quote.from[1] else 1).let { first -> if (first > last) return null else (first..last).map { RecitedWord(quote.s, ayah, it) } }
    }
    // The Mushaf writes يا together with the word after it.
    val groups = ArrayList<MutableList<Int>>()
    var joins = false
    for (index in quoted) {
        if (joins) groups.last() += index else groups += mutableListOf(index)
        joins = letters(words[index]) == "يا"
    }
    if (groups.size != numbers.size) return null
    return numbers.getOrNull(groups.indexOfFirst { place in it })
}
