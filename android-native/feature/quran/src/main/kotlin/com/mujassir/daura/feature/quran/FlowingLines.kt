package com.mujassir.daura.feature.quran

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mujassir.daura.core.audio.Recitation
import com.mujassir.daura.core.content.quran.Chapter
import com.mujassir.daura.core.content.quran.MadinahWords
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.Script
import com.mujassir.daura.core.content.tajweed.TajweedText
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How Ayah by Ayah looks. The numbers are those of the iPhone app. */
data class FlowingLook(/** A round number beside each ayah; the ayah-end sign has it too. */ val numbers: Boolean, /** One of [steps]. */ val lineHeight: Int, val continuous: Boolean) {
    val factor get() = heights[lineHeight.coerceIn(steps) - 1]

    companion object {
        private val heights = listOf(0.7f, 0.85f, 1f, 1.2f, 1.45f)
        val steps = 1..heights.size

        /** The ayah-end sign for the text that has none. */
        fun endSign(ayah: Int) = "﴿" + ayah.toString().map { '٠' + (it - '0') }.joinToString("") + "﴾"
    }
}

/** The height of a line for its text size, before [FlowingLook.factor]. */
internal fun ArabicFont.lineHeight() = if (this == ArabicFont.IndoPak) 2.25f else 1.95f

/** One line of the running text: words that fill the width, with [gap] between them. */
class FlowingLine(val words: List<Word>, val gap: Float) {
    class Word(
        val verse: Int, /** In the Qur'an. */ val id: Int, /** In the ayah, from 1, as [QuranText.wordAt] counts. */ val place: Int, val text: String, /** The ayah-end sign. */ val isSign: Boolean,
        /** Of the letters. */ val advance: Float, /** With a pause mark that hangs over the left edge. */ val width: Float,
    )
    /** The ayah to come back to: the last one that starts here, or else the one that goes on. */
    val verse get() = (words.lastOrNull { it.place == 1 } ?: words.first()).verse
    fun has(verse: Int) = words.any { it.verse == verse }
    /** The word at a place in a line of a [width]. */
    fun wordAt(x: Float, width: Float): Word {
        var right = width
        for (word in words) { right -= word.width + gap; if (x > right) return word }
        return words.last()
    }
}

/** All that the lines depend on. [size] and [width] are in pixels. */
data class FlowingSetting(val font: ArabicFont, val size: Float, val width: Float, /** Coloured Indo-Pak letters are drawn without the font's joined pairs. */ val coloured: Boolean, val hasMadinah: Boolean) {
    val script get() = when { font == ArabicFont.IndoPak -> Script.IndoPak; font == ArabicFont.Madinah && hasMadinah -> Script.Madinah; else -> Script.Uthmani }
}

/** The pens for words and for signs that the font lacks. */
internal class FlowingPens(face: Typeface, setting: FlowingSetting) {
    private fun pen(face: Typeface, size: Float) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = size; textLocale = Locale.forLanguageTag("ar") }
    private val isApart = setting.coloured && setting.font == ArabicFont.IndoPak
    private val letters = pen(face, setting.size)
    private val sign = pen(Typeface.DEFAULT, setting.size * 0.8f)
    private val ownSign = setting.script == Script.Uthmani
    /** Where the letters stand in a line of [height]. */
    fun baseline(height: Float) = letters.fontMetrics.let { (height - it.ascent - it.descent) / 2 }
    fun of(text: String, isSign: Boolean) = if (isSign && ownSign) sign else letters.apply { fontFeatureSettings = if (isApart) TajweedText.features(text) else null }
}

