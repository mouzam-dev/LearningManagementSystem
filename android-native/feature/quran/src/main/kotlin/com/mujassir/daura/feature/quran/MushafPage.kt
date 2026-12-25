package com.mujassir.daura.feature.quran

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mujassir.daura.core.content.quran.MadinahWords
import com.mujassir.daura.core.content.quran.MushafKind
import com.mujassir.daura.core.content.quran.MushafLayout
import com.mujassir.daura.core.content.quran.MushafLine
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.design.DauraColors
import com.mujassir.daura.core.design.Daura
import java.util.Locale
import kotlin.math.min

/** The fonts of a page. [page]: the Madinah page's own, once it is there. */
@Immutable
class MushafFaces(val indoPak: Typeface, val hafs: Typeface, val page: Typeface? = null)

/** One word on a page, measured at size [MEASURED]. */
class InkWord(val id: Int, val verse: Int, val text: String, val width: Float, /** The sign that ends the ayah. */ val isEnd: Boolean)
class InkLine(val line: MushafLine, val words: List<InkWord>, val surahName: String, val ayat: Int, /** Set in the title box, where the page has no line for it. */ val basmala: Boolean)

/**
 * A page's words with their widths. Made once off the main thread; every size of the page follows from it by arithmetic,
 * so the page can grow and shrink smoothly.
 */
@Immutable
class PageInk(val kind: MushafKind, val page: Int, val lines: List<InkLine>, val linesPerPage: Int, val isShort: Boolean, val juz: Int, val surahName: String, val faces: MushafFaces) {
    /** The page's own lettering is a little smaller than other fonts of the same size. */
    val scale = if (faces.page != null) 1.08f else 1f
    val face: Typeface = if (kind.isIndoPak) faces.indoPak else faces.page ?: faces.hafs
    /** The width of the widest line at [MEASURED], with narrow spaces. */
    val widest = lines.maxOf { line -> if (line.words.isEmpty()) 1f else line.words.sumOf { it.width.toDouble() }.toFloat() * scale + (line.words.size - 1) * MEASURED * 0.18f }
    val verses = lines.flatMap { line -> line.words.map { it.verse } }.distinct()

    companion object {
        const val MEASURED = 20f

        fun of(layout: MushafLayout, page: Int, text: QuranText, madinah: MadinahWords?, faces: MushafFaces): PageInk {
            val kind = layout.kind
            val own = faces.page != null && !kind.isIndoPak
            val paint = paint(if (kind.isIndoPak) faces.indoPak else faces.page ?: faces.hafs, MEASURED)
            val rows = layout.lines(page)
            val lines = rows.mapIndexed { index, line ->
                val words = line.words.mapNotNull { id ->
                    // Three places have no word in the Madinah text: nothing is drawn, and no space is left.
                    val word = (if (kind.isIndoPak) text.word(id) else if (own) madinah!!.glyph(id) else madinah!!.hafs(id)).ifEmpty { return@mapNotNull null }
                    val verse = text.verseOfWord(id)
                    InkWord(id, verse, word, paint.run(word), id == text.lastWord(verse))
                }
                val chapter = text.chapter(line.surah)
                val next = rows.getOrNull(index + 1) ?: if (page < layout.pages) layout.lines(page + 1).firstOrNull() else null
                InkLine(line, words, chapter?.arabic.orEmpty(), chapter?.ayat ?: 0,
                    basmala = line.kind == MushafLine.Kind.Title && line.surah != 1 && line.surah != 9 && next?.kind != MushafLine.Kind.Basmala)
            }
            val verse = layout.verseAt(page, text)
            return PageInk(kind, page, lines, layout.linesPerPage, layout.isShort(page), text.juzOf(verse), text.chapterOf(verse).arabic, faces)
        }
    }
}

