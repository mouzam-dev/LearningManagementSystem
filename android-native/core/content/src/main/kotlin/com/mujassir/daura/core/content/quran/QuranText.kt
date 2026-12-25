package com.mujassir.daura.core.content.quran

/** Many short texts kept as one block of UTF-8. A text is only made when it is asked for. */
class Words internal constructor(private val offsets: IntArray, private val bytes: ByteArray) {
    val size get() = offsets.size - 1
    /** [id] counts from 1. Outside the list it is empty. */
    operator fun get(id: Int): String =
        if (id in 1..size) String(bytes, offsets[id - 1], offsets[id] - offsets[id - 1], Charsets.UTF_8) else ""
}

/** A word and the pause mark after its space kept as one: with a plain space Android sets the mark on the word that follows. */
private fun String.solid() = replace(' ', '\u00A0')

data class Chapter(
    /** 1 to 114. */
    val id: Int, val name: String, val arabic: String, val ayat: Int, val meaning: String, val inMadinah: Boolean,
    /** The verse index of its first ayah. */
    val firstVerse: Int,
) {
    val place get() = if (inMadinah) "Madinah" else "Makkah"

    /** Its name as Urdu writes it, such as سورۃ البقرہ: the Arabic name in Urdu's own letters. */
    val urdu get() = "سورۃ " + when (id) {
        20 -> "طٰہٰ"
        36 -> "یٰسٓ"
        else -> arabic.map { urduLetters[it] ?: it }.joinToString("")
    }
    /** Such as "سورۃ البقرہ · آیت 153". */
    fun inUrdu(ayah: Int) = "$urdu · آیت $ayah"

    private companion object {
        val urduLetters = mapOf('ة' to "ہ", 'ه' to "ہ", 'ي' to "ی", 'ى' to "یٰ", 'ك' to "ک", 'أ' to "ا", 'إ' to "ا")
    }
}

data class Juz(val number: Int, val surah: Int, val ayah: Int, /** Where it starts, as a verse index. */ val verse: Int)

/** Three ways the same ayat are written. They count the words of four ayat differently: see [QuranText.wordAt]. */
enum class Script { IndoPak, Uthmani, Madinah }

/**
 * The words of the Qur'an, its ayat, surahs and juz.
 *
 * - **Word id**, from 1: every word in order. The sign that ends an ayah is a word too, always the ayah's last.
 * - **Verse index**, from 0: every ayah in order. Bookmarks keep this number.
 * - **Position**, from 1: a word's place in its ayah as the reciters' timings count it.
 */
class QuranText internal constructor(
    private val words: Words, private val uthmani: Words, private val surahs: IntArray, private val ayat: IntArray, private val firsts: IntArray,
    private val uthmaniFirsts: IntArray, val chapters: List<Chapter>, val juz: List<Juz>,
) {
    val wordCount get() = words.size
    val verseCount get() = surahs.size
    val verses get() = surahs.indices

    /** A word in the Indo-Pak spelling. */
    fun word(id: Int): String = words[id].solid()
    fun surahOf(verse: Int) = surahs[verse]
    fun ayahOf(verse: Int) = ayat[verse]
    fun firstWord(verse: Int) = firsts[verse]
    /** The ayah's end sign. */
    fun lastWord(verse: Int) = if (verse + 1 < firsts.size) firsts[verse + 1] - 1 else words.size

    /** The ayah a word belongs to. */
    fun verseOfWord(id: Int): Int {
        val found = firsts.binarySearch(id)
        return if (found >= 0) found else (-found - 2).coerceAtLeast(0)
    }

    /** null when there is no such ayah. */
    fun verse(surah: Int, ayah: Int): Int? = chapter(surah)?.let { if (ayah in 1..it.ayat) it.firstVerse + ayah - 1 else null }
    fun chapter(surah: Int): Chapter? = chapters.getOrNull(surah - 1)
    fun chapterOf(verse: Int): Chapter = chapters[surahs[verse] - 1]
    /** The last juz that starts at or before the ayah. */
    fun juzOf(verse: Int): Int = juz.last { it.verse <= verse }.number

    /** The ayah's Indo-Pak words, the last being its end sign. */
    fun words(verse: Int): List<String> = (firstWord(verse)..lastWord(verse)).map(::word)
    /** The ayah's words as Quran.com spells them, without an end sign. These are the words the recitation is checked against. */
    fun uthmani(verse: Int): List<String> = (uthmaniFirsts[verse] until uthmaniFirsts[verse + 1]).map { uthmani[it] }
    /**
     * [spoken] words of an ayah in the Indo-Pak spelling, for when that font is chosen; unchanged where the two count
     * differently (37:130).
     */
    fun spelled(spoken: List<String>, verse: Int): List<String> = words(verse).dropLast(1).takeIf { it.size == spoken.size } ?: spoken

    /** Such as "Al-Baqarah 2:255". */
    fun reference(verse: Int) = "${chapterOf(verse).name} ${key(verse)}"
    /** Such as "2:255". */
    fun key(verse: Int) = "${surahs[verse]}:${ayat[verse]}"
    /** The verse index of "2:255". */
    fun verse(key: String): Int? = key.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { (surah, ayah) -> verse(surah, ayah) }

    /** The Indo-Pak ayah without the marks that only its font can draw. */
    fun plain(verse: Int) = bare(words(verse).dropLast(1))
    /** For copying: the ayah and its reference. */
    fun copied(verse: Int) = bare(words(verse)) + " (${reference(verse)})"
    private fun bare(words: List<String>) = words.joinToString(" ").replace('\u00A0', ' ').filter { it !in '\uE000'..'\uF8FF' }.trim()

    /**
     * Which word of an ayah (from 1) the reciters' [position] is. In 2:181, 8:6 and 13:37 they say بعد ما as one word,
     * which is two in the Indo-Pak and Uthmani texts. In 37:130 they say إل ياسين as two, which only the Uthmani text does.
     */
    fun wordAt(verse: Int, position: Int, script: Script): Int {
        val split = splits[key(verse)]
        return when {
            split != null -> if (script != Script.Madinah && position > split) position + 1 else position
            script != Script.Uthmani && position == 4 && surahs[verse] == 37 && ayat[verse] == 130 -> 3
            else -> position
        }
    }
    /** The word id of a [position] in the timings, for a mushaf page. */
    fun wordId(verse: Int, position: Int, script: Script = Script.IndoPak): Int =
        (firsts[verse] + wordAt(verse, position, script) - 1).coerceIn(firsts[verse], lastWord(verse))

    private companion object {
        val splits = mapOf("2:181" to 3, "8:6" to 4, "13:37" to 8)
    }
}

/** The Madinah Mushaf's words under the same word ids. Three are empty: the page has one word where Indo-Pak has two. */
class MadinahWords internal constructor(private val hafs: Words, private val glyphs: Words) {
    /** In ordinary letters, for the bundled `UthmanicHafs.ttf`. The end sign is the ayah's number. */
    fun hafs(id: Int) = hafs[id].solid()
    /** As its page's own font draws it ([MadinahFonts]). */
    fun glyph(id: Int) = glyphs[id]
}
