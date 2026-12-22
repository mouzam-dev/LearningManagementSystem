package com.mujassir.daura.core.content.quran

import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.setting
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** Where somebody stopped reading, to show and to go on from. */
data class ReadingPlace(
    /** The mushaf read last; null for the flowing reader. */
    val mushaf: MushafKind?,
    /** 0 in the flowing reader. */
    val page: Int,
    /** The ayah to go on from, and where listening starts: on a page, the first that begins there. */
    val verse: Int,
    /** "Madinah Mushaf", or the surah's name. */
    val title: String,
    /** "Page 293 · Al-Kahf 18:1", or "The Cow · Ayah 12". */
    val detail: String,
)

/** The reading place and the bookmarks of whoever is using the app (agreed rule A1). */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ReadingPlaces @Inject constructor(private val settings: AppSettings, private val people: People, private val quran: QuranContent) {
    private val person get() = people.now.person
    private fun <T> own(flow: (String) -> Flow<T>): Flow<T> = people.who.map { it.person }.distinctUntilChanged().flatMapLatest(flow)

    // The place

    /** null until this person has opened a reader. */
    val place: Flow<ReadingPlace?> = own { person ->
        val keys = MushafKind.entries.map { settings.flow(Settings.mushafPage(it.key).of(person)) }
        combine(
            settings.flow(Settings.lastReader.of(person)), settings.flow(Settings.flowingSurah.of(person)), settings.flow(Settings.flowingAyah.of(person)),
            combine(keys) { it.toList() },
        ) { _, _, _, _ -> place(person) }
    }

    /** null until this person has opened a reader. */
    suspend fun now(): ReadingPlace? = place(person)
    /** The same for somebody who may not be using the app now: a widget goes on showing the one who did. */
    suspend fun now(person: String): ReadingPlace? = place(person)

    private suspend fun place(person: String): ReadingPlace? {
        val reader = settings[Settings.lastReader.of(person)]
        val text = quran.text()
        val kind = MushafKind.of(reader)
        if (kind != null) {
            val page = page(kind, person)
            val layout = quran.layout(kind)
            return ReadingPlace(kind, page, layout.firstVerse(page, text), kind.title, "Page $page · ${text.reference(layout.verseAt(page, text))}")
        }
        if (reader != FLOWING) return null
        val surah = settings[Settings.flowingSurah.of(person)]
        val verse = text.verse(surah, settings[Settings.flowingAyah.of(person)]) ?: text.verse(surah, 1) ?: 0
        val chapter = text.chapterOf(verse)
        return ReadingPlace(null, 0, verse, chapter.name, "${chapter.meaning} · Ayah ${text.ayahOf(verse)}")
    }

    /** The last page read, or 1. */
    fun page(kind: MushafKind): Int = page(kind, person)
    private fun page(kind: MushafKind, person: String) = settings[Settings.mushafPage(kind.key).of(person)].coerceIn(1, kind.pages)
    /** The last page of each mushaf; 0 for one never opened. */
    val pages: Flow<Map<MushafKind, Int>> = own { person ->
        combine(MushafKind.entries.map { kind -> settings.flow(Settings.mushafPage(kind.key).of(person)).map { kind to it } }) { it.toMap() }
    }
    /** The surah and ayah of the flowing reader. */
    fun flowing(): Pair<Int, Int> = settings[Settings.flowingSurah.of(person)] to settings[Settings.flowingAyah.of(person)]

    fun saveFlowing(surah: Int, ayah: Int) {
        val person = person
        settings[Settings.lastReader.of(person)] = FLOWING
        settings[Settings.flowingSurah.of(person)] = surah
        settings[Settings.flowingAyah.of(person)] = ayah
        settings[Settings.lastPlace.of(person)] = "$surah:$ayah"
    }

    /** [place]: the first ayah that begins on the page, such as "2:255". */
    fun savePage(kind: MushafKind, page: Int, place: String) {
        val person = person
        settings[Settings.lastReader.of(person)] = kind.key
        settings[Settings.mushafPage(kind.key).of(person)] = page
        settings[Settings.lastPlace.of(person)] = place
    }

    // Bookmarks: numbers in order with commas, as on iOS.

    /** Verse indexes, in order. The same in all readers. */
    val ayahBookmarks: Flow<List<Int>> = own { settings.flow(AYAT.of(it)).map(::numbers) }
    fun pageBookmarks(kind: MushafKind): Flow<List<Int>> = own { settings.flow(pagesKey(kind).of(it)).map(::numbers) }
    /** Adds a bookmark, or takes it away. true when it is there now. */
    fun toggleAyah(verse: Int): Boolean = toggle(AYAT.of(person), verse)
    fun togglePage(kind: MushafKind, page: Int): Boolean = toggle(pagesKey(kind).of(person), page)

    @Synchronized
    private fun toggle(setting: com.mujassir.daura.core.data.settings.Setting<String>, number: Int): Boolean {
        val all = numbers(settings[setting])
        val added = number !in all
        settings[setting] = (if (added) all + number else all - number).sorted().joinToString(",")
        return added
    }

    companion object {
        const val FLOWING = "flowing"
        private val AYAT = setting("mushaf.ayahBookmarks", "")
        private fun pagesKey(kind: MushafKind) = setting("mushaf.${kind.key}.bookmarks", "")
        internal fun numbers(saved: String) = saved.split(',').mapNotNull { it.toIntOrNull() }.distinct().sorted()
    }
}