/** Sets a surah's words in lines. Every line but the last reaches both edges. */
internal fun setLines(chapter: Chapter, text: QuranText, madinah: MadinahWords?, face: Typeface, setting: FlowingSetting): List<FlowingLine> {
    val pens = FlowingPens(face, setting)
    val least = setting.size * 0.16f
    val measured = HashMap<String, Pair<Float, Float>>()
    val bounds = Rect()
    fun measure(word: String, isSign: Boolean) = measured.getOrPut(word) {
        val pen = pens.of(word, isSign)
        val line = fromTheRight(word)
        pen.getTextBounds(line, 0, line.length, bounds)
        val advance = pen.measureText(line)
        advance to ceil(advance + maxOf(0f, -bounds.left - least))
    }
    val lines = mutableListOf<FlowingLine>()
    var line = mutableListOf<FlowingLine.Word>()
    var filled = 0f
    for (verse in chapter.firstVerse until chapter.firstVerse + chapter.ayat) {
        val (first, last) = text.firstWord(verse) to text.lastWord(verse)
        val words = when (setting.script) {
            Script.IndoPak -> text.words(verse)
            Script.Madinah -> (first..last).map(madinah!!::hafs)
            Script.Uthmani -> text.uthmani(verse) + FlowingLook.endSign(text.ayahOf(verse))
        }
        words.forEachIndexed { index, word ->
            if (word.isEmpty()) return@forEachIndexed
            val isSign = index == words.lastIndex
            val (advance, width) = measure(word, isSign)
            if (line.isNotEmpty() && filled + line.size * least + width > setting.width) {
                lines += FlowingLine(line, if (line.size > 1) (setting.width - filled) / (line.size - 1) else 0f)
                line = mutableListOf()
                filled = 0f
            }
            line += FlowingLine.Word(verse, if (isSign) last else (first + index).coerceAtMost(last), index + 1, word, isSign, advance, width)
            filled += width
        }
    }
    if (line.isNotEmpty()) lines += FlowingLine(line, setting.size * 0.3f)
    return lines
}

/** The rows of a surah's list: its card is row 0, and then come its ayat, or the [lines] of the running text. */
class FlowingRows(val chapter: Chapter, val setting: FlowingSetting? = null, val lines: List<FlowingLine>? = null) {
    val size = lines?.size ?: chapter.ayat
    /** The ayah at a row; 0 for the card. */
    fun ayahAt(row: Int): Int = when { row <= 0 -> 0; lines == null -> row.coerceAtMost(chapter.ayat); else -> lines[(row - 1).coerceAtMost(lines.lastIndex)].verse - chapter.firstVerse + 1 }
    /** The row where an ayah starts. The first one is shown with the card. */
    fun rowOf(ayah: Int): Int = if (ayah <= 1) 0 else rowOf(chapter.firstVerse + ayah - 1, 1) ?: 0
    /** The row of a word. null: of another surah. */
    fun rowOf(verse: Int, place: Int): Int? {
        if (verse !in chapter.firstVerse until chapter.firstVerse + chapter.ayat) return null
        if (lines == null) return verse - chapter.firstVerse + 1
        val at = lines.binarySearch { line -> line.words.last().let { if (it.verse != verse) it.verse.compareTo(verse) else if (it.place < place) -1 else if (line.words.first().let { first -> first.verse < verse || first.place <= place }) 0 else 1 } }
        return (if (at >= 0) at else (-at - 1).coerceAtMost(lines.lastIndex)) + 1
    }
    fun has(row: Int, verse: Int) = if (lines == null) verse == chapter.firstVerse + row - 1 else lines.getOrNull(row - 1)?.has(verse) == true
}

/** What the running text needs of the phone, or null while each ayah has a line of its own. [width]: of the text. */
@Composable
internal fun rememberSetting(listening: Listening, font: ArabicFont, madinah: MadinahSet?, coloured: Boolean, width: Dp): FlowingSetting? = with(LocalDensity.current) {
    if (listening.look.continuous) FlowingSetting(font, listening.arabicSize.sp.toPx(), width.toPx(), coloured, madinah != null) else null
}

