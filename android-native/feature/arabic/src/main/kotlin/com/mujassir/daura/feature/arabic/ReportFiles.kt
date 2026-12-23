package com.mujassir.daura.feature.arabic

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.withClip
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.arabic.ArabicLine
import com.mujassir.daura.core.content.arabic.ArabicPart
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.media.PaperColors
import com.mujassir.daura.core.media.PaperText
import com.mujassir.daura.core.media.ReportBlock
import com.mujassir.daura.core.media.Reports
import com.mujassir.daura.core.media.SharedFiles
import com.mujassir.daura.core.media.Slide
import com.mujassir.daura.core.media.SoundFiles
import com.mujassir.daura.core.media.VideoMaker
import com.mujassir.daura.core.media.box
import com.mujassir.daura.core.media.colored
import com.mujassir.daura.core.media.dot
import com.mujassir.daura.core.media.face
import com.mujassir.daura.core.media.frame
import com.mujassir.daura.core.media.scoreRing
import com.mujassir.daura.reciteengine.SaidWord
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A practice as files to send: the report as a PDF, the whole dialogue as sound, and a video of both. Always light.

internal val SaidWord.paper get() = when (this) { SaidWord.Right -> PaperColors.green; SaidWord.Doubtful -> PaperColors.goldDeep; SaidWord.Wrong -> PaperColors.red }
internal val SaidWord.title get() = when (this) { SaidWord.Right -> "Right"; SaidWord.Doubtful -> "Not sure"; SaidWord.Wrong -> "Different" }
/** The seats' colours in the light theme. */
private fun paper(part: ArabicPart?) = when (part) { ArabicPart.Female -> PaperColors.goldDeep; else -> PaperColors.green }

/** Makes the files of one report. [clip]: the app's own recording of a line as 16 kHz sound. */
internal class ReportFiles(private val context: Context, private val report: DialogueReport, private val meaning: Meaning, private val font: ArabicFont, private val clip: suspend (ArabicLine) -> FloatArray?) {
    private val face = font.face(context)
    private val nastaliq by lazy { Typeface.createFromAsset(context.assets, "NotoNastaliqUrdu.ttf") }

    private fun arabic(words: List<Pair<String, Color>>, size: Float, width: Float, lines: Int = 1000, gap: String = " ") =
        PaperText(colored(words, font, context.assets, gap), size, width, lines = lines, face = face, rightToLeft = true, smallest = if (lines == 1) 0.5f else 0.6f)
    /** The words of a line, the first [said] of them in their colours. */
    private fun words(line: DialogueReport.Line, size: Float, width: Float, said: Int = Int.MAX_VALUE, lines: Int = 1000) =
        arabic(line.words.mapIndexed { index, word -> word to (line.marks?.getOrNull(index)?.takeIf { index < said }?.paper ?: PaperColors.ink) }, size, width, lines)

    private fun meanings(line: ArabicLine, size: Float, width: Float, short: Boolean = false): List<PaperText> = buildList {
        if (meaning.hasEnglish) add(PaperText(line.en, size, width, PaperColors.soft, lines = 20, smallest = 1f))
        if (meaning.hasUrdu && !(short && meaning.hasEnglish)) {
            val urdu = line.urdu?.takeIf { meaning.isInUrduLetters }?.filter { it != '{' && it != '}' }
            add(if (urdu == null) PaperText(line.ur, size, width, PaperColors.soft, lines = 20, smallest = 1f) else PaperText(urdu, size, width, PaperColors.soft, lines = 20, smallest = 1f, face = nastaliq, rightToLeft = true))
        }
    }
    private fun date(pattern: String) = DateTimeFormatter.ofPattern(pattern).format(report.date.atZone(ZoneId.systemDefault()))

    /** The ring, or a mark in its place where no words were checked. */
    private fun Canvas.score(area: RectF, width: Float, size: Float) {
        val ratio = report.ratio
        if (ratio != null) return scoreRing(ratio, report.score!!, area, width, size)
        val color = if (report.said > 0) PaperColors.gold else PaperColors.gray
        dot(area.centerX(), area.centerY(), area.width() * 0.36f, color.copy(alpha = 0.18f))
        val text = PaperText(if (report.said > 0) "✓" else "–", size * 1.6f, area.width(), color, bold = true, align = Layout.Alignment.ALIGN_CENTER)
        text.draw(this, area.left, area.centerY() - text.height / 2)
    }

    private fun Canvas.tallies(x: Float, y: Float, size: Float) {
        var at = x
        for (mark in SaidWord.entries) {
            val text = PaperText("${report.count(mark)} ${mark.title.lowercase()}", size, 160f)
            dot(at + 5, y + text.height / 2, 4.5f, mark.paper)
            text.draw(this, at + 15, y)
            at += text.width + 31
        }
    }

