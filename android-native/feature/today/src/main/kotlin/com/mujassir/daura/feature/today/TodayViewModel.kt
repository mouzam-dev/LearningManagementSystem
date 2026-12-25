package com.mujassir.daura.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mujassir.daura.core.audio.ListenSettings
import com.mujassir.daura.core.audio.Reciter
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicProgress
import com.mujassir.daura.core.content.arabic.ArabicStore
import com.mujassir.daura.core.content.arabic.hasArabicCourse
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.lessons.ChildRow
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.feature.prayer.PrayerCardSize
import com.mujassir.daura.feature.prayer.minutes
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import java.time.LocalDate
import java.time.ZoneId
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/** Counts how often the app went away: Today treats the next return as a new opening. */
@Singleton
class Openings @Inject constructor() : AppStart {
    var count = 0
        private set
    override fun onBackground() { count++ }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TodayModule {
    /** The practice features add theirs. Without them Today still builds. */
    @Multibinds fun overviews(): Set<LearningOverview>
    @Binds @IntoSet fun openings(it: Openings): AppStart
}

/** What the reader card shows and opens. */
sealed interface Reading {
    data object New : Reading
    data class Page(val kind: MushafKind, val page: Int) : Reading
    data class Flowing(val surah: Int, val name: String, val ayah: Int, /** The surah and ayah in Urdu. */ val inUrdu: String? = null, /** The ayah's index, where it is known. */ val verse: Int = -1) : Reading
}

/** [text]: such as "Book 1 · Unit 2 · Lesson 3", empty for the moment it takes to read the course. */
data class ArabicPlaceNow(val text: String = "", val share: Float? = null)

data class ChildEntry(val child: Child, val stage: Stage, val row: ChildRow)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val people: People, private val settings: AppSettings, places: PlaceStore, private val quran: QuranContent,
    private val qaidaLessons: QaidaLessonStore, private val quranLessons: QuranLessonStore, private val openings: Openings,
    private val arabicContent: ArabicContent, private val arabicStore: ArabicStore, overviews: Set<@JvmSuppressWildcards LearningOverview>, playback: Optional<QuranPlayback>,
    val photos: ReciterPhotos, private val readings: ReadingPlaces,
) : ViewModel() {
    data class State(
        val who: Who, val layout: TodayLayout, val size: PrayerCardSize, val day: LocalDate, val verseLeads: Boolean, val qaidaStarted: Boolean,
        val learning: Map<Stage, LearningCard>,
        /** Where Learn Arabic goes on; null until it was opened once, and for a child. */
        val arabic: ArabicPlaceNow? = null,
    ) {
        val verse = DailyVerse.on(day)
        /** In their own order, which the first opening of the day does not change. */
        val visible = layout.visible(qaidaStarted, who.children.isNotEmpty(), who.places, arabic != null)
        val leads get() = verseLeads && TodayCard.Verse in visible
        val cards = if (leads) listOf(TodayCard.Verse) + (visible - TodayCard.Verse) else visible
    }

    val playback: QuranPlayback? = playback.getOrNull()
    val place = places.place
    private val overview = overviews.associateBy { it.stage }
    private val day = minutes().map { it.atZone(ZoneId.systemDefault()).toLocalDate() }.distinctUntilChanged()
    private val person = people.who.map { it.person }.distinctUntilChanged()
    private val verseLeads = MutableStateFlow(isFirstToday())
    private var seenOpening = -1

    private data class Own(val person: String, val layout: TodayLayout, val size: PrayerCardSize, val qaidaStarted: Boolean, val arabic: ArabicPlaceNow?)
    private val own: Flow<Own> = person.flatMapLatest { person ->
        combine(
            settings.flow(Settings.todayLayout.of(person)).map(TodayLayout::of), settings.flow(Settings.todayPrayerSize.of(person)).map(PrayerCardSize::of),
            settings.flow(Settings.qaidaStarted.of(person)), settings.flow(Settings.qaidaPage.of(person)), arabicStore.progress,
        ) { layout, size, started, page, progress -> Own(person, layout, size, started || page > 0, arabic(progress)) }
    }

    private suspend fun arabic(progress: ArabicProgress): ArabicPlaceNow? {
        if (!progress.opened) return null
        val course = arabicContent.course()
        val place = progress.resume(course) ?: return ArabicPlaceNow()
        val unit = course.unit(place.unit) ?: return ArabicPlaceNow()
        return ArabicPlaceNow("Book ${unit.book} · Unit ${unit.unit} · " + if (place.isTest) "Test" else "Lesson ${place.lesson}", progress.share(unit))
    }

    private val learning: Flow<Map<Stage, LearningCard>> =
        if (overviews.isEmpty()) flowOf(emptyMap())
        // One that cannot say anything must not keep the others, or Today, from showing.
        else combine(overview.values.map { one -> one.card().map<LearningCard, LearningCard?> { it }.onStart { emit(null) }.catch { emit(null) } }) { cards ->
            cards.filterNotNull().associateBy { it.stage }
        }

    private fun state(who: Who, own: Own, day: LocalDate, leads: Boolean, learning: Map<Stage, LearningCard>) =
        State(who, own.layout, own.size, day, leads, own.qaidaStarted || learning[Stage.Qaida]?.used == true, learning, own.arabic.takeIf { who.hasArabicCourse })

    val state: StateFlow<State> = combine(people.who, own, day, verseLeads, learning, ::state)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), people.now.let { who ->
            val started = settings[Settings.qaidaStarted.of(who.person)] || settings[Settings.qaidaPage.of(who.person)] > 0
            val layout = TodayLayout.of(settings[Settings.todayLayout.of(who.person)])
            state(who, Own(who.person, layout, PrayerCardSize.of(settings[Settings.todayPrayerSize.of(who.person)]), started, if (arabicStore.progress.value.opened) ArabicPlaceNow() else null), LocalDate.now(), verseLeads.value, emptyMap())
        })

    // Opening Today

    private fun isFirstToday() = settings[LAST_OPENED.of(people.now.person)] != LocalDate.now().toEpochDay()

    /**
     * Today is on the screen. The first time on each day the verse leads, until the app goes away; opening the app on
     * another tab does not use that up. true: scroll to the top, to show it.
     */
    fun shown(): Boolean {
        if (seenOpening == openings.count) return false
        seenOpening = openings.count
        verseLeads.value = isFirstToday()
        settings[LAST_OPENED.of(people.now.person)] = LocalDate.now().toEpochDay()
        return verseLeads.value
    }

    // The layout. It is each person's own (agreed rule A1).

    fun save(layout: TodayLayout) { settings[Settings.todayLayout.of(people.now.person)] = if (layout == TodayLayout()) "" else layout.toString() }
    fun save(size: PrayerCardSize) { settings[Settings.todayPrayerSize.of(people.now.person)] = size.key }

    /** The cards on the screen were put in a new order. */
    fun arranged(held: TodayCard, cards: List<TodayCard>) {
        val now = state.value
        // While the verse leads it is not in its own place, which changes only when the verse itself is moved.
        if (now.leads && held != TodayCard.Verse) save(now.layout.arranged(cards - TodayCard.Verse))
        else { save(now.layout.arranged(cards)); verseLeads.value = false }
    }

    // Reading

    /** null for the moment it takes to read a surah's name. */
    val reading: StateFlow<Reading?> = person.flatMapLatest { person ->
        settings.flow(Settings.lastReader.of(person)).flatMapLatest { reader ->
            val kind = MushafKind.of(reader)
            when {
                kind != null -> settings.flow(Settings.mushafPage(kind.key).of(person)).map { Reading.Page(kind, maxOf(1, it)) }
                reader == ReadingPlaces.FLOWING -> combine(settings.flow(Settings.flowingSurah.of(person)), settings.flow(Settings.flowingAyah.of(person)), settings.flow(Settings.heardPlace.of(person)), settings.flow(Settings.readingMark.of(person))) { surah, top, _, _ ->
                    val text = quran.text()
                    val chapter = text.chapter(surah)
                    // The ayah that Reading Mode will begin at.
                    val ayah = readings.start(text, person = person)?.let(text::ayahOf) ?: top
                    Reading.Flowing(surah, chapter?.name ?: "Surah $surah", ayah, chapter?.inUrdu(ayah))
                }
                else -> flowOf(Reading.New)
            }
        }
    }.catch { emit(Reading.New) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Where the recitation stopped; null until something was played. */
    val listening: StateFlow<Reading.Flowing?> = person.flatMapLatest { person ->
        settings.flow(Settings.listenPlace.of(person)).map { place ->
            val text = quran.text()
            text.verse(place)?.let { verse -> text.chapterOf(verse).let { Reading.Flowing(it.id, it.name, text.ayahOf(verse), it.inUrdu(text.ayahOf(verse)), verse) } }
        }
    }.catch { emit(null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val reciter: StateFlow<Reciter> = settings.flow(ListenSettings.reciter).map(Reciter::find)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Reciter.find(settings[ListenSettings.reciter]))

    // Children

    fun children(dayName: (LocalDate) -> String): Flow<List<ChildEntry>> = people.who.map { it.children }.distinctUntilChanged().flatMapLatest { children ->
        val rows = children.flatMap { child -> child.places.map { stage -> row(child, stage, dayName).map { ChildEntry(child, stage, it) } } }
        if (rows.isEmpty()) flowOf(emptyList()) else combine(rows) { it.toList() }
    }.flowOn(Dispatchers.Default)

    private fun row(child: Child, stage: Stage, dayName: (LocalDate) -> String): Flow<ChildRow> {
        val counted = when (stage) {
            Stage.Qaida -> combine(qaidaLessons.state, day) { state, day -> ChildRows.qaida(state, child.id, day, dayName) }
            Stage.Nazra -> combine(quranLessons.state, day) { state, day -> ChildRows.quran(state, QuranPractice.Nazra, child.id, day, dayName) }
            Stage.Hifz -> combine(quranLessons.state, day) { state, day -> ChildRows.quran(state, QuranPractice.Hifz, child.id, day, dayName) }
        }.distinctUntilChanged()
        val told = overview[stage]?.child(child)?.onStart { emit(null) }?.catch { emit(null) } ?: return counted
        return combine(told, counted) { its, ours -> its ?: ours }
    }

    fun select(child: Child) = people.select(child.id)

    private companion object {
        /** The day Today was last opened, in days since 1970. */
        val LAST_OPENED = setting("today.lastOpened", 0L)
    }
}
