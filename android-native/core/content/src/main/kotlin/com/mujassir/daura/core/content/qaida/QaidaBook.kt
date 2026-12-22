package com.mujassir.daura.core.content.qaida

import java.math.BigDecimal
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** One letter, word or line of the Qaida, and where it is in the teacher's recording. */
@Serializable
data class QaidaMark(
    /** The recording's name, such as `lesson-15-qamari-and-shamsi`. */
    val video: String,
    val page: Int,
    /** Seconds in the recording. */
    val start: Double,
    val end: Double,
    val label: String,
    /** One or two boxes: left, top, right, bottom on the 1200 × 1738 page. */
    val boxes: List<List<Int>>,
    /** false for titles and explanations: they are played, not practised. */
    val recite: Boolean = true,
    /** When the voice stops, where that is well before [end]: a learner answers from there. */
    val quiet: Double? = null,
) {
    /** Kept in lessons and shared with the iPhone app, so it is the same text: `1-30.45-ا`, `7-5.0-lesson 3, part 1`. */
    @Transient val id: String = "$page-${number(start)}-$label"
    val voiceEnd: Double get() = quiet ?: end
    val seconds: Double get() = end - start
    /** The number of the book lesson. Some pages hold two, so it goes by the recording. */
    @Transient val lesson: Int = video.split('-').getOrNull(1)?.toIntOrNull() ?: 0

    /** A phrase takes about as long as three words. */
    val isPhrase: Boolean get() = seconds >= 8
    /** Only Arabic: a single letter, shown as text. Others are shown as a piece of the page. */
    @Transient val isLetter: Boolean = label.all { it in ARABIC || it.isWhitespace() }
    val hasArabic: Boolean get() = label.any { it in ARABIC }

    /** Short enough to recite and check. Not titles, not the Urdu explanations, not the long lines of the last lessons. */
    @Transient val practisable: Boolean =
        recite && end - start < 30 && (label.any { it in ARABIC } || label.startsWith("lesson ", ignoreCase = true) && "part" in label)

    /** The letter itself on the first pages, "Word 13" later on. */
    val title: String get() {
        if (isLetter) return label
        val last = label.substringAfterLast(' ')
        if (label.startsWith("joined shapes of ", ignoreCase = true)) return "Joined $last"
        return last.toIntOrNull()?.let { "${if (isPhrase) "Phrase" else "Word"} $it" } ?: label
    }
    /** Such as "Page 3, Word 4". */
    val place: String get() = "Page $page, ${if (isLetter) "letter $label" else title}"
}

private val ARABIC = '\u0600'..'\u06FF'
/** As Swift writes a number: the shortest text, with ".0" for a whole one, in any language. */
private fun number(value: Double): String =
    BigDecimal.valueOf(Math.round(value * 1000), 3).stripTrailingZeros().let { if (it.scale() < 1) it.setScale(1) else it }.toPlainString()

/** One of the book's own 27 lessons. */
data class QaidaLesson(val number: Int, val english: String, val arabic: String, val page: Int)

/** The Qaida: its letters and lines in the order of the book, and its lessons. Never changes. */
class QaidaBook(val marks: List<QaidaMark>) {
    /** Everything that can be practised. A "place" is a position in this list. */
    val all: List<QaidaMark> = marks.filter { it.practisable }
    val weights: List<Int> = all.map { if (it.isPhrase) 3 else 1 }
    val numbers: List<Int> = all.map { it.lesson }
    /** What can be practised in each book lesson. */
    val items: Map<Int, List<QaidaMark>> = all.groupBy { it.lesson }
    private val order: Map<String, Int> = marks.withIndex().associate { it.value.id to it.index }
    private val places: Map<String, Int> = all.withIndex().associate { it.value.id to it.index }
    private val byPage: Map<Int, List<QaidaMark>> = marks.groupBy { it.page }
    private val byLesson: Map<Int, List<QaidaMark>> = marks.groupBy { it.lesson }
    /** The pages with something to practise. */
    val pages: Set<Int> = all.mapTo(sortedSetOf()) { it.page }
    /** The first page after a page that has something to play. */
    fun pageAfter(page: Int): Int? = (page + 1..LAST_PAGE).firstOrNull { it in byPage }