internal fun paint(face: Typeface, size: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = size; textLocale = Locale.forLanguageTag("ar") }
/**
 * Text as in a line from the right. Drawn as one run instead ([android.graphics.Canvas.drawTextRun]), a pause mark after a space
 * lands on the next word, and the mark on an ayah's number beside it.
 */
internal fun fromTheRight(text: String) = "\u202B$text\u202C"
/** The width of a word set from right to left. */
internal fun Paint.run(text: String): Float = measureText(fromTheRight(text))

/** Where everything on a page is, in pixels, for one size of the page. The numbers are those of the iPhone app. */
class PageGeometry(val ink: PageInk, val width: Float, val height: Float, private val dp: Float) {
    /** One word's cell: the space it takes, and where its letters are. */
    class Cell(val word: InkWord, val line: Int, val left: Float, val right: Float)

    val frame: Rect
    val inner: Rect
    val lineHeight: Float
    val size: Float
    private val top: Float
    val cells: List<Cell>
    private val byLine: Map<Int, List<Cell>>

    init {
        val innerWidth = width - 44 * dp
        val innerHeight = height - 76 * dp
        val lettersWidth = innerWidth - 16 * dp
        lineHeight = when {
            ink.isShort -> min(innerHeight / (ink.lines.size + 2), innerHeight / ink.linesPerPage * 1.45f)
            else -> innerHeight / ink.linesPerPage
        }
        val fitting = PageInk.MEASURED * lettersWidth * 0.93f / ink.widest
        size = min(fitting, lineHeight * 0.62f)
        // Header 30, frame 3 around the inner box, footer 34; what is left over goes above and below.
        val frameTop = 33 * dp
        frame = Rect(Offset(19 * dp, frameTop), Size(innerWidth + 6 * dp, innerHeight + 6 * dp))
        inner = Rect(Offset(22 * dp, frameTop + 3 * dp), Size(innerWidth, innerHeight))
        top = inner.top + if (ink.isShort) (innerHeight - lineHeight * ink.lines.size) / 2 else 0f
        val left = inner.left + 8 * dp
        cells = ink.lines.flatMapIndexed { index, line -> place(line, index, left, lettersWidth) }
        byLine = cells.groupBy { it.line }
    }

    fun centerOf(line: Int) = top + lineHeight * (line + 0.5f)
    fun box(cell: Cell): Rect = centerOf(cell.line).let { Rect(cell.left, it - lineHeight * BAND / 2, cell.right, it + lineHeight * BAND / 2) }

    /** From the right. A stretched line touches both edges, its free space shared equally; a centred one has fixed gaps. */
    private fun place(line: InkLine, index: Int, left: Float, width: Float): List<Cell> {
        if (line.words.isEmpty()) return emptyList()
        val widths = line.words.map { it.width * ink.scale * size / PageInk.MEASURED + 2 * dp }
        val total = widths.sum()
        val spaces = line.words.size - 1
        val gap = when {
            line.line.centered -> min(size * 0.28f, maxOf((width - total) / maxOf(spaces, 1), 0f))
            spaces == 0 -> 0f
            else -> maxOf((width - total) / spaces, size * 0.1f)
        }
        val taken = total + gap * spaces
        var right = if (line.line.centered || spaces == 0 || taken > width) left + (width + taken) / 2 else left + width
        return line.words.mapIndexed { at, word -> Cell(word, index, right - widths[at], right).also { right -= widths[at] + gap } }
    }

    /** The bands behind an ayah, one on each of its lines, the gaps between its words included. */
    fun bands(verse: Int): List<Rect> = cells.filter { it.word.verse == verse }.groupBy { it.line }.values.map { box(it.first()).copy(left = it.last().left) }
    fun cell(word: Int): Cell? = cells.firstOrNull { it.word.id == word }

    /** The words in the line of a word. */
    fun lineOf(id: Int): List<Int> = cell(id)?.let { cell -> byLine[cell.line]?.map { it.word.id } }.orEmpty()

