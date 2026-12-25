package com.mujassir.daura.feature.ask

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.compose.material3.Surface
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
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.arabic.ArabicContent
import com.mujassir.daura.core.content.hadith.HadithLibrary
import com.mujassir.daura.core.content.prayer.PrayerBooks
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.TranslationTexts
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.net.Downloader
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.Routes
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class AskTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = MockWebServer()
    private val asked = mutableListOf<String>()
    private val searched = mutableListOf<String>()
    /** The hadith sent for the AI to choose from, and what it chooses. */
    private val offered = mutableListOf<String>()
    private var choice: (String) -> MockResponse = { MockResponse(500) }
    private val sample = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "core/content/src/test/hadith-sample.db") }.first { it.exists() }
    private val hadith by lazy { HadithLibrary(context, Downloader(http), scope, server.url("/books.db").toString(), MessageDigest.getInstance("SHA-256").digest(sample.readBytes()).joinToString("") { "%02x".format(it) }) }
    private fun getBooks() { hadith.prepare(); wait { hadith.state.value.canSearch } }
    /** What the search service answers; the words search finds Ash-Sharh. */
    private var answer: (String) -> MockResponse = { MockResponse(500) }

    private val http = OkHttpClient.Builder().addInterceptor { if (it.request().url.port == server.port) it.proceed(it.request()) else throw IOException("No internet") }.build()
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, scope)
    private val people = People(db.docs(), DocWriter(db.docs(), scope), settings, db.prayers(), scope)
    private val files = ContentFiles(context)
    private val quran = QuranContent(files, scope)
    private val books = PrayerBooks(files)
    private val arabic = ArabicContent(files)
    private val ear = object : SpeechEar {
        override val exists = true
        var onText: (String, Boolean) -> Unit = { _, _ -> }
        var onProblem: (Int) -> Unit = {}
        var language = ""
        override fun start(language: String, onText: (String, Boolean) -> Unit, onProblem: (Int) -> Unit) { this.language = language; this.onText = onText; this.onProblem = onProblem }
        override fun stop() {}
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = if (request.url.encodedPath == "/v1/ask") request.body!!.utf8().let { asked += it; answer(it) } else if (request.url.encodedPath == "/v1/hadith") request.body!!.utf8().let { offered += it; choice(it) } else if (request.url.encodedPath == "/books.db") MockResponse.Builder().body(okio.Buffer().write(sample.readBytes())).build() else {
                searched += request.url.queryParameter("q")!!
                MockResponse(body = """{"quran":[{"surah":94,"ayah":5,"text":"x"}],"hadith":[]}""")
            }
        }
        server.start()
        people.start(FamilyRole.None, emptySet(), null)
        runBlocking { people.awaitLoaded() }
    }
    @After fun stop() = server.close()

    private fun reply(vararg places: String, more: Boolean = false, broad: Boolean = false, count: Boolean = false) =
        MockResponse(body = """{"places":[${places.joinToString { "\"$it\"" }}],"more":$more,"broad":$broad,"count":$count}""")
    private fun service() = AskService(http, settings, server.url("/").toString(), server.url("/api/library/search").toString())
    private val model by lazy { AskModel(service(), AskVoice(ear), quran, books, arabic, TranslationTexts(context, http, quran), people, settings, hadith, SupportLanguages(settings)) }
    private val library by lazy { runBlocking { val course = arabic.course(); val lessons = course.units.associate { it.id to arabic.lessons(it.id) }; AskLibrary(quran.text(), books.duas(), books.salah(), course) { lessons.getValue(it) } } }
    private fun wait(until: () -> Boolean) = compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); until() }
    private fun search(question: String): AskModel.State { model.search(question); wait { !model.state.value.isSearching }; return model.state.value }
    private fun ids(places: List<AskPlace>) = places.map { it.id }
    private fun find(question: String) = ids(library.find(question, AskLibrary.Part.entries.toSet()))

    // On the phone

    @Test fun `the app has every place the service can name`() {
        val list = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "search/src/contents.json") }.first { it.exists() }
        val ids = Json.parseToJsonElement(list.readText()).jsonObject.getValue("places").jsonArray.map { it.jsonArray[0].jsonPrimitive.content }
        assertTrue(ids.size > 300)
        for (id in ids) {
            val place = AskPlace.of(id)
            assertEquals(id, place?.id)
            assertTrue(id, library.has(place!!))
            route(place, library)
        }
        for (wrong in listOf("", "quran", "quran:2", "quran:2:x", "quran:2:3:4", "hadith:1", "salah:x", "qaida:")) assertNull(wrong, AskPlace.of(wrong))
        for (missing in listOf("quran:115:1", "quran:1:8", "dua:none", "salah:12", "salah:1:99-1", "arabic:b9u01", "arabic:b1u01:99", "qaida:28")) assertFalse(missing, library.has(AskPlace.of(missing)!!))
    }

    @Test fun `places open at the exact screen`() {
        assertEquals(Routes.FlowingReader(2, 255), route(AskPlace.Ayah(2, 255), library))
        assertEquals(Routes.SalahLesson("24.2"), route(AskPlace.Salah(4, "24-5"), library))
        assertEquals(Routes.SalahChapter(4), route(AskPlace.Salah(4), library))
        // A chapter of one lesson opens it.
        assertEquals(Routes.SalahLesson(books.salahNow!!.chapter(2)!!.topics.single().id), route(AskPlace.Salah(2), library))
        assertEquals(Routes.ArabicLesson("b1u01", 2), route(AskPlace.Arabic("b1u01", 2), library))
        assertEquals(Routes.QaidaPage(com.mujassir.daura.core.content.qaida.QaidaBook.lessons[2].page), route(AskPlace.Qaida(3), library))
    }

    @Test fun `an ayah by its number or its words`() {
        assertEquals(listOf("quran:2:255"), ids(library.exact(" 2:255 ")))
        assertEquals(listOf("quran:2:255"), ids(library.exact("٢:٢٥٥")))
        assertEquals(emptyList<String>(), ids(library.exact("2:999")))
        assertEquals("quran:112:1", ids(library.exact("قل هو الله أحد")).first())
        assertEquals("quran:2:255", ids(library.exact("الله لا إله إلا هو الحي القيوم لا تأخذه سنة ولا نوم")).first())
        assertEquals(emptyList<String>(), ids(library.exact("Where is patience in the Quran")))
    }

    @Test fun `places by words, in four languages`() {
        assertTrue(find("safar ki dua").toString(), find("safar ki dua").first().startsWith("dua:"))
        assertEquals("quran:36:1", find("surah yasin").first())
        assertEquals("quran:18:1", find("surah kahf").first())
        assertTrue(find("نماز میں رکوع").toString(), find("نماز میں رکوع").any { it.startsWith("salah:") })
        assertTrue(find("Learn Arabic for shopping").toString(), find("Learn Arabic for shopping").any { it.startsWith("arabic:") })
        assertTrue(find("tanween").toString(), find("tanween").any { it.startsWith("qaida:") })
        assertEquals(emptyList<String>(), find("what is the"))
        assertEquals(emptyList<String>(), find("xyzzy plugh"))
        assertEquals("patience", AskLibrary.subject("Where does the Qur'an speak about patience?"))
        // Two headings in one lesson of the prayer book are one place.
        assertEquals(1, library.known(listOf(AskPlace.Salah(4, "24-5"), AskPlace.Salah(4, "24-5"), AskPlace.Ayah(115, 1))).size)
    }

    // With the service

    @Test fun `a question, its follow-up, and more places`() {
        model.allow(true)
        wait { model.permission.value == AskPermission.Allowed }
        answer = { reply("quran:2:153", "quran:999:1", "dua:none", more = true) }
        val first = search("patience")
        assertEquals(listOf("quran:2:153"), ids(first.places))
        assertNull(first.note)
        assertTrue(first.hasMore && first.canFollowUp)
        val sent = Json.parseToJsonElement(asked.last()).jsonObject
        assertEquals("patience", sent.getValue("question").jsonPrimitive.content)
        assertTrue(Regex("[0-9A-Fa-f-]{36}").matches(sent.getValue("device").jsonPrimitive.content))
        assertEquals(setOf("question", "device", "earlier", "shown", "hadith"), sent.keys)
        assertEquals(0, sent.getValue("earlier").jsonArray.size)

        answer = { reply("quran:2:153", "quran:3:200", more = false) }
        model.addMore()
        wait { !model.state.value.isAdding }
        assertEquals(listOf("quran:2:153", "quran:3:200"), ids(model.state.value.places))
        assertFalse(model.state.value.hasMore)
        assertTrue(""""shown":["quran:2:153"]""" in asked.last())

        answer = { reply("quran:16:127") }
        search("and in hardship?")
        assertTrue(asked.last(), """"earlier":[{"question":"patience","places":["quran:2:153","quran:3:200"]}]""" in asked.last())
        // The same number for every question of this phone.
        assertEquals(sent.getValue("device"), Json.parseToJsonElement(asked.last()).jsonObject.getValue("device"))
        // An ayah's number needs nobody else.
        val before = asked.size
        assertEquals(listOf("quran:2:255"), ids(search("2:255").places))
        assertEquals(before, asked.size)
        model.clear()
        search("charity")
        assertTrue(""""earlier":[]""" in asked.last())
    }

    @Test fun `what is said when the AI cannot help`() {
        model.allow(true)
        wait { model.permission.value == AskPermission.Allowed }
        answer = { reply() }
        assertEquals(AskModel.Note.NotFound, search("weather in Karachi").note)
        answer = { reply(broad = true) }
        assertEquals(AskModel.Note.Broad, search("Islam").note)
        answer = { reply(count = true) }
        assertEquals(AskModel.Note.Count, search("How often is Musa named?").note)
        answer = { MockResponse(429) }
        search("safar ki dua").let { assertEquals(AskModel.Note.Limit, it.note); assertTrue(it.places.isNotEmpty()) }
        answer = { MockResponse(body = "<html>") }
        assertEquals(AskModel.Note.Unreachable, search("safar ki dua").note)
        // A question asked over another one: the first shows nothing any more.
        answer = { if ("safar" in it) MockResponse.Builder().body("""{"places":["qaida:1"],"more":false,"broad":false,"count":false}""").headersDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS).build() else reply("quran:2:153") }
        model.search("safar")
        wait { asked.last().contains("safar") }
        assertEquals(listOf("quran:2:153"), ids(search("patience").places))
        Thread.sleep(400); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals(listOf("quran:2:153"), ids(model.state.value.places))
        answer = { MockResponse(body = "<html>") }
        search("safar ki dua")
        assertTrue(message(model.state.value, false)!!.endsWith("These match your words."))
    }

    @Test fun `hadith from the books on the phone, chosen by the AI`() {
        model.allow(true)
        wait { model.permission.value == AskPermission.Allowed }
        fun words(vararg words: String) = MockResponse(body = """{"places":[],"more":false,"broad":false,"count":false,"words":[${words.joinToString { "\"$it\"" }}]}""")
        // Without the books the service is not asked for words, and none it sends are used.
        answer = { reply() }
        assertEquals(AskModel.Note.NotFound, search("hadith on intention").note)
        assertTrue(""""hadith":false""" in asked.last())
        getBooks()

        answer = { words("intention", "deeds intentions") }
        // It can only choose from what it was sent.
        choice = { MockResponse(body = """{"places":["hadith:bukhari:1","hadith:bukhari:9999"]}""") }
        model.search("hadith on intention")
        wait { model.state.value.hadith.isNotEmpty() }
        val state = model.state.value
        assertEquals(listOf("Bukhari 1"), state.hadith.map { it.name })
        assertNull(state.note)
        assertTrue(state.wantsHadith && state.canFollowUp && !state.isFindingHadith)
        assertTrue(""""hadith":true""" in asked.last() && "hadith:bukhari:1" in offered.last())

        show()
        compose.onNodeWithText("Bukhari 1").assertExists()
        save("hadith")
        compose.onNodeWithText("Bukhari 1").performClick()
        assertEquals(Routes.HadithChapter(1, state.hadith[0].id), opened.last())
        search("and more")
        assertTrue(asked.last(), """"places":["hadith:bukhari:1"]""" in asked.last())

        // When the AI does not answer the second time, the best by words.
        choice = { MockResponse(500) }
        model.search("intention")
        wait { model.state.value.hadith.isNotEmpty() }
        assertTrue(model.state.value.hadith.size <= 3)
        // A hadith by its number needs nobody.
        val before = asked.size
        search("Bukhari 2")
        assertEquals(listOf("Bukhari 2"), model.state.value.hadith.map { it.name })
        assertEquals(before, asked.size)
        // Without the AI, by its words.
        model.allow(false)
        wait { model.permission.value == AskPermission.Declined }
        search("hadith intentions")
        assertTrue(model.state.value.hadith.isNotEmpty())
        assertEquals(before, asked.size)
    }

    @Test fun `a child gets no hadith`() {
        getBooks()
        val child = Child(name = "Ali", age = 7).withPlaces(setOf(Stage.Nazra))
        people.save(child); people.share(); people.open(child)
        wait { model.isChild.value }
        search("Bukhari 1")
        assertTrue(model.state.value.hadith.isEmpty())
        show()
        compose.onAllNodesWithText("download the six books", substring = true).assertCountEquals(0)
    }

    @Test fun `without the AI only the words go to the library`() {
        val found = search("Where does the Qur'an speak about hardship?")
        assertEquals(AskModel.Note.ByWords, found.note)
        assertTrue("quran:94:5" in ids(found.places))
        assertEquals(listOf("hardship"), searched)
        assertTrue(asked.isEmpty())
        assertFalse(found.canFollowUp)
    }

    @Test fun `a child finds only what was chosen, and nothing leaves the phone`() {
        model.allow(true)
        val child = Child(name = "Ali", age = 7).withPlaces(setOf(Stage.Qaida))
        people.save(child); people.share(); people.open(child)
        wait { model.isChild.value }
        assertTrue(search("tanween").places.all { it is AskPlace.Qaida } && model.state.value.places.isNotEmpty())
        assertEquals(emptyList<AskPlace>(), search("safar ki dua").places)
        assertEquals(AskModel.Note.NotFound, model.state.value.note)
        assertEquals(emptyList<AskPlace>(), search("2:255").places)
        assertTrue(asked.isEmpty() && searched.isEmpty())
        show()
        compose.onNodeWithText("Nothing found").assertExists()
        save("child")
        compose.onAllNodesWithText("Use AI").assertCountEquals(0)
        // The phone's speech recognition may send the sound away, so a child only types.
        compose.onAllNodesWithContentDescription("Ask by voice").assertCountEquals(0)
        model.speak()
        assertFalse(model.voice.state.value.isListening)
        assertEquals("", ear.language)
        people.openMyself()
        wait { !model.isChild.value }
        compose.onNodeWithContentDescription("Ask by voice").assertExists()
        model.speak(AskVoice.Language.Urdu)
        assertEquals("ur-PK", ear.language)
    }

    @Test fun `asking by voice`() {
        val voice = AskVoice(ear)
        voice.start(AskVoice.Language.Urdu)
        assertEquals("ur-PK", ear.language)
        ear.onText("safar", false); ear.onText("safar ki dua", true)
        assertEquals(AskVoice.State(false, "safar ki dua"), voice.state.value)
        voice.start(AskVoice.Language.English)
        ear.onProblem(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        assertEquals("English could not be heard on this phone. You can type your question.", voice.state.value.problem)
        // Silence after some words is the end of the question.
        voice.start(AskVoice.Language.English)
        ear.onText("patience", false); ear.onProblem(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(AskVoice.State(false, "patience"), voice.state.value)
    }

    // The screen

    private val opened = mutableListOf<Any>()
    private fun show(dark: Boolean = false, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { DauraTheme(dark) { Surface { AskScreen({ opened += it }, model) } } }
    }
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        compose.waitForIdle()
        File(folder, "ask-$name.png").outputStream().use { compose.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `it asks before the first question is sent`() {
        answer = { reply("quran:2:153", "dua:in-the-morning", "salah:4:24-5", "arabic:b1u01:2", "qaida:3", more = true) }
        show()
        save("welcome")
        compose.onNode(hasSetTextAction()).performTextInput("patience in hardship")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithText("Use AI to search?").assertExists()
        assertTrue(asked.isEmpty())
        save("permission")
        compose.onNodeWithText("Allow").performClick()
        wait { model.state.value.places.isNotEmpty() }
        assertEquals(1, asked.size)
        save("results")
        compose.onNodeWithText("Al-Baqarah", substring = true).performClick()
        assertEquals(Routes.FlowingReader(2, 153), opened.last())
        compose.onNodeWithText("Start Over").performClick()
        compose.onNodeWithText("Ask in your own words").assertExists()
    }

    @Test fun `not found, dark, with large text`() {
        model.allow(true)
        wait { model.permission.value == AskPermission.Allowed }
        answer = { reply() }
        search("weather in Karachi")
        show(dark = true, fontScale = 1.6f)
        compose.onNodeWithText("Sorry, I can't help with that yet").assertExists()
        save("not-found-dark-large")
    }
}
