package com.mujassir.daura.widgets

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.prayer.PrayerDay
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.data.prayer.PrayerLog
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.data.settings.SupportLanguages
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Optional
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** The widgets on the app's real stores, with the app open and in a process that was started only for a widget. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WidgetDataTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val all = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = File.createTempFile("settings", ".preferences_pb").also { it.delete() }
    private val store = PreferenceDataStoreFactory.create(scope = all) { file }
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()

    private class Player : QuranPlayback {
        override val now = MutableStateFlow(QuranPlayback.Now(reciter = "A reciter"))
        var heard: String? = null
        override fun toggle() { now.value = now.value.copy(status = QuranPlayback.Status.Paused) }
        override suspend fun listenFromPlace() = listenFromPlace("whoever")
        override suspend fun listenFromPlace(person: String) { heard = person; now.value = now.value.copy(status = QuranPlayback.Status.Playing, place = "Al-Kahf · Ayah 10") }
    }

    /** One run of the app. */
    private inner class Process {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = AppSettings(store, scope)
        val people = People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope)
        val places = PlaceStore(context, settings, scope)
        val log = PrayerLog(db.prayers(), places)
        val quran = QuranContent(ContentFiles(context), scope)
        val reading = ReadingPlaces(settings, people, quran)
        val player = Player()
        val nazra = object : LearningOverview {
            override val stage = Stage.Nazra
            override fun card(): Flow<LearningCard> = people.who.map { LearningCard(stage, "Lesson of ${it.child?.name ?: "Myself"}", "Today", LearningCard.State.Lesson) }
        }
        val support = SupportLanguages(settings)
        val data = WidgetData(context, settings, people, places, log, reading, setOf(nazra), Optional.of(player), support)
        val sync = WidgetSync(context, data, settings, places, scope)

        fun start() = apply { people.start(FamilyRole.None, emptySet(), null); runBlocking { people.awaitLoaded() }; scope.launch { data.rememberPerson() } }
        fun end() { Thread.sleep(300); scope.cancel() }
    }

    /** Away from the main thread, which the player needs, and never for long. */
    private fun run(test: suspend () -> Unit) {
        val running = all.async { test() }
        val end = System.nanoTime() + 60_000_000_000
        while (!running.isCompleted && System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertTrue("The test did not end", running.isCompleted)
        runBlocking { running.await() }
    }

    @After fun close() { all.cancel(); db.close() }

    private suspend fun <T> Flow<Shown<T>>.has(what: (T) -> Boolean): T = withTimeout(20_000) { first { it is Shown.Of && what(it.content) } as Shown.Of }.content

    @Test fun `until the app was opened they ask for that, except the verse`() = run {
        val app = Process().start()
        assertEquals(Shown.SetUp, app.data.prayer.first())
        assertEquals(Shown.SetUp, app.data.tracker.first())
        assertEquals(Shown.SetUp, app.data.quran.first())
        assertTrue(app.data.verse.first() is Shown.Of)
        app.data.opened()
        // Without a location the times are the time zone's, and the Qibla says why there is none.
        app.data.prayer.has { it.list.size == 5 }
        assertEquals(Shown.NoLocation, app.data.qibla.first { it != Shown.SetUp })
        app.places.save(31.55, 74.34, "Lahore")
        app.data.prayer.has { it.place == "Lahore" }
        app.data.qibla.has { it.point == "W" }
        app.end()
    }

    @Test fun `a tick is the person's own, and refused once somebody else is there`() = run {
        val app = Process().start().apply { data.opened() }
        // Whatever the time is now, an earlier day's Fajr is open.
        val day = PrayerDay.at(Instant.now(), app.places.current()).day.minusDays(1)
        val ali = Child(name = "Ali").also(app.people::save)
        assertTrue(app.data.tick("myself", PrayerKind.Fajr, day))
        app.people.share()
        app.people.open(ali)
        assertFalse(app.data.tick("myself", PrayerKind.Dhuhr, day))
        assertTrue(app.data.tick(ali.id.key, PrayerKind.Dhuhr, day))
        app.people.choose()
        assertFalse(app.data.tick(ali.id.key, PrayerKind.Asr, day))
        assertEquals(Shown.Choose, withTimeout(20_000) { app.data.tracker.first { it == Shown.Choose } })
        assertTrue(app.log.history("myself").first().isPrayed(PrayerKind.Fajr, day))
        assertEquals(1, app.log.history(ali.id.key).first().count(day))
        app.end()
    }

    @Test fun `a new process goes on for the child, from what was kept`() = run {
        val first = Process().start().apply { data.opened() }
        val ali = Child(name = "Ali", stages = listOf(Stage.Nazra)).also(first.people::save)
        first.people.share()
        first.people.open(ali)
        first.reading.savePage(MushafKind.Fifteen, 293, "18:10")
        first.data.learning.has { it.tiles.map { tile -> tile.title } == listOf("Lesson of Ali") }
        val place = first.data.quran.has { it.label == "15-Line Mushaf" }
        assertTrue(place.title, place.title.startsWith("Page 293 · Al-Kahf"))
        first.end()

        val second = Process().start()
        assertEquals("myself", second.people.now.person)
        assertEquals(ali.id.key, second.data.tracker.has { true }.person)
        assertEquals(listOf("Lesson of Ali"), second.data.learning.has { true }.tiles.map { it.title })
        assertEquals(place, second.data.quran.has { true })
        assertNull("The Qur'an's text was read for a widget", second.quran.textNow)
        second.data.play()
        assertEquals(ali.id.key, second.player.heard)
        // The app itself opens in Myself, and so do the widgets then.
        second.data.opened()
        second.data.tracker.has { it.person == "myself" }
        second.end()
    }

    @Test fun `the widget shows where its button goes on listening`() = run {
        val app = Process().start().apply { data.opened() }
        app.reading.savePage(MushafKind.Fifteen, 293, "18:10")
        app.data.quran.has { it.title.startsWith("Page 293") }
        app.reading.saveListening("2:255")
        assertEquals("Al-Baqarah", app.data.quran.has { "255" in it.title }.label)
        app.end()
    }

    @Test fun `play starts, and the next tap pauses`() = run {
        val app = Process().start().apply { data.opened() }
        app.data.play()
        assertTrue(app.data.quran.has { it.isOn }.canPause)
        app.data.play()
        assertEquals("Paused", app.data.quran.has { !it.canPause }.label)
        app.end()
    }

    @Test fun `the verse follows the supporting language, and is drawn again for it`() = run {
        val app = Process().start()
        val english = app.data.verse.has { it.language == SupportLanguage.English }
        app.support.choose(SupportLanguage.Urdu)
        val urdu = app.data.verse.has { it.language == SupportLanguage.Urdu }
        assertEquals(english.verse, urdu.verse)
        // What tells the widget that it has to be drawn again.
        assertFalse(Shown.Of(english).toString() == Shown.Of(urdu).toString())
        app.support.choose(SupportLanguage.English)
        assertEquals(english, app.data.verse.has { it.language == SupportLanguage.English })
        app.end()
    }

    // The alarm

    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private fun put(kind: WidgetKind, id: Int) = shadowOf(AppWidgetManager.getInstance(context))
        .addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(context, kind.receiver.java) })

    private fun turned(app: Process): List<ShadowAlarmManager.ScheduledAlarm> { run { app.sync.turn(again = false) }; return alarms.scheduledAlarms }

    @Test fun `one alarm, for the next prayer, and no exact one without the right`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        put(WidgetKind.Prayer, 1)
        val app = Process().start().apply { data.opened() }
        val alarm = turned(app).single()
        val place = runBlocking { app.places.current() }
        val expected = Turns.next(listOf(Turns.Prayers), Instant.now(), place, ZoneId.systemDefault())!!
        assertEquals(expected.toEpochMilli(), alarm.triggerAtMs)
        assertEquals(AlarmManager.RTC, alarm.type)
        // Planned again, it takes the place of the first.
        assertEquals(1, turned(app).size)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertEquals(listOf(expected.toEpochMilli()), turned(app).map { it.triggerAtMs }.distinct())
        assertEquals(2, alarms.scheduledAlarms.size)
        app.end()
    }

    @Test fun `the verse waits for midnight, and the player for nothing`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        put(WidgetKind.Quran, 1)
        val app = Process().start().apply { data.opened() }
        assertTrue(turned(app).isEmpty())
        put(WidgetKind.Verse, 2)
        assertEquals(LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), turned(app).single().triggerAtMs)
        app.end()
    }
}
