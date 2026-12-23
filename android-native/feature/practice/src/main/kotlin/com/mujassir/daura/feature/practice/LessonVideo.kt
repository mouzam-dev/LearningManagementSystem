package com.mujassir.daura.feature.practice

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.text.Layout
import androidx.compose.ui.graphics.Color
import kotlin.math.min
import androidx.core.graphics.withClip
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.media.PaperColors
import com.mujassir.daura.core.media.PaperText
import com.mujassir.daura.core.media.SharedFiles
import com.mujassir.daura.core.media.Slide
import com.mujassir.daura.core.media.VideoMaker
import com.mujassir.daura.core.media.box
import com.mujassir.daura.core.media.colored
import com.mujassir.daura.core.media.dot
import com.mujassir.daura.core.media.face
import com.mujassir.daura.core.media.scoreRing
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.put

/** The video of an attempt: a cover, each ayah with its words taking their colours as they are said, and the report. */
class LessonVideo(private val context: Context, private val report: PracticeReport, private val name: String, private val sound: AttemptSound, private val font: ArabicFont) {
    private val face = font.face(context)
    private val width = VideoMaker.WIDTH.toFloat()
    private val height = VideoMaker.HEIGHT.toFloat()

    suspend fun make(progress: (Float) -> Unit): File {
        check(report.rows.isNotEmpty() && sound.sounds.isNotEmpty()) { "Nothing was recorded" }
        return VideoMaker.make(withContext(Dispatchers.Default) { slides() }, File(SharedFiles.folder(context), "${SharedFiles.name(report.fileName)}.mp4"), progress)
    }

    internal fun slides(): List<Slide> = buildList {
        add(Slide(2.0, draw = ::cover))
        val parts = reviewParts(report.rows, sound, 0.0, filmSeconds(sound.film)).associateBy { it.row }
        var shown = 0.0
        report.rows.forEachIndexed { index, row ->
            val part = parts[index]
            val seconds = if (part == null) 1.5 else if (sound.flow) part.length else part.length + 0.6
            val film = sound.film?.let { clip -> Slide.Film(clip, part?.filmStart ?: shown, still = part == null) }
            if (part != null) shown = (part.filmStart ?: 0.0) + seconds
            val page = Page(index)
            // Words that light up together are drawn once.
            val later = part?.words.orEmpty().withIndex().groupBy({ it.value }, { it.index + 1 }).toSortedMap().map { (from, places) -> Slide.Later(from) { canvas -> page.draw(canvas, places.max()) } }
            add(Slide(seconds, sound.sounds[row.ayah], film = film, later = later) { canvas -> page.draw(canvas, if (part == null) row.words.size else 0) })
        }
        val pages = listOf(report.rows.take(FIRST)) + report.rows.drop(FIRST).chunked(NEXT)
        pages.forEachIndexed { index, rows -> add(Slide(if (index == 0) 7.0 else 5.0) { canvas -> summary(canvas, rows, index + 1, pages.size) }) }
    }

