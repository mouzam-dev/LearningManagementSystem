package com.mujassir.daura.feature.qaida

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.WordAudio
import com.mujassir.daura.core.audio.mic.Microphone
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.family.FamilyAddress
import com.mujassir.daura.core.data.family.FamilySession
import com.mujassir.daura.core.data.family.KeyVault
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.*
import com.mujassir.daura.core.media.LessonCamera
import com.mujassir.daura.core.media.Reports
import com.mujassir.daura.core.media.VideoMaker
import com.mujassir.daura.recitemodel.RecitationChecker
import com.mujassir.daura.recitemodel.ReciteModel
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Stands in for Hilt's application: gives what screens take from the entry points. */
class TestApp : Application(), GeneratedComponentManager<Any> {
    internal lateinit var parts: Parts
    override fun generatedComponent(): Any = parts

    internal class Parts(private val content: QaidaContent) : GeneratedComponent, QaidaPictures, Slots {
        override fun content() = content
        override fun parentSettings() = emptySet<ParentSettingContent>()
        override fun places() = emptySet<LearningPlace>()
        override fun lessons() = emptySet<LessonScreens>()
        override fun family() = object : FamilyParts {
            @Composable override fun SwitchProfileButton() {}
            @Composable override fun ProfileSection(modifier: Modifier) {}
            @Composable override fun accountSubtitle() = ""
            @Composable override fun Comments(attempt: UUID, child: UUID?, modifier: Modifier) = Text("Comments on ${attempt.key}")
        }
    }
}

