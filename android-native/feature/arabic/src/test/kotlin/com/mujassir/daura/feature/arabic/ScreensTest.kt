package com.mujassir.daura.feature.arabic

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.RecitationSource
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.arabic.ArabicClips
import com.mujassir.daura.core.audio.arabic.ArabicPlayer
import com.mujassir.daura.core.audio.arabic.ArabicVoice
import com.mujassir.daura.core.audio.arabic.Heard
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.content.arabic.ArabicPlace
import com.mujassir.daura.core.content.arabic.ArabicRoles
import com.mujassir.daura.core.content.arabic.ArabicStore
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.Routes
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.media.Reports
import com.mujassir.daura.core.media.VideoMaker
import com.mujassir.daura.reciteengine.SaidWord
import com.mujassir.daura.recitemodel.ReciteModel
import java.io.File
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screens with the real course and no internet. With DAURA_PAGES set, they are saved there to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = OkHttpClient.Builder().addInterceptor { throw IOException("No internet") }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val files = ContentFiles(context)
    private val content = ArabicContent(files)
    private val store = ArabicStore(settings)
    private val course = runBlocking { content.course() }
    private val downloader = Downloader(http)
    private val quran = QuranContent(files, scope)
    private val messages = AppMessages()
    private val offline = OfflineRecitations(context, http, downloader, quran, TranslationTexts(context, http, quran), settings, messages, scope)
    private val places = ReadingPlaces(settings, People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope), quran)
    private val recitation = RecitationPlayer(context, http, RecitationSource(context, http, quran, offline), offline, quran, places, settings, messages, ReciterPhotos(context, downloader))
    private val voice = object : ArabicVoice { override suspend fun speak(text: String) = Heard.Failed; override fun stop() {} }
    private val clips = ArabicClips(context, downloader, content, scope)
    private val player = ArabicPlayer(context, clips, voice, recitation, settings)
    private val speech = ReciteModel(context, downloader, scope)
    private val model = ArabicModel(content, store, clips, player, speech, settings)
    private val opened = mutableListOf<Any>()
    private val open: (Any) -> Unit = { opened += it }

    private fun show(dark: Boolean = false, fontScale: Float = 1f, screen: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { DauraTheme(dark) { Surface { screen() } } }
    }
    /** The time of the app's own pauses, which the test's clock does not have, goes on here. */
    private fun wait(until: () -> Boolean) = compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); until() }
    private fun wait(text: String) = wait { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        compose.waitForIdle()
        File(folder, "arabic-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `home begins at the first lesson, and finds words`() {
        show { ArabicHomeScreen({}, open, model) }
        wait("Start here")
        save("home")
        compose.onNodeWithText("Start here").performClick()
        assertEquals(Routes.ArabicLesson("b1u01", 1), opened.last())
        assertTrue(store.progress.value.opened)
        compose.onNodeWithText("Book 3").performClick()
        compose.waitUntil { settings[ArabicStore.BOOK] == 3 }
        compose.onNodeWithText("Arabic, English or Urdu").performTextInput("السلام")
        wait("Sentence ·")
        save("search")
        compose.onAllNodesWithText("Sentence ·", substring = true).onFirst().performClick()
        assertEquals("Dialogue", (opened.last() as Routes.ArabicLesson).part)
    }

    @Test fun `home shows where to go on, also with very large text`() {
        for (n in 1..3) store.finished(ArabicPlace("b1u01", n), 100)
        store.opened(ArabicPlace("b1u01", 3), 1)
        show(dark = true, fontScale = 2f) { ArabicHomeScreen({}, open, model) }
        wait("Continue")
        compose.onNodeWithContentDescription("9 stars").assertIsDisplayed()
        compose.onNodeWithContentDescription("1 day streak").assertIsDisplayed()
        // The books keep their numbers.
        compose.onNodeWithText("Book 4").performScrollTo().assertIsDisplayed()
        save("home-large")
        compose.onNodeWithText("Continue").performClick()
        assertEquals(Routes.ArabicLesson("b1u01", 4), opened.last())
    }

    @Test fun `a unit lists its lessons and test`() {
        store.finished(ArabicPlace("b1u01", 1), 70)
        show { UnitScreen("b1u01", {}, open, model) }
        wait("Continue: Lesson 2")
        save("unit")
        val unit = course.unit("b1u01")!!
        compose.onNodeWithText("1 of ${unit.lessons.size} lessons done").assertIsDisplayed()
        compose.onNodeWithText("10 questions from every lesson").performScrollTo().performClick()
        assertEquals(QuizRoute("b1u01", 0), opened.last())
        compose.onNodeWithText("Download for offline", substring = true).performScrollTo().performClick()
        wait("The download did not finish")
        save("unit-end")
    }

    @Test fun `a lesson has its three parts, and says when it cannot play`() {
        show { LessonScreen(ArabicPlace("b1u01", 1), null, {}, open, model) }
        wait("What we learn")
        save("learn")
        assertEquals(ArabicPlace("b1u01", 1), store.progress.value.last)
        compose.onNodeWithText("Dialogue").performClick()
        wait("Play All")
        save("dialogue")
        compose.onNodeWithText("Play All").performClick()
        wait("This needs an internet connection.")
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Words").performClick()
        compose.waitForIdle()
        save("words")
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Options").assertIsDisplayed()
        compose.onNodeWithText("Take the Quiz").performClick()
        assertEquals(QuizRoute("b1u01", 1), opened.last())
    }

    @Test fun `a lesson with large text in the dark`() {
        show(dark = true, fontScale = 2f) { LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Words, {}, open, model) }
        compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithText("Words").fetchSemanticsNodes().isNotEmpty() }
        save("words-large")
    }

    @Test @Config(qualifiers = "w1100dp-h800dp-land-320dpi") fun `on a tablet the words are beside the dialogue`() {
        show { LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Dialogue, {}, open, model) }
        wait("Play All")
        val lesson = runBlocking { content.lesson(ArabicPlace("b1u01", 1))!! }
        compose.onAllNodesWithText(lesson.words.first().en).onFirst().assertIsDisplayed()
        save("tablet")
    }

    @Test fun `a line of the Qur'an names its place and reciter`() {
        val place = course.units.flatMap { unit -> runBlocking { content.lessons(unit.id) }.filter { l -> l.dialogue.any { it.quran != null } }.map { ArabicPlace(unit.id, it.n) } }.first()
        show { LessonScreen(place, LessonPart.Dialogue, {}, open, model) }
        wait("Play All")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Husary", substring = true))
        save("quran")
    }

    @Test fun `hidden meanings open one by one`() {
        show { WordsScreen(1, "b1u01", {}, model) }
        wait("Tap a card to hear it.")
        compose.onNodeWithText("Hide meanings").performClick()
        wait("Say the meaning, then tap the card to check.")
        val before = compose.onAllNodesWithContentDescription("Meaning hidden", useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue(before > 1)
        save("cards-hidden")
        compose.onAllNodes(hasContentDescription("Meaning hidden")).onFirst().performClick()
        compose.waitUntil { compose.onAllNodesWithContentDescription("Meaning hidden", useUnmergedTree = true).fetchSemanticsNodes().size == before - 1 }
        // A new order hides them again.
        compose.onNodeWithText("Shuffle").performClick()
        compose.waitUntil { compose.onAllNodesWithContentDescription("Meaning hidden", useUnmergedTree = true).fetchSemanticsNodes().size >= before }
    }

    private fun quiz(lesson: Int) = QuizModel(SavedStateHandle(mapOf("unit" to "b1u01", "lesson" to lesson)), content, store)

    @Test fun `a quiz with one wrong answer`() {
        val quiz = quiz(1)
        val next = mutableListOf<ArabicPlace>()
        show { QuizScreen({}, { next += it }, quiz, model) }
        wait("Question 1 of")
        save("quiz")
        val count = quiz.state.value.questions!!.size
        for (number in 1..count) {
            wait("Question $number of $count")
            val question = quiz.state.value.question!!
            val option = if (number == 1) (question.answer + 1) % 4 else question.answer
            compose.runOnIdle { quiz.pick(option) }
            assertEquals(null, quiz.pick(question.answer))
            wait(if (number == 1) "Not quite. The answer with the tick is right." else "Correct! Bilkul sahi!")
            if (number == 1) save("quiz-wrong")
            compose.onNodeWithText(if (number == count) "See My Stars" else "Continue").performClick()
        }
        wait("${count - 1} of $count right")
        save("quiz-result")
        val percent = Math.round((count - 1) * 100.0 / count).toInt()
        assertEquals(percent, store.progress.value.score(ArabicPlace("b1u01", 1)))
        compose.onNodeWithText("Next Lesson").performClick()
        assertEquals(ArabicPlace("b1u01", 2), next.single())
        compose.onNodeWithText("Try Again").performClick()
        wait("Question 1 of $count")
    }

    @Test fun `a unit's test has ten questions, and a low score does not finish it`() {
        val quiz = quiz(0)
        show { QuizScreen({}, {}, quiz, model) }
        wait("Question 1 of 10")
        repeat(10) { number -> quiz.pick(quiz.state.value.question!!.let { if (number < 5) it.answer else (it.answer + 1) % 4 }); quiz.goOn() }
        wait("Good try! Keep going")
        compose.onNodeWithText("60% completes the test.").assertIsDisplayed()
        compose.onNodeWithText("Next Unit").assertIsDisplayed()
        assertEquals(50, store.progress.value.scores["b1u01-test"])
    }

    @Test fun `options are kept`() {
        show { OptionsContent(model) }
        save("options")
        compose.onNodeWithText("Roman Urdu").performClick()
        compose.onNodeWithText("Pronunciation").performClick()
        compose.onNodeWithText("Reciter").performScrollTo().performClick()
        compose.onNodeWithText("Alafasy", substring = true).performScrollTo().performClick()
        compose.waitUntil { settings[MEANING] == "ur" && !settings[PRONUNCIATION] && settings[ArabicPlayer.RECITER] == 7 }
        assertEquals(ArabicOptions(Meaning.Roman, false, 7), model.options.value)
    }

    @Test fun `meanings and quizzes in Urdu letters`() {
        model.choose(Meaning.Urdu)
        var screen by mutableStateOf(0)
        val quiz = quiz(1)
        show { when (screen) { 0 -> UnitScreen("b1u01", {}, open, model); 1 -> LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Dialogue, {}, open, model); 2 -> LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Learn, {}, open, model); 3 -> LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Words, {}, open, model); else -> QuizScreen({}, {}, quiz, model) } }
        for (meaning in listOf(Meaning.Urdu, Meaning.BothUrdu)) {
            model.choose(meaning)
            compose.waitUntil { model.options.value.meaning == meaning }
            for ((index, sign) in listOf("Lessons", "Play All", "What we learn", "", "Question ").withIndex()) {
                screen = index
                if (sign.isEmpty()) compose.waitForIdle() else wait(sign)
                save("${meaning.key}-$index")
            }
        }
        // The verdict has no Roman Urdu then.
        quiz.pick(quiz.state.value.question!!.answer)
        wait("Correct!")
        assertTrue(compose.onAllNodesWithText("Bilkul", substring = true).fetchSemanticsNodes().isEmpty())
        save("urdu-answer")
    }

    // Practice

    /** A dialogue between a man and a woman. */
    private val shared = course.units.firstNotNullOf { unit -> runBlocking { content.lessons(unit.id) }.firstOrNull { ArabicRoles.canShare(it.dialogue) }?.let { ArabicPlace(unit.id, it.n) to it.dialogue } }
    private val stage = PracticeTest.Stage()

    private fun practice(way: PracticeWay) = Practice(way, items(shared.first, shared.second, "d"), stage, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
    /** Marks for the picture, as if a line had been checked. */
    private fun marks(line: Int) = shared.second[line].spokenWords.mapIndexed { index, _ -> SaidWord.entries[index % 3] }

    @Test fun `a dialogue is shared out, or for one person`() {
        val chosen = mutableListOf<PracticeWay>()
        var lines by mutableStateOf(shared.second)
        show { Surface { PracticeChoice(lines, model) { chosen += it } } }
        compose.onNodeWithText("Download (41 MB)").performScrollTo().assertIsDisplayed()
        save("practice-choice")
        for (way in listOf("Male", "Female", "Side by Side", "Face to Face")) compose.onNodeWithText(way).performScrollTo().performClick()
        assertEquals(PracticeWay.entries - PracticeWay.Myself, chosen)
        compose.onNodeWithText("Check My Words").performScrollTo().performClick()
        compose.waitUntil { compose.onAllNodesWithText("Download (41 MB)").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Play My Line First").performClick()
        compose.waitUntil { settings[PLAY_FIRST] && !settings[CHECK_WORDS] }
        lines = lines.filter { it.part == ArabicPart.Male }
        compose.onNodeWithText("Myself").performScrollTo().performClick()
        assertEquals(PracticeWay.Myself, chosen.last())
    }

    @Test fun `a lesson opens practice`() {
        show { LessonScreen(shared.first, LessonPart.Dialogue, {}, open, model) }
        wait("Play All")
        save("practice-button")
        compose.onNodeWithText("Practice").performClick()
        wait("Side by Side")
        compose.onNodeWithText("Side by Side").performScrollTo().performClick()
        assertEquals(PracticeRoute(shared.first.unit, shared.first.lesson, "SideBySide"), opened.last())
    }

    /** The report as the model makes it, with everything it would play. */
    private fun report(practice: Practice, state: Practice.State = practice.state.value) = DialogueReport("Lesson 2", position(shared.first, course), course.lesson(shared.first)?.title, 83.0, practice.way.isShared,
        practice.items.mapIndexed { index, item -> DialogueReport.Line(index, item.line, practice.way.roles.speaker(item.line), state.said[index], state.voices[index]) })
    private val played = mutableListOf<File>()
    private val source = object : VoiceSource {
        override suspend fun hear(sound: FloatArray) = stage.hear(sound)
        override suspend fun clip(line: ArabicLine) = FloatArray(16000) { 0.3f * kotlin.math.sin(it * 0.09f) }
        override suspend fun recited(place: Int, line: ArabicLine): File? = null
        override suspend fun play(file: File): Boolean { played += file; return true }
    }
    private val voices = WordVoices(source, File(context.cacheDir, "practice"), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    @Test fun `side by side, from the first line to the report`() {
        val practice = practice(PracticeWay.SideBySide)
        show {
            PracticePage(practice, "Lesson 2", ArabicOptions(Meaning.BothUrdu), {}, {
                ReportPage(practice, report(practice), voices, { ReportFiles(context, report(practice), Meaning.BothUrdu, ArabicFont.IndoPak) { null } }, {})
            }) {}
        }
        practice.begin()
        wait("One moment…")
        stage.speak(0.2, voice = false)
        val first = shared.second[0].part!!.title
        wait("$first: say it out loud")
        stage.speak(0.6)
        wait("Listening…")
        save("practice-listening")
        stage.speak(1.2)
        for (piece in 1..400) { if (practice.state.value.phase != Practice.Phase.Listening) break; stage.speak(0.04, voice = false); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }
        wait("Heard you!")
        save("practice-heard")
        wait { practice.state.value.index == 1 }
        save("practice-second")
        repeat(shared.second.size) { compose.onAllNodesWithContentDescription("Next Line").fetchSemanticsNodes().firstOrNull()?.let { compose.onNodeWithContentDescription("Next Line").performClick() } }
        wait("1 of ${shared.second.size} lines said")
        compose.onNodeWithText("Your lines").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Hear yourself").performScrollTo().performClick()
        wait { played.size == 1 }
        compose.onNodeWithText("Swap Places").performScrollTo().performClick()
        wait { practice.state.value.phase == Practice.Phase.Listening && practice.state.value.voices.isEmpty() }
        practice.close()
    }

    /** A practice as if all was said: the marks go round, and every third line was skipped. */
    private fun finished(way: PracticeWay): DialogueReport = practice(way).let { practice ->
        val mine = practice.items.indices.filter { way.roles.speaker(practice.items[it].line) != null && it % 3 != 2 }
        report(practice, Practice.State(
            said = mine.associateWith { line -> marks(line).mapIndexed { index, mark -> if (index % 4 == 0) mark else SaidWord.Right } },
            voices = mine.associateWith { line -> val words = practice.items[line].line.spokenWords.size; Voice(FloatArray(32000) { 0.2f * kotlin.math.sin(it * 0.09f) }, List(words) { (it + 1) * 1.5 / words }, 0.2..1.6) },
        ))
    }

    @Test fun `the report, and a word to work on`() {
        val report = finished(PracticeWay.SideBySide)
        show { ReportPage(practice(PracticeWay.SideBySide), report, voices, { ReportFiles(context, report, Meaning.Both, ArabicFont.IndoPak) { null } }, {}) }
        compose.onNodeWithText("Words to work on").assertIsDisplayed()
        compose.onNodeWithText("Male: ", substring = true).assertExists()
        save("report")
        compose.onNodeWithContentDescription("${report.focus[0].text}, ${report.focus[0].mark.title}").performScrollTo().performClick()
        wait("Correct")
        // First as it should be, then as it was said.
        wait("Your Voice")
        save("report-word")
        compose.onNodeWithContentDescription("Next word").performClick()
        compose.onNodeWithContentDescription("Previous word").assertExists()
    }

    @Test fun `the report in the dark with very large text, and nothing said`() {
        var report by mutableStateOf(finished(PracticeWay.Female))
        show(dark = true, fontScale = 2f) { ReportPage(practice(PracticeWay.Female), report, voices, { ReportFiles(context, report, Meaning.Both, ArabicFont.IndoPak) { null } }, {}) }
        save("report-large")
        report = report(practice(PracticeWay.Female))
        compose.onNodeWithText("Nothing said this time").assertIsDisplayed()
        compose.onNodeWithText("Share PDF").assertDoesNotExist()
        compose.onNodeWithText("Your lines").assertDoesNotExist()
    }

    @Test fun `the files to share`() {
        val folder = System.getenv("DAURA_PAGES")
        for (meaning in listOf(Meaning.Both, Meaning.Urdu)) {
            val report = finished(PracticeWay.SideBySide)
            val files = ReportFiles(context, report, meaning, ArabicFont.IndoPak) { null }
            val blocks = files.blocks()
            assertTrue(blocks.all { it.height > 0 && it.height < Reports.HEIGHT })
            val slides = files.slides(report.lines.map { line -> line.voice?.cut()?.let { ReportFiles.Part(line, it.first, it.second) } ?: ReportFiles.Part(line, FloatArray(0), emptyList()) })
            // A cover, each line, and the report on as many slides as it needs.
            assertTrue(slides.size >= report.lines.size + 2)
            assertTrue(slides.all { slide -> slide.later.zipWithNext().all { (a, b) -> a.from <= b.from } && (slide.sound?.size ?: 0) / 16000.0 <= slide.seconds })
            fun picture(name: String, width: Int, height: Int, draw: (Canvas) -> Unit) {
                val bitmap = Bitmap.createBitmap(width * 2, height * 2, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).run { drawColor(if (width == VideoMaker.WIDTH) VideoMaker.BACKGROUND else -1); scale(2f, 2f); draw(this) }
                if (folder != null) File(folder, "arabic-$name-${meaning.key}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
            picture("paper", Reports.WIDTH, 1500) { canvas ->
                canvas.translate(Reports.MARGIN.toFloat(), Reports.MARGIN.toFloat())
                for (block in blocks) { block.draw(canvas); canvas.translate(0f, block.height) }
            }
            picture("cover", VideoMaker.WIDTH, VideoMaker.HEIGHT, slides[0].draw)
            slides[5].let { slide -> picture("page", VideoMaker.WIDTH, VideoMaker.HEIGHT, slide.later.lastOrNull()?.draw ?: slide.draw) }
            picture("summary", VideoMaker.WIDTH, VideoMaker.HEIGHT, slides[report.lines.size + 1].draw)
        }
    }

    @Test fun `face to face, each half is turned to its reader`() {
        val practice = practice(PracticeWay.FaceToFace)
        show { PracticePage(practice, "Lesson 2", ArabicOptions(Meaning.Both), {}, {}) {} }
        practice.begin()
        wait("Listen to your partner")
        stage.speak(0.8)
        save("practice-face")
        // Only the one whose line it is can hear it.
        compose.onAllNodesWithText("Play").assertCountEquals(1)
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onAllNodesWithText("Paused").assertCountEquals(2)
        compose.onNodeWithContentDescription("Continue").performClick()
        wait("Listen to your partner")
        practice.close()
    }

    @Test @Config(qualifiers = "w891dp-h411dp-420dpi") fun `a phone on its side, very large text, no microphone`() {
        stage.mayListen = false
        val practice = practice(PracticeWay.Female)
        show(dark = true, fontScale = 1.6f) { PracticePage(practice, "Lesson 2", ArabicOptions(), {}, {}) {} }
        practice.begin()
        wait { practice.state.value.phase == Practice.Phase.Listening }
        wait("Without the microphone")
        save("practice-wide")
        val before = practice.state.value.index
        compose.onNodeWithContentDescription("Next Line").performClick()
        wait { practice.state.value.index > before }
        practice.close()
    }

    @Test fun `alone with the app, in the dark with very large text`() {
        val practice = practice(PracticeWay.Female)
        show(dark = true, fontScale = 2f) { PracticePage(practice, "Lesson 2", ArabicOptions(Meaning.Urdu), {}, {}) {} }
        practice.begin()
        wait { practice.state.value.phase == Practice.Phase.Listening }
        compose.onNodeWithText("Play").assertIsDisplayed()
        save("practice-large")
        practice.close()
    }
}
