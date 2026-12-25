package com.mujassir.daura.feature.quran

import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.swipeUp
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import android.os.Looper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import com.mujassir.daura.recitemodel.ReciteModel
import com.mujassir.daura.core.content.quran.Script
import androidx.compose.ui.test.hasContentDescription
import com.mujassir.daura.core.audio.ListenSettings as LS
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
import com.mujassir.daura.core.content.quran.MushafLayout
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
        if (online && url.host == "quranenc.com") {
            val (key, surah) = url.pathSegments.takeLast(2)
            val rows = (1..runBlocking { quran.text() }.chapter(surah.toInt())!!.ayat).joinToString(",") { """{"aya":"$it","translation":" அல்லாஹ்[1] $key $it. ","footnotes":"[1] A note."}""" }
            return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("""{"result":[$rows]}""".toResponseBody()).build()
        }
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

    init { settings[LS.showTranslation] = true }

    /** A reader who says a word of the Qur'an with every piece of sound, from where they are expected to begin. */
    private inner class Reader : Hearing {
        override val model = MutableStateFlow(ReciteModel.State(ready = true))
        override val size = "41 MB"
        override fun download() { model.value = ReciteModel.State(ready = true) }
        override var isAllowed = true
        override val trouble = MutableSharedFlow<Any>()
        var isOpen = false
        /** What is said in place of the next word. */
        var next = 0
        private var words = 0
        private var asked = 0
        override suspend fun ayat(surah: Int) = quran.text().let { text -> text.chapter(surah)!!.let { (0 until it.ayat).map { ayah -> text.uthmani(it.firstVerse + ayah).size } } }
        override suspend fun begin(surah: Int, from: Int): Int { words = ayat(surah).sum(); next = from; return ++asked }
        override suspend fun feed(sound: ShortArray, id: Int) = Hearing.Place(next.coerceAtMost(words - 1), true, next >= words).also { next++ }
        override suspend fun open() { isOpen = true }
        /** Asked every 50 ms, there is a word in every 0.3 s. */
        override fun take() = if (isOpen && ++waited % 6 == 0) ShortArray(4_800) else null
        private var waited = 0
        override fun close() { isOpen = false }
    }
    private val reader = Reader()
    private val ear by lazy { ReadingEar(reader, settings) }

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
        show { FlowingReader(rememberNavController(), flowing(67, 1), listen, tajweed, ear) }
        wait("translation of ayah 1,")
        save("flowing")
        assertEquals("67:1", own(Settings.lastPlace))
        assertEquals("flowing", own(Settings.lastReader))
        assertEquals("The Sovereignty · Ayah 1", runBlocking { places.now() }!!.detail)
    }

    @Test fun `it opens at an ayah, in the Madinah words`() {
        show(dark = true, font = ArabicFont.Madinah) { FlowingReader(rememberNavController(), flowing(18, 60), listen, tajweed, ear) }
        wait("Ayah 60")
        wait("translation of ayah 60,")
        save("flowing-madinah")
        assertEquals("18:60", own(Settings.lastPlace))
    }

    @Test fun `one menu, with the view options and practice`() {
        show { FlowingReader(rememberNavController(), flowing(2, 1), listen, tajweed, ear) }
        wait("Al-Baqarah")
        compose.onNodeWithContentDescription("More").performClick()
        wait("Practice Hifz")
        compose.onAllNodesWithText("Reading Mode").assertCountEquals(0)
        save("menu")
        compose.onNodeWithText("View Options").performClick()
        compose.onNodeWithContentDescription("Arabic size").assertIsDisplayed()
        save("size")
    }

    @Test fun `the ayat start without numbers and translation, which the options bring`() {
        settings[LS.showTranslation] = LS.showTranslation.default
        show { FlowingReader(rememberNavController(), flowing(67, 1), listen, tajweed, ear) }
        wait("The Sovereignty")
        compose.onAllNodesWithContentDescription("Ayah 1").assertCountEquals(0)
        assertEquals(0, compose.onAllNodesWithText("translation of ayah 1,", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("View Options").performClick()
        compose.onNodeWithText("Roman Ayah Number").performClick()
        compose.onNodeWithText("Translation").performClick()
        wait("translation of ayah 1,")
        compose.onNodeWithContentDescription("Ayah 1").assertExists()
        save("options-new-line")
        // They are of no use in a running text.
        compose.onNodeWithText("Continuous").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Roman Ayah Number").fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("translation of ayah 1,", substring = true).fetchSemanticsNodes().isEmpty() }
        save("options-continuous")
        // The options stay open while the text is set anew.
        compose.onNodeWithText("View Options").assertIsDisplayed()
        settings[LS.arabicSize] = 34
        compose.waitForIdle()
        compose.onNodeWithText("View Options").assertIsDisplayed()
        assertEquals(true, settings[LS.continuous])
    }

    @Test fun `the running text keeps the ayah, and a touch finds one`() {
        settings[LS.continuous] = true
        settings[LS.lineHeight] = 1
        show { FlowingReader(rememberNavController(), flowing(2, 255), listen, tajweed, ear) }
        wait("Ayah 255")
        val word = runBlocking { quran.text() }.let { it.word(it.firstWord(it.verse(2, 255)!!) + 3) }
        compose.onAllNodes(hasContentDescription(word, substring = true))[0].performTouchInput { click(center) }
        wait("From Al-Baqarah 2:255")
        save("continuous")
        assertEquals("2:255", own(Settings.lastPlace))
        settings[LS.arabicSize] = 40
        settings[LS.lineHeight] = 4
        Thread.sleep(500)
        compose.waitForIdle()
        wait("Ayah 255")
        save("continuous-large")
        settings[LS.continuous] = false
        wait("translation of ayah 255,")
    }

    @Test fun `the running text in the Madinah words, coloured`() {
        settings[LS.continuous] = true
        tajweed.turn(true)
        show(dark = true, font = ArabicFont.Madinah) { FlowingReader(rememberNavController(), flowing(36, 1), listen, tajweed, ear) }
        compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("وَ", substring = true)).fetchSemanticsNodes().size > 3 }
        save("continuous-madinah")
    }

    @Test fun `the lines hold every word, and fit`() {
        val text = runBlocking { quran.text() }
        val madinah = runBlocking { quran.madinah() }
        for (font in ArabicFont.entries) for (surah in listOf(1, 2, 37, 112)) {
            val chapter = text.chapter(surah)!!
            val setting = FlowingSetting(font, 70f, 1000f, coloured = false, hasMadinah = true)
            val lines = setLines(chapter, text, madinah, font.typeface(context.assets), setting)
            val rows = FlowingRows(chapter, setting, lines)
            val words = lines.flatMap { it.words }
            val all = (chapter.firstVerse until chapter.firstVerse + chapter.ayat).sumOf { verse -> when (setting.script) {
                Script.IndoPak -> text.words(verse).size
                Script.Madinah -> (text.firstWord(verse)..text.lastWord(verse)).count { madinah.hafs(it).isNotEmpty() }
                Script.Uthmani -> text.uthmani(verse).size + 1
            } }
            assertEquals(all, words.size)
            for ((at, line) in lines.dropLast(1).withIndex())
                assertEquals("$font $surah line $at", 1000f, line.words.map { it.width }.sum() + line.gap * (line.words.size - 1), 1f)
            for (ayah in 2..chapter.ayat) {
                val verse = chapter.firstVerse + ayah - 1
                assertEquals("$font $surah:$ayah", true, lines[rows.rowOf(ayah) - 1].words.any { it.verse == verse && it.place == 1 })
            }
            for ((at, line) in lines.withIndex()) for (word in line.words) assertEquals("$font ${word.verse} ${word.place}", at + 1, rows.rowOf(word.verse, word.place))
        }
    }

    @Test fun `reading mode moves through the running text`() {
        settings[LS.continuous] = true
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed, ear) }
        wait("Al-Ikhlas")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Reading Mode").performClick()
        // The lines are set beside the clock of the test.
        repeat(100) { if (compose.onAllNodesWithContentDescription("Faster").fetchSemanticsNodes().isEmpty()) { Thread.sleep(50); compose.mainClock.advanceTimeByFrame() } }
        run(3)
        save("reading-continuous")
        repeat(7) { compose.onNodeWithContentDescription("Faster").performClick(); run(1) }
        run(25)
        assertEquals("113", own(Settings.lastPlace).substringBefore(':'))
    }

    /** Reading Mode from its button, with the clock moved by hand. */
    private fun read() {
        // The text is set anew once its letters are read; a tap in that moment is lost.
        repeat(15) { Thread.sleep(50); compose.waitForIdle() }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Reading Mode").performClick()
        run(3)
    }
    private val said get() = runBlocking { quran.text() }.let { text -> ear.reading.value.verse?.let(text::key) }

    @Test fun `reading mode follows the voice in place of a speed`() {
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed, ear) }
        wait("translation of ayah 1,")
        read()
        assertEquals("it is off until it is chosen", false, reader.isOpen)
        compose.onNodeWithContentDescription("Faster").assertExists()
        compose.onNodeWithContentDescription(HIGHLIGHT).performClick()
        run(2)
        assertEquals(true, reader.isOpen)
        assertEquals(true, settings[LS.readingMic])
        compose.onAllNodesWithContentDescription("Faster").assertCountEquals(0)
        save("mic-new-line")
        run(4)
        assertEquals("the next surah comes by itself", "113", said!!.substringBefore(':'))
        run(3)
        save("mic-next-surah")
        // The page went along.
        assertEquals("113", own(Settings.lastPlace).substringBefore(':'))
        // A tap closes the microphone, and the word stays marked.
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        assertEquals(false, reader.isOpen)
        val stopped = ear.reading.value
        run(2)
        assertEquals(stopped, ear.reading.value)
        compose.onNodeWithText(HIGHLIGHT).assertExists()
        save("mic-stopped")
        // Without it the page has a speed again.
        compose.onNodeWithContentDescription(HIGHLIGHT).performClick()
        run(1)
        assertEquals(false, settings[LS.readingMic])
        assertEquals(null, ear.reading.value.verse)
        compose.onNodeWithContentDescription("Faster").assertExists()
    }

    @Test fun `the voice is followed in the running text, coloured, and stops at the end of the Qur'an`() {
        settings[LS.continuous] = true
        settings[LS.readingMic] = true
        tajweed.turn(true)
        show { FlowingReader(rememberNavController(), flowing(113, 1), listen, tajweed, ear) }
        wait("Al-Falaq")
        read()
        run(2)
        save("mic-continuous")
        // Another setting of the text, as when the tablet is turned, does not end it.
        settings[LS.arabicSize] = 24
        run(28)
        assertEquals("114:6", said)
        assertEquals(false, reader.isOpen)
        compose.onNodeWithContentDescription("Close Reading Mode").assertExists()
    }

    @Test fun `the voice is followed over the mushaf's pages, and from where a finger moves them to`() {
        settings[LS.readingMic] = true
        show { MushafReader(rememberNavController(), mushaf("15", 604), listen, ear) }
        wait("Page 604 of 610")
        read()
        run(2)
        save("mic-mushaf")
        run(25)
        save("mic-mushaf-later")
        val text = runBlocking { quran.text() }
        assertEquals("98", said!!.substringBefore(':'))
        // The page was moved to another place: they are listened to from there.
        repeat(3) { compose.onRoot().performTouchInput { swipeUp() }; run(1) }
        run(3)
        assertEquals("$said", true, text.verse(said!!)!! > text.verse(100, 1)!!)
        assertEquals(true, reader.isOpen)
    }

    @Test fun `on a tablet reading mode hides the side list, and keeps running text`() {
        settings[LS.continuous] = true
        val sidebar = Sidebar(true)
        val model = flowing(2, 5)
        show {
            CompositionLocalProvider(LocalSidebar provides sidebar) {
                Row { if (sidebar.isShown) Spacer(Modifier.width(90.dp)); FlowingReader(rememberNavController(), model, listen, tajweed, ear) }
            }
        }
        wait("Ayah ")
        read()
        run(3)
        save("reading-tablet")
        compose.onNodeWithContentDescription("Faster").assertExists()
        assertEquals(false, sidebar.isShown)
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(true, sidebar.isShown)
        assertEquals("2", own(Settings.lastPlace).substringBefore(':'))
    }

    @Test fun `without the speech model or the microphone it says what to do`() {
        settings[LS.readingMic] = true
        reader.model.value = ReciteModel.State(ready = false)
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed, ear) }
        wait("Al-Ikhlas")
        read()
        compose.onNodeWithText("Download (41 MB)").assertExists()
        save("mic-download")
        assertEquals(false, reader.isOpen)
        compose.onNodeWithText("Download (41 MB)").performClick()
        run(3)
        assertEquals(true, reader.isOpen)
        ear.refused()
        run(1)
        compose.onNodeWithText("Open Settings").assertExists()
        compose.onNodeWithText("Turn Off").performClick()
        run(1)
        assertEquals(false, settings[LS.readingMic])
        compose.onNodeWithContentDescription("Faster").assertExists()
    }

    @Test fun `the menu turns the tajweed colours on and off`() {
        show { FlowingReader(rememberNavController(), flowing(2, 1), listen, tajweed, ear) }
        wait("Al-Baqarah")
        for (on in listOf(true, false)) {
            compose.onNodeWithContentDescription("More").performClick()
            compose.onNodeWithText("Tajweed Colours").performClick()
            compose.waitUntil(5_000) { settings[Settings.tajweed] == on }
        }
    }

    /** Lets the page move for a while: it asks for a new frame for ever, so the clock is moved by hand. */
    private fun run(seconds: Int) = repeat(seconds * 10) { compose.mainClock.advanceTimeBy(100); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(5) }

    @Test fun `reading mode moves up by itself, into the next surah`() {
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed, ear) }
        wait("translation of ayah 1,")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Reading Mode").performClick()
        run(3)
        compose.onAllNodesWithText("Mishary Rashid Alafasy").assertCountEquals(0)
        repeat(7) { compose.onNodeWithContentDescription("Faster").performClick(); run(1) }
        compose.onNodeWithContentDescription("Faster").assertIsNotEnabled()
        assertEquals(10, settings[LS.readingSpeed])
        compose.onAllNodesWithContentDescription("Close Reading Mode").assertCountEquals(0)
        run(7)
        assertEquals("113", own(Settings.lastPlace).substringBefore(':'))
        // A tap stops it, and shows the way out.
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        val stopped = own(Settings.lastPlace)
        run(5)
        assertEquals(stopped, own(Settings.lastPlace))
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        compose.mainClock.autoAdvance = true
        // The surah in the middle of the screen, which may have begun below the top.
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
        val surah = own(Settings.lastPlace).substringBefore(':')
        assertTrue(surah, surah in listOf("113", "114"))
        wait(if (surah == "113") "Al-Falaq" else "An-Nas")
    }

    @Test fun `opened to listen, a reader leaves the reading place until a finger moves the page`() {
        places.saveFlowing(18, 60)
        val model = FlowingViewModel(SavedStateHandle(mapOf("surah" to 2, "ayah" to 255, "listening" to true)), quran, texts, fonts, places)
        show { FlowingReader(rememberNavController(), model, listen, tajweed, ear) }
        wait("translation of ayah 255,")
        compose.waitForIdle()
        assertEquals("18:60", own(Settings.lastPlace))
        compose.onRoot().performTouchInput { swipe(center + Offset(0f, height * 0.2f), center - Offset(0f, height * 0.2f), 600) }
        compose.waitUntil(10_000) { own(Settings.lastPlace).startsWith("2:") }
    }

    @Test fun `reading goes on at the ayah that was heard last, while the page is still there`() {
        val text = runBlocking { quran.text() }
        val layout = runBlocking { quran.layout(MushafKind.Fifteen) }
        fun start(at: MushafLayout? = null) = places.start(text, at)?.let(text::key)
        assertEquals("nobody has read yet", null, start())
        places.saveFlowing(2, 255)
        assertEquals("2:255", start())
        places.saveHeard("2:257")
        assertEquals("2:257", start())
        places.saveFlowing(2, 100)
        assertEquals("2:100", start())
        places.savePage(MushafKind.Fifteen, 22, "2:142")
        assertEquals("the first that begins on the page", "2:142", start(layout))
        places.saveHeard("2:144")
        assertEquals("2:144", start(layout))
        places.savePage(MushafKind.Fifteen, 25, "2:165")
        assertEquals("2:165", start(layout))
    }

    @Test fun `continue reading opens reading mode at the ayah's first word`() {
        places.saveFlowing(2, 255)
        places.saveHeard("2:257")
        settings[LS.readingMic] = true
        val model = FlowingViewModel(SavedStateHandle(mapOf("reading" to true)), quran, texts, fonts, places)
        compose.mainClock.autoAdvance = false
        show { FlowingReader(rememberNavController(), model, listen, tajweed, ear) }
        repeat(20) { Thread.sleep(50); compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithContentDescription("Reading Mode").assertDoesNotExist()
        assertEquals("2:257", said)
        assertEquals(1, ear.reading.value.position)
        save("continue-reading")
        run(4)
        // Heard from there on, and kept.
        assertTrue(reader.isOpen)
        assertTrue(own(Settings.heardPlace).startsWith("2:25"))
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        run(2)
        compose.onNodeWithContentDescription("Reading Mode").assertExists()
    }

    @Test fun `continue reading in a mushaf marks the ayah on its page`() {
        places.savePage(MushafKind.Fifteen, 22, "2:142")
        places.saveHeard("2:144")
        val model = MushafViewModel(SavedStateHandle(mapOf("kind" to "15", "reading" to true)), quran, files, fonts, places)
        compose.mainClock.autoAdvance = false
        show { MushafReader(rememberNavController(), model, listen, ear) }
        // The mushaf's files are read first.
        repeat(50) { if (said == null) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle(); compose.mainClock.advanceTimeByFrame() } }
        run(1)
        assertEquals("2:144", said)
        save("continue-mushaf")
        // Without the microphone the page moves by itself, and the mark is only where it began.
        run(3)
        assertEquals("", own(Settings.heardPlace))
        assertEquals(22, own(Settings.mushafPage("15")))
    }

    @Test fun `a long press marks the ayah, and the app opens there again`() {
        places.saveFlowing(2, 255)
        val model = FlowingViewModel(SavedStateHandle(mapOf("reading" to true)), quran, texts, fonts, places)
        compose.mainClock.autoAdvance = false
        show { FlowingReader(rememberNavController(), model, listen, tajweed, ear) }
        repeat(20) { Thread.sleep(50); compose.mainClock.advanceTimeByFrame() }
        run(2)
        assertEquals(null, places.again())
        hold(0.6f)
        val mark = own(Settings.readingMark)
        assertTrue(mark, mark.matches(Regex("2:25\\d:\\d+:[12]")))
        assertEquals(mark, "$said:${ear.reading.value.position}:${ear.words.value}")
        save("mark-new-line")
        // The finger went up: that is no tap, and the page stands.
        compose.onNodeWithText("Marked. You will go on from here").assertExists()
        compose.onNodeWithContentDescription("Close Reading Mode").assertExists()
        assertEquals("flowing", places.again())
        places.saveFlowing(2, 280)
        assertEquals("however far the page has moved", mark.substringBeforeLast(":").substringBeforeLast(":"), runBlocking { quran.text() }.let { places.start(it)?.let(it::key) })
        run(2)
        hold(0.6f)
        assertEquals("", own(Settings.readingMark))
        assertEquals(null, places.again())
        // With the microphone it opens again too.
        settings[LS.readingMic] = true
        assertEquals("flowing", places.again())
        settings[LS.readingMic] = false
        hold(0.6f)
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        run(1)
        assertEquals("closed by hand", null, places.again())
    }

    @Test fun `a mark in running text`() {
        settings[LS.continuous] = true
        places.saveFlowing(2, 255)
        settings[Settings.readingMark.of(people.now.person)] = "2:256:9:2"
        places.setOpen(true)
        val model = FlowingViewModel(SavedStateHandle(mapOf("reading" to true)), quran, texts, fonts, places)
        compose.mainClock.autoAdvance = false
        show { FlowingReader(rememberNavController(), model, listen, tajweed, ear) }
        repeat(30) { Thread.sleep(50); compose.mainClock.advanceTimeByFrame() }
        assertEquals("2:256", said)
        assertEquals(9 to 2, ear.reading.value.position to ear.words.value)
        run(2)
        save("mark-running")
        run(3)
        save("mark-running-gone")
        hold(0.75f)
        assertTrue(own(Settings.readingMark), own(Settings.readingMark) > "2:256")
        save("mark-running-held")
    }

    @Test fun `a mark in a mushaf`() {
        places.savePage(MushafKind.Fifteen, 22, "2:142")
        settings[Settings.readingMark.of(people.now.person)] = "2:144:12:2"
        places.setOpen(true)
        val model = MushafViewModel(SavedStateHandle(mapOf("kind" to "15", "reading" to true)), quran, files, fonts, places)
        compose.mainClock.autoAdvance = false
        show { MushafReader(rememberNavController(), model, listen, ear) }
        repeat(50) { if (said == null) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle(); compose.mainClock.advanceTimeByFrame() } }
        run(2)
        assertEquals("2:144", said)
        save("mark-mushaf")
        compose.onRoot().performTouchInput { down(Offset(width * 0.6f, height * 0.58f)) }
        run(1)
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(500)
        assertTrue(own(Settings.readingMark), own(Settings.readingMark).startsWith("2:145:"))
        save("mark-mushaf-held")
    }

    /** A finger stays on the page, at a height. */
    private fun hold(height: Float) {
        compose.onRoot().performTouchInput { down(Offset(width * 0.6f, this.height * height)) }
        run(1)
        compose.onRoot().performTouchInput { up() }
        run(1)
    }

    @Test fun `opened to listen, a mushaf leaves its page`() {
        places.savePage(MushafKind.Fifteen, 293, "18:10")
        val model = MushafViewModel(SavedStateHandle(mapOf("kind" to "15", "page" to 0, "verse" to 0, "listening" to true)), quran, files, fonts, places)
        show { MushafReader(rememberNavController(), model, listen, ear) }
        wait("Page 1 of 610")
        compose.waitForIdle()
        assertEquals(293, own(Settings.mushafPage("15")))
        compose.onRoot().performTouchInput { swipe(center - Offset(width * 0.3f, 0f), center + Offset(width * 0.3f, 0f), 200) }
        compose.waitUntil(10_000) { own(Settings.mushafPage("15")) in 1..3 }
    }

    /** Deep in the longest ayah, which is longer than the screen. */
    @Test fun `closing reading mode leaves the page where it was`() {
        settings[LS.readingSpeed] = 1
        show { FlowingReader(rememberNavController(), flowing(2, 282), listen, tajweed, ear) }
        wait("translation of ayah 282,")
        fun end() = compose.onNodeWithText("translation of ayah 282,", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot().top.value
        val before = end()
        read()
        run(2)
        compose.onRoot().performTouchInput { swipe(center + Offset(0f, height * 0.3f), center - Offset(0f, height * 0.3f), 1_000) }
        run(1)
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        val stopped = end()
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("More").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        println("CLOSING $before $stopped ${end()}")
        assertTrue("$before $stopped", stopped < before - 200)
        // The same but for the bar at the top.
        assertTrue("$stopped ${end()}", end() - stopped in 0f..120f)
        assertEquals("2:282", own(Settings.lastPlace))
    }

    @Test fun `reading mode goes through the mushaf's pages, and the reader opens where it stopped`() {
        settings[LS.readingSpeed] = 10
        show { MushafReader(rememberNavController(), mushaf("15", 293), listen, ear) }
        wait("Page 293 of 610")
        save("read-button")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Reading Mode").performClick()
        run(30)
        compose.onRoot().performTouchInput { click(center) }
        run(1)
        val page = own(Settings.mushafPage("15"))
        assertTrue("$page", page in 294..296)
        compose.onNodeWithContentDescription("Close Reading Mode").performClick()
        compose.mainClock.autoAdvance = true
        wait("Page $page of 610")
        compose.waitForIdle()
        assertEquals(page, own(Settings.mushafPage("15")))
    }

    @Test fun `tajweed colours`() {
        tajweed.turn(true)
        show { FlowingReader(rememberNavController(), flowing(2, 1), listen, tajweed, ear) }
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
        show(dark = true, font = ArabicFont.Madinah, language = SupportLanguage.Urdu) { FlowingReader(rememberNavController(), flowing(2, 7), listen, tajweed, ear) }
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
        show { FlowingReader(rememberNavController(), flowing(112, 1), listen, tajweed, ear) }
        wait("The translation needs internet the first time.")
        save("flowing-offline")
    }

    @Test fun `the mushaf turns from the left, and keeps its page`() {
        show { MushafReader(rememberNavController(), mushaf("15", 293), listen, ear) }
        wait("Page 293 of 610")
        save("mushaf")
        compose.onRoot().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.9f) }
        compose.waitUntil(10_000) { own(Settings.mushafPage("15")) == 294 }
        save("mushaf-hidden")
        assertEquals("15", own(Settings.lastReader))
        assertTrue(own(Settings.lastPlace).startsWith("18:"))
    }

    @Test fun `an ayah that was asked for is highlighted`() {
        show { MushafReader(rememberNavController(), mushaf("madinah", verse = 261), listen, ear) }
        wait("Al-Baqarah 2:255")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("From Al-Baqarah 2:255").fetchSemanticsNodes().isNotEmpty() }
        save("mushaf-madinah")
        compose.onNodeWithContentDescription("Surahs, juz and bookmarks").performClick()
        wait("Bookmarks")
        save("index")
    }

    @Test @Config(qualifiers = "w891dp-h411dp-420dpi") fun `on its side the lines are larger`() {
        show { MushafReader(rememberNavController(), mushaf("16", 45), listen, ear) }
        wait("Page 45 of 548")
        save("mushaf-wide")
    }

    @Test @Config(qualifiers = "w1000dp-h800dp-240dpi") fun `on a tablet's side the mushaf is an open book`() {
        show { CompositionLocalProvider(LocalSidebar provides Sidebar()) { MushafReader(rememberNavController(), mushaf("15", 294), listen, ear) } }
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
        show { FlowingReader(rememberNavController(), flowing(1, 1), listen, tajweed, ear) }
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

    @Test fun `the Tamil translations`() {
        // From QuranEnc.com, without the numbers of its notes, and kept for reading offline.
        val omar = runBlocking { texts.surah(112, 9001) }
        assertEquals(listOf("அல்லாஹ் tamil_omar_brief 1.", "அல்லாஹ் tamil_omar_brief 4."), listOf(omar.first(), omar.last()))
        assertEquals(4, omar.size)
        // From Quran.com, like the others.
        assertTrue(runBlocking { texts.surah(112, 133) }.first().startsWith("This is the translation of ayah 1"))
        online = false
        assertEquals(omar, runBlocking { TranslationTexts(context, http, quran).surah(112, 9001) })
        show { TranslationSheet(listen) {} }
        wait("Read Aloud After Each Ayah")
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(androidx.compose.ui.test.hasText("Abdul Hameed Baqavi"))
        save("translations-tamil")
        compose.onNodeWithText("Recording from QuranEnc.com").assertExists()
        compose.onNodeWithText("Omar Sharif, abridged").performClick()
        assertEquals("Tamil", listen.player.listening()?.language)
    }

    @Test @Config(fontScale = 2f) fun `with the largest text`() {
        show { QuranScreen(rememberNavController(), QuranViewModel(SavedStateHandle(), quran, places)) }
        wait("Al-Fatihah")
        save("list-large")
    }
}
