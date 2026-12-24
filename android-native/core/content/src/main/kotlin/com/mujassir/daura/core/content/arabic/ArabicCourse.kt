package com.mujassir.daura.core.content.arabic

import java.time.LocalDate
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Learn Arabic (issues #62 and #63): a course of four books. The text comes with the app, from the same files as the
// iPhone app's (ios/tools/arabic_course.py writes them). No Android here, so that the rules are easy to test.

/**
 * The same words in Arabic, English and Urdu. [ur] is Urdu in Latin letters. [urdu] is Urdu in its own letters, with the
 * Arabic words in it as {words}; null where it is not written yet.
 */
@Serializable data class ArabicWords(val en: String, val ur: String, val ar: String? = null, val urdu: String? = null)

/** Whose part a line is in a dialogue. */
@Serializable enum class ArabicPart(val title: String) {
    @SerialName("m") Male("Male"), @SerialName("f") Female("Female"), @SerialName("all") Everyone("Everyone");
    val other get() = if (this == Male) Female else Male
}

/** Words quoted from the Qur'an, from one word of an ayah to another. Each place is an ayah and a word in it, from 1. */
@Serializable data class ArabicQuote(val s: Int, val from: List<Int>, val to: List<Int>, val name: String) {
    val reference get() = if (from[0] == to[0]) "$name $s:${from[0]}" else "$name $s:${from[0]}–${to[0]}"
}

/** A line of a dialogue or text, or a word to learn. */
@Serializable data class ArabicLine(
    val ar: String, val en: String, val ur: String, val urdu: String? = null,
    /** Who says it, in Arabic. Words have none. */
    val who: String? = null,
    /** null for a text or an example, which nobody says. */
    val part: ArabicPart? = null,
    /** How it is said, in Latin letters. */
    val tr: String? = null,
    /** Where its sound is, see [ArabicSound]. */
    val audio: String? = null,
    /** Only a reciter's own recording may play these words, never another voice. */
    val quran: List<ArabicQuote>? = null,
) {
    val meaning get() = ArabicWords(en, ur, urdu = urdu)
    /** As they are checked and coloured. */
    val spokenWords get() = ar.split(' ').filter { it.isNotEmpty() }
}

/**
 * [options] are in Arabic, or in English and Roman Urdu: "Fine / Theek". [urduOptions] are the same in Urdu's own letters;
 * null for those in Arabic or not written yet.
 */
@Serializable data class ArabicQuestion(val q: ArabicWords, val options: List<String>, val answer: Int, val urduOptions: List<String?>? = null) {
    fun urdu(option: Int) = urduOptions?.getOrNull(option)
    /** An option without its Roman Urdu. */
    fun english(option: Int) = options[option].substringBefore(" / ")
}

@Serializable data class ArabicLesson(
    val n: Int, val title: ArabicWords, val intro: ArabicWords, val quiz: List<ArabicQuestion>,
    val dialogue: List<ArabicLine> = emptyList(), val words: List<ArabicLine> = emptyList(),
)

/** A unit as the lists show it. Its lessons' text is in a file of its own. [bytes]: the size of its clips. */
@Serializable data class ArabicUnit(val id: String, val book: Int, val unit: Int, val title: ArabicWords, val bytes: Long, val lessons: List<Listed>) {
    @Serializable data class Listed(val n: Int, val title: ArabicWords, val lines: Int, val words: Int, val questions: Int)
}

/** One lesson, or with lesson 0 a unit's test. Its key is the one the website and the iPhone app use. */
@Serializable data class ArabicPlace(val unit: String, val lesson: Int) {
    val isTest get() = lesson == 0
    val key get() = "$unit-${if (isTest) "test" else lesson}"
}

/** The books and their units, in order. */
class ArabicCourse(val units: List<ArabicUnit>) {
    private val byId = units.associateBy { it.id }
    val books = units.map { it.book }.distinct()

    fun units(book: Int) = units.filter { it.book == book }
    fun unit(id: String) = byId[id]
    fun lesson(place: ArabicPlace) = unit(place.unit)?.lessons?.firstOrNull { it.n == place.lesson }

    /** What comes after a lesson: the next one, after the last the unit's test, and after that the next unit. */
    fun next(after: ArabicPlace): ArabicPlace? {
        val index = units.indexOfFirst { it.id == after.unit }
        if (index < 0) return null
        if (after.isTest) return units.getOrNull(index + 1)?.let { unit -> unit.lessons.firstOrNull()?.let { ArabicPlace(unit.id, it.n) } }
        return ArabicPlace(after.unit, units[index].lessons.firstOrNull { it.n > after.lesson }?.n ?: 0)
    }

    companion object {
        /** Questions in a unit's test. */
        const val TEST = 10
        fun bookName(book: Int) = listOf("الكِتابُ الأَوَّل", "الكِتابُ الثّاني", "الكِتابُ الثّالِث", "الكِتابُ الرّابِع")[book.coerceIn(1, 4) - 1]

        /** The questions of a quiz in a new order: a lesson's own, or ten from the whole unit. */
        fun questions(lessons: List<ArabicLesson>, place: ArabicPlace, random: Random = Random): List<ArabicQuestion> =
            if (place.isTest) lessons.flatMap { it.quiz }.shuffled(random).take(TEST)
            else lessons.firstOrNull { it.n == place.lesson }?.quiz.orEmpty().shuffled(random)
    }
}

/** Scores as on the website: whole percents, the best one kept. */
object ArabicScore {
    const val ENOUGH = 60
    fun percent(right: Int, total: Int) = if (total > 0) (right * 100.0 / total).roundToInt() else 0
    fun stars(percent: Int?) = when { percent == null -> 0; percent >= 90 -> 3; percent >= ENOUGH -> 2; else -> 1 }
}

/** What a person has done in the course. The names are the iPhone app's, so that it can be shared later. */
@Serializable
data class ArabicProgress(
    /** The best score of each lesson and test, by its key. */
    val scores: Map<String, Int> = emptyMap(),
    /** The days a quiz was finished, as 2026-12-23. */
    val days: Set<String> = emptySet(),
    /** The lesson opened last. */
    val last: ArabicPlace? = null,
    val opened: Boolean = false,
) {
    fun record(percent: Int, place: ArabicPlace, day: LocalDate) =
        copy(scores = scores + (place.key to maxOf(scores[place.key] ?: 0, percent.coerceIn(0, 100))), days = days + day.toString())

    fun score(place: ArabicPlace) = scores[place.key]
    fun isDone(place: ArabicPlace) = (score(place) ?: 0) >= ArabicScore.ENOUGH
    fun done(unit: ArabicUnit) = unit.lessons.count { isDone(ArabicPlace(unit.id, it.n)) }
    fun share(unit: ArabicUnit) = if (unit.lessons.isEmpty()) 0f else done(unit).toFloat() / unit.lessons.size

    /** The words of the lessons done. */
    fun words(units: List<ArabicUnit>) = units.sumOf { unit -> unit.lessons.filter { isDone(ArabicPlace(unit.id, it.n)) }.sumOf { it.words } }
    val stars get() = scores.values.sumOf { ArabicScore.stars(it) }

    /** The first lesson of a unit not done yet; the first one once all are. */
    fun next(unit: ArabicUnit) = ArabicPlace(unit.id, (unit.lessons.firstOrNull { !isDone(ArabicPlace(unit.id, it.n)) } ?: unit.lessons.first()).n)

    /** Where to go on: the lesson opened last, or what follows it once that is done. */
    fun resume(course: ArabicCourse): ArabicPlace? {
        val last = last?.takeIf { course.unit(it.unit) != null }
            ?: return course.units.firstOrNull()?.let { unit -> unit.lessons.firstOrNull()?.let { ArabicPlace(unit.id, it.n) } }
        return if (isDone(last)) course.next(last) ?: last else last
    }

    /** Days in a row up to [today]. Yesterday's streak still stands until today is over. */
    fun streak(today: LocalDate): Int {
        val start = if (today.toString() in days) today else today.minusDays(1)
        return generateSequence(start) { it.minusDays(1) }.takeWhile { it.toString() in days }.count()
    }
}

/** Who says which line when a dialogue is practised. */
sealed interface ArabicRoles {
    /** One person says every line. */
    data object Myself : ArabicRoles
    /** One person takes a part, and the app says the rest. */
    data class Part(val mine: ArabicPart) : ArabicRoles
    /** Two people, each with a part. */
    data object Partners : ArabicRoles

    /** Who says a line: a part, or null for the app. */
    fun speaker(line: ArabicLine): ArabicPart? = when (this) {
        Myself -> ArabicPart.Everyone
        is Part -> mine.takeIf { line.part == mine || line.part == ArabicPart.Everyone }
        Partners -> line.part
    }

    companion object {
        /** A dialogue between male and female speakers can be shared out. Any other is for one person. */
        fun canShare(lines: List<ArabicLine>) = lines.any { it.part == ArabicPart.Male } && lines.any { it.part == ArabicPart.Female }
    }
}

/** Where a line's recording is. */
object ArabicSound {
    /** The clip that comes with the app, as an asset; null when it is downloaded. */
    fun asset(name: String) = if (name.startsWith("@")) "arabic/${name.drop(1)}.mp3" else null
    fun address(name: String) =
        if ('/' in name) "https://audio.mujassir.com/arabic/$name.mp3" else "https://duare-shariye.fly.dev/learn-arabic/audio/$name.mp3"
    fun file(name: String) = "${name.replace('/', '-')}.mp3"
}

/** Finds words and lessons whatever the vowel marks, the spelling of alef, or the dots under Latin letters. */
class ArabicSearch(val hits: List<Hit>) {
    enum class Kind(val title: String) { Unit("Unit"), Lesson("Lesson"), Word("Word"), Line("Sentence") }
    data class Hit(val id: Int, val kind: Kind, val place: ArabicPlace, val ar: String, val words: ArabicWords, val text: String)

    fun find(query: String, limit: Int = 80): List<Hit> {
        val wanted = plain(query.trim())
        if (wanted.isEmpty()) return emptyList()
        return hits.asSequence().filter { wanted in it.text }.distinctBy { it.ar to it.place }.take(limit).toList()
    }

    companion object {
        fun plain(text: String): String = buildString {
            for (letter in Normalizer.normalize(text, Normalizer.Form.NFD).lowercase(Locale.ROOT)) when (letter) {
                'ـ', '\'', 'ʾ', 'ʿ', '‘', '’' -> {}
                'ٱ' -> append('ا')
                // Also as an Urdu keyboard writes them.
                'ى', 'ی' -> append('ي')
                'ة', 'ہ' -> append('ه')
                'ک' -> append('ك')
                else -> if (Character.getType(letter) != Character.NON_SPACING_MARK.toInt()) append(letter)
            }
        }

        fun of(course: ArabicCourse, lessons: (String) -> List<ArabicLesson>): ArabicSearch {
            val hits = ArrayList<Hit>()
            fun add(kind: Kind, place: ArabicPlace, ar: String, words: ArabicWords, tr: String = "") {
                hits += Hit(hits.size, kind, place, ar, words, plain("$ar | ${words.en} | ${words.ur} | $tr | ${words.urdu.orEmpty().filter { it != '{' && it != '}' }}"))
            }
            for (unit in course.units) {
                add(Kind.Unit, ArabicPlace(unit.id, unit.lessons.firstOrNull()?.n ?: 1), unit.title.ar.orEmpty(), unit.title)
                for (lesson in lessons(unit.id)) {
                    val place = ArabicPlace(unit.id, lesson.n)
                    add(Kind.Lesson, place, lesson.title.ar.orEmpty(), lesson.title)
                    for (word in lesson.words) add(Kind.Word, place, word.ar, word.meaning, word.tr.orEmpty())
                    for (line in lesson.dialogue) add(Kind.Line, place, line.ar, line.meaning, line.tr.orEmpty())
                }
            }
            return ArabicSearch(hits)
        }
    }
}
