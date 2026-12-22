package com.mujassir.daura.feature.family

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.db.DauraDatabase
import com.mujassir.daura.core.data.db.DocWriter
import com.mujassir.daura.core.data.family.*
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.EarlierContent
import com.mujassir.daura.core.design.LearningPlace
import com.mujassir.daura.core.design.QuizChoice
import com.mujassir.daura.core.design.Routes
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screens on the app's real stores, with nothing answering at the service's address. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h914dp-420dpi")
class ScreensTest {
    @get:Rule val screen = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(context, DauraDatabase::class.java).build()
    private val writer = DocWriter(db.docs(), scope)
    private val settings = AppSettings(PreferenceDataStoreFactory.create(scope = scope) { File.createTempFile("settings", ".preferences_pb").also { it.delete() } }, scope)
    private val people = People(db.docs(), writer, settings, db.prayers(), scope)
    private val recordings = Recordings(context)
    private val rows = LessonRows(db.docs(), scope)
    private val qaida = QaidaLessonStore(rows, writer, people, recordings, scope)
    private val quran = QuranLessonStore(rows, writer, people, recordings, scope)
    private val comments = FamilyComments(db.docs(), writer, people, scope)
    private val address = FamilyAddress("http://127.0.0.1:1/")
    private val api = FamilyApi(OkHttpClient(), address)
    private val vault = object : KeyVault { var key: String? = null; override fun read() = key; override fun write(key: String) { this.key = key }; override fun delete() { key = null } }
    private val session = FamilySession(vault, settings, people, db.sync(), address)
    private val merge = FamilyMerge(people, qaida, quran, comments, writer)
    private val sync = FamilySync(api, session, people, qaida, quran, comments, merge, db.docs(), db.sync(), writer, scope)
    private val messages = AppMessages()
    private val push = Push(context, session, api, scope)
    private val family = Family(api, session, sync, FamilyRecordings(api, session, sync, people, qaida, quran, recordings, db.sync(), DeviceMedia(context), { false }, context, scope), merge,
        messages, settings, object : DeviceName { override val name = "Test" }, push, scope)
    private val check = ScreenLockCheck(context, people, messages)

    private class Place(override val stage: Stage) : LearningPlace {
        val kept = mutableMapOf<UUID, String>()
        val quizzes = mutableListOf<QuizChoice>()
        override suspend fun beginning() = "1"
        override fun placed(child: UUID) = kept[child]
        override fun place(child: UUID, at: String) { kept[child] = at }
        @Composable override fun Picker(at: String, onPick: (String) -> Unit) = androidx.compose.material3.TextButton({ onPick("9") }) { Text("${stage.key} at $at") }
        @Composable override fun today(child: UUID) = "Page ${kept[child] ?: "1"}"
        override suspend fun before(child: Child) = if ((kept[child.id] ?: "1") == "1") null else EarlierContent("Before ${kept[child.id]}", "8 pages", 80, 20)
        override suspend fun makeQuiz(child: Child, choice: QuizChoice) { quizzes += choice }
    }
    private val places = Stage.entries.map(::Place)

    private fun model() = FamilyViewModel(people, family, comments, check, AlertAsk(push, FamilyAlerts(context, session, people)), push, places.toSet(), qaida, quran, context)
    private fun editor() = ChildEditorViewModel(people, family, places.toSet(), qaida, quran)

    @Before fun start() = runBlocking { session.start(); people.awaitLoaded(); qaida.awaitLoaded(); quran.awaitLoaded(); comments.awaitLoaded(); Unit }

    private fun child(name: String) = Child(name = name, age = 7).also(people::save)
    private suspend fun parent(consent: String? = "2026-12-22T10:00:00.000Z", devices: List<FamilyInfo.ConnectedDevice> = emptyList()) = session.enter("p_key", FamilyRole.Parent,
        FamilyInfo("owner", FamilyAccount("a", "sara@example.com", "Sara Khan"), FamilyInfo.Settings("f", consentAt = consent), listOf(FamilyInfo.Member("a", "owner", "Sara Khan", "sara@example.com", true), FamilyInfo.Member("b", "parent", "Omar")), devices))

    private fun show(name: String, content: @Composable () -> Unit) {
        screen.setContent { DauraTheme { androidx.compose.material3.Surface { content() } } }
        screen.waitForIdle()
        picture(name)
    }

