package com.mujassir.daura.feature.ask

import com.mujassir.daura.core.content.arabic.ArabicCourse
import com.mujassir.daura.core.content.arabic.ArabicLesson
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicSearch
import com.mujassir.daura.core.content.prayer.Dua
import com.mujassir.daura.core.content.prayer.SalahBook
import com.mujassir.daura.core.content.prayer.SalahPassage
import com.mujassir.daura.core.content.prayer.SalahTopic
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.quran.QuranSearch
import com.mujassir.daura.core.content.quran.QuranText
import kotlin.math.ln

// The places in the app a question can lead to, and finding them by words on the phone. The search service (search/ in the
// repository) sends back only ids: what is shown is always the app's own text. The same as the iPhone app's `AskPlaces.swift`.

/** A place in the app that search can open. Its [id] is the one the service uses (`search/contents.mjs`). */
sealed interface AskPlace {
    val id: String

    data class Ayah(val surah: Int, val ayah: Int) : AskPlace { override val id get() = "quran:$surah:$ayah" }
    data class OneDua(val slug: String) : AskPlace { override val id get() = "dua:$slug" }
    /** A chapter of the prayer book, or a heading in it: its page and its place on the page, "24-5". */
    data class Salah(val chapter: Int, val block: String? = null) : AskPlace { override val id get() = "salah:$chapter" + if (block == null) "" else ":$block" }
    /** A unit of the Arabic course, or one of its lessons. */
    data class Arabic(val unit: String, val lesson: Int? = null) : AskPlace { override val id get() = "arabic:$unit" + if (lesson == null) "" else ":$lesson" }
    data class Qaida(val lesson: Int) : AskPlace { override val id get() = "qaida:$lesson" }

    companion object {
        /** null when it is not written as one of the ids. Whether the app has the place is up to [AskLibrary.has]. */
        fun of(id: String): AskPlace? {
            val parts = id.split(':')
            fun number(index: Int) = parts[index].toIntOrNull()
            return when (parts[0] to parts.size) {
                "quran" to 3 -> Ayah(number(1) ?: return null, number(2) ?: return null)
                "dua" to 2 -> OneDua(parts[1])
                "salah" to 2 -> Salah(number(1) ?: return null)
                "salah" to 3 -> Salah(number(1) ?: return null, parts[2])
                "arabic" to 2 -> Arabic(parts[1])
                "arabic" to 3 -> Arabic(parts[1], number(2) ?: return null)
                "qaida" to 2 -> Qaida(number(1) ?: return null)
                else -> null
            }
        }
    }
}

/** Everything search can find, made once from the app's own files. It never changes after that. */
class AskLibrary(val text: QuranText, duas: List<Dua>, val salah: SalahBook, val course: ArabicCourse, lessons: (String) -> List<ArabicLesson>) {
    /** The parts of the app someone may search. */
    enum class Part { Quran, Duas, Salah, Arabic, Qaida }

    val duas: Map<String, Dua> = duas.associateBy { it.slug }

    private class Entry(val place: AskPlace, val part: Part, val title: Set<String>, val body: Set<String>)
    private val entries: List<Entry>
    /** How few entries a word is in: a rare word says more about what is wanted. */
    private val weights: Map<String, Double>
    /** Each ayah's words by their consonants alone, so that spelling and vowels do not matter. */
    private val ayat: List<List<String>> = text.verses.map { skeleton(text.words(it).joinToString(" ")) }

