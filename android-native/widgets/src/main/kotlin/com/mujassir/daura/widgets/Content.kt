package com.mujassir.daura.widgets

import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.place.Place
import com.mujassir.daura.core.data.prayer.PrayerDay
import com.mujassir.daura.core.data.prayer.PrayerHistory
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerTimes
import com.mujassir.daura.core.data.prayer.Qibla
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.SupportLanguage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

// What each widget says, worked out without Android. Two equal ones look the same, so nothing is drawn again.

/** A widget's content, or why there is none. */
sealed interface Shown<out T> {
    data class Of<T>(val content: T) : Shown<T>
    /** The app was never opened. */
    data object SetUp : Shown<Nothing>
    /** The profile screen is waiting: nothing of anybody shows. */
    data object Choose : Shown<Nothing>
    /** The Qibla needs a real place, not the time zone's city. */
    data object NoLocation : Shown<Nothing>
}

data class PrayerView(
    val place: String, val kind: PrayerKind, val time: String,
    /** When it comes in, for the countdown; null in a preview, which stands still. */
    val at: Instant?,
    /** The five times of the day [kind] belongs to: after Isha they are tomorrow's. */
    val list: List<Line>, val isTomorrow: Boolean,
) {
    enum class When { Past, Next, Later }
    data class Line(val kind: PrayerKind, val time: String, val on: When)

    val spoken get() = "Next prayer: ${kind.title} at $time, $place. ${if (isTomorrow) "Tomorrow" else "Today"}: " + list.joinToString { "${it.kind.title} ${it.time}" }

    companion object {
        fun of(now: Instant, place: Place, zone: ZoneId, time: (Instant) -> String): PrayerView {
            val today = now.atZone(zone).toLocalDate()
            val next = PrayerTimes.next(now, place, zone)
            // Isha can fall after midnight and still belongs to the day before.
            val (day, times) = (-1L..1L).map { today.plusDays(it) }.map { it to PrayerTimes.on(it, place, zone) }.first { next in it.second }
            return PrayerView(
                place.title, next.kind, time(next.at), next.at,
                times.filter { it.kind.isPrayer }.map { Line(it.kind, time(it.at), if (it == next) When.Next else if (it.at <= now) When.Past else When.Later) },
                isTomorrow = day > today,
            )
        }
    }
}

data class TrackerView(
    /** Whose ticks these are; a tap changes theirs and nobody else's. */
    val person: String, val day: LocalDate, val isLastNight: Boolean, val ticks: List<Tick>, val streak: Int, val isExcused: Boolean,
) {
    data class Tick(val kind: PrayerKind, val time: String, val isPrayed: Boolean, val isOpen: Boolean) {
        val state get() = if (isPrayed) "Prayed" else if (isOpen) "Not ticked" else "Not time yet"
    }

    val count = ticks.count { it.isPrayed }
    val status get() = if (isExcused) "Excused today" else if (count == ticks.size) "All five prayed" else "$count of 5 prayed"
    val streakText get() = "$streak ${if (streak == 1) "day" else "days"} streak"
    /** An excused day keeps its ticks, but there is nothing to do. */
    fun canTap(tick: Tick) = !isExcused && (tick.isPrayed || tick.isOpen)

    companion object {
        fun of(now: Instant, place: Place, zone: ZoneId, person: String, history: PrayerHistory, time: (Instant) -> String): TrackerView {
            val today = PrayerDay.at(now, place, zone)
            val times = PrayerTimes.on(today.day, place, zone).filter { it.kind.isPrayer }
            return TrackerView(
                person, today.day, today.isLastNight,
                times.map { Tick(it.kind, time(it.at), history.isPrayed(it.kind, today.day), today.isOpen(it.kind, now)) },
                history.streak(today.day), history.isExcused(today.day),
            )
        }
    }
}

/** Where somebody stopped reading, in words, kept so that a widget never has to load the Qur'an's text. */
@Serializable
data class ReadingText(/** What it was made from. */ val key: String, val title: String, val detail: String)

data class QuranView(val label: String, val title: String, val reciter: String, /** Something is playing or paused. */ val isOn: Boolean, val canPause: Boolean) {
    companion object {
        /** [reading]: null for somebody who has not read yet. */
        fun of(now: QuranPlayback.Now, reading: ReadingText?): QuranView = when (now.status) {
            QuranPlayback.Status.Idle ->
                if (reading == null) QuranView("Read the Qur'an", "By surah, or page by page in a mushaf", now.reciter, isOn = false, canPause = false)
                else QuranView(reading.title, reading.detail, now.reciter, isOn = false, canPause = false)
            QuranPlayback.Status.Paused -> QuranView("Paused", now.place ?: "Starting…", now.reciter, isOn = true, canPause = false)
            QuranPlayback.Status.Loading, QuranPlayback.Status.Playing -> QuranView("Now Playing", now.place ?: "Starting…", now.reciter, isOn = true, canPause = true)
        }
    }
}

