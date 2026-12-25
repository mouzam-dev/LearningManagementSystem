package com.mujassir.daura.core.content.hadith

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_FULLMUTEX
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.mujassir.daura.core.content.prayer.SalahLanguage
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tukaani.xz.XZInputStream

// The six hadith books (Sihah Sitta): one file with all of them in Arabic, English and Urdu, made by ios/tools/hadith_books.py.
// The same as the iPhone app's `HadithBooks.swift`.

data class HadithBook(val id: Int, /** "bukhari", as in the ids of Ask AI. */ val slug: String, val en: String, val ar: String, val ur: String, val count: Int) {
    /** "Bukhari", as in "Bukhari 52". */
    val short get() = names[slug] ?: en
    private companion object { val names = mapOf("bukhari" to "Bukhari", "muslim" to "Muslim", "nasai" to "Nasa’i", "abudawud" to "Abu Dawud", "tirmidhi" to "Tirmidhi", "ibnmajah" to "Ibn Majah") }
}

/** [first]: the id of its first hadith; the others follow it. [span]: the numbers it runs over, "1–7". */
data class HadithChapter(val id: Int, val book: Int, val number: String, val en: String, val ar: String, val first: Int, val count: Int, val span: String)

/**
 * [n]: its number, or numbers: "272, 273". [ur]: null where there is no Urdu for it, or none we could be sure of. [ca], [ce]: the
 * heading it is under. [g]: who graded it, and how; those of Bukhari and Muslim are not graded one by one. [k]: [strength].
 */
@Serializable
data class FullHadith(val n: String, val ar: String = "", val en: String = "", val ur: String? = null, val ca: String? = null, val ce: String? = null, val g: List<List<String>>? = null, val k: Int? = null) {
    enum class Strength(val title: String) { Sahih("Sahih"), Hasan("Hasan"), Weak("Weak"), Fabricated("Fabricated") }
    val strength get() = k?.let(Strength.entries::getOrNull)
    /** In the language chosen, or in English. */
    fun meaning(language: SalahLanguage) = if (language == SalahLanguage.Urdu) ur ?: en else en
}

/** A hadith with where it is. */
data class HadithEntry(val id: Int, val book: HadithBook, val hadith: FullHadith) {
    val name get() = "${book.short} ${hadith.n}"
    private val number get() = hadith.n.substringBefore(',')
    /** How Ask AI names it: "hadith:bukhari:272". */
    val place get() = "hadith:${book.slug}:$number"
    /** Not one the service would not know as an id, like those of Muslim's introduction. */
    val isAskable get() = askable.matches(number)

    /** A piece of its text for Ask AI to judge it by: all of a short one, else its start and the part around the words looked for. */
    fun piece(searches: List<String>): String {
        val text = hadith.en.ifEmpty { hadith.ar }
        if (text.length <= 600) return text
        val rest = text.drop(280)
        val spot = searches.flatMap(HadithIndex::words).filter { it.length > 3 }.map { rest.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
        return "${text.take(280)} … ${rest.drop((spot - 80).coerceAtLeast(0)).take(300)}"
    }

    fun shared(language: SalahLanguage): String {
        val grade = hadith.g?.firstOrNull()?.let { " (${it[1]}, ${it[0]})" }.orEmpty()
        return listOf(hadith.ar, hadith.meaning(language), "— $name$grade").filter { it.isNotEmpty() }.joinToString("\n\n")
    }
    private companion object { val askable = Regex("\\d{1,5}[a-z]{0,2}") }
}

/** One connection, for one thread at a time. */
internal class HadithDatabase(file: File, canWrite: Boolean = false) : AutoCloseable {
    private val db: SQLiteConnection = BundledSQLiteDriver().open(file.path, (if (canWrite) SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE else SQLITE_OPEN_READONLY) or SQLITE_OPEN_FULLMUTEX)

    @Synchronized fun <T> rows(sql: String, vararg values: Any, read: (SQLiteStatement) -> T): List<T> = db.prepare(sql).use { statement ->
        bind(statement, values)
        buildList { while (statement.step()) add(read(statement)) }
    }
    @Synchronized fun run(sql: String, vararg values: Any) = db.prepare(sql).use { bind(it, values); it.step(); Unit }
    /** The same statement for many rows. */
    @Synchronized fun runAll(sql: String, rows: List<Array<Any>>) = db.prepare(sql).use { statement -> for (values in rows) { bind(statement, values); statement.step(); statement.reset() } }

