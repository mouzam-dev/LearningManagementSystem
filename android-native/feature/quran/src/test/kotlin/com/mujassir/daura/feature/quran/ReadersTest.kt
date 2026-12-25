package com.mujassir.daura.feature.quran

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.RecitationPlayer
import com.mujassir.daura.core.audio.RecitationSource
import com.mujassir.daura.core.audio.ReciterPhotos
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.MadinahFonts
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranSearch
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Who
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguage
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.LocalSidebar
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.core.design.Sidebar
import java.io.File
import java.io.IOException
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The readers with the bundled texts and no internet but one translation. With DAURA_PAGES set, the screens are saved there to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class ReadersTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var online = true
    private val files = ContentFiles(context)
    private val quran = QuranContent(files, scope)
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        if (!online || "translations" !in url.encodedPath) throw IOException("No internet")
        val surah = url.queryParameter("chapter_number")!!.toInt()
        val rows = (1..runBlocking { quran.text() }.chapter(surah)!!.ayat).joinToString(",") { """{"text":"This is the translation of ayah $it, as long as a line or two on a phone usually is.<sup foot_note=1>1</sup>"}""" }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("""{"translations":[$rows]}""".toResponseBody()).build()
    }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val people = People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope)
    private val places = ReadingPlaces(settings, people, quran)
    private val texts = TranslationTexts(context, http, quran)
    private val downloader = Downloader(http)
    private val fonts = MadinahFonts(context, downloader, scope)
    private val messages = AppMessages()
    private val offline = OfflineRecitations(context, http, downloader, quran, texts, settings, messages, scope)
    private val photos = ReciterPhotos(context, downloader)
    private val player = RecitationPlayer(context, http, RecitationSource(context, http, quran, offline), offline, quran, places, settings, messages, photos)
    private val listen = ListenViewModel(player, photos, settings, quran, texts, places, people)

    private val tajweed by lazy { TajweedViewModel(settings, quran, files).also { runBlocking { it.letters() } } }

    private fun show(dark: Boolean = false, font: ArabicFont = ArabicFont.IndoPak, language: SupportLanguage = SupportLanguage.English, content: @Composable () -> Unit) = compose.setContent {
        DauraTheme(dark) { CompositionLocalProvider(LocalArabicFont provides font, LocalSupportLanguage provides language) { Surface { content() } } }
    }
    private fun wait(text: String) = compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        compose.waitForIdle()
        File(folder, "screen-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    private fun flowing(surah: Int, ayah: Int) = FlowingViewModel(SavedStateHandle(mapOf("surah" to surah, "ayah" to ayah)), quran, texts, fonts, places)
    private fun mushaf(kind: String, page: Int = 0, verse: Int = -1) = MushafViewModel(SavedStateHandle(mapOf("kind" to kind, "page" to page, "verse" to verse)), quran, files, fonts, places)
    private fun <T : Any> own(setting: com.mujassir.daura.core.data.settings.Setting<T>) = settings[setting.of(Who.MYSELF)]

    @Test fun `the list finds surahs offline`() {
        val model = QuranViewModel(SavedStateHandle(), quran, places)
        show { QuranScreen(rememberNavController(), model) }
        wait("Al-Fatihah")
        save("list")
        compose.onNodeWithText("Surah name or number").performTextInput("cow")
        wait("Results")
        compose.onNodeWithText("Al-Baqarah").assertIsDisplayed()
    }

    @Test fun `opening a surah is the reading place at once`() {
        show { FlowingReader(rememberNavController(), flowing(67, 1), listen, tajweed) }
        wait("translation of ayah 1,")
        save("flowing")
        assertEquals("67:1", own(Settings.lastPlace))
        assertEquals("flowing", own(Settings.lastReader))
        assertEquals("The Sovereignty · Ayah 1", runBlocking { places.now() }!!.detail)
    }

    @Test fun `it opens at an ayah, in the Madinah words`() {
        show(dark = true, font = ArabicFont.Madinah) { FlowingReader(rememberNavController(), flowing(18, 60), listen, tajweed) }
        wait("Ayah 60")
        wait("translation of ayah 60,")
        save("flowing-madinah")
        assertEquals("18:60", own(Settings.lastPlace))
    }

    @Test fun `one menu, with the font size and practice`() {
        show { FlowingReader(rememberNavController(), flowing(2, 1), listen, tajweed) }
        wait("Al-Baqarah")
        compose.onNodeWithContentDescription("More").performClick()
        wait("Practice Hifz")
        save("menu")
        compose.onNodeWithText("Font Size").performClick()
        compose.onNodeWithContentDescription("Arabic size").assertIsDisplayed()
        save("size")
    }

    @Test fun `tajweed colours`() {
        tajweed.turn(true)
        show { FlowingReader(rememberNavController(), flowing(2, 1), listen, tajweed) }
        wait("translation of ayah 3,")
        save("tajweed")
        compose.onNodeWithText("translation of ayah 2,", substring = true).performTouchInput { longClick() }
        wait("Tajweed in This Ayah")
        compose.onNodeWithText("Tajweed in This Ayah").performClick()
        wait("Hold it for")
        save("tajweed-ayah")
    }

    @Test fun `tajweed colours in the Madinah words, explained in Urdu`() {
        tajweed.turn(true)
        tajweed.use(TajweedProfile.Mushaf)
        show(dark = true, font = ArabicFont.Madinah, language = SupportLanguage.Urdu) { FlowingReader(rememberNavController(), flowing(2, 7), listen, tajweed) }
        wait("آیت 7")
        save("tajweed-madinah")
    }

    @Test @Config(qualifiers = "w411dp-h2400dp-420dpi") fun `what the colours mean`() {
        tajweed.turn(true)
        show { TajweedColoursScreen({}, tajweed) }
        wait("Heavy Letters")
        compose.waitForIdle()
        save("colours")
    }

    @Test @Config(qualifiers = "w411dp-h2400dp-420dpi") fun `what the colours mean, in Urdu`() {
        show(font = ArabicFont.Madinah, language = SupportLanguage.Urdu) { TajweedColoursScreen({}, tajweed) }
        wait("چھ حرکات")
        save("colours-urdu")
    }

    /** The table of outlines was made with another shaper than the phone's. Every word with a colour has to come out with as many. */
    @Test fun `words are drawn as the table expects`() {
        val letters = runBlocking { tajweed.letters() }
        for (font in listOf(ArabicFont.IndoPak, ArabicFont.Madinah)) {
            val seen = HashSet<String>()
            val other = (1..83_668).mapNotNull { letters.word(it, font) }.filter { seen.add(it.text) }.filter { word -> word.rules.runs.isNotEmpty() && !letters.isKnown(word) }
            assertEquals("$font: ${other.size} of ${seen.size}, such as ${other.take(5).map { it.text }}", 0, other.size)
        }
    }

    @Test fun `offline the Arabic shows, and says what is missing`() {
        online = false
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed) }
        wait("The translation needs internet the first time.")
        save("flowing-offline")
    }

    @Test fun `the mushaf turns from the left, and keeps its page`() {
        show { MushafReader(rememberNavController(), mushaf("15", 293), listen) }
        wait("Page 293 of 610")
        save("mushaf")
        compose.onRoot().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.9f) }
        compose.waitUntil(10_000) { own(Settings.mushafPage("15")) == 294 }
        save("mushaf-hidden")
        assertEquals("15", own(Settings.lastReader))
        assertTrue(own(Settings.lastPlace).startsWith("18:"))
    }

    @Test fun `an ayah that was asked for is highlighted`() {
        show { MushafReader(rememberNavController(), mushaf("madinah", verse = 261), listen) }
        wait("Al-Baqarah 2:255")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("From Al-Baqarah 2:255").fetchSemanticsNodes().isNotEmpty() }
        save("mushaf-madinah")
        compose.onNodeWithContentDescription("Surahs, juz and bookmarks").performClick()
        wait("Bookmarks")
        save("index")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-420dpi") fun `on its side the lines are larger`() {
        show { MushafReader(rememberNavController(), mushaf("16", 45), listen) }
        wait("Page 45 of 548")
        save("mushaf-wide")
    }

    @Test @Config(qualifiers = "w1000dp-h800dp-240dpi") fun `on a tablet's side the mushaf is an open book`() {
        show { CompositionLocalProvider(LocalSidebar provides Sidebar()) { MushafReader(rememberNavController(), mushaf("15", 294), listen) } }
        wait("Pages 293–294 of 610")
        // The page that was asked for stays the place, though it is the second of the two.
        compose.waitUntil(10_000) { own(Settings.mushafPage("15")) == 294 }
        save("mushaf-book")
        compose.onRoot().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.9f) }
        compose.waitUntil(10_000) { own(Settings.mushafPage("15")) == 295 }
        save("mushaf-book-next")
    }

    @Test @Config(qualifiers = "w1000dp-h800dp-240dpi") fun `on a tablet the surahs are cards in a grid`() {
        show { CompositionLocalProvider(LocalSidebar provides Sidebar()) { QuranScreen(rememberNavController(), QuranViewModel(SavedStateHandle(), quran, places)) } }
        wait("Al-Fatihah")
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        assertEquals(top("Al-Fatihah"), top("Ali 'Imran"), 1f)
        save("list-wide")
    }

    @Test fun `the player opens up, and the translations`() {
        show { FlowingReader(rememberNavController(), flowing(1, 1), listen, tajweed) }
        wait("translation of ayah 1,")
        compose.onNodeWithText("Mishary Rashid Alafasy").performClick()
        wait("Repeat")
        save("player")
    }

    @Test fun `offline recitations`() {
        val model = DownloadsViewModel(SavedStateHandle(mapOf("id" to 1002)), offline, photos, quran)
        show { DownloadsScreen(rememberNavController(), model) }
        wait("Download All Surahs")
        wait("1. Al-Fatihah")
        save("downloads")
    }

    @Test fun `the word heard is found in every script`() {
        val text = runBlocking { quran.text() }
        val madinah = runBlocking { MadinahSet(quran.madinah(), quran.layout(MushafKind.Madinah), fonts) }
        // 2:181 has a word that the reciters count with the one before it, in two of the scripts.
        val verse = text.verse(2, 181)!!
        val position = mutableIntStateOf(5)
        fun set(font: ArabicFont) = setAyah(verse, text, font, 30.sp, font.family(context.assets), madinah, null)
        for (font in ArabicFont.entries) set(font).let { ayah ->
            val heard = ayah.heard(5, text)!!
            assertTrue(QuranSearch.fold(ayah.text.substring(heard)).contains("فانما"))
            assertEquals(null, ayah.heard(0, text))
        }
        show { Column { for (font in ArabicFont.entries) AyahText(set(font), 30.sp, text, position) } }
        save("words")
    }

    @Test fun `the reciters and the translations to choose`() {
        show { TranslationSheet(listen) {} }
        wait("Read Aloud After Each Ayah")
        save("translations")
        compose.onAllNodesWithText("Fateh Muhammad Jalandhari")[0].performClick()
        assertEquals("Urdu", listen.player.listening()?.language)
    }

    @Test @Config(fontScale = 2f) fun `with the largest text`() {
        show { QuranScreen(rememberNavController(), QuranViewModel(SavedStateHandle(), quran, places)) }
        wait("Al-Fatihah")
        save("list-large")
    }
}
