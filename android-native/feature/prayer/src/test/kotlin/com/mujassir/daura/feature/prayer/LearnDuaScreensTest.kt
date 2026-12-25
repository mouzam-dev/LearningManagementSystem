package com.mujassir.daura.feature.prayer

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.prayer.LearnBook
import com.mujassir.daura.core.content.prayer.PrayerBooks
import com.mujassir.daura.core.content.prayer.SalahLanguage
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.Routes
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class LearnDuaScreensTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = OkHttpClient.Builder().addInterceptor { throw IOException("No internet") }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val files = ContentFiles(context)
    private val downloader = Downloader(http)
    private val quran = QuranContent(files, scope)
    private val messages = AppMessages()
    private val offline = OfflineRecitations(context, http, downloader, quran, TranslationTexts(context, http, quran), settings, messages, scope)
    private val places = ReadingPlaces(settings, People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope), quran)
    private val recitation = RecitationPlayer(context, http, RecitationSource(context, http, quran, offline), offline, quran, places, settings, messages, ReciterPhotos(context, downloader))
    private val voice = object : ArabicVoice { override suspend fun speak(text: String) = Heard.Failed; override fun stop() {} }
    private val player = ArabicPlayer(context, ArabicClips(context, downloader, ArabicContent(files), scope), voice, recitation, settings)
    private val texts = PrayerBooks(files)
    private val duas = runBlocking { texts.learnDuas() }
    private val support = SupportLanguages(settings)
    private val model = LearnDuaModel(texts, player, settings, support)
    private val sample = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "core/content/src/test/hadith-sample.db") }.first { it.exists() }.readBytes()
    private var isOnline = false
    private val web = OkHttpClient.Builder().addInterceptor {
        if (!isOnline) throw IOException("No internet")
        Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(sample.toResponseBody()).build()
    }.build()
    private val library = HadithLibrary(context, Downloader(web), scope, "https://books.test/books.db", MessageDigest.getInstance("SHA-256").digest(sample).joinToString("") { "%02x".format(it) })
    private val hadith = LearnHadithModel(texts, player, settings, support, library)
    private val opened = mutableListOf<Any>()

    private fun show(dark: Boolean = false, fontScale: Float = 1f, screen: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalSupportLanguage provides support.now) { DauraTheme(dark) { Surface { screen() } } }
    }
    private fun wait(until: () -> Boolean) = compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); until() }
    private fun wait(text: String) = wait { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        compose.waitForIdle()
        File(folder, "dua-$name.png").outputStream().use { compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `the sets, and searching`() {
        show { LearnDuasScreen({}, { opened += it }, model) }
        wait("Duas for every day")
        save("sets")
        compose.onNodeWithText("Start here").performClick()
        assertEquals(Routes.LearnDua("morning"), opened.last())
        compose.onNodeWithContentDescription("Close Qur’an card").performClick()
        wait { compose.onAllNodesWithContentDescription("Close Qur’an card").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Muslim 1342")
        wait("Riding or setting off")
        compose.onNodeWithText("Riding or setting off", substring = true).performClick()
        assertEquals(Routes.LearnDua("riding"), opened.last())
        save("search")
        compose.onNodeWithContentDescription("Close search").performClick()
        wait("Duas for every day")
        // Closed for Duas only, and the pronunciation is off until it is chosen.
        assertTrue(!model.showsCover.value && hadith.showsCover.value && !model.options.value.pronunciation)
    }

    @Test fun `a set in Urdu`() {
        support.choose(SupportLanguage.Urdu)
        show { LearnDuaSetScreen("quran", {}, { opened += it }, model) }
        wait("54 duas")
        save("set-ur")
    }

    @Test fun `going on to the next dua marks this one as read`() {
        val dua = duas.dua("after-salam")!!
        val next = duas.duas[duas.duas.indexOf(dua) + 1]
        show { LearnDuaScreen(dua.id, false, {}, model) }
        wait("Reference")
        save("page")
        compose.onNodeWithContentDescription("Play ${dua.title.en}").assertExists()
        compose.onAllNodesWithText("Next Dua").onFirst().performClick()
        wait { model.read.value.topics == setOf(dua.id) && model.last.value == next.id }
        assertNullOffer()
        model.choose(SalahLanguage.Urdu)
        assertEquals(SupportLanguage.Urdu, support.offer.value)
    }
    private fun assertNullOffer() = assertTrue(support.offer.value == null)

    @Test fun `hadith, with places read and options of their own`() {
        val book = runBlocking { texts.learn(LearnBook.Hadith) }
        show { LearnDuasScreen({}, { opened += it }, hadith) }
        wait("sets · ${book.duas.size} hadith")
        save("hadith-sets")
        compose.onAllNodesWithText("Start here").assertCountEquals(0)
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Muslim 482")
        wait("Closest to Allah in sajdah")
        compose.onNodeWithText("Muslim 482 · Sahih").assertExists()
        hadith.mark(listOf("intentions"), true)
        wait { hadith.read.value.topics == setOf("intentions") }
        assertTrue(model.read.value.topics.isEmpty())
    }

    @Test fun `the six books, their download and their search`() {
        show { LearnDuasScreen({}, { opened += it }, hadith) }
        wait { library.state.value.error != null }
        compose.onNodeWithText("Sihah Sitta").performClick()
        wait("The download did not finish")
        save("books-offline")
        isOnline = true
        compose.onNodeWithText("Try Again").performClick()
        wait { library.state.value.canSearch }
        wait("Sahih al-Bukhari")
        save("books")
        compose.onNodeWithText("Sahih al-Bukhari").performClick()
        assertEquals(Routes.HadithBook(1), opened.last())
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("intentions")
        wait("Bukhari 1")
        save("books-search")
        compose.onNodeWithText("Bukhari 1").performClick()
        assertEquals(Routes.HadithChapter(1, 1), opened.last())
        compose.onNodeWithContentDescription("Close search").performClick()
        compose.onNodeWithText("Day to Day").performClick()
        wait("sets ·")
    }

    private val books by lazy { isOnline = true; HadithBooksModel(library, settings, support) }

    @Test fun `the chapters of a book`() {
        show { HadithBookScreen(1, {}, { opened += it }, books) }
        wait("Revelation")
        save("book")
        compose.onNodeWithText("Revelation", substring = true).performClick()
        assertEquals(Routes.HadithChapter(1), opened.last())
    }

    @Test fun `a chapter, from the hadith that was asked for`() {
        show { HadithChapterScreen(1, 3, {}, books) }
        wait("Bukhari 3")
        assertEquals(3, books.last.value)
        save("chapter")
        books.choose(SalahLanguage.Urdu)
        wait { books.language.value == SalahLanguage.Urdu }
        save("chapter-ur")
    }

    @Test fun `a chapter with weak hadith, dark, with large text`() {
        support.choose(SupportLanguage.Urdu)
        show(dark = true, fontScale = 1.4f) { HadithChapterScreen(9, 0, {}, books) }
        wait("Tirmidhi")
        save("chapter-dark-large")
    }

    @Test fun `a hadith graded one by one`() {
        val one = runBlocking { texts.learn(LearnBook.Hadith) }.dua("tie-your-camel")!!
        show { LearnDuaScreen(one.id, false, {}, hadith) }
        wait("Reference")
        save("hadith-page")
        compose.onAllNodesWithText("Sunnah.com: hasan", substring = true).onFirst().assertExists()
        compose.onAllNodesWithText("Next Hadith").onFirst().assertExists()
    }

    @Test fun `hadith takes the app's language until one is chosen`() {
        support.choose(SupportLanguage.Urdu)
        show(dark = true, fontScale = 1.4f) { LearnDuaSetScreen("faith", {}, { opened += it }, hadith) }
        wait(runBlocking { texts.learn(LearnBook.Hadith) }.dua("intentions")!!.title.ur)
        save("hadith-set-ur-dark-large")
    }

    @Test fun `a dua of the Qur'an in Urdu, dark, with large text`() {
        support.choose(SupportLanguage.Urdu)
        show(dark = true, fontScale = 1.4f) { LearnDuaScreen("trusting-allah", true, {}, model) }
        wait(duas.dua("trusting-allah")!!.title.ur)
        save("page-ur-dark-large")
    }
}
