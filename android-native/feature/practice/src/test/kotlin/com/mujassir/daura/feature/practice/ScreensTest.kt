package com.mujassir.daura.feature.practice

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.RecitationSource
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.WordAudio
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.ReciteSession
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.family.FamilyAddress
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.family.KeyVault
import com.mujassir.daura.core.data.lessons.LessonRows
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.noon
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.FamilyParts
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.LessonScreens
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.ParentSettingContent
import com.mujassir.daura.core.design.Slots
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.internal.GeneratedComponent
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Stands for the parts of other features. */
class SlotsApplication : Application(), GeneratedComponent, Slots {
    override fun parentSettings() = emptySet<ParentSettingContent>()
    override fun places() = emptySet<LearningPlace>()
    override fun lessons() = emptySet<LessonScreens>()
    override fun family() = object : FamilyParts {
        @Composable override fun SwitchProfileButton() {}
        @Composable override fun ProfileSection(modifier: Modifier) {}
        @Composable override fun accountSubtitle() = ""
        @Composable override fun Comments(attempt: UUID, child: UUID?, modifier: Modifier) { androidx.compose.material3.Text("Comments here") }
    }
}

/** The screens with real stores, no internet and no speech model. With DAURA_PAGES set, they are saved there to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = SlotsApplication::class, qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val quran = QuranContent(ContentFiles(context), scope)
    private val http = OkHttpClient.Builder().addInterceptor { throw IOException("No internet") }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val writer = DocWriter(db.docs(), scope)
    private val people = People(db.docs(), writer, settings, db.prayers(), scope)
    private val downloader = Downloader(http)
    private val places = ReadingPlaces(settings, people, quran)
    private val offline = OfflineRecitations(context, http, downloader, quran, TranslationTexts(context, http, quran), settings, AppMessages(), scope)
    private val photos = ReciterPhotos(context, downloader)
    private val player = RecitationPlayer(context, http, RecitationSource(context, http, quran, offline), offline, quran, places, settings, AppMessages(), photos)
    private val speech = ReciteModel(context, downloader, scope)
    private val checker = RecitationChecker(context, speech, scope)
    private val store = QuranLessonStore(LessonRows(db.docs(), scope), writer, people, Recordings(context), scope)
    private val lessons = PracticeLessons(store, people, LineBook(quran), quran, settings)
    private val session = FamilySession(object : KeyVault {
        override fun read(): String? = null
        override fun write(key: String) {}
        override fun delete() {}
    }, settings, people, db.sync(), FamilyAddress(""))
    private fun tools() = PracticeTools(context, checker, ReciteSession(Microphone(context)), speech, player, WordAudio(context, downloader), settings, quran, store, people, Drafts(context, store, scope), scope)

    private val child = Child(name = "Maryam", stages = listOf(Stage.Hifz))
    private val attempt = QuranAttempt(seconds = 65.0, tajweed = false, ayat = (1..3).map { ayah ->
        val count = runBlocking { checker.surah(112) }.ayat[ayah - 1].size
        QuranAyahOutcome(ayah, List(count) { if (ayah == 2 && it == 0) WordLevel.Likely else WordLevel.Ok }, tries = 1, recording = Recordings.wave(ayah))
    })
    private val done = QuranLessonPlan(practice = QuranPractice.Hifz, child = child.name, childID = child.id, surah = 112, surahName = "Al-Ikhlas", from = 1, to = 3, due = LocalDate.now().noon(), attempts = listOf(attempt))
    private val open = QuranLessonPlan(practice = QuranPractice.Hifz, child = child.name, childID = child.id, surah = 113, surahName = "Al-Falaq", from = 1, to = 5, due = LocalDate.now().minusDays(1).noon())
    private val quiz = QuranQuiz(practice = QuranPractice.Hifz, child = child.name, childID = child.id, from = 6221, to = 6235, name = "Al-Ikhlas – An-Nas")

    @Before fun fill() = runBlocking {
        session.start()
        store.awaitLoaded()
        people.awaitLoaded(); people.save(child)
        store.save(listOf(done.copy(attempts = emptyList()), open))
        store.add(attempt, done.id)
        store.save(quiz)
        for (ayah in 1..3) store.recordings.keep(attempt.id, Recordings.wave(ayah), Wave.bytes(FloatArray(Wave.RATE) { sin(it * 0.1f) * 0.4f })!!)
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent { DauraTheme(false) { CompositionLocalProvider(LocalArabicFont provides ArabicFont.IndoPak) { Surface { content() } } } }
    private fun wait(text: String) = compose.waitUntil("“$text” on the screen", 20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun none(text: String) = assertEquals(text, 0, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size)
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        compose.waitForIdle()
        File(folder, "screen-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    private fun saved(vararg values: Pair<String, Any?>) = SavedStateHandle(mapOf(*values))
    private fun form() = FormModel(lessons, photos, saved("practice" to "hifz", "child" to child.id.key, "lesson" to null))

    @Test fun `the lessons of a child`() {
        val model = HifzViewModel(tools(), photos, saved("surah" to 0, "ayah" to 0, "lessons" to true))
        show { HifzScreen(rememberNavController(), model, LessonsViewModel(lessons)) }
        wait("Al-Falaq")
        save("lessons")
    }

    @Test fun `free practice offers the speech model`() {
        people.select(null)
        val model = NazraViewModel(tools(), tools(), photos, saved("surah" to 112, "ayah" to 0, "lessons" to false))
        show { NazraScreen(rememberNavController(), model, LessonsViewModel(lessons)) }
        wait("Ayah by Ayah")
        wait("Download")
        save("nazra")
    }

    @Test fun `a lesson shows its only attempt, and a parent may delete it`() {
        val model = LessonModel(tools(), photos, session, saved("id" to done.id.key))
        show { LessonScreen(null, rememberNavController(), model) }
        wait("words correct")
        wait("Comments here")
        save("lesson")
        compose.onNodeWithText("Practise the Missed Ayah (2)").assertExists()
        compose.onNodeWithText("Share Video").assertExists()
        compose.onNodeWithText("Delete Attempt").performScrollTo().performClick()
        wait("Delete this attempt?")
        compose.onAllNodesWithText("Delete Attempt")[1].performClick()
        compose.waitUntil(5_000) { store.now.lesson(done.id)!!.attempts.isEmpty() }
    }

    @Test fun `a tapped result opens`() {
        show { LessonScreen(attempt.id.key, rememberNavController(), LessonModel(tools(), photos, session, saved("id" to done.id.key))) }
        wait("words correct")
        none("Practise Again")
        save("attempt")
    }

    @Test fun `a child cannot delete, and sees no other lessons`() {
        people.share()
        people.open(child)
        show { LessonScreen(null, rememberNavController(), LessonModel(tools(), photos, session, saved("id" to done.id.key))) }
        wait("words correct")
        none("Delete Attempt")
    }

    @Test fun `a lesson opens to be done`() {
        show { RunScreen(rememberNavController(), RunModel(tools(), photos, saved("lesson" to open.id.key, "missed" to false))) }
        wait("Maryam")
        wait("Al-Falaq")
        save("run")
    }

    @Test fun `the forms of a parent`() {
        show { PlanScreen(rememberNavController(), form()) }
        wait("Lesson setup")
        save("plan")
    }

    @Test fun `one lesson is made`() {
        show { EditScreen(rememberNavController(), form()) }
        wait("New Lesson")
        wait("Surah")
        save("edit")
    }

    @Test fun `a child's place`() {
        show { PlaceScreen(rememberNavController(), form()) }
        wait("Where Is Maryam?")
        wait("Surah")
        save("place")
    }

    @Test fun `a quiz is made`() {
        show { NewQuizScreen(rememberNavController(), form()) }
        wait("to pick from.")
        save("quiz-new")
        compose.onNodeWithText("Make").performClick()
        compose.waitUntil(5_000) { store.now.quizzes.size == 2 }
        assertEquals(child.id, store.now.quizzes.first { it.id != quiz.id }.childID)
    }

    @Test fun `a quiz before it is taken`() {
        show { QuizScreen(rememberNavController(), QuizModel(lessons, saved("id" to quiz.id.key))) }
        wait("Start Quiz")
        wait("It can be taken 3 times in all.")
        wait("This quiz stays on this phone.")
        save("quiz")
    }

    @Test fun `a quiz that cannot start uses no turn`() {
        val model = QuizRunModel(tools(), photos, lessons, LessonCamera(context), saved("id" to quiz.id.key))
        show { QuizRunScreen(rememberNavController(), model) }
        wait("Download")
        model.begin()
        wait("This quiz has to be filmed")
        save("quiz-blocked")
        assertEquals(0, store.now.quiz(quiz.id)!!.turns)
        assertTrue(store.now.lessons.none { it.quiz == quiz.id })
    }

    @Test fun `an attempt is played back`() {
        val model = ReviewModel(context, saved("lesson" to done.id.key, "attempt" to attempt.id.key), lessons, checker, settings)
        show { ReviewScreen(rememberNavController(), model) }
        wait("Ayah 1")
        assertEquals(3, model.loaded.value!!.parts.size)
        save("review")
    }
}
