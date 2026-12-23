package com.mujassir.daura.feature.arabic

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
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
import com.mujassir.daura.core.content.arabic.ArabicPlace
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
import com.mujassir.daura.core.design.DauraTheme
import java.io.File
import java.io.IOException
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
    private val model = ArabicModel(content, store, clips, player, settings)
    private val opened = mutableListOf<Any>()
    private val open: (Any) -> Unit = { opened += it }

    private fun show(dark: Boolean = false, fontScale: Float = 1f, screen: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { DauraTheme(dark) { Surface { screen() } } }
    }
    private fun wait(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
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
        assertEquals(LessonRoute("b1u01", 1), opened.last())
        assertTrue(store.progress.value.opened)
        compose.onNodeWithText("Book 3").performClick()
        compose.waitUntil { settings[ArabicStore.BOOK] == 3 }
        compose.onNodeWithText("Arabic, English or Roman Urdu").performTextInput("السلام")
        wait("Sentence ·")
        save("search")
        compose.onAllNodesWithText("Sentence ·", substring = true).onFirst().performClick()
        assertEquals("Dialogue", (opened.last() as LessonRoute).part)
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
        assertEquals(LessonRoute("b1u01", 4), opened.last())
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
        compose.onNodeWithText("Take the Quiz").performClick()
        assertEquals(QuizRoute("b1u01", 1), opened.last())
    }

    @Test fun `a lesson with large text in the dark`() {
        show(dark = true, fontScale = 2f) { LessonScreen(ArabicPlace("b1u01", 1), LessonPart.Words, {}, open, model) }
        wait("Take the Quiz")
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
        assertEquals(ArabicOptions(Meaning.Urdu, false, 7), model.options.value)
    }
}
