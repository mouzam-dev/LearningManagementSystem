package com.mujassir.daura.core.content.prayer

import kotlinx.serialization.Serializable

// The prayer book in short lessons. The same as the iPhone app's `SalahViews.swift`: change both.

enum class SalahLanguage(val key: String, val title: String) {
    English("en", "English"), Roman("ro", "Roman Urdu"), Urdu("ur", "Urdu (اردو)");
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: English }
}

/** [en], [ur] and [ro]: English, Urdu, and Urdu in Latin letters. */
@Serializable
data class SalahText(val en: String, val ur: String, val ro: String) {
    operator fun get(language: SalahLanguage) = when (language) { SalahLanguage.English -> en; SalahLanguage.Urdu -> ur; SalahLanguage.Roman -> ro }
    private inline fun each(change: (String) -> String) = SalahText(change(en), change(ur), change(ro))

    /** A heading without the book's number before it and the colon after it. */
    val heading get() = each { it.replace(number, "").trim(':', ' ') }
    /** The line under a picture without the page of the printed book. */
    val caption get() = each { it.substringBefore(" — ") }

    private companion object { val number = Regex("^\\([0-9۰-۹]+\\)\\s*") }
}

/** A paragraph, heading, Arabic text, picture or note of the book. [id]: its page and place on it, as in `salah-en.json`. */
data class SalahPassage(
    val id: String, val kind: Kind, /** The book's own number of a point, or of a footnote. */ val number: Int?, val arabic: String?, val pronunciation: String?, val picture: String?, val text: SalahText,
) {
    enum class Kind { Title, Heading, Para, Note, Footnote, Arabic, Image }

    /** Whether its text has the mark of a footnote. */
    internal fun pointsTo(note: SalahPassage) = note.number != null && kind != Kind.Heading && "(${note.number})" in text.ro && "((${note.number})" !in text.ro
}

/** A part of a chapter, about as long as a page. [id]: the place of its first passage. [notes]: the footnotes its passages point to. */
data class SalahTopic(val id: String, val chapter: Int, /** In the chapter, from 1. */ val number: Int, val name: SalahText, val passages: List<SalahPassage>, val notes: List<SalahPassage>) {
    /** Only pictures with a line under each. */
    val isGallery get() = chapter == 11
    val facts: String get() {
        val points = passages.count { it.kind == SalahPassage.Kind.Para && it.number != null }
        val pictures = passages.count { it.kind == SalahPassage.Kind.Image }
        return listOf(points to "point", pictures to "picture").filter { it.first > 0 }.joinToString(" · ") { (count, name) -> "$count $name${if (count == 1) "" else "s"}" }
    }
}

data class SalahChapter(val id: Int, val name: SalahText, val topics: List<SalahTopic>)

/** Which lessons were read, kept as text. */
data class SalahRead(val topics: Set<String> = emptySet()) {
    override fun toString() = topics.sorted().joinToString(",")
    fun count(chapter: SalahChapter) = chapter.topics.count { it.id in topics }
    fun has(chapter: SalahChapter) = count(chapter) == chapter.topics.size
    fun with(ids: Collection<String>, read: Boolean) = SalahRead(if (read) topics + ids else topics - ids.toSet())
    companion object { fun of(saved: String) = SalahRead(saved.split(',').filterTo(HashSet()) { it.isNotEmpty() }) }
}

/** The files as they are: the same paragraphs in Urdu and in Roman Urdu. */
@Serializable
internal class SalahFile(val chapters: List<Chapter>, val pages: Map<String, Page>) {
    @Serializable class Chapter(val id: Int, val ur: String, val roman: String)
    @Serializable class Page(val ur: List<Block>, val roman: List<Block>)
    @Serializable class Block(val t: String, val ur: String? = null, val ar: String? = null, val roman: String? = null, val file: String? = null, val num: Int? = null, val n: Int? = null)
}

class SalahBook internal constructor(private val file: SalahFile, private val english: Map<String, String>) {
    private class Start(val at: String, val name: SalahText? = null)

    /** The hadith on the book's cover. */
    val cover: SalahPassage = passages(1)[2]
    val chapters: List<SalahChapter>
    /** Every lesson in the order of the book. */
    val topics: List<SalahTopic>

    init {
        // Those after them are the book's printed index.
        val all = (3..LAST_PAGE).flatMap(::passages)
        val places = all.withIndex().associate { it.value.id to it.index }
        val starts = plan.flatten().map { places.getValue(it.at) } + all.size
        var next = 0
        chapters = file.chapters.map { chapter ->
            val name = SalahText(english["c${chapter.id}"] ?: chapter.roman, chapter.ur, chapter.roman)
            SalahChapter(chapter.id, name, plan[chapter.id - 1].mapIndexed { index, start -> topic(chapter.id, index + 1, start, all.subList(starts[next], starts[++next]), all) })
        }
        topics = chapters.flatMap { it.topics }
    }

