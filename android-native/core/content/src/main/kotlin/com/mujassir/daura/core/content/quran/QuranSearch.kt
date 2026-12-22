package com.mujassir.daura.core.content.quran

/** Finds surahs, ayat and pages offline. Made once, by [QuranContent.search]. */
class QuranSearch internal constructor(private val text: QuranText) {
    private val ayat = Array(text.verseCount) { fold(text.words(it).joinToString(" ")) }
    private val bare by lazy { Array(ayat.size) { withoutAlef(ayat[it]) } }
    private val names = text.chapters.map { fold(it.arabic) }

    /** Something typed that leads straight to a place. */
    sealed interface Jump {
        data class Ayah(val verse: Int) : Jump
        data class Page(val number: Int) : Jump
        data class Surah(val chapter: Chapter, /** Found by its name, not its number. */ val byName: Boolean) : Jump
    }

    /** "2:255", a page number, or a surah by name, meaning or number. [pages]: how many there are; 0 for none. */
    fun jumps(query: String, pages: Int): List<Jump> {
        val typed = latin(query.trim())
        if (typed.isEmpty()) return emptyList()
        val found = mutableListOf<Jump>()
        val parts = typed.split(':', ' ').filter { it.isNotEmpty() }.map { it.toIntOrNull() }
        val number = typed.toIntOrNull()
        if (':' in typed && parts.size == 2 && parts[0] != null && parts[1] != null) {
            text.verse(parts[0]!!, parts[1]!!)?.let { found += Jump.Ayah(it) }
        } else if (number != null) {
            if (number in 1..pages) found += Jump.Page(number)
            text.chapter(number)?.let { found += Jump.Surah(it, byName = false) }
        }
        if (number == null) for (chapter in surahs(typed)) {
            if (found.size >= 7) break
            found += Jump.Surah(chapter, byName = true)
        }
        return found
    }

    /** Surahs whose name, meaning, Arabic name or exact number was typed. */
    fun surahs(query: String): List<Chapter> {
        val typed = latin(query.trim())
        if (typed.isEmpty()) return text.chapters
        val arabic = fold(typed)
        val plain = plainName(typed)
        return text.chapters.filter {
            it.id.toString() == typed || it.name.contains(typed, ignoreCase = true) || it.meaning.contains(typed, ignoreCase = true) ||
                plain.isNotEmpty() && plainName(it.name).contains(plain) || isArabic(arabic) && names[it.id - 1].contains(arabic)
        }
    }

    /** The first [limit] ayat with the words, in order. Nothing for fewer than two letters, or letters that are not Arabic. */
    fun ayat(query: String, limit: Int = LIMIT): List<Int> {
        val wanted = fold(query)
        if (wanted.length < 2 || !isArabic(wanted)) return emptyList()
        // The Qur'an writes many a long alef as a small mark: العالمين is written العلمين.
        return containing(ayat, wanted, limit).ifEmpty {
            val short = withoutAlef(wanted)
            if (short != wanted && short.count { it != ' ' } >= 2) containing(bare, short, limit) else emptyList()
        }
    }

    private fun containing(texts: Array<String>, wanted: String, limit: Int): List<Int> =
        texts.indices.asSequence().filter { texts[it].contains(wanted) }.take(limit).toList()

    companion object {
        const val LIMIT = 100

        /** Whether [ayat] would search for this at all. */
        fun canFindAyat(query: String) = fold(query).let { it.length >= 2 && isArabic(it) }
        private fun isArabic(folded: String) = folded.any { it in '\u0600'..'\u06FF' }
        private fun withoutAlef(folded: String) = folded.replace("ا", "")
        private fun plainName(name: String) = name.lowercase().filter { it.isLetterOrDigit() && it < '\u0250' }

        /** ٢:٢٥٥ is 2:255. */
        private fun latin(typed: String) = buildString {
            typed.forEach { append(when (it) { in '٠'..'٩' -> '0' + (it - '٠'); in '۰'..'۹' -> '0' + (it - '۰'); else -> it }) }
        }

        /**
         * Arabic without vowels, Qur'anic marks and the font's private signs, and with the forms of a letter made one,
         * so that الرحمن finds الرَّحْمٰنِ.
         */
        fun fold(text: String): String = buildString(text.length) {
            for (letter in text) when (letter) {
                in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', in '\u08D3'..'\u08FF', '\u0640', in '\uE000'..'\uF8FF', '\u200C', '\u200D', '\u200F' -> {}
                '\u0622', '\u0623', '\u0625', '\u0671', '\u0672', '\u0673' -> append('\u0627')
                '\u06CC', '\u0649', '\u06D2', '\u0626', '\u06D0' -> append('\u064A')
                '\u06A9' -> append('\u0643')
                '\u06C1', '\u06BE', '\u0629', '\u06C3', '\u06D5' -> append('\u0647')
                '\u0624' -> append('\u0648')
                else -> if (!letter.isWhitespace()) append(letter) else if (isNotEmpty() && last() != ' ') append(' ')
            }
        }.trimEnd()
    }
}
