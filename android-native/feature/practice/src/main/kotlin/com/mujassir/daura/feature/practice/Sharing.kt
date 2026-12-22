package com.mujassir.daura.feature.practice

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.TypefaceSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.audio.mic.Wave
import com.mujassir.daura.core.data.lessons.WordLevel
import com.mujassir.daura.core.data.lessons.percent
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.media.PaperColors
import com.mujassir.daura.core.media.PaperText
import com.mujassir.daura.core.media.ReportBlock
import com.mujassir.daura.core.media.Reports
import com.mujassir.daura.core.media.SharedFiles
import com.mujassir.daura.core.media.SoundFiles
import com.mujassir.daura.core.media.box
import com.mujassir.daura.core.media.dot
import com.mujassir.daura.core.media.scoreRing
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A practice as files to send: a picture or PDF of the report, and the student's own voice.

/** The typeface chosen for Arabic, for pages drawn without Compose. */
internal fun ArabicFont.face(context: Context): Typeface = when (this) {
    ArabicFont.IndoPak -> Typeface.createFromAsset(context.assets, "IndoPakNastaleeq.ttf")
    ArabicFont.Madinah -> Typeface.createFromAsset(context.assets, "UthmanicHafs.ttf")
    ArabicFont.System -> Typeface.DEFAULT
}