    /** What a view model goes on with waits in the main looper, which only moves when told. */
    private fun until(condition: () -> Boolean) = screen.waitUntil(10_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); condition() }

    /** Kept with the test results, to look at. */
    private fun picture(name: String) {
        val folder = File("build/reports/screens").apply { mkdirs() }
        val view = (screen.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        screen.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(folder, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun accountSetupWithoutAnAccount() {
        child("Ali Khan"); child("Sara Khan")
        show("account-alone") { AccountSetupScreen({}, model()) {} }
        screen.onNodeWithText("This Is My Child’s Phone").assertExists()
        screen.onNodeWithText("Share With My Children").performClick()
        screen.onNodeWithText("This Is My Child’s Phone").assertDoesNotExist()
        assertTrue(people.now.sharing)
        assertFalse(people.now.locked)
        screen.onNodeWithText("Use Screen Lock").performClick()
        screen.onNodeWithText("Set a screen lock first").assertExists() // this phone has none
        assertFalse(people.now.locked)
    }

    @Test fun accountSetupOfASignedInParent() = runBlocking {
        val ali = child("Ali Khan")
        parent(devices = listOf(FamilyInfo.ConnectedDevice("d", ali.id.key, "Ali’s Pixel", "Android", "2026-12-03T10:00:00.000Z")))
        var opened: Any? = null
        show("account-parent") { AccountSetupScreen({}, model()) { opened = it } }
        screen.onNodeWithText("Own Android phone · Qaida").assertExists()
        screen.onNodeWithText("Omar").assertExists()
        screen.onNodeWithContentDescription("Remove Omar").performScrollTo().performClick()
        screen.onNodeWithText("Remove Omar?").assertExists()
        screen.onNodeWithText("Cancel").performClick()
        screen.onNodeWithText("Ali Khan").performScrollTo().performClick()
        assertEquals(ChildPage(ali.id.key), opened)
    }

    @Test fun aConnectedPhoneOffersNoWayToDisconnect() = runBlocking {
        val ali = child("Ali Khan")
        session.enter("d_key", FamilyRole.OwnDevice(ali.id), FamilyInfo("child", family = FamilyInfo.Settings(recordings = true)))
        show("account-child") { AccountSetupScreen({}, model()) {} }
        screen.onNodeWithText("This is Ali Khan’s phone").assertExists()
        screen.onAllNodesWithText("Disconnect", substring = true).assertCountEquals(0)
        screen.onNodeWithText("Add Child").assertDoesNotExist()
        Unit
    }

    @Test fun aChildsPage() = runBlocking {
        val ali = child("Ali Khan")
        val lesson = QaidaLessonPlan(child = ali.name, childID = ali.id, from = "a", to = "b").also { qaida.save(it) }
        qaida.add(QaidaAttempt(seconds = 300.0, items = listOf(QaidaItemOutcome("m", QaidaItemResult.Right, 1))), lesson.id)
        parent()
        var opened: Any? = null
        show("child-page") { ChildPageScreen(ali.id, {}, model()) { opened = it } }
        until { screen.onAllNodesWithText("Today: 5 min", substring = true).fetchSemanticsNodes().isNotEmpty() }
        picture("child-page")
        screen.onNodeWithText("Their Own Device").performScrollTo().performClick()
        assertEquals(ConnectDevice(ali.id.key), opened)
        screen.onNodeWithText("Remove Child").performScrollTo().performClick()
        screen.onNodeWithText("Remove Ali Khan?").assertExists()
        Unit
    }

    @Test fun addingAChildPastTheBeginningOffersAQuiz() {
        var quiz: Routes.EarlierQuiz? = null
        val model = editor()
        val again = StateRestorationTester(screen)
        again.setContent { DauraTheme { ChildEditorScreen(null, {}, model) { quiz = it } } }
        screen.onNodeWithText("Add").assertIsNotEnabled()
        screen.onNode(hasSetTextAction() and hasText("Full name")).performTextInput("Omar Khan")
        screen.onNodeWithText("Practice Hifz").performScrollTo().performClick()
        until { screen.onAllNodesWithText("hifz at 1").fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("hifz at 1").performScrollTo().performClick()
        // Turning the phone, or Android stopping the app, loses nothing.
        again.emulateSavedInstanceStateRestore()
        picture("child-editor")
        screen.onNodeWithText("hifz at 9").assertExists()
        screen.onNodeWithText("Add").assertIsEnabled().performClick()
        until { quiz != null }
        val omar = people.now.all.single()
        assertEquals(listOf(Stage.Qaida, Stage.Hifz), omar.places)
        assertEquals("a new child is placed even at the beginning", "1", places[0].kept[omar.id])
        assertEquals("9", places[2].kept[omar.id])
        assertEquals(Routes.EarlierQuiz(omar.id.key, "hifz"), quiz)
    }

    @Test fun savingAChildUnchangedPlacesNothing() {
        val ali = child("Ali Khan")
        var closed = false
        show("child-edit") { ChildEditorScreen(ali.id, { closed = true }, editor()) {} }
        until { screen.onAllNodesWithText("qaida at 1").fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("Save").performClick()
        until { closed }
        assertTrue(places.all { it.kept.isEmpty() })
    }

    @Test fun theQuizOffer() {
        val ali = child("Ali Khan")
        places[0].kept[ali.id] = "9"
        var done = false
        val model = EarlierQuizViewModel(people, places.toSet())
        show("earlier-quiz") { EarlierQuizScreen(ali.id, "qaida,hifz", model) { done = true } }
        until { screen.onAllNodesWithText("Before 9").fetchSemanticsNodes().isNotEmpty() }
        picture("earlier-quiz")
        screen.onNodeWithContentDescription("Ask at least: more").performScrollTo().performClick()
        screen.onNodeWithText("Due date").performScrollTo().performClick()
        screen.onNodeWithText("Require camera").performScrollTo().performClick()
        screen.onNodeWithText("Make Quiz").performClick()
        until { done }
        val quiz = places[0].quizzes.single()
        assertEquals(listOf(21, 0.7, 2, false), listOf(quiz.ask, quiz.minimum, quiz.retries, quiz.camera))
        assertEquals(java.time.LocalDate.now(), quiz.due!!.day())
    }

    @Test fun consentIsNeededBeforeAnythingIsShared() = runBlocking {
        parent(consent = null)
        show("consent") { SignInScreen(null, {}, {}, model()) {} }
        screen.onNodeWithText("Agree and Continue").performScrollTo().assertIsNotEnabled()
        screen.onNodeWithText("I am the parent", substring = true).performScrollTo().performClick()
        screen.onNodeWithText("Agree and Continue").assertIsEnabled()
        screen.onNodeWithText("I Have a Code From Another Parent").assertExists()
        Unit
    }

    @Test fun connectingWithACode() {
        val model = model()
        show("pair") { PairScreen("", {}, model) {} }
        screen.onNode(hasSetTextAction()).performScrollTo().performTextInput("abcd 2345")
        until { model.problem != null }
        assertEquals("No connection. Check the internet and try again.", model.problem)
        screen.onNodeWithText("Try Again").assertExists()
    }

    @Test fun aLinkWaitsForAYes() {
        val model = model()
        show("pair-link") { PairScreen("ABCD2345", {}, model) {} }
        screen.onNodeWithText("Make this phone your child’s?").assertExists()
        assertEquals(null, model.busy)
    }

    @Test fun theProfileScreen() {
        val ali = child("Ali Khan"); child("Sara")
        people.share(); people.choose()
        show("profiles") { ProfilesScreen(model()) }
        screen.onNodeWithText("Myself - Parent").assertExists()
        screen.onNodeWithText("Ali Khan").performClick()
        assertEquals(ali.id, people.now.only)
    }

    @Test fun commentsAreReadOnlyInAChildsProfile() = runBlocking {
        val ali = child("Ali Khan")
        val attempt = UUID.randomUUID()
        parent()
        val parts = Parts(people, session, comments)
        show("comments") { Column { parts.Comments(attempt, ali.id, Modifier); parts.ProfileSection(Modifier); parts.SwitchProfileButton() } }
        screen.onNode(hasSetTextAction()).performTextInput("Well read!")
        screen.onNodeWithContentDescription("Send").performClick()
        screen.onNodeWithText("Well read!").assertExists()
        screen.onNodeWithContentDescription("Delete comment").performClick()
        screen.onNodeWithText("Undo").performClick()
        screen.onNodeWithText("Well read!").assertExists()
        people.share(); people.open(ali)
        screen.waitForIdle()
        picture("comments")
        screen.onNodeWithText("From Your Parent").assertExists()
        screen.onAllNodesWithText("Write a comment").assertCountEquals(0)
        Unit
    }

    @Test fun alertsAndData() = runBlocking {
        parent()
        show("alerts") { AlertsScreen({}, model()) }
        screen.onNodeWithText("Sync Video Recording").performScrollTo().performClick()
        screen.onNodeWithText("Sync your child’s videos?").assertExists()
        Unit
    }
}