    private fun bind(statement: SQLiteStatement, values: Array<out Any>) = values.forEachIndexed { index, value ->
        if (value is Int) statement.bindLong(index + 1, value.toLong()) else statement.bindText(index + 1, value.toString())
    }
    @Synchronized override fun close() = db.close()
}
private fun SQLiteStatement.int(column: Int) = getLong(column).toInt()

/** Reads the downloaded file. It is never changed. Opening one that is broken throws. */
class HadithText(file: File) {
    private val db = HadithDatabase(file)
    val books = db.rows("SELECT id, slug, en, ar, ur, count FROM book ORDER BY id") { HadithBook(it.int(0), it.getText(1), it.getText(2), it.getText(3), it.getText(4), it.int(5)) }
    val chapters = db.rows("SELECT id, book, number, en, ar, first, count, span FROM chapter ORDER BY id") {
        HadithChapter(it.int(0), it.int(1), it.getText(2), it.getText(3), it.getText(4), it.int(5), it.int(6), it.getText(7))
    }
    init { if (books.isEmpty() || chapters.isEmpty()) throw IOException("The hadith books are empty") }

    fun book(id: Int) = books.firstOrNull { it.id == id }
    fun chapter(id: Int) = chapters.firstOrNull { it.id == id }
    fun chapters(book: HadithBook) = chapters.filter { it.book == book.id }
    /** The chapter that has this hadith. */
    fun chapterOf(hadith: Int) = chapters.lastOrNull { it.first <= hadith }

    fun entries(chapter: HadithChapter): List<HadithEntry> {
        val book = book(chapter.book) ?: return emptyList()
        val packed = db.rows("SELECT data FROM chapter WHERE id = ?", chapter.id) { it.getBlob(0) }.firstOrNull() ?: return emptyList()
        return json.decodeFromString<List<FullHadith>>(XZInputStream(packed.inputStream()).use { it.readBytes() }.decodeToString()).mapIndexed { index, one -> HadithEntry(chapter.first + index, book, one) }
    }

    /** Those with these ids, in the same order. One chapter at a time is in memory: a search finds hadith in very many of them. */
    fun entries(ids: List<Int>): List<HadithEntry> {
        val read = HashMap<Int, HadithEntry>()
        for ((chapter, wanted) in ids.groupBy(::chapterOf)) if (chapter != null) entries(chapter).let { all -> for (id in wanted) all.getOrNull(id - chapter.first)?.let { read[id] = it } }
        return ids.mapNotNull(read::get)
    }

    /** The id of "bukhari" "52". */
    private fun id(book: HadithBook, label: String): Int? =
        // Muslim's 8 is 8a when there are several.
        db.rows("SELECT hadith FROM place WHERE book = ? AND label IN (?, ?) ORDER BY label LIMIT 1", book.id, label, label + "a") { it.int(0) }.firstOrNull()

    /** The hadith a text names by its book and number: "Bukhari 52". */
    fun named(text: String): Int? {
        val (name, label) = reference.matchEntire(HadithIndex.words(text).joinToString(""))?.destructured ?: return null
        return books.firstOrNull { book -> listOf(book.slug, book.short, book.en, book.ar, book.ur).any { HadithIndex.words(it).joinToString("") == name } }?.let { id(it, label) }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val reference = Regex("(\\D+)(\\d+[a-z]{0,2})")
    }
}

/** The search: which hadith have which words. Only the words are kept, not the text a second time. */
object HadithIndex {
    /** One way of writing for every spelling: no marks on the Arabic, and one form of alef, ya, kaf and ha. */
    fun plain(text: String): String = buildString(text.length) {
        for (letter in text) when (letter) {
            in '\u0610'..'\u061A', in '\u064B'..'\u065F', '\u0670', '\u0640', in '\u06D6'..'\u06ED', '\'', '`', in '\u02BB'..'\u02BF', '\u2018', '\u2019' -> {}
            '\u0622', '\u0623', '\u0625', '\u0671' -> append('ا')
            '\u0649', '\u06CC' -> append('ي')
            '\u06A9' -> append('ك')
            '\u0629', '\u06BE', in '\u06C1'..'\u06C3' -> append('ه')
            else -> append(letter)
        }
    }