/** The rows; null until the running text is set for the first time. After that the earlier ones stay until the new ones are there. */
@Composable
internal fun rememberRows(chapter: Chapter, text: QuranText, setting: FlowingSetting?, madinah: MadinahSet?): FlowingRows? {
    val context = LocalContext.current
    var rows by remember(chapter.id) { mutableStateOf(if (setting == null) FlowingRows(chapter) else null) }
    LaunchedEffect(chapter.id, setting) {
        if (rows != null && rows?.setting == setting) return@LaunchedEffect
        // The sliders pass many sizes on their way.
        if (rows?.setting != null && setting != null) delay(60)
        rows = rowsOf(chapter, text, setting, madinah, context)
    }
    return rows
}

internal suspend fun rowsOf(chapter: Chapter, text: QuranText, setting: FlowingSetting?, madinah: MadinahSet?, context: Context): FlowingRows =
    if (setting == null) FlowingRows(chapter) else withContext(Dispatchers.Default) { FlowingRows(chapter, setting, setLines(chapter, text, madinah?.words, setting.font.typeface(context.assets), setting)) }

/** One line of the running text. A touch is for the ayah under it. */
@Composable
internal fun LineRow(
    line: FlowingLine, setting: FlowingSetting, factor: Float, text: QuranText, selected: Int?, bookmarks: Collection<Int>, recitation: State<Recitation>, letters: TajweedLetters?, look: TajweedLook,
    /** Both null where a tap is for the page. */ onTap: ((Int) -> Unit)?, onHold: ((Int) -> Unit)?,
) {
    val colors = Daura.colors
    val context = LocalContext.current
    val pens = remember(setting) { FlowingPens(setting.font.typeface(context.assets), setting) }
    val shapes = remember(line, letters, look) { if (letters == null) null else line.words.map { word -> letters.word(word.id, setting.font)?.let { letters.pieces(it, look) } } }
    val brush = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val mark = LocalReadingMark.current
    val isOwn = mark != null
    // Each line looks only for itself, so that a new word touches one line or two.
    val heard by remember(line) { derivedStateOf { recitation.value.forReaders.verse?.takeIf(line::has) } }
    val place by remember(line, setting) { derivedStateOf { recitation.value.forReaders.let { now -> now.verse?.takeIf { now.position > 0 && line.has(it) }?.let { text.wordAt(it, now.position, setting.script) } ?: 0 } } }
    val height = with(LocalDensity.current) { lineHeight(setting, factor).toDp() }
    val high = lineHeight(setting, factor)
    val wider = with(LocalDensity.current) { 4.dp.toPx() }
    val gloss = if (mark != null) rememberReadGloss {
        var right = setting.width
        var found: ReadPlace? = null
        for (word in line.words) {
            if (word.verse == heard && place > 0 && word.place in place until place + mark.words) found = ReadPlace(androidx.compose.ui.geometry.Rect(right - word.width - wider, 0f, found?.box?.right ?: (right + wider), high))
            right -= word.width + line.gap
        }
        found
    } else null
    val (tap, hold) = rememberUpdatedState(onTap) to rememberUpdatedState(onHold)

    fun verseAt(x: Float) = line.wordAt(x, setting.width).verse
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        Canvas(
            Modifier.widthIn(max = WIDTH).fillMaxWidth().padding(horizontal = 16.dp).height(height)
                .then(if (onTap == null) Modifier else Modifier.pointerInput(line) { detectTapGestures(onLongPress = { hold.value?.invoke(verseAt(it.x)) }) { tap.value?.invoke(verseAt(it.x)) } })
                .semantics {
                    contentDescription = line.words.joinToString(" ") { it.text }
                    if (onTap != null) { onClick("Choose") { onTap(line.verse); true }; onLongClick("More for this ayah") { onHold?.invoke(line.verse); true } }
                },
        ) {
            val baseline = pens.baseline(size.height)
            var right = size.width
            if (gloss != null) with(gloss) { draw(colors.isDark, mark?.glow ?: 1f) }
            // The shade first, whole for each ayah, so that it does not lie over a neighbour's marks.
            line.words.forEachIndexed { index, word ->
                val left = right - word.width - if (index < line.words.lastIndex) line.gap else 0f
                val shade = if (word.verse == heard && !isOwn) 0.10f else if (word.verse == selected) 0.18f else 0f
                if (shade > 0) drawRect(colors.gold.copy(alpha = shade), Offset(left, 0f), Size(right - left, size.height))
                right = left
            }
            right = size.width
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                line.words.forEachIndexed { index, word ->
                    val left = right - word.advance
                    val isNow = word.verse == heard && word.place == place && !isOwn
                    val pieces = shapes?.get(index)
                    // As in the mushafs, a bookmarked ayah has its sign in gold.
                    val isMarked = word.isSign && word.verse in bookmarks
                    if (pieces != null && !isMarked) {
                        val saved = native.save()
                        native.translate(left, baseline)
                        native.scale(setting.size / TajweedLetters.UNIT, setting.size / TajweedLetters.UNIT)
                        for ((colour, path) in pieces) {
                            val color = if (colour == null) colors.ink else look.profile.color(colour, colors.isDark)
                            brush.color = (if (place > 0 && word.verse == heard && !isNow && !isOwn) color.copy(alpha = 0.35f) else color).toArgb()
                            native.drawPath(path, brush)
                        }
                        native.restoreToCount(saved)
                    } else {
                        val pen = pens.of(word.text, word.isSign)
                        pen.color = when { isMarked -> colors.gold; isNow -> colors.green; word.isSign && setting.script == Script.Uthmani -> colors.goldDeep; else -> colors.ink }.toArgb()
                        native.drawText(fromTheRight(word.text), left, baseline, pen)
                    }
                    right -= word.width + line.gap
                }
            }
        }
    }
}