/** Words of the Qur'an in their colours. The Madinah font writes some marks under other codes, and has dots for what it lacks: see [ArabicFont.styled]. */
internal fun colored(words: List<Pair<String, Color>>, font: ArabicFont, assets: AssetManager, gap: String = " "): SpannableStringBuilder {
    val line = SpannableStringBuilder()
    for ((word, color) in words) {
        val start = line.length
        // A size of 1 is only for telling which parts are in the phone's own font.
        val styled = font.styled(word, 1.sp, assets)
        line.append(styled.text)
        for (span in styled.spanStyles) if (span.item.fontFamily == FontFamily.Default && font != ArabicFont.System) {
            line.setSpan(TypefaceSpan(Typeface.DEFAULT), start + span.start, start + span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        line.append(gap)
        line.setSpan(ForegroundColorSpan(color.toArgb()), start, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return line
}

internal val WordLevel.paper get() = when (this) { WordLevel.Ok -> PaperColors.green; WordLevel.Tip -> TIP; WordLevel.Maybe -> PaperColors.goldDeep; WordLevel.Likely -> PaperColors.red }
private val TIP = Color(0xFFB26F00)

/** The report on A4 pages, always light. */
class ReportPages(private val context: Context, private val report: PracticeReport, private val font: ArabicFont) {
    private val face = font.face(context)
    private val inner = Reports.INNER.toFloat()

    /** One picture when it fits on a page, otherwise a PDF; [pdf]: always a PDF. */
    suspend fun write(pdf: Boolean = false): File = withContext(Dispatchers.Default) {
        val blocks = blocks()
        val fits = blocks.sumOf { it.height.toDouble() } <= Reports.HEIGHT - 2 * Reports.MARGIN - 24
        Reports.write(blocks, if (fits && !pdf) Reports.Format.Picture else Reports.Format.Pdf, SharedFiles.folder(context), SharedFiles.name(report.fileName), ::footer)
    }

    internal fun blocks(): List<ReportBlock> = buildList {
        add(title())
        add(score())
        if (report.focus.isNotEmpty()) add(focus())
        if (report.showsTajweed) {
            add(tajweedTitle())
            report.tajweed.forEach { add(tajweed(it)) }
        }
        report.rows.forEach { addAll(row(it)) }
    }

    private fun arabic(words: List<Pair<String, Color>>, size: Float, width: Float, gap: String = " ") =
        PaperText(colored(words, font, context.assets, gap), size, width, lines = 1000, face = face, rightToLeft = true)

    private fun title(): ReportBlock {
        val left = PaperText(report.title, 22f, inner - 150, bold = true)
        val under = PaperText("${report.surah} · ${report.ayat}", 14f, inner - 150, PaperColors.soft, lines = 2)
        val app = PaperText("Daura", 14f, 140f, PaperColors.green, bold = true, align = Layout.Alignment.ALIGN_OPPOSITE)
        val date = PaperText(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").format(report.date.atZone(ZoneId.systemDefault())), 11f, 140f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE)
        return ReportBlock(left.height + under.height + 16) { canvas ->
            left.draw(canvas, 0f, 0f)
            under.draw(canvas, 0f, left.height + 2)
            app.draw(canvas, inner - 140, 4f)
            date.draw(canvas, inner - 140, app.height + 6)
        }
    }

    private fun score(): ReportBlock {
        val width = inner - 88 - 14 * 2 - 16
        val texts = listOf(PaperText(report.headline, 17f, width, bold = true, lines = 2)) + report.lines.map { PaperText(it, 13f, width, PaperColors.soft) }
        val high = texts.sumOf { it.height + 3.0 }.toFloat()
        val box = max(88f, high) + 28
        return ReportBlock(box + 36) { canvas ->
            canvas.box(RectF(0f, 0f, inner, box), 14f, PaperColors.green.copy(alpha = 0.07f))
            canvas.scoreRing(report.score, percent(report.score), RectF(14f, box / 2 - 44, 102f, box / 2 + 44), 6f, 21f)
            var y = (box - high) / 2
            texts.forEach { it.draw(canvas, 118f, y); y += it.height + 3 }
            var x = 0f
            for (tally in report.tallies) {
                val text = PaperText("${tally.count} ${tally.title}", 12f, 160f)
                canvas.dot(x + 5, box + 14 + text.height / 2, 4.5f, tally.level.paper)
                text.draw(canvas, x + 15, box + 14)
                x += text.width + 33
            }
        }
    }

    private fun focus(): ReportBlock {
        val title = PaperText("Words to work on", 12f, inner, PaperColors.soft, bold = true)
        val words = arabic(report.focus.take(24).map { it.word to it.level.paper }, 19f, inner, "   ")
        return ReportBlock(title.height + words.height + 14) { canvas -> title.draw(canvas, 0f, 0f); words.draw(canvas, 0f, title.height + 4) }
    }

    private fun tajweedTitle(): ReportBlock {
        val title = PaperText("Tajweed to practise", 14f, inner, bold = true)
        val text = PaperText(
            if (report.tajweed.isEmpty()) "No tips on the rules that were checked. Masha'Allah!" else "These do not lower the score. Tips can be wrong, so ask your teacher when unsure.", 11f, inner, PaperColors.soft, lines = 2,
        )
        return ReportBlock(title.height + text.height + 18) { canvas -> title.draw(canvas, 0f, 8f); text.draw(canvas, 0f, title.height + 10) }
    }

    private fun tajweed(item: PracticeReport.TajweedItem): ReportBlock {
        val width = inner - 24
        val name = PaperText("${item.rule.text.title}  ${item.rule.text.arabic}", 13f, width - 110, bold = true)
        val progress = PaperText(item.progress, 11f, 100f, if (item.words.isEmpty()) PaperColors.green else TIP, bold = true, align = Layout.Alignment.ALIGN_OPPOSITE)
        val parts = buildList {
            add(PaperText(item.rule.text.meaning, 11f, width, PaperColors.soft, lines = 4, smallest = 1f))
            if (item.words.isNotEmpty()) {
                add(PaperText("Tip: ${item.rule.text.tip}", 11f, width, lines = 4, smallest = 1f))
                add(arabic(item.words.take(12).map { it.word to TIP }, 18f, width, "   "))
            }
        }
        val high = 24 + name.height + parts.sumOf { it.height + 4.0 }.toFloat()
        return ReportBlock(high + 8) { canvas ->
            canvas.box(RectF(0f, 0f, inner, high), 12f, TIP.copy(alpha = 0.07f))
            name.draw(canvas, 12f, 12f)
            progress.draw(canvas, inner - 112, 13f)
            var y = 12 + name.height + 4
            parts.forEach { it.draw(canvas, 12f, y); y += it.height + 4 }
        }
    }

    /** A long ayah goes on in more blocks, so that it can go over to the next page. */
    private fun row(row: PracticeReport.Row): List<ReportBlock> = row.words.withIndex().chunked(WORDS).mapIndexed { part, words ->
        val width = inner - 24
        val right = row.levels.values.count { it.isRight }
        val note = PaperText(row.note ?: "Ayah ${row.ayah}", 11f, width / 2, PaperColors.soft, bold = true)
        val count = PaperText("$right of ${row.words.size} correct", 11f, width / 2, if (right == row.words.size) PaperColors.green else PaperColors.goldDeep, bold = true, align = Layout.Alignment.ALIGN_OPPOSITE)
        val text = arabic(words.map { (index, word) -> word to (row.levels[index]?.paper ?: PaperColors.gray) }, 22f, width)
        val top = if (part == 0) 12 + note.height + 6 else 12f
        ReportBlock(top + text.height + 12 + 8) { canvas ->
            canvas.box(RectF(0f, 0f, inner, top + text.height + 12), 12f, Color(0xFFF7F7F7))
            if (part == 0) {
                note.draw(canvas, 12f, 12f)
                if (row.levels.isNotEmpty()) count.draw(canvas, 12 + width / 2, 12f)
            }
            text.draw(canvas, 12f, top)
        }
    }

    private fun footer(canvas: Canvas, page: Int, pages: Int) {
        var x = 0f
        for (level in WordLevel.entries) if (level != WordLevel.Tip || report.showsTajweed) {
            val text = PaperText(when (level) { WordLevel.Tip -> "Tajweed tip"; WordLevel.Likely -> "Mistake or missed"; else -> level.title }, 9f, 120f, PaperColors.soft)
            canvas.dot(x + 4, 12 + text.height / 2, 3.5f, level.paper)
            text.draw(canvas, x + 11, 12f)
            x += text.width + 23
        }
        if (pages > 1) PaperText("Page $page of $pages", 9f, 100f, PaperColors.soft, align = Layout.Alignment.ALIGN_OPPOSITE).draw(canvas, inner - 100, 12f)
    }

    private companion object { const val WORDS = 90 }
}

/** Pieces of a recitation as one sound file, with [gap] seconds between them. At most 20 minutes: the newest are kept. */
internal suspend fun writeVoice(context: Context, name: String, gap: Double, pieces: List<() -> ShortArray>): File = withContext(Dispatchers.IO) {
    val kept = ArrayDeque<ShortArray>()
    var total = 0
    for (piece in pieces.asReversed()) {
        val sound = piece()
        if (sound.isEmpty()) continue
        if (total > 0 && total + sound.size > MOST) break
        kept.addFirst(sound)
        total += sound.size + (gap * Wave.RATE).toInt()
    }
    check(kept.isNotEmpty()) { "Nothing was recorded" }
    val all = FloatArray(total)
    var at = 0
    for (sound in kept) {
        for (i in sound.indices) all[at + i] = sound[i] / 32768f
        at += sound.size + (gap * Wave.RATE).toInt()
    }
    SoundFiles.writeM4a(all, File(SharedFiles.folder(context), "${SharedFiles.name(name)}.m4a"))
}
private const val MOST = 20 * 60 * Wave.RATE