/** One place of learning, as its own feature last told it. */
@Serializable
data class LearningTile(val stage: Stage, val title: String, val detail: String = "", val progress: Float? = null, val used: Boolean = true, val isLate: Boolean = false) {
    companion object {
        fun of(card: LearningCard) = LearningTile(card.stage, card.title, card.detail, card.progress, card.used, card.state == LearningCard.State.Late)

        /** Until the feature has said something, and while nobody is chosen: the Qaida's page is 0 then. */
        fun plain(stage: Stage, qaidaPage: Int = 0) = when (stage) {
            Stage.Qaida -> if (qaidaPage > 0) LearningTile(stage, "Page $qaidaPage of $QAIDA_PAGES", progress = qaidaPage.toFloat() / QAIDA_PAGES)
                else LearningTile(stage, "Start with the letters", progress = 0f, used = false)
            Stage.Nazra -> LearningTile(stage, "Recite with a reciter", used = false)
            Stage.Hifz -> LearningTile(stage, "Recite from memory", used = false)
        }

        private const val QAIDA_PAGES = 39
    }
}

data class LearningView(val tiles: List<LearningTile>) {
    /** For the small widget: what is late, otherwise the first place that is used. */
    val lead get() = tiles.firstOrNull { it.isLate } ?: tiles.firstOrNull { it.used } ?: tiles.first()

    companion object {
        /** [places]: the ones this person learns in. No other shows, also not one that was told before. */
        fun of(places: List<Stage>, told: Map<Stage, LearningTile>, qaidaPage: Int) = LearningView(places.map { stage ->
            told[stage]?.takeIf { it.title.isNotEmpty() || it.detail.isNotEmpty() } ?: LearningTile.plain(stage, qaidaPage)
        })
        val nobody = of(Stage.entries, emptyMap(), 0)
    }
}

/** [font]: the key of the Arabic font chosen in the app. [language]: of the translation and the reference. */
data class VerseView(val verse: DailyVerse, val font: String, val language: SupportLanguage = SupportLanguage.English)

data class QiblaView(val degrees: Int, val point: String) {
    val text get() = "$degrees° $point"
    val spoken get() = "Qibla: $degrees degrees clockwise from true north"

    companion object {
        fun of(place: Place): QiblaView {
            val bearing = Qibla.bearing(place.latitude, place.longitude)
            return QiblaView(bearing.roundToInt() % 360, Qibla.compassPoint(bearing))
        }
    }
}

/** When a widget changes by itself. */
enum class Turns {
    /** At each prayer, which includes the tracker's new day at Fajr, and at midnight. */
    Prayers,
    /** At midnight. */
    Days,
    /** Only when something in the app does. */
    Never;

    companion object {
        /** The next moment that any of these change; null when none will. */
        fun next(turns: Collection<Turns>, now: Instant, place: Place, zone: ZoneId): Instant? {
            val midnight = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
            return when {
                Prayers in turns -> minOf(midnight, PrayerTimes.next(now, place, zone).at)
                Days in turns -> midnight
                else -> null
            }
        }
    }
}

/** For the widget picker: an afternoon in Lahore, and nobody's own data. */
object Samples {
    private val times = listOf("5:32 AM", "12:01 PM", "3:20 PM", "5:05 PM", "6:35 PM")
    val prayer = PrayerView("Lahore", PrayerKind.Asr, "3:20 PM", null, PrayerKind.daily.mapIndexed { i, kind ->
        PrayerView.Line(kind, times[i], if (i < 2) PrayerView.When.Past else if (i == 2) PrayerView.When.Next else PrayerView.When.Later)
    }, isTomorrow = false)
    val tracker = TrackerView("", LocalDate.ofEpochDay(0), false, PrayerKind.daily.mapIndexed { i, kind -> TrackerView.Tick(kind, times[i], i < 2, i < 2) }, 6, false)
    val quran = QuranView("15-Line Mushaf", "Page 293 · Al-Kahf 18:10", "Mishary Rashid Alafasy", isOn = false, canPause = false)
    val learning = LearningView(listOf(
        LearningTile(Stage.Qaida, "Joined letters", "Page 12 · 10 words", 12 / 39f), LearningTile(Stage.Nazra, "Al-Mulk", "Ayat 1–5"),
        LearningTile(Stage.Hifz, "An-Naba", "86 ayat memorised"),
    ))
    val verse = VerseView(DailyVerse.all[1], "indopak")
    val qibla = QiblaView(260, "W")
}