/** In pixels. */
internal fun lineHeight(setting: FlowingSetting, factor: Float) = setting.size * setting.font.lineHeight() * factor

/** How the text looks, seen in the ayat behind it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewOptionsSheet(listen: ListenViewModel, listening: Listening, onClose: () -> Unit) = ModalBottomSheet(onClose, containerColor = Daura.colors.card, scrimColor = Color.Black.copy(alpha = 0.12f)) {
    val look = listening.look
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        SheetTitle("View Options")
        Measure("Font Size", "Arabic size", listening.arabicSize, ListenViewModel.SIZES, isStepped = false, onChange = listen::setArabicSize)
        Measure("Line Height", "Line height", look.lineHeight, FlowingLook.steps, isStepped = true) { listen.setLook(look.copy(lineHeight = it)) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            listOf("Continuous" to true, "New Line" to false).forEachIndexed { index, (title, continuous) ->
                SegmentedButton(look.continuous == continuous, { listen.setLook(look.copy(continuous = continuous)) }, SegmentedButtonDefaults.itemShape(index, 2), Modifier.heightIn(min = 48.dp)) { Text(title) }
            }
        }
        if (look.continuous) Note("The ayat follow one another as in a mushaf, without the translation.")
        else {
            Option("Roman Ayah Number", look.numbers) { listen.setLook(look.copy(numbers = it)) }
            Option("Translation", listening.isShown, listen::showTranslation)
        }
    }
}

@Composable
private fun Measure(title: String, said: String, value: Int, range: IntRange, isStepped: Boolean, onChange: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text(title, Modifier.widthIn(min = 92.dp), color = Daura.colors.ink)
        Slider(
            value.toFloat(), { onChange(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = said },
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = if (isStepped) range.last - range.first - 1 else 0,
        )
        Text("$value", style = MaterialTheme.typography.titleSmall, color = Daura.colors.ink)
    }

@Composable
private fun Option(title: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f), color = Daura.colors.ink)
    Switch(on, null)
}
