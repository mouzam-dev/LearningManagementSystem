package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.MushafLayout
import com.mujassir.daura.core.content.quran.MushafLine
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.data.lessons.QuranPractice
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * How long each ayah is, in lines of the 15-line mushaf, so that a day's lesson is about as long as any other. A place is an
 * ayah's index in the order a practice goes through them: the Qur'an's own for Nazra, and from An-Nas back for Hifz.
 */
class QuranLines(
    /** Tenths of a line for each ayah. */
    val weights: List<Int>, /** The surah of each ayah. */ val surahs: List<Int>, val ayahs: List<Int>,
    /** The words of each ayah, without its end sign. */
    val words: List<Int>,
) {
    private val starts = IntArray(116).also { for (index in surahs.indices.reversed()) it[surahs[index]] = index }
    val count get() = weights.size

    fun place(surah: Int, ayah: Int) = if (surah !in 1..114) 0 else min(count - 1, starts[surah] + max(0, ayah - 1))
    fun lines(places: IntRange) = places.sumOf { weights[it] } / 10.0

    /** About how long practising takes: the reciter reads each ayah, the child repeats it, and it is checked. */
    fun minutes(places: IntRange, repeats: Int) = max(1, (places.sumOf { (words[it] * 3 + 8) * max(1, repeats) } / 60.0).roundToInt())

    /** Each surah from its first ayah, the last surah first. */
    fun memorising(): QuranLines {
        val bySurah = surahs.indices.groupBy { surahs[it] }
        val order = (114 downTo 1).flatMap { bySurah[it].orEmpty() }
        return QuranLines(order.map { weights[it] }, order.map { surahs[it] }, order.map { ayahs[it] }, order.map { words[it] })
    }

    companion object {
        fun of(text: QuranText, layout: MushafLayout): QuranLines {
            val lines = DoubleArray(text.verseCount)
            for (page in 1..layout.pages) for (line in layout.lines(page)) {
                if (line.kind != MushafLine.Kind.Ayah || line.first < 1 || line.last < line.first) continue
                val share = 1.0 / (line.last - line.first + 1)
                var verse = text.verseOfWord(line.first)
                for (word in line.first..line.last) {
                    while (text.lastWord(verse) < word) verse++
                    lines[verse] += share
                }
            }
            return QuranLines(
                lines.map { max(1, (it * 10).roundToInt()) }, text.verses.map(text::surahOf), text.verses.map(text::ayahOf),
                text.verses.map { max(1, text.lastWord(it) - text.firstWord(it)) },
            )
        }

        /** Such as "5 lines"; half lines are shown as they are. */
        fun describe(lines: Double): String {
            val halves = max(1, (lines * 2).roundToInt())
            return if (halves == 2) "1 line" else if (halves % 2 == 0) "${halves / 2} lines" else "${halves / 2}.5 lines"
        }
    }
}

/** The length of every ayah, worked out once when planning first needs it. */
@Singleton
class LineBook @Inject constructor(private val quran: QuranContent) {
    private val lock = Mutex()
    @Volatile private var made: Pair<QuranLines, QuranLines>? = null

    suspend fun lines(practice: QuranPractice): QuranLines {
        val both = made ?: lock.withLock {
            made ?: withContext(Dispatchers.Default) {
                QuranLines.of(quran.text(), quran.layout(MushafKind.Fifteen)).let { it to it.memorising() }
            }.also { made = it }
        }
        return if (practice == QuranPractice.Hifz) both.second else both.first
    }
}
