package com.mujassir.daura.feature.practice

import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonSetup
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.data.people.Child
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** One question: a lesson of its own, and its words. */
data class PickedQuestion(val lesson: QuranLessonPlan, val words: Int)

/** Such as "Asks 5 ayat at random · pass at 70% · 2 retries · camera". */
val QuranQuiz.summary get() = "Asks ${ayatCount(ask)} at random · pass at ${percent(minimum)} · ${retriesLeft(retries)}${if (camera) " · camera" else ""}"

/** The least ayat a quiz can cover: in Hifz one is recited to the child, who goes on from it. */
val QuranPractice.leastCovered get() = if (this == QuranPractice.Hifz) 2 else 1

/** Quizzes count ayat through the whole Qur'an from 0, also in Hifz: [lines] are those of Nazra. */
object Quizzes {
    /**
     * Places picked at random from what the quiz covers. The child goes on from each for some ayat in a row, before another place is
     * picked. In Hifz the first ayah of each is recited to the child.
     */
    fun questions(quiz: QuranQuiz, lines: QuranLines, name: (Int) -> String, random: Random = Random.Default): List<PickedQuestion> {
        val hifz = quiz.practice == QuranPractice.Hifz
        val low = max(0, min(quiz.from, quiz.to))
        val high = min(lines.count - 1, max(quiz.from, quiz.to))
        val also = quiz.also?.takeIf { it.size == 2 && it[0] >= 0 && it[0] <= it[1] && it[1] < lines.count }
        val places = (low..high).toList() + (also?.let { (it[0]..it[1]).toList() }.orEmpty())
        val covered = places.toSet()
        val run = max(1, quiz.carry)
        val wanted = max(1, quiz.ask)

        fun free(start: Int, count: Int, used: Set<Int>): Boolean {
            val end = start + count - 1
            return end < lines.count && lines.surahs[end] == lines.surahs[start] && (start..end).all { it in covered && it !in used }
        }
        fun question(start: Int, count: Int): PickedQuestion {
            val asked = (if (hifz) start + 1 else start) until start + count
            val ayat = asked.map { lines.ayahs[it] }
            val surah = lines.surahs[start]
            val lesson = QuranLessonPlan(
                practice = quiz.practice, child = quiz.child, childID = quiz.childID, surah = surah, surahName = name(surah), from = ayat.first(), to = ayat.last(),
                quiz = quiz.id, picked = ayat, lead = if (hifz) lines.ayahs[start] else null,
            ).with(QuranLessonSetup(repeats = 1, minimum = quiz.minimum, reciter = quiz.reciter, tajweed = quiz.tajweed))
            return PickedQuestion(lesson, asked.sumOf { lines.words[it] })
        }

        val size = run + if (hifz) 1 else 0
        val possible = places.distinct().filter { free(it, size, emptySet()) }
        // Tried a few times, as a bad first pick can leave no room.
        repeat(40) {
            val used = mutableSetOf<Int>()
            val starts = mutableListOf<Int>()
            while (starts.size * run < wanted) {
                val start = possible.filter { free(it, size, used) }.randomOrNull(random) ?: break
                used += start until start + size
                starts += start
            }
            if (starts.size * run >= wanted) return starts.map { question(it, size) }
        }
        // Too little for that: one question, as long as what is covered allows.
        val least = quiz.practice.leastCovered
        for (count in min(wanted + if (hifz) 1 else 0, covered.size) downTo least) {
            places.filter { free(it, count, emptySet()) }.randomOrNull(random)?.let { return listOf(question(it, count)) }
        }
        return emptyList()
    }

    /** Everything before a child's place. */
    data class Earlier(val from: Int, val to: Int, val also: List<Int>?, val name: String, val count: Int, val carry: Int, val ask: Int) {
        fun quiz(practice: QuranPractice, child: Child) =
            QuranQuiz(practice = practice, child = child.name, childID = child.id, scope = QuranQuiz.Scope.Surahs, from = from, to = to, also = also, name = name, ask = ask, carry = carry)
    }

    /** In Nazra all from 1:1; in Hifz the surahs after this one, and what is learnt of it. null at the beginning. */
    fun earlier(practice: QuranPractice, surah: Int, ayah: Int, lines: QuranLines, name: (Int) -> String): Earlier? {
        val here = lines.place(surah, ayah)
        val top = lines.place(surah, 1)
        val hifz = practice == QuranPractice.Hifz
        val first = if (hifz) 114 else 1
        val learnt = if (here > top) listOf(top, here - 1) else null
        val whole = if (surah == first) null else if (hifz) listOf(lines.place(surah + 1, 1), lines.count - 1) else listOf(0, top - 1)
        val main = whole ?: learnt ?: return null
        val from = main[0]
        val to = if (hifz) main[1] else here - 1
        val also = if (hifz && whole != null) learnt else null
        val last = if (hifz) surah + 1 else surah - 1
        val title = when {
            surah == first -> "${name(surah)} · ${ayatTitle((1..here - top).toList())}"
            learnt != null -> "${name(first)} – ${name(surah)}, to ayah ${ayah - 1}"
            last == first -> name(first)
            else -> "${name(first)} – ${name(last)}"
        }
        val lengths = ((from..to).toList() + also?.let { (it[0]..it[1]).toList() }.orEmpty()).groupingBy { lines.surahs[it] }.eachCount().values.sorted()
        val count = lengths.sum()
        if (count < practice.leastCovered) return null
        val usual = lengths[lengths.size / 2]
        return Earlier(from, to, also, title, count, carry = (if (hifz) usual - 1 else usual).coerceIn(1, if (hifz) 10 else 3), ask = min(if (hifz) 10 else 5, count))
    }

    fun isMade(earlier: Earlier, quizzes: List<QuranQuiz>, practice: QuranPractice, child: UUID) =
        quizzes.any { it.practice == practice && it.childID == child && it.from == earlier.from && it.to == earlier.to && it.also == earlier.also }
}