/** The screens on the app's real stores and book. Nothing is downloaded: every request fails. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = "w411dp-h914dp-420dpi")
class ScreensTest {
    @get:Rule val screen = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(app, DauraDatabase::class.java).build()
    private val writer = DocWriter(db.docs(), scope)
    private val settings = AppSettings(PreferenceDataStoreFactory.create(scope = scope) { File.createTempFile("settings", ".preferences_pb").also { it.delete() } }, scope)
    private val people = People(db.docs(), writer, settings, db.prayers(), scope)
    private val store = QaidaLessonStore(LessonRows(db.docs(), scope), writer, people, Recordings(app), scope)
    private val content = QaidaContent(ContentFiles(app), scope)
    private val desk = QaidaDesk(content, store, people, settings)
    private val downloader = Downloader(OkHttpClient.Builder().addInterceptor { throw IOException("no internet") }.build())
    private val sounds = QaidaSounds(app, downloader, scope)
    private val exporter = QaidaExporter(app, content, sounds, store)
    private val vault = object : KeyVault { override fun read(): String? = null; override fun write(key: String) {}; override fun delete() {} }
    private val session = FamilySession(vault, settings, people, db.sync(), FamilyAddress("http://127.0.0.1:1/"))
    private val models = ViewModelStore()
    private val owner = object : ViewModelStoreOwner { override val viewModelStore = models }
    private val ali = Child(name = "Ali Khan", age = 7)
    private val today = LocalDate.now()

    @Before fun start() = runBlocking {
        app.parts = TestApp.Parts(content)
        session.start(); people.awaitLoaded(); store.awaitLoaded(); content.book()
        people.save(ali)
        people.select(ali.id)
    }

    private fun lesson(from: Int, to: Int, due: LocalDate? = null, quiz: QaidaQuiz? = null) =
        QaidaLessonPlan(child = ali.name, childID = ali.id, from = book.all[from].id, to = book.all[to].id, due = due?.noon(), quiz = quiz, tries = if (quiz == null) 2 else 1).also(store::save)

    /** 6 right, 2 close, 2 missed: 70%. With a second of sound for each. */
    private fun practise(lesson: QaidaLessonPlan, right: Int = 6, day: LocalDate = today, sound: Boolean = true): QaidaAttempt {
        val id = UUID.randomUUID()
        val items = book.items(lesson).mapIndexed { index, mark ->
            val wave = if (sound) store.recordings.keep(id, Recordings.wave(index), Wave.bytes(FloatArray(Wave.RATE) { 0.3f * sin(it * 0.1f) })!!) else null
            QaidaItemOutcome(mark.id, if (index < right) QaidaItemResult.Right else if (index < right + 2) QaidaItemResult.Close else QaidaItemResult.Missed, 1, wave)
        }
        return QaidaAttempt(id = id, date = day.noon(), seconds = 200.0, items = items).also { store.add(it, lesson.id) }
    }

    private fun show(content: @Composable () -> Unit) = screen.setContent { DauraTheme { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { Surface { content() } } } }

    /** What a view model goes on with waits in the main looper, which only moves when told. */
    private fun until(condition: () -> Boolean) = screen.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); condition() }
    private fun sees(text: String) = screen.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()

    /** Kept with the test results, to look at. */
    private fun picture(name: String) {
        screen.waitForIdle()
        Thread.sleep(400) // the pictures of the book are read beside
        shadowOf(Looper.getMainLooper()).idle()
        screen.waitForIdle()
        val view = (screen.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().root as ViewRootForTest).view
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        screen.runOnUiThread { view.draw(Canvas(bitmap)) }
        save(bitmap, name)
    }
    private fun save(bitmap: Bitmap, name: String) = File(File("build/reports/screens").apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }

    private fun lessonModel(lesson: QaidaLessonPlan) = LessonModel(app, SavedStateHandle(mapOf("id" to lesson.id.key)), desk, session)
    private fun practice(lesson: QaidaLessonPlan) = PracticeModel(SavedStateHandle(mapOf("lesson" to lesson.id.key, "missed" to false, "fresh" to false)), desk, stage(), sounds, ReciteModel(app, downloader, scope))
    private fun checker() = RecitationChecker(app, ReciteModel(app, downloader, scope), scope)
    private fun stage() = PhoneStage(app, QaidaPlayer(app, sounds), QaidaEar(Microphone(app)), QaidaCheck(sounds, checker(), content), { LessonCamera(app) }, desk)
    private fun haveChecker() = File(app.noBackupFilesDir, "recite-model/android-v1.onnx").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1)) }

    @Test fun home() {
        practise(lesson(0, 9, today.minusDays(1)), right = 9, day = today.minusDays(1))
        lesson(10, 19, today); lesson(20, 29, today.plusDays(1)); lesson(30, 39, today.plusDays(3))
        val model = HomeModel(desk, SavedStateHandle())
        var opened: Any? = null
        show { HomeScreen(false, {}, model) { opened = it } }
        until { sees("Coming up") }
        picture("home")
        screen.onNodeWithText("Start", substring = true).performClick()
        assertTrue("$opened", opened is Practice)
    }

    @Test fun homeForSomebodyNew() {
        val model = HomeModel(desk, SavedStateHandle())
        show { HomeScreen(false, {}, model) {} }
        until { sees("Ali") }
        picture("home-new")
    }

    @Test fun aChildCannotPlan() {
        lesson(0, 9, today)
        people.share(); people.open(ali)
        val model = HomeModel(desk, SavedStateHandle())
        show { HomeScreen(false, {}, model) {} }
        until { sees("Start") }
        picture("home-child")
        assertTrue(!sees("Plan More") && !sees("New"))
    }

    @Test fun track() {
        store.mark(1, true, ali.id)
        val model = HomeModel(desk, SavedStateHandle())
        show { TrackScreen({}, model) {} }
        until { sees("Joined letters") }
        picture("track")
    }

    @Test fun planning() {
        val model = PlanModel(SavedStateHandle(), desk)
        show { PlanScreen({}, model) }
        until { sees("Plan") }
        picture("plan")
    }

    @Test fun editing() {
        show { LessonEditorScreen({}, {}, EditorModel(SavedStateHandle(mapOf("id" to null, "quiz" to false)), desk)) {} }
        until { sees("Ali") }
        picture("editor")
    }

    @Test fun setup() {
        show { LessonSetupScreen({}, SetupModel(desk)) }
        until { sees("Pass") }
        picture("setup")
    }

    @Test fun startPlace() {
        show { StartPlaceScreen({}, StartPlaceModel(desk)) {} }
        until { sees("Where Is Ali?") }
        picture("start-place")
    }

    @Test fun aPageOfTheBook() {
        val model = PageModel(SavedStateHandle(mapOf("page" to 2, "play" to false)), desk, QaidaPlayer(app, sounds), sounds, QaidaEar(Microphone(app)), QaidaCheck(sounds, checker(), content), VoiceCoach(app), ReciteModel(app, downloader, scope))
        show { PageScreen({}, model) }
        until { model.state.value.book != null }
        picture("page")
    }

    @Test fun aLessonWithAHistory() {
        val lesson = lesson(0, 9, today)
        practise(lesson, right = 4, day = today.minusDays(1))
        val second = practise(lesson)
        val nav = NavController(app)
        show { QaidaLessonContent(null, nav, lessonModel(lesson)) }
        until { sees("History") }
        assertTrue(sees("Passed · Today") && sees("Best 70%") && sees("Practise the Missed Ones (4)") && sees("Review the Recitation"))
        picture("lesson")
        screen.onNodeWithText("Delete All Recordings").performScrollTo().performClick()
        screen.onNodeWithText("Delete all recordings of this lesson?").assertExists()
        screen.onNodeWithText("Delete Recordings").performClick()
        assertNull(store.recordings.voice(second.items[0], second.id))
    }

    /** As `Routes.FinishedLesson` opens it. */
    @Test fun aResultOpensAtItsAttempt() {
        val lesson = lesson(0, 9, today)
        val first = practise(lesson, right = 4, day = today.minusDays(1))
        practise(lesson)
        val result = ResultModel(desk, exporter, WordAudio(app, downloader))
        show { QaidaLessonContent(first.id.key, NavController(app), lessonModel(lesson)) { result } }
        until { sees("Tap an item to hear") }
        assertTrue(sees("Attempt 1") && sees("Not yet") && sees("50%") && sees("Comments on ${first.id.key}"))
        picture("attempt")
        screen.onNodeWithText("Share the video").performScrollTo().performClick()
        until { sees("Teacher, then child") }
        picture("attempt-sharing")
        screen.onNodeWithText("Delete Attempt").performScrollTo().performClick()
        screen.onNodeWithText("Delete this attempt?").assertExists()
        screen.onNodeWithText("Delete").performClick()
        until { store.now.lesson(lesson.id)!!.attempts.size == 1 }
        assertTrue(store.now.lesson(lesson.id)!!.attempts.none { it.id == first.id })
    }

    @Test fun whatIsGoneSaysSo() {
        val lesson = lesson(0, 9)
        show { Column { QaidaLessonContent(UUID.randomUUID().key, NavController(app), lessonModel(lesson)) } }
        until { sees("Attempt not found") }
        store.delete(lesson.id)
        until { sees("Lesson deleted") }
    }

    @Test fun beforeALesson() {
        haveChecker()
        val lesson = lesson(0, 9, today)
        show { PracticeScreen({}, practice(lesson)) }
        until { sees("Press Start") }
        assertTrue(sees("1 of 10"))
        picture("practice")
    }

    @Test fun aQuizHidesItsQuestions() {
        haveChecker()
        val lesson = lesson(0, 39, today, QaidaQuiz(ask = 5))
        var left = false
        show { PracticeScreen({ left = true }, practice(lesson)) }
        until { sees("Press Start, then recite each one.") }
        picture("quiz")
        screen.onNodeWithContentDescription("Back").performClick()
        assertTrue(left) // nothing was shown, so nothing is asked
        assertEquals(0, store.now.lesson(lesson.id)!!.turns ?: 0)
    }

    private fun stateOf(lesson: QaidaLessonPlan, change: (QaidaRunner.State) -> QaidaRunner.State): PracticeModel.Screen {
        val runner = QaidaRunner(book, lesson, PracticeKind.Full, false, stage(), scope)
        return PracticeModel.Screen(book, runner, change(runner.state.value), store.now.lesson(lesson.id)!!, true, null, null)
    }

    @Test fun whileListening() {
        val lesson = lesson(900, 909)
        val model = practice(lesson)
        show { Page(androidx.compose.foundation.layout.PaddingValues()) { Practising(stateOf(lesson) { it.copy(phase = QaidaRunner.Phase.Listening, index = 3) }, model) } }
        assertTrue(sees("Now you try") && sees("4 of 10") && sees("Try 1 of 2"))
        until { content.glyphNow(book.all[903]) != null }
        picture("listening")
    }

    @Test fun passed() {
        val lesson = lesson(0, 9)
        val attempt = practise(lesson)
        val result = ResultModel(desk, exporter, WordAudio(app, downloader))
        val now = stateOf(lesson) { it.copy(phase = QaidaRunner.Phase.Finished, attempt = attempt) }
        show { Page(androidx.compose.foundation.layout.PaddingValues()) { Finished(now, { result }, {}, {}) } }
        until { sees("Tap an item") }
        assertTrue(sees("Lesson passed!") && sees("Practise the Missed Ones (4)"))
        picture("passed")
    }

    @Test fun withoutTheChecker() {
        show { PracticeScreen({}, practice(lesson(0, 9))) }
        until { sees("Download the speech checker") }
        assertTrue(sees("41 MB"))
    }

    @Test fun review() {
        val lesson = lesson(0, 9)
        val attempt = practise(lesson)
        val model = ReviewModel(app, SavedStateHandle(mapOf("lesson" to lesson.id.key, "attempt" to attempt.id.key)), desk, exporter)
        show { ReviewScreen({}, model) }
        until { model.loaded.value != null }
        assertEquals(10, model.loaded.value!!.pieces.size)
        // A second of sound and 0.7 of quiet each.
        assertEquals(1.7, model.loaded.value!!.froms[1], 0.001)
        picture("review")
    }

    @Test fun reportsAndSlides() = runBlocking {
        for ((name, range) in listOf("letters" to 0..9, "words" to 900..940)) {
            val lesson = lesson(range.first, range.last)
            val report = LessonReport(book, store.now.lesson(lesson.id)!!, practise(lesson, right = range.count() - 4)).let { LessonReport(book, store.now.lesson(lesson.id)!!, it.made) }
            val font = ArabicFont.IndoPak
            val made = exporter.report(report, Reports.Format.Picture, font)
            assertTrue(made.name.startsWith("Qaida – Ali Khan – "))
            made.copyTo(File(File("build/reports/screens").apply { mkdirs() }, "report-$name.png"), overwrite = true)
            val pieces = exporter.pieces(report, teacherFirst = false)
            assertEquals(range.count(), pieces.size)
            assertEquals(range.count() * (Wave.RATE + (0.7 * Wave.RATE)).toInt(), QaidaExporter.joined(pieces).size)
            val slides = exporter.paper(report, font).slides(pieces, filmed = false)
            assertEquals(2.0, slides.first().seconds, 0.0)
            listOf(slides[0], slides[pieces.size]).plus(slides.drop(pieces.size + 1)).forEachIndexed { index, slide ->
                val bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).apply { scale(2f, 2f); slide.draw(this); slide.later.lastOrNull()?.draw?.invoke(this) }
                save(bitmap, "slide-$name-$index")
            }
        }
    }

    @Test fun todaysCard() = runBlocking {
        val overview = QaidaOverview(desk)
        assertEquals(LearningCard.State.Nothing, overview.card().first().state)
        assertEquals("Lesson 1 · ${com.mujassir.daura.core.content.qaida.QaidaBook.lessons[0].english}", overview.child(ali).first()!!.plan)
        val lesson = lesson(0, 9, today)
        assertEquals("Today: 10 letters · ${book.topic(lesson)}", overview.child(ali).first()!!.plan)
        assertEquals(LearningCard.State.Lesson, overview.card().first().state)
        practise(lesson, right = 9)
        val card = overview.card().first()
        assertEquals(LearningCard.State.Done to "Done for today! · 95%", card.state to card.detail)
        assertEquals(200.0, overview.child(ali).first()!!.secondsToday, 0.0)
    }

    @Test fun aQuizOnWhatWasBefore() = runBlocking {
        val place = QaidaPlace(content, store)
        assertEquals(book.all[0].id, place.beginning())
        assertNull(place.before(ali))
        place.place(ali.id, book.all[100].id)
        assertEquals(100, place.before(ali)!!.count)
        place.makeQuiz(ali, QuizChoice(20, 0.7, 2, false, null))
        val quiz = store.now.lessons.single()
        assertEquals(book.all.take(100), book.items(quiz))
        assertEquals(QaidaQuiz(20, 2, false), quiz.quiz)
        assertNull(place.before(ali)) // made already
    }
}