    init {
        val all = ArrayList<Entry>()
        fun add(place: AskPlace, part: Part, title: List<String?>, body: List<String?> = emptyList()) {
            val named = words(title.filterNotNull().joinToString(" ")).toSet()
            all += Entry(place, part, named, words(body.filterNotNull().joinToString(" ")).toSet() - named)
        }
        // The name also in one word: Ya-Sin is mostly written Yasin.
        for (chapter in text.chapters) add(AskPlace.Ayah(chapter.id, 1), Part.Quran, listOf(chapter.name, chapter.name.replace("-", ""), chapter.arabic, "surah"), listOf(chapter.meaning))
        for (dua in duas) add(AskPlace.OneDua(dua.slug), Part.Duas, listOf(dua.title, dua.category, "dua"), listOf(dua.meaning, dua.translit, dua.arabic))
        for (topic in salah.topics) {
            val headings = topic.passages.filter { it.kind == SalahPassage.Kind.Heading }.map { it.text }
            add(AskPlace.Salah(topic.chapter, topic.id.replace('.', '-')), Part.Salah, listOf(topic.name.en, topic.name.ro, topic.name.ur, "namaz"), headings.flatMap { listOf(it.en, it.ro, it.ur) })
        }
        for (unit in course.units) {
            add(AskPlace.Arabic(unit.id), Part.Arabic, unit.title.run { listOf(ar, en, ur, urdu, "arabic") })
            val texts = lessons(unit.id).associateBy { it.n }
            for (lesson in unit.lessons) add(
                AskPlace.Arabic(unit.id, lesson.n), Part.Arabic, lesson.title.run { listOf(ar, en, ur, urdu, "arabic") },
                texts[lesson.n]?.words.orEmpty().flatMap { listOf(it.ar, it.en, it.ur, it.urdu) },
            )
        }
        for (lesson in QaidaBook.lessons) add(AskPlace.Qaida(lesson.number), Part.Qaida, listOf(lesson.english, lesson.arabic, "qaida"))
        entries = all
        val counts = HashMap<String, Int>()
        for (entry in all) for (word in entry.title + entry.body) counts.merge(word, 1, Int::plus)
        weights = counts.mapValues { ln((all.size + 1.0) / it.value) }
    }

    // Places

    fun has(place: AskPlace): Boolean = when (place) {
        is AskPlace.Ayah -> text.verse(place.surah, place.ayah) != null
        is AskPlace.OneDua -> place.slug in duas
        is AskPlace.Salah -> if (place.block == null) salah.chapter(place.chapter) != null else topic(place) != null
        is AskPlace.Arabic -> if (place.lesson == null) course.unit(place.unit) != null else course.lesson(ArabicPlace(place.unit, place.lesson)) != null
        is AskPlace.Qaida -> QaidaBook.lessons.any { it.number == place.lesson }
    }

    /** The lesson of the prayer book a place is in. null for a chapter of several lessons, and for what the book does not have. */
    fun topic(place: AskPlace.Salah): SalahTopic? {
        if (place.block == null) return salah.chapter(place.chapter)?.topics?.singleOrNull()
        val spot = place.block.split('-').mapNotNull { it.toIntOrNull() }
        return if (spot.size == 2) salah.topicAt(spot[0], spot[1]) else null
    }

    /** The places the app has, once each: two headings of the prayer book can be in the same lesson. */
    fun known(places: List<AskPlace>, besides: List<AskPlace> = emptyList()): List<AskPlace> {
        val screens = besides.mapTo(HashSet(), ::screen)
        return places.filter { has(it) && screens.add(screen(it)) }
    }
    private fun screen(place: AskPlace) = (place as? AskPlace.Salah)?.let(::topic)?.let { "salah ${it.id}" } ?: place.id

    // Finding by words

    /** "2:255", or words of the Qur'an as they are recited or written: known for certain, so nothing else is asked. */
    fun exact(question: String): List<AskPlace> {
        reference.matchEntire(question)?.let { match ->
            val place = AskPlace.Ayah(match.groupValues[1].toInt(), match.groupValues[2].toInt())
            return if (has(place)) listOf(place) else emptyList()
        }
        val said = skeleton(question)
        if (said.size < 3) return emptyList()
        // Speech to text can miss a word, so most of the pairs of words must be in the ayah, not all of them.
        val pairs = said.zipWithNext().toSet()
        if (pairs.size < 2) return emptyList()
        val found = ayat.mapIndexedNotNull { verse, words ->
            if (words.size < 3) return@mapIndexedNotNull null
            val hits = words.zipWithNext().filterTo(HashSet()) { it in pairs }.size
            val share = hits.toDouble() / pairs.size
            if (hits >= 2 && share >= 0.7) verse to share else null
        }
        val best = found.maxOfOrNull { it.second } ?: return emptyList()
        return found.filter { it.second >= best - 0.01 }.take(5).map { AskPlace.Ayah(text.surahOf(it.first), text.ayahOf(it.first)) }
    }