    /** The words of a text as they are in the index. */
    fun words(text: String): List<String> = plain(text).lowercase(Locale.ROOT).split(between).filter { it.isNotEmpty() }
    private val between = Regex("[^\\p{L}\\p{N}]+")

    /** Goes on from where it stopped: a chapter is in the index with its mark, or not at all. [step] is told how far it is, and may throw to stop. */
    internal fun build(text: HadithText, into: File, step: (Float) -> Unit) = HadithDatabase(into, canWrite = true).use { db ->
        db.rows("PRAGMA journal_mode = TRUNCATE") {}
        db.run("CREATE TABLE IF NOT EXISTS done(chapter INTEGER PRIMARY KEY)")
        db.run("CREATE TABLE IF NOT EXISTS facts(id INTEGER PRIMARY KEY, book INTEGER, strength INTEGER)")
        db.run("CREATE VIRTUAL TABLE IF NOT EXISTS words USING fts5(ar, en, ur, content='', tokenize='unicode61 remove_diacritics 2')")
        val done = db.rows("SELECT chapter FROM done") { it.int(0) }.toSet()
        text.chapters.forEachIndexed { index, chapter ->
            step(index.toFloat() / text.chapters.size)
            if (chapter.id in done) return@forEachIndexed
            val entries = text.entries(chapter)
            if (entries.size != chapter.count) throw IOException("Chapter ${chapter.id} is not whole")
            db.run("BEGIN")
            db.runAll("INSERT INTO words(rowid, ar, en, ur) VALUES(?, ?, ?, ?)", entries.map { (id, _, one) ->
                arrayOf(id, plain("${one.ca.orEmpty()} ${one.ar}"), plain("${one.ce.orEmpty()} ${one.en}"), plain(one.ur.orEmpty()))
            })
            db.runAll("INSERT INTO facts VALUES(?, ?, ?)", entries.map { arrayOf(it.id, it.book.id, it.hadith.k ?: 9) })
            db.run("INSERT INTO done VALUES(?)", chapter.id)
            db.run("COMMIT")
        }
    }

    internal fun isWhole(file: File, text: HadithText): Boolean = file.exists() &&
        try { HadithDatabase(file).use { db -> db.rows("SELECT count(*) FROM done") { it.int(0) }.first() == text.chapters.size } } catch (_: RuntimeException) { false }

    /** What FTS5 looks for: every word, with any ending. An Arabic word also with what is written onto its front ("and", "the", "with"). */
    private fun match(query: String): String? = words(query).joinToString(" AND ") { word ->
        val forms = when {
            word.length > 2 && word.all { it in '\u0621'..'\u06D3' } -> (if (word.length > 4) word.removePrefix("ال") else word).let { bare -> fronts.map { it + bare } }
            word.length > 4 && word.endsWith("s") && !word.endsWith("ss") -> listOf(word.dropLast(1))
            else -> listOf(word)
        }
        forms.joinToString(" OR ", "(", ")") { "\"$it\"" + if (it.length > 2) "*" else "" }
    }.ifEmpty { null }
    private val fronts = listOf("", "ال", "و", "وال", "ب", "بال", "ل", "لل", "ف", "فال")

    /** The ids of the hadith that have all the words of any of the queries, the best first. */
    internal fun find(queries: List<String>, file: File, sahihAndHasanOnly: Boolean = false, limit: Int = 100): List<Int> {
        val match = queries.mapNotNull(::match).joinToString(" OR ") { "($it)" }.ifEmpty { return emptyList() }
        val only = if (sahihAndHasanOnly) "AND facts.strength < 2" else ""
        return HadithDatabase(file).use { db ->
            db.rows("SELECT words.rowid FROM words JOIN facts ON facts.id = words.rowid WHERE words MATCH ? $only ORDER BY bm25(words) LIMIT ?", match, limit) { it.int(0) }
        }
    }
}
