package com.mujassir.daura.feature.practice

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.data.lessons.LearningCard
import com.mujassir.daura.core.data.lessons.QuranAttempt
import com.mujassir.daura.core.data.lessons.QuranAyahOutcome
import com.mujassir.daura.core.data.lessons.QuranLessonPlan
import com.mujassir.daura.core.data.lessons.QuranLessonStore
import com.mujassir.daura.core.data.lessons.QuranPractice
import com.mujassir.daura.core.data.lessons.QuranQuiz
import com.mujassir.daura.core.data.lessons.Recordings
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.LocalArabicFont
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Results: playing them back, the video, the cards of Today, and taking a quiz up again. With DAURA_PAGES set, pictures are saved there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-420dpi")
class ResultsTest {
    @get:Rule val compose = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val quran = QuranContent(ContentFiles(context), CoroutineScope(Dispatchers.Default))
    private val text by lazy { runBlocking { quran.text() } }
    private val lines by lazy { runBlocking { LineBook(quran).lines(QuranPractice.Nazra) } }
    private val words = listOf(listOf("تَبَارَكَ", "الَّذِي", "بِيَدِهِ", "الْمُلْكُ"), listOf("الَّذِي", "خَلَقَ", "الْمَوْتَ"))

    private fun outcome(ayah: Int, vararg levels: WordLevel, starts: List<Double?>? = null, at: Double? = null, recording: String? = Recordings.wave(ayah)) =
        QuranAyahOutcome(ayah, levels.toList(), tries = 1, recording = recording, starts = starts, at = at)
    private val attempt = QuranAttempt(seconds = 20.0, ayat = listOf(
        outcome(1, WordLevel.Ok, WordLevel.Tip, WordLevel.Likely, WordLevel.Ok, starts = listOf(0.1, null, 0.6, 0.8), at = 100.0), outcome(2, WordLevel.Ok, WordLevel.Ok, WordLevel.Ok, starts = listOf(0.0, 0.4, 0.7), at = 103.0),
    ))
    private fun lesson(practice: QuranPractice = QuranPractice.Hifz, attempt: QuranAttempt = this.attempt) = QuranLessonPlan(practice = practice, surah = 67, surahName = "Al-Mulk", from = 1, to = 2, attempts = listOf(attempt))
    private fun report(lesson: QuranLessonPlan = lesson()) = PracticeReport.of(lesson, lesson.attempts[0], { words[it - 1] }) { _, spelled -> spelled }
    private fun tone(seconds: Double) = FloatArray((seconds * Wave.RATE).toInt()) { sin(it * 0.1f) * 0.4f }
    private fun save(name: String, picture: Bitmap) { System.getenv("DAURA_PAGES")?.let { folder -> File(folder, "practice-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) } } }

    @Test fun `words without times are spread by their letters`() {
        val starts = estimatedStarts(words[0], 4.0)
        assertEquals(0.2, starts[0], 1e-9)
        assertEquals(starts.sorted(), starts)
        assertTrue(starts.last() < 3.8)
        // The signs take no time.
        assertEquals(estimatedStarts(listOf("بيده", "الملك"), 2.0), estimatedStarts(listOf("بِيَدِهِ", "الْمُلْكُ"), 2.0))
    }

    @Test fun `a word that was not heard takes its colour with the next one`() {
        assertEquals(listOf(0.1, 0.6, 0.6, 1.9), wordTimes(words[0], 2.0, listOf(0.1, null, 0.6, null)))
    }

    @Test fun `the ayat play one after another`() {
        val sound = AttemptSound(mapOf(1 to tone(1.0), 2 to tone(2.0)))
        val parts = reviewParts(report().rows, sound, sound.gap)
        assertEquals(listOf(0.0, 1.5), parts.map { it.from })
        assertEquals(0, parts[1].said(1.4))
        assertEquals(3, parts[1].said(3.5))
        assertEquals((3.0 + 2 * 0.5) * Wave.RATE, joined(report().rows, sound, sound.gap).size.toDouble(), 2.0)
    }

    @Test fun `an ayah without a recording is passed over`() {
        val parts = reviewParts(report().rows, AttemptSound(mapOf(2 to tone(2.0))), 0.5)
        assertEquals(listOf(1), parts.map { it.row })
        assertEquals(0.0, parts[0].from, 0.0)
    }

    @Test fun `the film goes with the sound`() {
        val film = File("camera.mp4")
        val sounds = mapOf(1 to tone(1.0), 2 to tone(2.0))
        assertEquals(listOf(2.0, 5.0), reviewParts(report().rows, AttemptSound(sounds, at = mapOf(1 to 100.0, 2 to 103.0), film = film, filmStart = 98.0), 0.5, 10.0).map { it.filmStart })
        // Not known when: it ends with the last ayah.
        assertEquals(listOf(6.5, 7.5), reviewParts(report().rows, AttemptSound(sounds, film = film), 0.5, 10.0).map { it.filmStart })
    }

    @Test fun `what was kept of an attempt is found again`() = runBlocking {
        val recordings = Recordings(context)
        recordings.keep(attempt.id, Recordings.wave(1), Wave.bytes(tone(1.0))!!)
        val sound = AttemptSound.load(recordings, lesson(), attempt)
        assertEquals(setOf(1), sound.sounds.keys)
        assertEquals(1.0, sound.seconds(1), 0.01)
        assertEquals(listOf(0.1, null, 0.6, 0.8), sound.starts[1])
        assertNull(sound.film)
        recordings.delete(attempt.id)
    }

    @Test fun `every page of the video draws`() {
        for (film in listOf(null, File("none.mp4"))) {
            val slides = LessonVideo(context, report(), "Maryam", AttemptSound(mapOf(1 to tone(1.0), 2 to tone(2.0)), film = film), ArabicFont.IndoPak).slides()
            assertEquals(4, slides.size) // Cover, two ayat, report.
            assertEquals(listOf(2.0, 1.6, 2.6, 7.0), slides.map { it.seconds })
            slides.forEachIndexed { index, slide ->
                val picture = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(picture).apply { drawColor(android.graphics.Color.rgb(250, 246, 238)); scale(2f, 2f) }
                (slide.later.lastOrNull()?.draw ?: slide.draw)(canvas)
                save("video-$index${if (film == null) "" else "-film"}", picture)
            }
        }
    }

    @Test fun `the report shows the words, also in large text`() {
        val report = report()
        compose.setContent {
            CompositionLocalProvider(LocalArabicFont provides ArabicFont.IndoPak, LocalDensity provides Density(LocalDensity.current.density, 2f)) { DauraTheme(false) { Surface { ReportCard(report) } } }
        }
        compose.onNodeWithText(report.headline).assertExists()
        save("report", compose.onRoot().captureToImage().asAndroidBitmap())
    }

    @Test fun `the sign at an ayah's end is in the font that has it`() {
        val end = ayahEnd(12, ArabicFont.IndoPak, 26.sp, context.assets)
        assertEquals("\uFD3F١٢\uFD3E", end.text)
        val own = ArabicFont.IndoPak.family(context.assets)
        assertEquals(listOf(0, 3), end.spanStyles.filter { it.item.fontFamily == own }.map { it.start })
        val ring = ayahEnd(12, ArabicFont.Madinah, 26.sp, context.assets)
        assertEquals("١٢", ring.text)
        assertEquals(ArabicFont.Madinah.family(context.assets), ring.spanStyles.single().item.fontFamily)
        compose.setContent {
            DauraTheme(false) { Surface { Column { ArabicFont.entries.forEach { font -> CompositionLocalProvider(LocalArabicFont provides font) { for (number in listOf(1, 12, 286)) AyahWords(words[1], number, emptyMap()) } } } } }
        }
        save("ends", compose.onRoot().captureToImage().asAndroidBitmap())
    }

    @Test fun `the card of Today`() {
        val today = LocalDate.of(2026, 12, 22)
        val lesson = lesson(attempt = attempt).copy(attempts = emptyList())
        val child = Child(name = "Maryam")
        val state = LessonsState(loaded = true, child = child, canPlan = true, day = today)
        assertEquals(LearningCard.State.Late, card(QuranPractice.Hifz, state.copy(today = QuranToday.Lesson(lesson, late = 2)), null, 0).state)
        assertEquals("2 lessons behind", card(QuranPractice.Hifz, state.copy(today = QuranToday.Lesson(lesson, late = 2)), null, 0).detail)
        assertEquals(LearningCard.State.Done, card(QuranPractice.Hifz, state.copy(today = QuranToday.Done(lesson)), null, 0).state)
        assertEquals("No lessons planned", card(QuranPractice.Nazra, state, null, 0).title)
        assertEquals("No lesson today", card(QuranPractice.Nazra, state.copy(canPlan = false), null, 0).title)
        val own = card(QuranPractice.Hifz, state.copy(child = null), text.chapter(67), 15)
        assertEquals("Continue Al-Mulk", own.title)
        assertEquals(0.5f, own.progress!!, 0.001f)
        assertNull(card(QuranPractice.Nazra, state.copy(child = null), text.chapter(67), 15).progress)
    }

    @Test fun `a place is a surah and an ayah`() {
        assertEquals(67 to 5, surahAyah("67:5"))
        for (wrong in listOf("", "67", "115:1", "0:1", "2:0", "a:b", "1:2:3")) assertNull(wrong, surahAyah(wrong))
    }

    @Test fun `only an ayah of the surah can be typed`() {
        assertEquals(30, typedAyah("30", 1, 30))
        assertEquals(1, typedAyah("", 1, 30))
        for (wrong in listOf("31", "0", "-1", "a", "99999")) assertNull(wrong, typedAyah(wrong, 1, 30))
    }

    @Test fun `what a quiz covers`() {
        val form = QuizForm(surah = 67, to = 30, fromSurah = 67, toSurah = 69, ask = 5, carry = 3)
        assertEquals("Al-Mulk" to 30, covered(form, lines, text).let { it.name to it.count })
        assertEquals("Al-Mulk · Ayat 1–10" to 10, covered(form.copy(to = 10), lines, text).let { it.name to it.count })
        assertEquals(30 + 52 + 52, covered(form.copy(scope = QuranQuiz.Scope.Surahs), lines, text).count)
        assertEquals("Parah 30" to 564, covered(form.copy(scope = QuranQuiz.Scope.Parah), lines, text).let { it.name to it.count })
        assertEquals(6236, covered(form.copy(scope = QuranQuiz.Scope.Parah, fromParah = 30, toParah = 1), lines, text).count)
    }

    @Test fun `the questions of a quiz that was left are found, in their order`() {
        val quiz = QuranQuiz(practice = QuranPractice.Hifz, from = 0, to = 6, name = "Al-Fatihah")
        val start = Instant.parse("2026-12-22T10:00:00Z")
        fun question(second: Long, of: UUID = quiz.id) = lesson().copy(id = UUID.randomUUID(), quiz = of, created = start.plusSeconds(second))
        val old = question(0); val first = question(10); val second = question(11)
        val done = quiz.copy(takes = listOf(QuranQuiz.Take(seconds = 1.0, parts = listOf(QuranQuiz.Part(old.id, 7)))))
        val state = QuranLessonStore.State(lessons = listOf(second, old, first, question(5, UUID.randomUUID())), quizzes = listOf(done))
        assertEquals(listOf(first.id, second.id), QuizRunModel.unfinished(state, done).map { it.id })
    }
}
