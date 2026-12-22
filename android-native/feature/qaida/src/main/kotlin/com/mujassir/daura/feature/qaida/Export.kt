package com.mujassir.daura.feature.qaida

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.core.graphics.withClip
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.content.qaida.QaidaBook
import com.mujassir.daura.core.content.qaida.QaidaContent
import com.mujassir.daura.core.content.qaida.QaidaMark
import com.mujassir.daura.core.data.lessons.PracticeKind
import com.mujassir.daura.core.data.lessons.QaidaAttempt
import com.mujassir.daura.core.data.lessons.QaidaItemOutcome
import com.mujassir.daura.core.data.lessons.QaidaItemResult
import com.mujassir.daura.core.data.lessons.QaidaLessonPlan
import com.mujassir.daura.core.data.lessons.QaidaLessonStore
import com.mujassir.daura.core.data.lessons.day
import com.mujassir.daura.core.data.lessons.percent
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
import com.mujassir.daura.core.media.dot
import com.mujassir.daura.core.media.frame
import com.mujassir.daura.core.media.scoreRing
import com.mujassir.daura.core.media.stars
import com.mujassir.daura.core.media.text
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The whole lesson as it stood after one attempt: a round of missed ones together with the attempt they were missed in. */
internal class LessonReport(val book: QaidaBook, val lesson: QaidaLessonPlan, val made: QaidaAttempt) {
    val attempt: QaidaAttempt = lesson.complete(made)
    /** How the missed ones alone went, when those were practised. */
    val missedScore: Double? = made.score.takeIf { made.kind == PracticeKind.Missed }
    val passed = lesson.passes(attempt.score)
    val title = lesson.title(made)
    val items: List<Pair<QaidaMark, QaidaItemOutcome>> = attempt.items.mapNotNull { item -> book.mark(item.mark)?.let { it to item } }
    /** Nobody's name is on it. */
    val mine = lesson.childID == null && lesson.child.isBlank()
    val fileName get() = SharedFiles.name("Qaida – ${book.name(lesson)} – ${made.date.day().format(DateTimeFormatter.ISO_LOCAL_DATE)}")
}

/** One recitation in the shared sound or video: the child's try, or the teacher's before it. */
internal class Piece(
    val mark: QaidaMark, val result: QaidaItemResult,
    /** The place of the item among those shared, from 0. */
    val number: Int,
    val teacher: Boolean, val sound: FloatArray,
    /** Seconds of quiet after it. */
    val gap: Double,
    /** The camera clip of the child's try, and where in it the sound starts. */
    val clip: File?, val clipStart: Double,
) {
    val length get() = sound.size.toDouble() / Wave.RATE
    val seconds get() = length + gap
}

/** As many as fit beside each other, row by row. */
internal fun <T> rows(items: List<T>, inner: Float, gap: Float, width: (T) -> Float): List<List<T>> {
    val rows = mutableListOf<MutableList<T>>()
    var used = 0f
    for (item in items) {
        val wide = width(item)
        if (rows.isEmpty() || used + wide > inner + 0.01f) { rows += mutableListOf<T>(); used = 0f }
        rows.last() += item
        used += wide + gap
    }
    return rows
}

internal fun tileWidth(mark: QaidaMark, size: Float) = if (mark.isLetter) size else size * 1.6f

private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")
private val MOMENT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")
private fun Instant.text(format: DateTimeFormatter) = format.format(atZone(ZoneId.systemDefault()))

