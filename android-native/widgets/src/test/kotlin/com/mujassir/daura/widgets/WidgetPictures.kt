package com.mujassir.daura.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.data.reading.DailyVerse
import com.mujassir.daura.core.data.settings.SupportLanguage
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws every layout as a home screen would, and checks that nothing is cut. With `DAURA_PICTURES` set to a folder it also
 * writes them there, which is how `widget_preview_*.png` are made.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPictures {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val folder = System.getenv("DAURA_PICTURES")?.let(::File)

    private class Frame<T : Any>(val widget: DauraWidget<T>, val shown: Shown<T>) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { widget.Paper(shown, 0) }
    }

    private fun <T : Any> draw(name: String, widget: DauraWidget<T>, shown: Shown<T>, size: DpSize): View {
        val views = runBlocking { Frame(widget, shown).compose(context, size = size) }
        val density = context.resources.displayMetrics.density
        val width = (size.width.value * density).toInt()
        val height = (size.height.value * density).toInt()
        val view = views.apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        folder?.run { mkdirs(); File(this, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return view
    }

    private fun views(view: View): List<View> = if (view is ViewGroup) listOf(view) + (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else listOf(view)

    private val cut = mutableListOf<String>()

    /** Every text is as tall as it wants to be, and inside its widget. */
    private fun check(name: String, root: View) {
        for (text in views(root).filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }) {
            var top = 0
            var at: View = text
            while (at !== root) { top += at.top; at = at.parent as View }
            val wanted = text.layout?.height ?: 0
            if (!(top >= 0 && text.height > 0 && wanted <= text.height + 1 && top + text.height <= root.height)) cut += "$name: “${text.text}” is cut: $top + ${text.height} in ${root.height}, wants $wanted"
        }
    }

    private val sizes = listOf(
        DpSize(110.dp, 60.dp), DpSize(160.dp, 80.dp), DpSize(110.dp, 110.dp), DpSize(165.dp, 185.dp), DpSize(165.dp, 380.dp),
        DpSize(250.dp, 110.dp), DpSize(340.dp, 84.dp), DpSize(340.dp, 185.dp), DpSize(340.dp, 380.dp),
    )

    private fun all(suffix: String) {
        for (size in sizes) {
            val at = "${size.width.value.toInt()}x${size.height.value.toInt()}$suffix"
            fun <T : Any> one(name: String, widget: DauraWidget<T>, content: T) = "$name-$at".let { check(it, draw(it, widget, Shown.Of(content), size)) }
            one("prayer", PrayerTimesWidget, Samples.prayer.copy(isTomorrow = size.width == 340.dp, at = Instant.now().plusSeconds(5_900)))
            one("tracker", SalahTrackerWidget, Samples.tracker.copy(isLastNight = true))
            one("quran", QuranWidget, Samples.quran)
            one("learning", LearningWidget, Samples.learning)
            one("verse", VerseWidget, Samples.verse)
            one("qibla", QiblaWidget, Samples.qibla)
            "choose-$at".let { check(it, draw(it, SalahTrackerWidget, Shown.Choose, size)) }
        }
        assertEquals("", cut.joinToString("\n"))
    }

    @Test fun light() = all("")
    @Test @Config(qualifiers = "+night") fun dark() = all("-dark")
    @Test fun largeText() { RuntimeEnvironment.setFontScale(2f); all("-large") }

    /** Every verse at every size: one translation, in Urdu, and each picture whole and inside the widget. */
    private fun urdu(suffix: String) {
        for (size in sizes) DailyVerse.all.forEachIndexed { index, verse ->
            val name = "verse-urdu-$index-${size.width.value.toInt()}x${size.height.value.toInt()}$suffix"
            val root = draw(name, VerseWidget, Shown.Of(VerseView(verse, "indopak", SupportLanguage.Urdu)), size)
            check(name, root)
            val pictures = views(root).filterIsInstance<ImageView>().filter { it.contentDescription != null }
            assertEquals(name, 1, pictures.count { it.contentDescription == verse.urdu })
            assertTrue(name, pictures.all { it.contentDescription in listOf(verse.arabic, verse.urdu, verse.urduReference) })
            for (text in views(root).filterIsInstance<TextView>()) assertEquals(name, "Verse of the day", text.text.toString())
            for (picture in pictures) {
                var top = 0
                var at: View = picture
                while (at !== root) { top += at.top; at = at.parent as View }
                if (!(picture.height > 0 && picture.width > 0 && top >= 0 && top + picture.height <= root.height)) cut += "$name: “${picture.contentDescription}” is cut: $top + ${picture.height} in ${root.height}"
            }
        }
        assertEquals("", cut.joinToString("\n"))
    }

    @Test fun urdu() = urdu("")
    @Test fun urduLargeText() { RuntimeEnvironment.setFontScale(2f); urdu("-large") }

    @Test fun previews() {
        for (kind in WidgetKind.entries) {
            val name = kind.name.lowercase()
            fun <T : Any> one(widget: DauraWidget<T>, content: T, size: DpSize) = draw("widget_preview_$name", widget, Shown.Of(content), size)
            when (kind) {
                WidgetKind.Prayer -> one(PrayerTimesWidget, Samples.prayer, DpSize(320.dp, 180.dp))
                WidgetKind.Tracker -> one(SalahTrackerWidget, Samples.tracker, DpSize(320.dp, 170.dp))
                WidgetKind.Quran -> one(QuranWidget, Samples.quran, DpSize(320.dp, 110.dp))
                WidgetKind.Learning -> one(LearningWidget, Samples.learning, DpSize(320.dp, 160.dp))
                WidgetKind.Verse -> one(VerseWidget, Samples.verse, DpSize(320.dp, 180.dp))
                WidgetKind.Qibla -> one(QiblaWidget, Samples.qibla, DpSize(160.dp, 160.dp))
            }
        }
    }

    /** Glance puts the tap on a view around the one that speaks. */
    @Test fun `ticks speak, and only those that can be ticked are buttons of their own`() {
        val root = draw("spoken", SalahTrackerWidget, Shown.Of(Samples.tracker), DpSize(340.dp, 185.dp))
        assertEquals("Prayer tracker: 2 of 5 prayed, 6 days streak", views(root).firstNotNullOf { it.contentDescription })
        val ticks = views(root).filter { it.contentDescription?.contains(", ") == true }.drop(1)
        assertEquals(listOf("Fajr, Prayed", "Dhuhr, Prayed", "Asr, Not time yet", "Maghrib, Not time yet", "Isha, Not time yet"), ticks.map { it.contentDescription.toString() })
        assertEquals(listOf(true, true, false, false, false), ticks.map { it.hasOnClickListeners() || (it.parent as View).hasOnClickListeners() })
    }

    @Test fun `the countdown runs down to the prayer`() {
        val root = draw("countdown", PrayerTimesWidget, Shown.Of(Samples.prayer.copy(at = Instant.now().plusSeconds(5_900))), DpSize(165.dp, 185.dp))
        val clock = views(root).filterIsInstance<Chronometer>().single()
        assertTrue(clock.isCountDown)
        assertEquals(5_900.0, (clock.base - android.os.SystemClock.elapsedRealtime()) / 1000.0, 30.0)
    }
}