    /** The word touched, or the nearest in its line. null beside the text. */
    fun wordAt(at: Offset): InkWord? {
        val line = byLine[((at.y - top) / lineHeight).let { if (it < 0) -1 else it.toInt() }] ?: return null
        val reach = 6 * dp
        if (at.x > line.first().right + reach || at.x < line.last().left - reach) return null
        return line.minBy { cell -> maxOf(cell.left - at.x, at.x - cell.right, 0f) }.word
    }

    companion object {
        /** The height of an ayah's band, as part of the line. */
        const val BAND = 0.84f

        /** The height of a page as wide as the screen, with larger lines, to scroll in landscape. */
        fun tall(ink: PageInk, width: Float, dp: Float): Float {
            val size = PageInk.MEASURED * (width - 60 * dp) * 0.93f / ink.widest
            // A short page is set 1.45 times as large, and has room for two more lines.
            val rows = if (ink.isShort) (ink.lines.size + 2f) else ink.linesPerPage.toFloat()
            return min(size, 64 * dp) * 1.9f * rows + 76 * dp
        }
    }
}

/** What is marked on a page. Kept apart from the letters, so that a new word does not draw them again. */
@Immutable
data class PageMarks(/** An ayah as a verse index. */ val verse: Int? = null, /** The word being recited, by its id. */ val word: Int? = null)

/** What can be done with an ayah, for TalkBack too. */
interface AyahActions {
    fun tap(verse: Int)
    fun more(verse: Int)
}

/** One page, set line for line like the printed one. */
@Composable
fun MushafPage(
    geometry: PageGeometry, marks: State<PageMarks>, bookmarked: Set<Int>, modifier: Modifier = Modifier, /** null: a tap is not for the page. */ actions: AyahActions?, onBlank: () -> Unit,
    /** Set when TalkBack is on: each ayah is then a thing of its own. */
    describe: ((Int) -> String)? = null,
) {
    val colors = Daura.colors
    val density = LocalDensity.current
    val acting = rememberUpdatedState(actions)
    val blank = rememberUpdatedState(onBlank)
    Box(
        modifier.requiredSize(with(density) { geometry.width.toDp() }, with(density) { geometry.height.toDp() })
            .then(if (actions == null) Modifier else Modifier.pointerInput(geometry) {
                detectTapGestures(
                    onTap = { at -> geometry.wordAt(at)?.let { acting.value?.tap(it.verse) } ?: blank.value() },
                    onLongPress = { at -> geometry.wordAt(at)?.let { acting.value?.more(it.verse) } },
                )
            }),
    ) {
        // In Reading Mode the word has the same gloss as in the surahs.
        val mark = LocalReadingMark.current
        /** Around the words that are marked, as far as they are in their first line, or in the one after it. */
        fun place(next: Int): ReadPlace? {
            val more = 2 * density.density
            val cells = marks.value.word?.let { word -> (word until word + mark!!.words).mapNotNull(geometry::cell) }.orEmpty()
            val inLine = cells.filter { it.line == cells.first().line + next }.map(geometry::box)
            if (inLine.isEmpty()) return null
            return ReadPlace(Rect(inLine.minOf { it.left } - more, inLine[0].top - more, inLine.maxOf { it.right } + more, inLine[0].bottom + more), cells.first().line + next)
        }
        val gloss = if (mark != null) rememberReadGloss { place(0) } to rememberReadGloss { place(1) } else null
        Canvas(Modifier.matchParentSize()) {
            if (gloss == null) { drawMarks(geometry, marks.value, colors); return@Canvas }
            for (one in gloss.toList()) with(one) { draw(colors.isDark, mark!!.glow) }
        }
        val brush = remember(geometry) { PagePaints(geometry) }
        Canvas(Modifier.matchParentSize()) { drawPage(geometry, brush, bookmarked, colors) }
        if (describe != null) for (verse in geometry.ink.verses) {
            val bands = remember(geometry, verse) { geometry.bands(verse) }
            val place = bands.first()
            Box(
                Modifier.offset { IntOffset(place.left.toInt(), place.top.toInt()) }
                    .requiredSize(with(density) { place.width.toDp() }, with(density) { place.height.toDp() })
                    .semantics {
                        contentDescription = describe(verse)
                        traversalIndex = verse.toFloat()
                        onClick("Choose") { acting.value?.tap(verse); true }
                        customActions = listOf(CustomAccessibilityAction("More for this ayah") { acting.value?.more(verse); true })
                    },
            )
        }
    }
}