/** Makes the files of an attempt that can be shared: the report, the sound and the video. */
internal class QaidaExporter @Inject constructor(
    @ApplicationContext private val context: Context, private val content: QaidaContent, private val sounds: QaidaSounds, private val store: QaidaLessonStore,
) {
    /** The child's kept tries in the order of the lesson. With [teacherFirst], each after the teacher's recitation of the same item. */
    suspend fun pieces(report: LessonReport, teacherFirst: Boolean): List<Piece> = withContext(Dispatchers.IO) {
        val pieces = mutableListOf<Piece>()
        var number = 0
        for ((mark, item) in report.items) {
            val voice = store.recordings.voice(item, report.attempt.id) ?: continue
            val child = Wave.normalized(Wave.read(voice) ?: continue)
            if (child.isEmpty()) continue
            val clip = store.recordings.clip(item, report.attempt.id)
            if (teacherFirst) {
                val teacher = SoundFiles.read(sounds.fetch(mark.video), mark.start, mark.end)?.let(Wave::normalized) ?: throw IOException("The teacher's recitation could not be read")
                pieces += Piece(mark, item.result, number, true, teacher, 0.5, clip, item.clipStart ?: 0.0)
            }
            pieces += Piece(mark, item.result, number, false, child, if (teacherFirst) 1.2 else 0.7, clip, item.clipStart ?: 0.0)
            number++
        }
        pieces
    }

    suspend fun sound(report: LessonReport, teacherFirst: Boolean): File {
        val pieces = pieces(report, teacherFirst).ifEmpty { throw IOException("Nothing was recorded") }
        return SoundFiles.writeM4a(joined(pieces), File(SharedFiles.folder(context), report.fileName + (if (teacherFirst) " – with teacher" else "") + ".m4a"))
    }

    suspend fun report(report: LessonReport, format: Reports.Format, font: ArabicFont): File {
        val paper = paper(report, font)
        return withContext(Dispatchers.Default) { Reports.write(paper.blocks(), format, SharedFiles.folder(context), report.fileName, paper::footer) }
    }

    suspend fun video(report: LessonReport, teacherFirst: Boolean, child: Boolean, font: ArabicFont, progress: (Float) -> Unit): File {
        val pieces = pieces(report, teacherFirst).ifEmpty { throw IOException("Nothing was recorded") }
        val filmed = child && pieces.any { it.clip != null }
        val slides = paper(report, font).slides(pieces, filmed)
        val name = report.fileName + (if (teacherFirst) " – with teacher" else "") + (if (filmed) " – on camera" else "")
        return VideoMaker.make(slides, File(SharedFiles.folder(context), "$name.mp4"), progress)
    }

    /** With the pictures of its items, cut out beforehand. */
    suspend fun paper(report: LessonReport, font: ArabicFont): QaidaPaper {
        val marks = (report.items.map { it.first } + report.book.weakest(report.lesson)).distinct().filter { !it.isLetter }
        return QaidaPaper(context, report, font, marks.mapNotNull { mark -> content.glyph(mark)?.let { mark.id to it } }.toMap())
    }

    companion object {
        /** All the pieces with their gaps, as one sound. */
        fun joined(pieces: List<Piece>): FloatArray {
            val gaps = pieces.map { Wave.silence(it.gap).size }
            val all = FloatArray(pieces.sumOf { it.sound.size } + gaps.sum())
            var at = 0
            pieces.forEachIndexed { index, piece -> piece.sound.copyInto(all, at); at += piece.sound.size + gaps[index] }
            return all
        }
    }
}