    private fun topic(chapter: Int, number: Int, start: Start, part: List<SalahPassage>, all: List<SalahPassage>): SalahTopic {
        val passages = part.filterTo(ArrayList()) { it.kind != SalahPassage.Kind.Footnote }
        fun SalahPassage.isHeading() = kind == SalahPassage.Kind.Heading
        val name = start.name ?: passages[0].text.heading
        // A first heading that only says the lesson's or the chapter's name again.
        if (passages[0].isHeading() && (passages.count { it.isHeading() } == 1 || passages[0].text.en.startsWith("("))) passages.removeAt(0)
        passages.removeAll { it.isHeading() && it.text.heading.en == name.en }
        // The title of the list of pictures, and its columns.
        if (chapter == 11) passages.removeAll { it.isHeading() || it.kind == SalahPassage.Kind.Note }
        return SalahTopic(start.at, chapter, number, name, passages, all.filter { note -> note.kind == SalahPassage.Kind.Footnote && passages.any { it.pointsTo(note) } })
    }

    private fun passages(page: Int): List<SalahPassage> = file.pages[page.toString()]?.let { both ->
        both.roman.zip(both.ur).mapIndexed { index, (roman, urdu) ->
            val id = "$page.$index"
            val kind = SalahPassage.Kind.entries.firstOrNull { it.name.equals(roman.t, true) } ?: SalahPassage.Kind.Para
            SalahPassage(id, kind, roman.num ?: roman.n, roman.ar, roman.roman, roman.file, SalahText(english[id] ?: roman.ur.orEmpty(), urdu.ur.orEmpty(), roman.ur.orEmpty()))
        }
    }.orEmpty()

    fun topic(id: String): SalahTopic? = topics.firstOrNull { it.id == id }
    fun chapter(id: Int): SalahChapter? = chapters.firstOrNull { it.id == id }
    /** The lesson that a passage is in, by its page and its place on the page. null after the last lesson: that is the printed index. */
    fun topicAt(page: Int, place: Int): SalahTopic? = if (page > LAST_PAGE) null else topics.lastOrNull { topic ->
        val (its, at) = topic.id.split('.').map { it.toInt() }
        its < page || its == page && at <= place
    }

    /** The lesson to go on with: the last one opened, or the first one not read after it. */
    fun next(last: String, read: SalahRead): SalahTopic? {
        val from = topics.indexOfFirst { it.id == last }.coerceAtLeast(0)
        return (topics.drop(from) + topics.take(from)).firstOrNull { it.id !in read.topics }
    }
    /** The lesson marked as in progress: the one to go on with, once the book is begun. */
    fun current(last: String, read: SalahRead): SalahTopic? = if (last.isEmpty() && read.topics.isEmpty()) null else next(last, read)