internal fun DrawScope.drawMarks(geometry: PageGeometry, marks: PageMarks, colors: DauraColors) {
    marks.verse?.let { verse -> geometry.bands(verse).forEach { drawRect(colors.gold.copy(alpha = if (marks.word == null) 0.28f else 0.2f), it.topLeft, it.size) } }
    marks.word?.let(geometry::cell)?.let(geometry::box)?.let {
        val more = 2.dp.toPx()
        drawRoundRect(colors.green.copy(alpha = 0.32f), Offset(it.left, it.top - more), Size(it.width, it.height + 2 * more), CornerRadius(6.dp.toPx()))
    }
}

/** The page's paints, made once for each size. */
internal class PagePaints(geometry: PageGeometry) {
    private val ink = geometry.ink
    val words = paint(ink.face, geometry.size * ink.scale)
    val bold = paint(ink.face, geometry.size * ink.scale).apply { isFakeBoldText = true }
    val name = paint(ink.faces.indoPak, 1f)
    val basmala = paint(if (ink.kind.isIndoPak) ink.faces.indoPak else ink.faces.hafs, geometry.size)
    val plain = paint(Typeface.create(Typeface.DEFAULT, 600, false), 1f).apply { fontFeatureSettings = "tnum" }
}

/** Where the letters stand so that the font's whole height is centred. */
private fun Paint.baseline(center: Float) = fontMetrics.let { center - (it.ascent + it.descent) / 2 }

private fun DrawScope.arabic(text: String, paint: Paint, right: Float, center: Float, color: Color) = drawIntoCanvas {
    paint.color = color.toArgb()
    it.nativeCanvas.drawText(fromTheRight(text), right - paint.run(text), paint.baseline(center), paint)
}

private fun DrawScope.arabicCentered(text: String, paint: Paint, x: Float, center: Float, color: Color) = arabic(text, paint, x + paint.run(text) / 2, center, color)

internal const val BASMALA_INDOPAK = "بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِیْمِ"
internal const val BASMALA_MADINAH = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"

internal fun DrawScope.drawPage(geometry: PageGeometry, paints: PagePaints, bookmarked: Set<Int>, colors: DauraColors) {
    val ink = geometry.ink
    val gold = colors.gold
    // Header, frame, page number
    paints.plain.color = colors.goldDeep.toArgb()
    paints.plain.textSize = 12.dp.toPx()
    val head = 18.dp.toPx()
    drawIntoCanvas {
        it.nativeCanvas.drawText("Juz ${ink.juz}", 26.dp.toPx(), paints.plain.baseline(head), paints.plain)
        val number = "${ink.page}"
        it.nativeCanvas.drawText(number, (size.width - paints.plain.measureText(number)) / 2, paints.plain.baseline(size.height - 20.dp.toPx()), paints.plain)
    }
    paints.name.textSize = 17.dp.toPx()
    arabic(ink.surahName, paints.name, size.width - 26.dp.toPx(), head, colors.goldDeep)
    val outer = 1.5.dp.toPx()
    drawRoundRect(gold, geometry.frame.topLeft + Offset(outer / 2, outer / 2), Size(geometry.frame.width - outer, geometry.frame.height - outer), CornerRadius(6.dp.toPx()), Stroke(outer))
    val thin = 1.dp.toPx()
    drawRoundRect(gold.copy(alpha = 0.55f), geometry.inner.topLeft + Offset(thin / 2, thin / 2), Size(geometry.inner.width - thin, geometry.inner.height - thin), CornerRadius(4.dp.toPx()), Stroke(thin))

    ink.lines.forEachIndexed { index, line ->
        when (line.line.kind) {
            MushafLine.Kind.Title -> drawTitle(geometry, paints, line, geometry.centerOf(index), colors)
            MushafLine.Kind.Basmala -> arabicCentered(if (ink.kind.isIndoPak) BASMALA_INDOPAK else BASMALA_MADINAH, paints.basmala, geometry.inner.center.x, geometry.centerOf(index), colors.ink)
            MushafLine.Kind.Ayah -> {}
        }
    }
    val pad = 1.dp.toPx()
    for (cell in geometry.cells) {
        val word = cell.word
        // A bookmarked ayah has its number in gold.
        val marked = word.isEnd && word.verse in bookmarked
        arabic(word.text, if (marked) paints.bold else paints.words, cell.right - pad, geometry.centerOf(cell.line), if (marked) colors.goldDeep else colors.ink)
    }
}