    private fun footer(canvas: Canvas, date: Boolean) {
        PaperText("Daura", 13f, 100f, PaperColors.green, bold = true).draw(canvas, 28f, height - 44)
        if (date) PaperText(DateTimeFormatter.ofPattern("d MMM yyyy").format(report.date.atZone(ZoneId.systemDefault())), 12f, 160f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(canvas, width - 188, height - 44)
    }

    private fun cover(canvas: Canvas) {
        val inner = width - 56
        fun line(text: String, size: Float, color: Color = PaperColors.ink, bold: Boolean = false, lines: Int = 1) = PaperText(text, size, inner, color, bold, Layout.Alignment.ALIGN_CENTER, lines, 0.5f)
        val texts = listOf(line(report.title, 15f, PaperColors.goldDeep, true), line(name.ifEmpty { "My recitation" }, 34f, bold = true, lines = 2), line(report.surah, 21f, bold = true), line(report.ayat, 15f, PaperColors.soft, lines = 2))
        var y = (height - texts.sumOf { it.height + 12.0 }.toFloat()) / 2
        for (text in texts) { text.draw(canvas, 28f, y); y += text.height + 12 }
        footer(canvas, true)
    }

    /** The ayat up to the one being said, at the bottom of the screen once they fill it. */
    private inner class Page(private val index: Int) {
        private val rows = max(0, index - 11)..index
        private val area = if (sound.film != null) 356f else 468f
        /** Made when its turn comes, and kept while its words light up. */
        private val before by lazy { (rows.first until index).map { it to words(it, Int.MAX_VALUE) } }

        private fun words(place: Int, said: Int): PaperText {
            val row = report.rows[place]
            return PaperText(colored(row.words.mapIndexed { at, word -> word to (if (at < said) row.levels[at]?.paper ?: PaperColors.gray else PaperColors.ink) }, font, context.assets), 24f, 268f, lines = 1000, face = face, rightToLeft = true)
        }

        fun draw(canvas: Canvas, said: Int) {
            PaperText("${report.surah} · Ayah ${report.rows[index].ayah}", 14f, width - 40, PaperColors.soft, bold = true, align = Layout.Alignment.ALIGN_CENTER).draw(canvas, 20f, 28f)
            canvas.box(RectF(40f, 54f, 320f, 60f), 3f, Color.Black.copy(alpha = 0.08f))
            canvas.box(RectF(40f, 54f, 40 + 280f * (index + 1) / report.rows.size, 60f), 3f, PaperColors.green)
            val lines = before + (index to words(index, said))
            val high = lines.sumOf { it.second.height + 18.0 }.toFloat()
            var y = TOP + min(0f, area - high)
            // Inside, the canvas has a width of its own, in pixels.
            val right = width
            canvas.withClip(0f, TOP, width, TOP + area) {
                for ((place, text) in lines) {
                    val now = place == index
                    if (now) canvas.box(RectF(18f, y, right - 18, y + text.height + 12), 12f, PaperColors.green.copy(alpha = 0.09f))
                    canvas.dot(right - 39, y + 25, 11f, if (now) PaperColors.green else PaperColors.gold.copy(alpha = 0.18f))
                    val number = PaperText("${report.rows[place].ayah}", 11f, 22f, if (now) Color.White else PaperColors.goldDeep, bold = true, align = Layout.Alignment.ALIGN_CENTER, smallest = 0.6f)
                    number.draw(canvas, right - 50, y + 25f - number.height / 2)
                    text.draw(canvas, 28f, y + 6)
                    y += text.height + 18
                }
            }
            footer(canvas, false)
        }
    }

    private fun summary(canvas: Canvas, rows: List<PracticeReport.Row>, page: Int, pages: Int) {
        val inner = width - 44
        fun put(text: PaperText, x: Float, y: Float) = text.draw(canvas, x, y)
        val title = PaperText(name.ifEmpty { "My report" }, 21f, inner - 60, bold = true, smallest = 0.6f)
        put(title, 22f, 28f)
        if (pages > 1) put(PaperText("$page of $pages", 12f, 60f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE), width - 82, 36f)
        val under = PaperText("${report.surah} · ${report.ayat}", 12f, inner, PaperColors.soft, smallest = 0.7f)
        var y = 30 + title.height
        put(under, 22f, y)
        y += under.height
        if (page == 1) {
            y += 14
            canvas.scoreRing(report.score, percent(report.score), RectF(22f, y, 100f, y + 78), 8f, 19f)
            val texts = listOf(PaperText(report.headline, 17f, inner - 92, bold = true, lines = 2, smallest = 0.7f)) + report.lines.filter { it != name }.take(3).map { PaperText(it, 12f, inner - 92, PaperColors.soft, smallest = 0.7f) }
            var at = y + max(0f, (78 - texts.sumOf { it.height + 3.0 }.toFloat()) / 2)
            for (text in texts) { put(text, 114f, at); at += text.height + 3 }
            y = max(y + 78, at) + 12
            val each = inner / report.tallies.size
            report.tallies.forEachIndexed { index, tally ->
                canvas.dot(26f + index * each, y + 8, 4.5f, tally.level.paper)
                put(PaperText("${tally.count} ${tally.title}", 12f, each - 16, bold = true, smallest = 0.6f), 35f + index * each, y)
            }
            y += 16
        }
        y += 14
        val head = PaperText(if (page == 1) "Every ayah" else "Every ayah, continued", 13f, inner, PaperColors.soft, bold = true)
        put(head, 22f, y)
        y += head.height + 7
        for (row in rows) {
            val right = row.levels.values.count { it.isRight }
            val all = right == row.words.size
            canvas.box(RectF(22f, y, width - 22, y + 34), 10f, Color.White)
            canvas.dot(42f, y + 17, 6f, if (all) PaperColors.green else PaperColors.goldDeep)
            if (!all) canvas.dot(42f, y + 17, 3.5f, Color.White)
            val ayah = PaperText("Ayah ${row.ayah}", 15f, 120f, bold = true)
            put(ayah, 58f, y + 17 - ayah.height / 2)
            val words = PaperText("$right of ${row.words.size} words", 14f, 150f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
            put(words, width - 184, y + 17 - words.height / 2)
            y += 40
        }
        footer(canvas, true)
    }

    private companion object {
        const val FIRST = 6
        const val NEXT = 12
        const val TOP = 74f
    }
}