    private companion object {
        const val LAST_PAGE = 48

        /**
         * The first passage of each chapter's lessons, with a name where the book has no heading there or a long one. Some chapters
         * start in the middle of a page.
         */
        val plan = listOf(
            listOf(
                Start("3.0", SalahText("My introduction", "میرا مقدمہ", "Mera muqaddima")),
                Start("3.5", SalahText("The Shaykh’s books on the prayer", "نماز پر شیخ کی کتابیں", "Namaz par Shaikh ki kitaben")),
                Start("4.1", SalahText("Why this edition was made", "یہ ایڈیشن کیوں تیار ہوا", "Yeh edition kyun tayyar hua")),
                Start("5.0", SalahText("About this book", "اس کتاب کے بارے میں", "Is kitab ke bare mein")),
                Start("6.0", SalahText("A du‘a for this work", "اس کام کے لیے دعا", "Is kaam ke liye dua")),
                Start("7.0", SalahText("Words of Shaykh Mashhoor", "شیخ مشہور کے کلمات", "Shaikh Mashhoor ke kalimat")),
                Start("9.0", SalahText("The Shaykh’s handwritten note", "شیخ کی قلمی تحریر", "Shaikh ki qalami tahreer")),
                Start("9.2", SalahText("What the note says", "قلمی تحریر کا ترجمہ", "Qalami tahreer ka tarjuma")),
                Start("10.0", SalahText("Introduction of Shaykh al-Albani", "شیخ البانی کا مقدمہ", "Shaikh Albani ka muqaddima")),
                Start("11.0", SalahText("How this summary is arranged", "یہ خلاصہ کیسے مرتب ہوا", "Yeh khulasa kaise murattab hua")),
                Start("11.3", SalahText("Pillar, condition, obligation and Sunnah", "رکن، شرط، واجب اور سنت", "Rukn, shart, wajib aur sunnat")),
                Start("13.0", SalahText("Following the hadith", "حدیث کی پیروی", "Hadees ki pairwi")),
                Start("13.1", SalahText("The words of Imam Ahmad", "امام احمد کا قول", "Imam Ahmad ka qaul")),
            ),
            listOf(
                Start("14.0"),
            ),
            listOf(
                Start("15.3"),
                Start("16.1", SalahText("On a boat or an aeroplane, and sitting", "کشتی اور ہوائی جہاز میں، اور بیٹھ کر نماز", "Kashti aur hawai jahaz mein, aur baith kar namaz")),
                Start("17.1", SalahText("Praying in shoes and on the minbar", "جوتوں میں اور منبر پر نماز", "Jooton mein aur mimbar par namaz")),
                Start("18.2", SalahText("Praying towards a sutrah", "سترہ کی طرف نماز پڑھنا", "Sutrah ki taraf namaz padhna")),
                Start("19.2", SalahText("How high the sutrah is, and graves", "سترہ کی اونچائی، اور قبروں کی طرف نماز", "Sutrah ki oonchai, aur qabron ki taraf namaz")),
                Start("20.3", SalahText("Passing in front of someone praying", "نمازی کے آگے سے گزرنا", "Namazi ke aage se guzarna")),
                Start("21.1", SalahText("Stopping whoever passes in front", "گزرنے والے کو روکنا", "Guzarne wale ko rokna")),
                Start("22.0"),
            ),
            listOf(
                Start("22.3"),
                Start("23.0"),
                Start("23.7"),
                Start("24.2", SalahText("Placing the hands, and where", "ہاتھ باندھنا، اور اس کی جگہ", "Haath bandhna, aur us ki jagah")),
                Start("25.1"),
                Start("25.6"),
            ),
            listOf(
                Start("26.0", SalahText("Seeking refuge, and the Bismillah", "تعوذ اور بسم اللہ", "Ta'awwudh aur Bismillah")),
                Start("26.9"),
                Start("27.2"),
                Start("28.0"),
                Start("29.0", SalahText("In every rak‘ah, aloud or quietly", "ہر رکعت میں، بلند یا آہستہ آواز سے", "Har rak'at mein, buland ya aahista awaz se")),
                Start("30.0", SalahText("Tarteel, and prompting the imam", "ترتیل، اور امام کو لقمہ دینا", "Tarteel, aur imam ko luqmah dena")),
            ),
            listOf(
                Start("31.0", SalahText("Going into the ruku‘", "رکوع میں جانا", "Ruku' mein jana")),
                Start("32.0", SalahText("The back, the head and the words of the ruku‘", "رکوع میں پیٹھ، سر اور ذکر", "Ruku' mein peeth, sar aur zikr")),
                Start("33.0", SalahText("Rising from the ruku‘", "رکوع سے اٹھنا", "Ruku' se uthna")),
                Start("33.6", SalahText("Standing straight after the ruku‘", "رکوع کے بعد سیدھا کھڑا ہونا", "Ruku' ke baad seedha khara hona")),
            ),
            listOf(
                Start("34.0", SalahText("Going down to the sajdah", "سجدے میں جانا", "Sajde mein jana")),
                Start("35.0", SalahText("The position of the sajdah", "سجدے کی کیفیت", "Sajde ki kaifiyat")),
                Start("36.0"),
                Start("37.0"),
                Start("37.9", SalahText("Du‘a between the two sajdahs", "دونوں سجدوں کے درمیان دعا", "Dono sajdon ke darmiyan du'a")),
                Start("38.0", SalahText("Second sajdah, and the sitting of rest", "دوسرا سجدہ، اور جلسۂ استراحت", "Doosra sajdah, aur jalsa-e-istirahat")),
                Start("38.9"),
            ),
            listOf(
                Start("39.0"),
                Start("39.7"),
                Start("40.4", SalahText("The words of the tashahhud", "تشہد کے الفاظ", "Tashahhud ke alfaz")),
                Start("40.9", SalahText("Blessings upon the Prophet ﷺ", "نبی ﷺ پر درود", "Nabi ﷺ par durood")),
                Start("41.1", SalahText("A shorter wording, and du‘a", "درود کے مختصر الفاظ، اور دعا", "Durood ke mukhtasar alfaz, aur dua")),
            ),
            listOf(
                Start("41.4"),
                Start("42.2", SalahText("Qunoot in calamity and in witr", "قنوتِ نازلہ اور قنوتِ وتر", "Qunoot-e-nazilah aur qunoot-e-witr")),
                Start("42.13", SalahText("The du‘a of qunoot in witr", "قنوتِ وتر کی دعا", "Qunoot-e-witr ki dua")),
                Start("43.1", SalahText("After the du‘a of qunoot", "دعائے قنوت کے بعد", "Dua-e-qunoot ke baad")),
            ),
            listOf(
                Start("43.3"),
                Start("44.3"),
                Start("44.7"),
                Start("45.0", SalahText("The salam", "سلام پھیرنا", "Salam pherna")),
                Start("45.5", SalahText("The forms of the salam", "سلام کی صورتیں", "Salam ki sooratein")),
                Start("45.10", SalahText("More forms of the salam", "سلام کی مزید صورتیں", "Salam ki mazeed sooratein")),
                Start("46.0", SalahText("Closing words", "اختتامیہ", "Ikhtitamiyah")),
                Start("46.4"),
            ),
            listOf(
                Start("47.2", SalahText("From the sutrah to the ruku‘", "سترہ سے رکوع تک", "Sutrah se ruku' tak")),
                Start("48.0", SalahText("From the ruku‘ to the salam", "رکوع سے سلام تک", "Ruku' se salam tak")),
            ),
        )
    }
}