    // PDF

    private val inner = Reports.INNER.toFloat()

    suspend fun pdf(): File = withContext(Dispatchers.Default) { Reports.write(blocks(), Reports.Format.Pdf, SharedFiles.folder(context), SharedFiles.name(report.fileName), ::pageFooter) }

    internal fun blocks(): List<ReportBlock> = buildList {
        add(title())
        add(score())
        if (report.focus.isNotEmpty()) add(focus())
        val head = PaperText("The dialogue", 12f, inner, PaperColors.soft, bold = true)
        add(ReportBlock(head.height + 6) { head.draw(it, 0f, 0f) })
        report.lines.forEach { add(row(it)) }
    }

    private fun title(): ReportBlock {
        val left = PaperText("Arabic Dialogue Practice", 22f, inner - 150, bold = true)
        val under = PaperText(report.position, 14f, inner - 150, PaperColors.soft)
        val app = PaperText("Daura", 14f, 140f, PaperColors.green, bold = true, align = Layout.Alignment.ALIGN_OPPOSITE)
        val day = PaperText(date("d MMM yyyy, HH:mm"), 11f, 140f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
        val topic = report.topic?.ar?.let { arabic(listOf(it to PaperColors.goldDeep), 24f, inner) }
        val top = left.height + under.height + 8
        return ReportBlock(top + (topic?.height ?: 0f) + 8) { canvas ->
            left.draw(canvas, 0f, 0f)
            under.draw(canvas, 0f, left.height + 2)
            app.draw(canvas, inner - 140, 4f)
            day.draw(canvas, inner - 140, app.height + 6)
            topic?.draw(canvas, 0f, top)
        }
    }

    private fun score(): ReportBlock {
        val width = inner - 88 - 14 * 2 - 16
        val texts = listOf(PaperText(report.headline, 17f, width, bold = true)) + report.details.map { PaperText(it, 13f, width, PaperColors.soft) }
        val high = texts.sumOf { it.height + 3.0 }.toFloat()
        val box = max(88f, high) + 28
        return ReportBlock(box + if (report.checked > 0) 40 else 14) { canvas ->
            canvas.box(RectF(0f, 0f, inner, box), 14f, PaperColors.green.copy(alpha = 0.07f))
            canvas.score(RectF(14f, box / 2 - 44, 102f, box / 2 + 44), 8f, 21f)
            var y = (box - high) / 2
            texts.forEach { it.draw(canvas, 118f, y); y += it.height + 3 }
            if (report.checked > 0) canvas.tallies(0f, box + 12, 12f)
        }
    }

    private fun focus(): ReportBlock {
        val title = PaperText("Words to work on", 12f, inner, PaperColors.soft, bold = true)
        val words = arabic(report.focus.take(24).map { it.text to it.mark.paper }, 19f, inner, gap = "   ")
        return ReportBlock(title.height + words.height + 16) { canvas -> title.draw(canvas, 0f, 0f); words.draw(canvas, 0f, title.height + 4) }
    }

    private fun row(line: DialogueReport.Line): ReportBlock {
        val width = inner - 24
        val right = line.count(SaidWord.Right)
        val how = if (!line.isMine) "Daura" else if (line.voice == null) "Not said" else if (line.checked > 0) "$right of ${line.checked} right" else "Said"
        val note = PaperText(how, 11f, width / 2, if (line.checked == 0) PaperColors.soft else if (right == line.checked) PaperColors.green else PaperColors.goldDeep, bold = true)
        val who = line.line.who?.let { PaperText(colored(listOf(it to paper(line.line.part)), font, context.assets, ""), 15f, width / 2, align = Layout.Alignment.ALIGN_NORMAL, face = face, rightToLeft = true) }
        val texts = listOf(words(line, 21f, width)) + meanings(line.line, 12f, width)
        val top = 10 + max(note.height, who?.height ?: 0f) + 2
        val high = top + texts.sumOf { it.height + 4.0 }.toFloat() + 8
        return ReportBlock(high + 8) { canvas ->
            val area = RectF(0f, 0f, inner, high)
            if (line.isMine) canvas.box(area, 12f, Color(0xFFF7F7F7)) else canvas.frame(area, 12f, Color(0xFFEBEBEB), 1f)
            note.draw(canvas, 12f, 12f)
            who?.draw(canvas, 12 + width / 2, 8f)
            var y = top
            texts.forEach { it.draw(canvas, 12f, y); y += it.height + 4 }
        }
    }

    private fun pageFooter(canvas: Canvas, page: Int, pages: Int) {
        var x = 0f
        for (mark in SaidWord.entries) {
            val text = PaperText(mark.title, 9f, 80f, PaperColors.soft)
            canvas.dot(x + 4, 12 + text.height / 2, 3.5f, mark.paper)
            text.draw(canvas, x + 11, 12f)
            x += text.width + 23
        }
        PaperText("Checked by the app, which can be wrong.", 9f, 220f, PaperColors.soft).draw(canvas, x, 12f)
        if (pages > 1) PaperText("Page $page of $pages", 9f, 100f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(canvas, inner - 100, 12f)
    }

    // Sound

    /** One line as it is heard: the learner's own voice, or the app's clip. */
    internal class Part(val line: DialogueReport.Line, val sound: FloatArray, val ends: List<Double?>) { val length get() = sound.size.toDouble() / Wave.RATE }

    private suspend fun parts(): List<Part> = report.lines.map { line ->
        // The app reads the Qur'an from its reciters' whole surahs, which have no file for one line.
        val app = if (line.isMine || line.line.quran != null) null else clip(line.line)
        withContext(Dispatchers.Default) { line.voice?.cut()?.let { (sound, ends) -> Part(line, sound, ends) } ?: Part(line, app?.let(Wave::normalized) ?: FloatArray(0), emptyList()) }
    }

    /** The dialogue from beginning to end. */
    suspend fun audio(): File {
        val sounds = parts().map { it.sound }.filter { it.isNotEmpty() }
        check(sounds.isNotEmpty()) { "Nothing was recorded" }
        val gap = Wave.RATE / 2
        val all = FloatArray(sounds.sumOf { it.size + gap })
        sounds.fold(0) { at, sound -> sound.copyInto(all, at); at + sound.size + gap }
        return SoundFiles.writeM4a(all, File(SharedFiles.folder(context), "${SharedFiles.name(report.fileName)}.m4a"))
    }

    // Video

    private val wide = VideoMaker.WIDTH.toFloat()
    private val tall = VideoMaker.HEIGHT.toFloat()

    /** The dialogue line by line as it is heard, each word taking its colour when it is said, then the report. */
    suspend fun video(progress: (Float) -> Unit): File {
        val parts = parts()
        check(parts.any { it.sound.isNotEmpty() }) { "Nothing was recorded" }
        return VideoMaker.make(withContext(Dispatchers.Default) { slides(parts) }, File(SharedFiles.folder(context), "${SharedFiles.name(report.fileName)}.mp4"), progress)
    }

    internal fun slides(parts: List<Part>): List<Slide> = buildList {
        add(Slide(2.0, draw = ::cover))
        parts.forEachIndexed { index, part ->
            val page = Page(index)
            val count = part.line.words.size
            val later = if (part.line.marks == null || part.sound.isEmpty()) emptyList() else {
                val times = part.ends.ifEmpty { List(count) { (it + 1) * part.length / count } }.withIndex().filter { (_, time) -> time != null && time < part.length }
                    .groupBy({ it.value!! }, { it.index + 1 }).toSortedMap().map { (from, places) -> from to places.max() } + (max(0.0, part.length - 0.05) to count)
                times.map { (from, said) -> Slide.Later(from) { canvas -> page.draw(canvas, said) } }.sortedBy { it.from }
            }
            // A line without a sound is shown for a moment, so that the dialogue is whole.
            add(Slide(if (part.sound.isEmpty()) 1.8 else part.length + 0.5, part.sound.takeIf { it.isNotEmpty() }, later = later) { canvas -> page.draw(canvas, if (later.isEmpty()) count else 0) })
        }
        val pages = listOf(report.mine.take(FIRST)) + report.mine.drop(FIRST).chunked(NEXT)
        // Each long enough to read.
        pages.forEachIndexed { index, rows -> add(Slide(if (index == 0) 7.0 else 5.0) { canvas -> summary(canvas, rows, index + 1, pages.size) }) }
    }

    private fun Canvas.footer(withDate: Boolean) {
        PaperText("Daura", 13f, 100f, PaperColors.green, bold = true).draw(this, 28f, tall - 44)
        if (withDate) PaperText(date("d MMM yyyy"), 12f, 160f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(this, wide - 188, tall - 44)
    }

    private fun cover(canvas: Canvas) {
        val width = wide - 56
        fun line(text: String, size: Float, color: Color = PaperColors.ink, bold: Boolean = false) = PaperText(text, size, width, color, bold, Layout.Alignment.ALIGN_CENTER, 2, 0.5f)
        val texts = listOfNotNull(
            line("Learn Arabic", 15f, PaperColors.goldDeep, true), line(if (report.isTogether) "Our dialogue" else "My dialogue", 34f, bold = true),
            report.topic?.ar?.let { PaperText(colored(listOf(it to PaperColors.goldDeep), font, context.assets, ""), 28f, width, align = Layout.Alignment.ALIGN_CENTER, lines = 2, face = face, rightToLeft = true) },
            report.topic?.let { line(it.en, 17f, bold = true) }, line(report.position, 14f, PaperColors.soft),
        )
        var y = (tall - texts.sumOf { it.height + 12.0 }.toFloat()) / 2
        for (text in texts) { text.draw(canvas, 28f, y); y += text.height + 12 }
        canvas.footer(true)
    }

    /** The dialogue as it is heard, like messages. When the screen is full the earlier lines move up. */
    private inner class Page(private val index: Int) {
        private inner class Bubble(val line: DialogueReport.Line, said: Int) {
            val isNow = line.id == index
            val who = line.line.who?.let { PaperText(colored(listOf(it to paper(line.line.part)), font, context.assets, ""), 14f, 262f, face = face, rightToLeft = true) }
            val texts = listOfNotNull(who, words(line, 21f, 262f, if (isNow) said else Int.MAX_VALUE)) + meanings(line.line, 11f, 262f, short = true)
            val height = 14 + texts.sumOf { it.height + 3.0 }.toFloat()
        }
        /** Only the last ones can be seen, so only those are drawn. */
        private val before by lazy { report.lines.subList(max(0, index - 7), index).map { Bubble(it, 0) } }

        fun draw(canvas: Canvas, said: Int) {
            PaperText("${report.title} · ${index + 1} of ${report.lines.size}", 14f, wide - 40, PaperColors.soft, bold = true, align = Layout.Alignment.ALIGN_CENTER).draw(canvas, 20f, 28f)
            canvas.box(RectF(40f, 54f, 320f, 60f), 3f, Color.Black.copy(alpha = 0.08f))
            canvas.box(RectF(40f, 54f, 40 + 280f * (index + 1) / report.lines.size, 60f), 3f, PaperColors.green)
            val bubbles = before + Bubble(report.lines[index], said)
            var y = TOP + min(0f, AREA - bubbles.sumOf { it.height + 10.0 }.toFloat())
            val width = wide
            canvas.withClip(0f, TOP, width, TOP + AREA) {
                for (bubble in bubbles) {
                    // The first voice of the dialogue is on the right.
                    val x = if (bubble.line.line.who == report.lines.first().line.who) width - 18 - 286 else 18f
                    val area = RectF(x, y, x + 286, y + bubble.height)
                    val tint = paper(bubble.line.line.part)
                    canvas.box(area, 16f, Color.White)
                    if (!bubble.line.isMine) canvas.box(area, 16f, tint.copy(alpha = 0.1f))
                    if (bubble.isNow) canvas.frame(area, 16f, tint.copy(alpha = 0.8f), 1.5f)
                    var at = y + 7
                    for (text in bubble.texts) { text.draw(canvas, x + 12, at); at += text.height + 3 }
                    y += bubble.height + 10
                }
            }
            canvas.footer(false)
        }
    }

    private fun summary(canvas: Canvas, rows: List<DialogueReport.Line>, page: Int, pages: Int) {
        val width = wide - 44
        PaperText(if (report.isTogether) "Our report" else "My report", 21f, width - 60, bold = true).draw(canvas, 22f, 28f)
        if (pages > 1) PaperText("$page of $pages", 12f, 60f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(canvas, wide - 82, 36f)
        PaperText(report.position, 12f, width, PaperColors.soft).draw(canvas, 22f, 56f)
        var y = 84f
        if (page == 1) {
            canvas.score(RectF(22f, y, 100f, y + 78), 8f, 19f)
            val texts = listOf(PaperText(report.headline, 17f, width - 92, bold = true)) + report.details.map { PaperText(it, 12f, width - 92, PaperColors.soft) }
            var at = y + max(0f, (78 - texts.sumOf { it.height + 3.0 }.toFloat()) / 2)
            for (text in texts) { text.draw(canvas, 114f, at); at += text.height + 3 }
            y = max(y + 78, at) + 12
            if (report.checked > 0) { canvas.tallies(22f, y, 12f); y += 28 }
        }
        for (line in rows) {
            canvas.box(RectF(22f, y, wide - 22, y + 40), 10f, Color.White.copy(alpha = 0.7f))
            val count = PaperText(if (line.voice == null) "–" else if (line.checked > 0) "${line.count(SaidWord.Right)}/${line.checked}" else "✓", 13f, 40f, PaperColors.soft, bold = true)
            count.draw(canvas, 34f, y + 20 - count.height / 2)
            val words = words(line, 17f, width - 76, lines = 1)
            words.draw(canvas, 78f, y + 20 - words.height / 2)
            y += 46
        }
        canvas.footer(true)
    }

    private companion object {
        const val FIRST = 5
        const val NEXT = 9
        const val TOP = 74f
        const val AREA = 500f
    }
}