private fun DrawScope.drawTitle(geometry: PageGeometry, paints: PagePaints, line: InkLine, center: Float, colors: DauraColors) {
    val box = geometry.lineHeight * 0.78f
    val inner = geometry.inner
    val left = inner.left + 12.dp.toPx()
    val width = inner.width - 24.dp.toPx()
    val place = Rect(Offset(left, center - box / 2), Size(width, box))
    fun ring(inset: Float, line: Float, radius: Float, color: Color) =
        drawRoundRect(color, place.topLeft + Offset(inset + line / 2, inset + line / 2), Size(width - 2 * inset - line, box - 2 * inset - line), CornerRadius(radius), Stroke(line))
    drawRoundRect(colors.gold.copy(alpha = 0.13f), place.topLeft, place.size, CornerRadius(box * 0.22f))
    ring(0f, 1.2.dp.toPx(), box * 0.22f, colors.gold)
    ring(3.dp.toPx(), 0.8.dp.toPx(), box * 0.16f, colors.gold.copy(alpha = 0.45f))

    fun panel(value: String, caption: String, x: Float) {
        paints.name.textSize = box * 0.2f
        arabicCentered(caption, paints.name, x, center - box * 0.15f, colors.goldDeep)
        paints.plain.textSize = box * 0.24f
        paints.plain.color = colors.goldDeep.toArgb()
        drawIntoCanvas { it.nativeCanvas.drawText(value, x - paints.plain.measureText(value) / 2, paints.plain.baseline(center + box * 0.17f), paints.plain) }
    }
    val end = box * (0.18f + 0.45f)
    panel("${line.ayat}", "آیات", place.right - end)
    panel("${line.line.surah}", "سورۃ", place.left + end)

    val room = width - box * 2 * (0.18f + 0.9f) - 8.dp.toPx()
    val name = "سُوْرَةُ ${line.surahName}"
    val largest = min(geometry.size * 0.9f, box * 0.48f)
    paints.name.textSize = largest
    if (!line.basmala) {
        paints.name.textSize = largest * min(1f, room / paints.name.run(name)).coerceAtLeast(0.6f)
        arabicCentered(name, paints.name, place.center.x, center, colors.ink)
    } else {
        // The name at the right and the Basmala at the left, as the page gives it no line of its own.
        val gap = largest * 0.8f
        val whole = paints.name.run(name) + gap + paints.name.run(BASMALA_INDOPAK)
        val fit = min(1f, room / whole)
        paints.name.textSize = largest * fit
        val right = place.center.x + whole * fit / 2
        arabic(name, paints.name, right, center, colors.ink)
        arabic(BASMALA_INDOPAK, paints.name, right - paints.name.run(name) - gap * fit, center, colors.ink)
    }
}
