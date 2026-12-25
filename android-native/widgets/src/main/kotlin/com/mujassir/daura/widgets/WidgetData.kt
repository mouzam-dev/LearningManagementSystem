package com.mujassir.daura.widgets

import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerLog
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Setting
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.data.settings.setting
import com.mujassir.daura.feature.prayer.TimeFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** What the widgets show, from the app's own stores. Works the same with the app open and in a process started for a widget. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class WidgetData @Inject constructor(
    @ApplicationContext private val context: Context, private val settings: AppSettings, private val people: People, private val places: PlaceStore,
    private val log: PrayerLog, private val reading: ReadingPlaces, private val overviews: Set<@JvmSuppressWildcards LearningOverview>, player: Optional<QuranPlayback>,
    support: SupportLanguages,
) {
    private val playback = player.getOrNull()
    private val json = Json { ignoreUnknownKeys = true }

    private val _turn = MutableStateFlow(0)
    /** Goes up when the time has to be read again: a prayer came in, a new day, another time zone. */
    val turn: StateFlow<Int> = _turn
    fun turn() = _turn.update { it + 1 }

    // Who

    /** The app itself was opened in this process. */
    private val opened = MutableStateFlow(false)
    fun opened() {
        settings[OPENED] = true
        opened.value = true
    }

    private val person: Flow<WidgetPerson?> = flow {
        people.ready.first { it }
        emitAll(combine(people.who, opened, settings.flow(LAST_CHILD), WidgetPerson::of))
    }.distinctUntilChanged()

    /** Remembers who uses the app, for as long as this process lives. */
    suspend fun rememberPerson() {
        opened.first { it }
        people.ready.first { it }
        people.who.map(WidgetPerson::lastChild).distinctUntilChanged().collect { settings[LAST_CHILD] = it }
    }

    /** Until the app was opened once the widgets only ask for that, as on iOS. */
    private fun <T> onceSetUp(content: Flow<Shown<T>>): Flow<Shown<T>> =
        settings.flow(OPENED).flatMapLatest { if (it) content else flowOf(Shown.SetUp) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    // Prayer

    private fun time(): (Instant) -> String =
        TimeFormat(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context))::time

    val prayer: Flow<Shown<PrayerView>> = onceSetUp(
        combine(places.place.filterNotNull(), turn) { place, _ -> Shown.Of(PrayerView.of(Instant.now(), place, ZoneId.systemDefault(), time())) },
    )

    val tracker: Flow<Shown<TrackerView>> = onceSetUp(person.flatMapLatest { shown ->
        if (shown == null) flowOf(Shown.Choose)
        else combine(log.history(shown.person), places.place.filterNotNull(), turn) { history, place, _ ->
            Shown.Of(TrackerView.of(Instant.now(), place, ZoneId.systemDefault(), shown.person, history, time()))
        }
    })

    /** Ticks a prayer, or takes the tick back, for the person the widget showed. Refused when somebody else uses the app by now. */
    suspend fun tick(person: String, kind: PrayerKind, day: LocalDate): Boolean = this.person.first()?.person == person && log.toggle(person, kind, day)

    // Qur'an

    val quran: Flow<Shown<QuranView>> = onceSetUp(person.flatMapLatest { shown ->
        val now = playback?.now ?: flowOf(QuranPlayback.Now())
        if (shown == null) now.map { if (it.status == QuranPlayback.Status.Idle) Shown.Choose else Shown.Of(QuranView.of(it, null)) }
        else combine(now, readingText(shown.person)) { playing, text -> Shown.Of(QuranView.of(playing, text)) }
    })

    private fun readingText(person: String): Flow<ReadingText?> {
        val numbers = listOf(Settings.flowingSurah, Settings.flowingAyah) + MushafKind.entries.map { Settings.mushafPage(it.key) }
        // Its button goes on with the recitation, so that is the place it shows, once there is one.
        val key = combine(settings.flow(Settings.lastReader.of(person)), combine(numbers.map { settings.flow(it.of(person)) }) { it.joinToString() }, settings.flow(Settings.listenPlace.of(person))) { reader, at, heard ->
            if (heard.isNotEmpty()) "listening, $heard" else if (reader.isEmpty()) null else "$reader, $at"
        }
        return key.distinctUntilChanged().flatMapLatest { place ->
            flow {
                if (place == null) return@flow emit(null)
                val kept = keep(READING.of(person), ReadingText.serializer())
                if (kept?.key == place) return@flow emit(kept)
                // Only after somebody read on, and then the app has the text in memory.
                val now = reading.listening(person) ?: return@flow emit(null)
                emit(ReadingText(place, now.title, now.detail).also { keep(READING.of(person), ReadingText.serializer(), it) })
            }.catch { Log.w(TAG, "The reading place could not be read", it); emit(null) }
        }
    }

    /**
     * Plays from where reading stopped, pauses or goes on. Returns when it is heard or has failed, but in time for the
     * broadcast it runs in, which keeps the app awake until the player's own service does.
     */
    suspend fun play() {
        val playback = playback ?: return
        withContext(Dispatchers.Main) {
            if (playback.now.value.status != QuranPlayback.Status.Idle) playback.toggle()
            else person.first()?.let { playback.listenFromPlace(it.person) }
        }
        withTimeoutOrNull(PLAY_WAIT) { playback.now.first { it.status != QuranPlayback.Status.Loading } }
    }

    // Learning

    val learning: Flow<Shown<LearningView>> = onceSetUp(combine(person, turn) { shown, _ -> shown }.flatMapLatest { shown ->
        if (shown == null) return@flatMapLatest flowOf(Shown.Of(LearningView.nobody))
        combine(told(shown), settings.flow(Settings.qaidaPage.of(shown.person))) { told, page -> Shown.Of(LearningView.of(shown.places, told, page)) }
    })

    /** What the practice features say. What they said last comes first, so that a widget never waits for them. */
    private fun told(shown: WidgetPerson): Flow<Map<Stage, LearningTile>> {
        val tiles = ListSerializer(LearningTile.serializer())
        val kept = keep(LEARNING.of(shown.person), tiles).orEmpty().associateBy { it.stage }
        val features = overviews.filter { it.stage in shown.places }
        if (!shown.isLive || features.isEmpty()) return flowOf(kept)
        return combine(features.map { one ->
            one.card().map<_, LearningTile?> { LearningTile.of(it) }.onStart { emit(kept[one.stage]) }
                .catch { Log.w(TAG, "No overview of ${one.stage}", it); emit(kept[one.stage]) }
        }) { all -> all.filterNotNull().associateBy { it.stage } }.distinctUntilChanged().onEach { new ->
            if (new != kept) keep(LEARNING.of(shown.person), tiles, new.values.toList())
        }
    }

    // The verse and the Qibla are nobody's own.

    val verse: Flow<Shown<VerseView>> = combine(turn, settings.flow(Settings.arabicFont), support.language) { _, font, language ->
        Shown.Of(VerseView(DailyVerse.on(LocalDate.now()), font, language))
    }.distinctUntilChanged()

    val qibla: Flow<Shown<QiblaView>> = onceSetUp(places.place.filterNotNull().map { if (it.isEstimate) Shown.NoLocation else Shown.Of(QiblaView.of(it)) })

    private fun <T> keep(setting: Setting<String>, serializer: KSerializer<T>): T? =
        settings[setting].takeIf { it.isNotEmpty() }?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private fun <T> keep(setting: Setting<String>, serializer: KSerializer<T>, value: T) {
        val text = json.encodeToString(serializer, value)
        if (settings[setting] != text) settings[setting] = text
    }

    private companion object {
        const val TAG = "Daura"
        const val PLAY_WAIT = 8_000L
        val OPENED = setting("widget.opened", false)
        val LAST_CHILD = setting("widget.lastChild", "")
        val READING = setting("widget.reading", "")
        val LEARNING = setting("widget.learning", "")
    }
}