    fun mark(id: String): QaidaMark? = order[id]?.let(marks::get)
    fun order(id: String): Int? = order[id]
    fun onPage(page: Int): List<QaidaMark> = byPage[page].orEmpty()
    fun inLesson(number: Int): List<QaidaMark> = byLesson[number].orEmpty()
    fun lesson(number: Int): QaidaLesson? = lessons.getOrNull(number - 1)
    fun lessonOf(mark: QaidaMark?): QaidaLesson? = mark?.let { lesson(it.lesson) }
    /** The lesson a page is named after: the last one that begins on it or before. null for the cover. */
    fun lessonOn(page: Int): QaidaLesson? = lessons.lastOrNull { it.page <= page }

    /** Where a mark comes in [all]. For one that cannot be practised, the next that can. */
    fun place(id: String): Int? {
        places[id]?.let { return it }
        val at = order[id] ?: return null
        return all.indexOfFirst { order.getValue(it.id) >= at }.takeIf { it >= 0 } ?: all.lastIndex
    }

    /** Every practisable mark between two, both included, whichever comes first. */
    fun range(from: String, to: String): List<QaidaMark> {
        val a = order[from] ?: return emptyList()
        val b = order[to] ?: return emptyList()
        return marks.subList(minOf(a, b), max(a, b) + 1).filter { it.practisable }
    }

    /** Whether practice can show that a book lesson is learnt. A parent marks the others complete. */
    fun checkable(number: Int): Boolean {
        val count = items[number]?.size ?: 0
        return count > 0 && count * 2 >= inLesson(number).count { it.recite }
    }

    companion object {
        const val LAST_PAGE = 39
        /** Of the page pictures the boxes are measured on. */
        const val WIDTH = 1200
        const val HEIGHT = 1738

        /** Such as "8 words · 2 phrases". */
        fun describe(marks: List<QaidaMark>): String {
            val phrases = marks.count { it.isPhrase }
            val letters = marks.count { it.lesson == 1 && !it.isPhrase }
            return listOf(letters to "letter", marks.size - phrases - letters to "word", phrases to "phrase")
                .filter { it.first > 0 }.joinToString(" · ") { (count, name) -> "$count $name${if (count == 1) "" else "s"}" }
        }

        /** About how long practising takes: each item plays, is recited, and is checked. */
        fun minutes(marks: List<QaidaMark>, repeats: Int = 1): Int = max(1, (marks.sumOf { it.seconds * (repeats + 1.5) + 6 } / 60).roundToInt())

        val lessons: List<QaidaLesson> = listOf(
            QaidaLesson(1, "Single letters", "الحروف المفردة", 1),
            QaidaLesson(2, "Joined letters", "الحروف المركبة", 3),
            QaidaLesson(3, "Harakat", "الحركات", 7),
            QaidaLesson(4, "Letters of madd", "حروف المد", 10),
            QaidaLesson(5, "Letters of leen", "حروف اللين", 16),
            QaidaLesson(6, "Practice", "التمرين", 18),
            QaidaLesson(7, "Tanween", "التنوين", 19),
            QaidaLesson(8, "Tanween and noon sakin", "التنوين والنون الساكنة", 20),
            QaidaLesson(9, "Izhar", "الإظهار", 21),
            QaidaLesson(10, "Ikhfa", "الإخفاء", 22),
            QaidaLesson(11, "Jazm", "الجزم", 23),
            QaidaLesson(12, "Practice: sukoon", "تمرين السكون", 24),
            QaidaLesson(13, "Tashdeed", "التشديد", 25),
            QaidaLesson(14, "Rules of raa", "أحكام الراء", 26),
            QaidaLesson(15, "Qamari and shamsi", "القمرية والشمسية", 27),
            QaidaLesson(16, "Name of Allah", "لفظ الجلالة", 27),
            QaidaLesson(17, "Rules of waqf", "أحكام الوقف", 28),
            QaidaLesson(18, "Tashdeed after tashdeed", "التشديد بعد التشديد", 29),
            QaidaLesson(19, "Madd", "المد", 29),
            QaidaLesson(20, "Tashdeed after madd", "التشديد بعد المد", 30),
            QaidaLesson(21, "Huroof muqattaat", "الحروف المقطعة", 30),
            QaidaLesson(22, "Meem sakin", "الميم الساكنة", 31),
            QaidaLesson(23, "Iqlab", "الإقلاب", 32),
            QaidaLesson(24, "Idgham", "الإدغام", 33),
            QaidaLesson(25, "Rasm ul khatt", "رسم الخط", 35),
            QaidaLesson(26, "Signs of waqf", "علامات الوقف", 37),
            QaidaLesson(27, "Applying all the rules", "تطبيق الأحكام", 38),
        )
    }
}
