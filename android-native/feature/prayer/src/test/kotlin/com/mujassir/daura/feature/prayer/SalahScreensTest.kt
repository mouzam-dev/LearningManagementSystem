package com.mujassir.daura.feature.prayer

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.prayer.PrayerBooks
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import com.mujassir.daura.core.data.settings.SupportLanguages
import com.mujassir.daura.core.design.DauraTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class SalahScreensTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val settings = AppSettings(PreferenceDataStoreFactory.create { File(context.cacheDir, "settings-${System.nanoTime()}.preferences_pb") }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val texts = PrayerBooks(ContentFiles(context))
    private val book = runBlocking { texts.salah() }
    private val model = SalahModel(Books(context, texts), settings, SupportLanguages(settings))
    private val opened = mutableListOf<Any>()

    private fun show(dark: Boolean = false, fontScale: Float = 1f, screen: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { DauraTheme(dark) { Surface { screen() } } }
    }
    private fun wait(text: String) = compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun save(name: String) {
        val folder = System.getenv("DAURA_PAGES") ?: return
        repeat(4) { compose.waitForIdle(); Thread.sleep(150); shadowOf(Looper.getMainLooper()).idle() }
        File(folder, "salah-$name.png").outputStream().use { compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun `the book and a chapter`() {
        settings[Settings.salahLanguage] = "en"
        show { SalahScreen({}, { opened += it }, model) }
        wait("Facing the Qiblah")
        save("book")
    }

    @Test fun `a chapter in Urdu`() {
        settings[Settings.salahLanguage] = "ur"
        show { SalahChapterScreen(4, {}, { opened += it }, model) }
        wait(book.chapter(4)!!.topics[1].name.ur)
        save("chapter-ur")
    }

    @Test fun `going on to the next lesson marks this one as read`() {
        settings[Settings.salahLanguage] = "en"
        show { SalahLessonScreen("24.2", {}, model) }
        wait(book.topic("24.2")!!.name.en)
        save("lesson-en")
        compose.onAllNodesWithText("Next Lesson").onFirst().performClick()
        compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); model.read.value.toString().isNotEmpty() }
        assertEquals("24.2", model.read.value.toString())
        compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); model.last.value == "24.3" || model.last.value > "24.2" }
    }

    @Test fun `a lesson with a picture, in Urdu, dark and large`() {
        settings[Settings.salahLanguage] = "ur"
        val topic = book.topics.first { topic -> topic.passages.any { it.picture != null } }
        show(dark = true, fontScale = 1.4f) { SalahLessonScreen(topic.id, {}, model) }
        wait(topic.name.ur)
        save("lesson-ur-dark-large")
    }

    @Test fun `the gallery in Roman Urdu`() {
        show { SalahLessonScreen(book.topics.first { it.isGallery }.id, {}, model) }
        wait("Lesson")
        save("gallery")
    }
}
