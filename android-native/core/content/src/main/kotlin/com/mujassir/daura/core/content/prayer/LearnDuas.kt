package com.mujassir.daura.core.content.prayer

import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicQuote
import com.mujassir.daura.core.content.arabic.ArabicSearch
import com.mujassir.daura.core.content.quran.QuranSearch
import kotlinx.serialization.Serializable

// The duas to learn, in sets, and the hadith, a second book of the same kind. The text is made and checked by ios/tools/duas.py
// and hadith.py. The same as the iPhone app's `LearnDua.swift`.

/** What the screens of Duas show: the duas, or the hadith. [key]: its options are kept under "dua.last" or "hadith.last". */
enum class LearnBook(val key: String, val title: String, val one: String, val many: String, val heading: String, val footer: String, val file: String, /** Of the clips that come with the app. */ val clips: String) {
    Duas("dua", "Duas", "Dua", "duas", "Duas for every day", "Each dua shows the ayah or hadith it is from.", "learn-duas.json", "duas"),
    Hadith("hadith", "Hadith", "Hadith", "hadith", "Hadith for every day", "Only hadith graded sahih or hasan. Each shows its book, its number and its grade.", "learn-hadith.json", "hadith"),
}

/** One dua. [id]s are kept in the settings, so they must stay. */
@Serializable
data class LearnDua(
    val id: String, val set: String, val title: SalahText, /** When it is said. For a hadith, who told it. */ val `when`: SalahText, val lines: List<Line>,
    /** Where its words are in the Qur'an. null for a dua from a hadith. */
    val quran: ArabicQuote? = null,
    /** The ayah and the hadith, to read: "Bukhari 6306". */
    val source: List<String>, val sourceUr: List<String>,
    /** Who judged the hadith, and how: "Al-Albani", "sahih". */
    val grades: List<List<String>>, val gradesRo: List<List<String>>, val gradesUr: List<List<String>>,
    val note: SalahText? = null,
) {
    /** A part that is said by itself, such as each of the phrases after the prayer. [who] says it, where two people do. */
    @Serializable data class Line(val who: SalahText? = null, val times: Int? = null, val ar: String, val tr: String, val en: String, val ro: String, val ur: String) {
        val meaning get() = SalahText(en, ur, ro)
    }

    fun itemId(line: Int) = "dua-$id-$line"
    /** What to play: a reciter for the Qur'an, and for the rest the clips that come with the app, in one of two voices. */
    fun sound(line: Int, voice: DuaVoice, book: LearnBook = LearnBook.Duas) = lines[line].let { ArabicLine(it.ar, it.en, it.ro, it.ur, tr = it.tr, audio = if (quran == null) "@${book.clips}/$id-$line-${voice.key}" else null, quran = quran?.let(::listOf)) }

    fun sources(language: SalahLanguage) = if (language == SalahLanguage.Urdu) sourceUr else source
    fun judged(language: SalahLanguage) = when (language) { SalahLanguage.English -> grades; SalahLanguage.Roman -> gradesRo; SalahLanguage.Urdu -> gradesUr }
    /** Hadith of Bukhari and Muslim are not graded one by one. */
    val isInSahihCollection get() = source.any { it.startsWith("Bukhari ") || it.startsWith("Muslim ") }

    /** Its grade in a word, for the lists: "Sahih". */
    val strength get() = if (isInSahihCollection) "Sahih" else grades.firstOrNull()?.get(1)?.replaceFirstChar(Char::uppercase).orEmpty()

    fun shared(language: SalahLanguage) =
        (listOf(title[language]) + lines.map { it.ar + (it.times?.let { times -> " (×$times)" } ?: "") + "\n" + it.meaning[language] } + "— ${source.joinToString(", ")}").joinToString("\n\n")
}

/** Who says the duas from the hadith: the voices of Learn Arabic's dialogues. They are made by a computer. */
enum class DuaVoice(val key: String, val title: String, val detail: String) {
    Hamdan("hamdan", "Hamdan", "Hamdan (man)"), Fatima("fatima", "Fatima", "Fatima (woman)");
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Hamdan }
}

@Serializable
class LearnDuas(val cover: Cover, val sets: List<Group>, val duas: List<LearnDua>) {
    @Serializable data class Group(val id: String, val en: String, val ro: String, val ur: String) { val name get() = SalahText(en, ur, ro) }
    @Serializable data class Cover(val ar: String, val tr: String, val en: String, val ro: String, val ur: String, val source: String) { val meaning get() = SalahText(en, ur, ro) }

    private val byId by lazy { duas.associateBy { it.id } }
    private val index by lazy {
        duas.associate { dua ->
            val words = listOf(dua.title, dua.`when`).flatMap { listOf(it.en, it.ro, it.ur) } + dua.source + dua.sourceUr + dua.lines.flatMap { listOf(it.ar, it.tr, it.en, it.ro, it.ur) }
            dua.id to plain(words.joinToString(" | "))
        }
    }

    fun dua(id: String) = byId[id]
    /** The duas of a set, or with [QURAN] all that are from the Qur'an. */
    fun of(set: String) = if (set == QURAN) duas.filter { it.quran != null } else duas.filter { it.set == set }
    fun name(set: String) = if (set == QURAN) SalahText("Duas from the Qur’an", "قرآن کی دعائیں", "Quran ki duayein") else sets.first { it.id == set }.name
    /** "4.2" is the second dua of the fourth set. */
    fun number(dua: LearnDua) = "${sets.indexOfFirst { it.id == dua.set } + 1}.${of(dua.set).indexOf(dua) + 1}"

    /** The dua to go on with: the last one opened, or the first one not read after it. */
    fun next(last: String, read: SalahRead): LearnDua? {
        val from = duas.indexOfFirst { it.id == last }.coerceAtLeast(0)
        return (duas.drop(from) + duas.take(from)).firstOrNull { it.id !in read.topics }
    }
    /** The dua marked as in progress, once one was opened. */
    fun current(last: String, read: SalahRead) = if (last.isEmpty() && read.topics.isEmpty()) null else next(last, read)

    fun find(query: String): List<LearnDua> = plain(query.trim()).let { wanted -> if (wanted.isEmpty()) duas else duas.filter { wanted in index.getValue(it.id) } }

    companion object {
        const val QURAN = "quran"
        private fun plain(text: String) = QuranSearch.fold(ArabicSearch.plain(text))
    }
}