/** Draws the report and the slides of the video. Always in the colours of the light theme. */
internal class QaidaPaper(private val context: Context, private val report: LessonReport, private val font: ArabicFont, private val glyphs: Map<String, Bitmap>) {
    private val book = report.book
    private val lesson = report.lesson
    private val attempt = report.attempt
    private val weakest = book.weakest(lesson)
    private val results = report.items.associate { it.first.id to it.second.result }
    private val face: Typeface = when (font) {
        ArabicFont.IndoPak -> Typeface.createFromAsset(context.assets, "IndoPakNastaleeq.ttf")
        ArabicFont.Madinah -> Typeface.createFromAsset(context.assets, "UthmanicHafs.ttf")
        ArabicFont.System -> Typeface.DEFAULT
    }
    private val multiply = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.MULTIPLY }
    private val canvasColor = Color(0.965f, 0.957f, 0.933f)

    private fun paint(result: QaidaItemResult?) = when (result) { QaidaItemResult.Right -> PaperColors.green; QaidaItemResult.Close -> PaperColors.goldDeep; QaidaItemResult.Missed -> PaperColors.red; else -> PaperColors.gray }

    /** Text with a letter the chosen font lacks is in the phone's own. */
    private fun arabic(text: String, size: Float, width: Float, color: Color, align: Layout.Alignment = Layout.Alignment.ALIGN_CENTER): PaperText {
        val styled = font.styled(text, 1.sp, context.assets)
        val plain = font != ArabicFont.System && styled.spanStyles.any { it.item.fontFamily == FontFamily.Default }
        return PaperText(styled.text, size, width, color, align = align, smallest = 0.4f, face = if (plain) Typeface.DEFAULT else face, rightToLeft = true)
    }

    private fun Canvas.tile(mark: QaidaMark, result: QaidaItemResult?, size: Float, left: Float, top: Float) {
        val area = RectF(left, top, left + tileWidth(mark, size), top + size)
        val color = paint(result)
        box(area, size * 0.2f, Color.White)
        box(area, size * 0.2f, color.copy(alpha = if (result == null) 0.04f else 0.12f))
        val glyph = glyphs[mark.id]
        if (mark.isLetter || glyph == null) {
            val text = if (mark.isLetter) arabic(mark.label, size * if (mark.label.length > 3) 0.3f else 0.48f, area.width() - 6, PaperColors.ink)
                else PaperText(mark.title, size * 0.2f, area.width() - 6, PaperColors.soft, bold = true, align = Layout.Alignment.ALIGN_CENTER)
            text.draw(this, area.left + 3, area.centerY() - text.height / 2)
        } else {
            val room = RectF(area).apply { inset(size * 0.08f, size * 0.08f) }
            val scale = minOf(room.width() / glyph.width, room.height() / glyph.height)
            val wide = glyph.width * scale / 2
            val high = glyph.height * scale / 2
            drawBitmap(glyph, null, RectF(room.centerX() - wide, room.centerY() - high, room.centerX() + wide, room.centerY() + high), multiply)
        }
        frame(area, size * 0.2f, color.copy(alpha = if (result == null) 0.3f else 0.9f), if (result == null) 1f else 2f)
    }

    /** A row from the right, as the Qaida reads. */
    private fun Canvas.tiles(items: List<Pair<QaidaMark, QaidaItemResult?>>, size: Float, gap: Float, right: Float, top: Float) {
        var x = right
        for ((mark, result) in items) {
            x -= tileWidth(mark, size)
            tile(mark, result, size, x, top)
            x -= gap
        }
    }

    // The report

    private val inner = Reports.INNER.toFloat()
    private val all: List<Pair<QaidaMark, QaidaItemResult?>> = report.items.map { it.first to it.second.result }
    /** What the lines of a legend say. Skipped is only named when there is one. */
    private val counts = QaidaItemResult.entries.filter { it != QaidaItemResult.Skipped || attempt.count(it) > 0 }

    fun blocks(): List<ReportBlock> = buildList {
        add(title())
        add(score())
        if (weakest.isNotEmpty()) add(heading("Work on next"))
        for (row in rows(weakest, inner, 6f) { tileWidth(it, 36f) }) add(ReportBlock(42f) { it.tiles(row.map { mark -> mark to results[mark.id] }, 36f, 6f, inner, 0f) })
        add(heading("Every item"))
        for (row in rows(all, inner, 6f) { tileWidth(it.first, 48f) }) add(ReportBlock(54f) { it.tiles(row, 48f, 6f, inner, 0f) })
    }

    private fun heading(text: String) = PaperText(text, 12f, inner, PaperColors.soft, bold = true).let { made -> ReportBlock(made.height + 14) { made.draw(it, 0f, 8f) } }

    private fun title(): ReportBlock {
        val name = PaperText(if (lesson.child.isBlank()) "Noorani Qaida lesson" else book.name(lesson), 22f, inner - 150, bold = true, lines = 2)
        val range = PaperText("Noorani Qaida · ${book.rangeText(lesson)}", 13f, inner - 150, PaperColors.soft, lines = 2)
        val app = PaperText("Daura", 14f, 140f, PaperColors.green, bold = true, align = Layout.Alignment.ALIGN_OPPOSITE)
        val date = PaperText(report.made.date.text(MOMENT), 11f, 140f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
        return ReportBlock(name.height + range.height + 16) { canvas ->
            name.draw(canvas, 0f, 0f)
            range.draw(canvas, 0f, name.height + 2)
            app.draw(canvas, inner - 140, 4f)
            date.draw(canvas, inner - 140, app.height + 6)
        }
    }

    private fun score(): ReportBlock {
        val width = inner - 118 - 14
        val head = PaperText(if (report.passed) "Passed" else "Not passed yet", 17f, width, bold = true)
        val lines = listOf(
            "Score ${percent(attempt.score)}, minimum ${percent(lesson.minimum)}", "${report.title} · ${duration(attempt.seconds)}",
            if (lesson.isQuiz) "Quiz · ${attempt.items.size} asked at random, once each" else "${attempt.items.size} items · played ${lesson.repeats}× · ${lesson.tries} ${if (lesson.tries == 1) "try" else "tries"} each",
        ).map { PaperText(it, 13f, width, PaperColors.soft) }
        return ReportBlock(116f + 34) { canvas ->
            canvas.box(RectF(0f, 0f, inner, 116f), 14f, PaperColors.green.copy(alpha = 0.07f))
            canvas.scoreRing(attempt.score, percent(attempt.score), RectF(14f, 14f, 102f, 102f), 6f, 21f)
            var y = (116 - head.height - lines.sumOf { it.height + 4.0 }.toFloat()) / 2
            head.draw(canvas, 118f, y)
            if (report.passed) canvas.stars(attempt.score, 118 + head.width + 8, y + (head.height - 14) / 2, 14f)
            y += head.height
            for (line in lines) { line.draw(canvas, 118f, y + 4); y += line.height + 4 }
            legend(canvas, 0f, 128f, 12f, PaperColors.ink, counts) { "${attempt.count(it)} ${it.label.lowercase()}" }
        }
    }

    private fun legend(canvas: Canvas, left: Float, top: Float, size: Float, color: Color, of: List<QaidaItemResult>, name: (QaidaItemResult) -> String) {
        var x = left
        for (result in of) {
            val text = PaperText(name(result), size, 160f, color)
            canvas.dot(x + size * 0.38f, top + text.height / 2, size * 0.38f, paint(result))
            text.draw(canvas, x + size, top)
            x += size + text.width + size
        }
    }

    fun footer(canvas: Canvas, page: Int, pages: Int) {
        legend(canvas, 0f, 12f, 9f, PaperColors.soft, QaidaItemResult.entries) { it.label }
        if (pages > 1) PaperText("Page $page of $pages", 9f, 100f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(canvas, inner - 100, 12f)
    }

    // The video, on 360 × 640

    fun slides(pieces: List<Piece>, filmed: Boolean): List<Slide> = buildList {
        add(Slide(2.0) { cover(it) })
        val tries = pieces.filter { !it.teacher }
        for (piece in pieces) {
            val before = tries.take(piece.number)
            add(Slide(
                piece.seconds, piece.sound, wave = true,
                // While the teacher recites, the child is a still picture: the start of their try.
                film = piece.clip?.takeIf { filmed }?.let { Slide.Film(it, piece.clipStart, still = piece.teacher) },
                // Once recited, the item joins the ones before it underneath.
                later = if (piece.teacher) emptyList() else listOf(Slide.Later(piece.length) { item(it, piece, tries.size, before + piece, filmed) }),
            ) { item(it, piece, tries.size, before, filmed) })
        }
        // The report, on as many slides as it needs, each long enough to read.
        val size = if (all.size > 60) 33f else 40f
        val rows = rows(all, 316f, 5f) { tileWidth(it.first, size) }
        val first = ((if (weakest.isEmpty()) 300 else 230) / (size + 5)).toInt()
        val pages = listOf(rows.take(first)) + rows.drop(first).chunked((500 / (size + 5)).toInt())
        pages.forEachIndexed { index, page -> add(Slide(if (index == 0) 7.0 else 5.0) { result(it, page, index + 1, pages.size, size) }) }
    }

    private fun Canvas.background() = drawRGB((canvasColor.red * 255).toInt(), (canvasColor.green * 255).toInt(), (canvasColor.blue * 255).toInt())
    private val middle = Layout.Alignment.ALIGN_CENTER

    private fun Canvas.sign(side: Float, bottom: Float, date: Instant?) {
        val width = VideoMaker.WIDTH - 2 * side
        text("Daura", side, bottom - 18, 15f, width, PaperColors.green, bold = true)
        if (date != null) text(date.text(DAY), side, bottom - 16, 13f, width, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
    }

    private fun cover(canvas: Canvas) {
        val width = VideoMaker.WIDTH - 56f
        val lines = listOfNotNull(
            PaperText("Noorani Qaida", 15f, width, PaperColors.goldDeep, bold = true, align = middle),
            PaperText(if (lesson.child.isBlank()) "My recitation" else book.name(lesson), 34f, width, bold = true, align = middle, lines = 2, smallest = 0.5f),
            PaperText(book.topic(lesson), 19f, width, bold = true, align = middle, lines = 2),
            book.arabic(lesson)?.let { arabic(it, 30f, width, PaperColors.goldDeep) },
            PaperText(book.rangeText(lesson), 14f, width, PaperColors.soft, align = middle, lines = 2),
        )
        canvas.background()
        var y = (VideoMaker.HEIGHT - 40 - lines.sumOf { it.height + 14.0 }.toFloat()) / 2
        for (line in lines) { line.draw(canvas, 28f, y); y += line.height + 14 }
        canvas.sign(28f, VideoMaker.HEIGHT - 28f, report.made.date)
    }

    private fun item(canvas: Canvas, piece: Piece, count: Int, done: List<Piece>, filmed: Boolean) {
        canvas.background()
        canvas.text("${piece.number + 1} of $count", 40f, 34f, 14f, 280f, PaperColors.soft, bold = true, align = middle)
        canvas.box(RectF(40f, 60f, 320f, 66f), 3f, Color.Black.copy(alpha = 0.08f))
        canvas.box(RectF(40f, 60f, 40 + 280f * (piece.number + 1) / maxOf(1, count), 66f), 3f, PaperColors.green)
        val size = if (piece.mark.isLetter) 170f else 140f
        canvas.tile(piece.mark, if (piece.teacher) null else piece.result, size, (VideoMaker.WIDTH - tileWidth(piece.mark, size)) / 2, 78 + (180 - size) / 2)
        val name = if (piece.teacher) "Teacher" else lesson.child.trim().substringBefore(' ').ifEmpty { "Me" }
        canvas.text(name, 30f, 272f, 21f, 300f, if (piece.teacher) PaperColors.goldDeep else PaperColors.green, bold = true, align = middle)
        if (!piece.teacher) canvas.text(piece.result.label, 30f, 366f, 16f, 300f, paint(piece.result), bold = true, align = middle)
        // From the top while there is room. After that the newest are at the foot, and the first ones are cut off.
        val area = RectF(if (filmed) 144f else 30f, 402f, 330f, 580f)
        val rows = rows(done.takeLast(48), area.width(), 5f) { tileWidth(it.mark, 36f) }
        val high = rows.size * 41f - 5
        canvas.withClip(area) {
            var y = if (high > area.height()) area.bottom - high else area.top
            for (row in rows) { tiles(row.map { it.mark to it.result }, 36f, 5f, area.right, y); y += 41 }
        }
        canvas.sign(28f, VideoMaker.HEIGHT - 28f, null)
    }

    private fun result(canvas: Canvas, rows: List<List<Pair<QaidaMark, QaidaItemResult?>>>, page: Int, pages: Int, size: Float) {
        val left = 22f
        val right = VideoMaker.WIDTH - left
        canvas.background()
        if (pages > 1) canvas.text("$page of $pages", right - 80, 34f, 12f, 80f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
        var y = canvas.text(if (lesson.child.isBlank()) "My report" else book.name(lesson), left, 28f, 21f, 230f, bold = true)
        if (page == 1) {
            y = canvas.text(book.rangeText(lesson), left, y + 2, 12f, 316f, PaperColors.soft) + 10
            canvas.box(RectF(left, y, right, y + 110), 18f, Color.White)
            canvas.scoreRing(attempt.score, percent(attempt.score), RectF(left + 13, y + 13, left + 97, y + 97), 8f, 21f)
            var line = canvas.text(if (report.passed) "Lesson passed!" else "Keep practising", left + 111, y + 14, 19f, 192f, bold = true) + 4
            if (report.passed) { canvas.stars(attempt.score, left + 111, line, 16f); line += 20 }
            line = canvas.text("Pass at ${percent(lesson.minimum)} · ${duration(attempt.seconds)}", left + 111, line, 12f, 192f, PaperColors.soft) + 3
            canvas.text(report.title, left + 111, line, 12f, 192f, PaperColors.soft)
            y += 122
            legend(canvas, left, y, if (counts.size > 3) 10f else 12f, PaperColors.ink, counts) { "${attempt.count(it)} ${it.label.lowercase()}" }
            y += 18
            if (weakest.isNotEmpty()) {
                y = canvas.text("Work on next", left, y + 10, 13f, 316f, PaperColors.soft, bold = true) + 5
                canvas.tiles(rows(weakest, 316f, 5f) { tileWidth(it, 36f) }.first().map { it to results[it.id] }, 36f, 5f, right, y)
                y += 36
            }
        }
        y = canvas.text(if (page == 1) "Every item" else "Every item, continued", left, y + 10, 13f, 316f, PaperColors.soft, bold = true) + 6
        for (row in rows) { canvas.tiles(row, size, 5f, right, y); y += size + 5 }
        canvas.sign(left, VideoMaker.HEIGHT - 24f, report.made.date)
    }
}