    /** The places whose titles and words fit best, for when the AI is not used. */
    fun find(question: String, parts: Set<Part>, limit: Int = 5): List<AskPlace> {
        val wanted = words(question).filter { it !in filler }.map { same[it].orEmpty() + it }
        if (wanted.isEmpty()) return emptyList()
        // A question that names the Qur'an is not answered with an Arabic lesson that teaches the same word.
        val open = if (Part.Quran in parts && words(question).any { it in quran }) setOf(Part.Quran) else parts
        val found = entries.mapNotNull { entry ->
            if (entry.part !in open) return@mapNotNull null
            var score = 0.0
            var matched = 0
            for (choices in wanted) {
                val best = choices.maxOf { word ->
                    val weight = weights[word] ?: 5.0
                    if (word in entry.title) 3 * weight
                    else if (word.length >= 4 && entry.title.any { it.startsWith(word) || it.length >= 4 && word.startsWith(it) }) 2 * weight
                    else if (word in entry.body) weight else 0.0
                }
                if (best > 0) matched++
                score += best
            }
            // Most of the words must be there: one common word says little about a long question.
            if (matched * 2 > wanted.size && score > 2) entry.place to score else null
        }
        val best = found.maxOfOrNull { it.second } ?: return emptyList()
        return found.filter { it.second >= best * 0.5 }.sortedWith(compareByDescending<Pair<AskPlace, Double>> { it.second }.thenBy { it.first.id }).take(limit).map { it.first }
    }

    companion object {
        private val reference = Regex("\\s*(\\p{Nd}{1,3})\\s*:\\s*(\\p{Nd}{1,3})\\s*")

        /** The question without the words that say nothing about its subject: "Where does the Qur'an speak about patience?" is patience. */
        fun subject(question: String): String =
            question.split(between).filter { word -> word.isNotEmpty() && !words(word).all { it in filler } }.joinToString(" ")
        private val between = Regex("[^\\p{L}\\p{N}\\p{M}'’]+")

        fun words(text: String): List<String> =
            // Qur'an is one word, not two.
            QuranSearch.fold(ArabicSearch.plain(text.filter { it !in "'’ʼ" })).split(others).filter { it.isNotEmpty() }
        private val others = Regex("[^\\p{L}\\p{N}]+")

        /** Arabic words without vowels, and without the letters that are written in one spelling and left out in another. */
        private fun skeleton(text: String): List<String> =
            QuranSearch.fold(text).split(notLetters).mapNotNull { word -> word.filter { it in '\u0621'..'\u064A' && it !in "\u0621\u0627\u0648\u064A" }.ifEmpty { null } }
        private val notLetters = Regex("[^\\p{L}]+")

        private val quran = listOf("quran", "قرآن", "القرآن", "ayah", "ayat", "verse", "verses", "آیت", "آية").flatMap(::words).toSet()

        private val filler = """
            a an the of to in on for is are am i my me do does what which where when how who say says said about with and or it that this from learn find show tell lesson quran speak speaks talk talks mention mentions mentioned ayah ayat verse verses
            ki ka ke ko mein me main hai hain kya kahan kaise kaun se si sa par aur ya wo ye kar karna karne parhte parhna parhein rakhein sabaq
            کی کا کے کو میں ہے ہیں کیا کہاں کیسے کون سے سی سا پر اور یا وہ یہ کر کرنا کرنے پڑھتے پڑھنا پڑھیں رکھیں سبق قرآن آیت
            ما ماذا اين كيف من في عن على الى هل اقول هو هي او القرآن اية
        """.split(' ', '\n').flatMap(::words).toSet()

        /** Words people use for the same thing in English, Roman Urdu, Urdu and Arabic. */
        private val same: Map<String, Set<String>> = """
            travel travelling traveling journey trip safar سفر السفر riding setting
            sleep sleeping bed sona sone سونے سونا النوم نوم
            waking wake uthne jagne جاگنے الاستيقاظ
            eating eat food khana khane کھانا کھانے الطعام الاكل طعام
            mosque masjid مسجد المسجد
            toilet bathroom washroom بیت الخلاء الخلاء
            house home ghar گھر المنزل البيت
            parents mother father walidain والدین الوالدين
            dua duas supplication دعا دعاء
            namaz prayer salah salat نماز الصلاة
            hand hands haath hath ہاتھ اليد
            bow bowing ruku rukoo رکوع الركوع
            prostration sajda sajdah sujood سجدہ السجود
            shopping shop market dukan bazaar دکان التسوق
            knowledge ilm studying parhai علم العلم
            tashdeed shaddah shadda تشدید التشديد
            sukoon sukun sakin ساکن السكون الساكنة
        """.trim().lines().map { words(it).toSet() }.let { groups -> groups.flatten().toSet().associateWith { word -> groups.filter { word in it }.flatten().toSet() } }
    }
}
