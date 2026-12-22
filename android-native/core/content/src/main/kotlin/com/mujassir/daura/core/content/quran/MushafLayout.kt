package com.mujassir.daura.core.content.quran

enum class MushafKind(val key: String, val title: String, val detail: String, val pages: Int) {
    Fifteen("15", "15-Line Mushaf", "Indo-Pak · Qudratullah · 610 pages", 610),
    Sixteen("16", "16-Line Mushaf", "Indo-Pak · Taj Company · 548 pages", 548),
    Madinah("madinah", "Madinah Mushaf", "Uthmani · King Fahd Complex · 604 pages", 604);

    val isIndoPak get() = this != Madinah
    val script get() = if (isIndoPak) Script.IndoPak else Script.Madinah

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } }
}

data class MushafLine(
    val kind: Kind,
    /** Centred; otherwise stretched to the full width. */
    val centered: Boolean,
    /** Word ids, both included. 0 for a title or the Basmala. */
    val first: Int, val last: Int,
    /** Of a title only. */
    val surah: Int,
) {
    enum class Kind { Ayah, Title, Basmala }
    val words get() = if (kind == Kind.Ayah) first..last else IntRange.EMPTY
}

/** One mushaf's pages: the lines of each page, and the words on each line. */
class MushafLayout internal constructor(val kind: MushafKind, val linesPerPage: Int, private val lines: List<List<MushafLine>>) {
    val pages get() = lines.size
    private val firstWords = IntArray(pages)
    private val surahPages = IntArray(115) { 1 }

    init {
        var first = 1
        lines.forEachIndexed { index, page ->
            page.firstOrNull { it.kind == MushafLine.Kind.Ayah }?.let { first = it.first }
            firstWords[index] = first
            page.forEach { if (it.kind == MushafLine.Kind.Title) surahPages[it.surah] = index + 1 }
        }
    }

    /** [page] counts from 1. */
    fun lines(page: Int): List<MushafLine> = lines[page - 1]
    /** The page with the surah's title, which can be the one before its first ayah. */
    fun pageOfSurah(surah: Int): Int = surahPages.getOrElse(surah) { 1 }
    fun firstWord(page: Int): Int = firstWords[page.coerceIn(1, pages) - 1]
    fun pageOfWord(id: Int): Int {
        // The last page that starts at or before the word.
        var low = 0
        var high = pages - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (firstWords[middle] <= id) low = middle else high = middle - 1
        }
        return low + 1
    }

    /** Few lines, as on the first pages: they are set larger and in the middle. */
    fun isShort(page: Int) = lines(page).size < linesPerPage - 3

    /** The ayah of the page's first word. */
    fun verseAt(page: Int, text: QuranText): Int = text.verseOfWord(firstWord(page))
    /** The first ayah that begins on the page, where listening starts. */
    fun firstVerse(page: Int, text: QuranText): Int {
        val first = firstWord(page)
        val verse = text.verseOfWord(first)
        return if (text.firstWord(verse) < first && verse + 1 < text.verseCount) verse + 1 else verse
    }
}
