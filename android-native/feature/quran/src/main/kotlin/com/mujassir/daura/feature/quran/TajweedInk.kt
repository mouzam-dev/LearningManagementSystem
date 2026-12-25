package com.mujassir.daura.feature.quran

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.mujassir.daura.core.content.ContentFiles
import com.mujassir.daura.core.content.quran.MadinahWords
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.tajweed.TajweedColour
import com.mujassir.daura.core.content.tajweed.TajweedRule
import com.mujassir.daura.core.content.tajweed.TajweedShapes
import com.mujassir.daura.core.content.tajweed.TajweedText
import com.mujassir.daura.core.content.tajweed.TajweedWord
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.Daura
import java.util.Locale

// Tajweed colours in the Qur'an read ayah by ayah: each letter a rule falls on is drawn in the rule's colour.

private class Ink(val light: Long, val dark: Long)
private val grey = Ink(0xFF9E9E9E, 0xFF757575)

/** Whose colours are used. Each profile colours the same rules, in its own way. */
enum class TajweedProfile {
    Tarteel, Mushaf, Qamar;

    val key get() = name.lowercase()

    fun color(colour: TajweedColour, isDark: Boolean) = ink(colour).let { Color(if (isDark) it.dark else it.light) }

    private fun ink(colour: TajweedColour) = when (this) {
        // Tarteel publishes its colours by name: dark red, orange-red, light orange, yellow, green, light blue, dark blue, grey.
        Tarteel -> when (colour) {
            TajweedColour.Necessary -> Ink(0xFF990A1F, 0xFFE04557)
            TajweedColour.Joined -> Ink(0xFFED4212, 0xFFFF7045)
            TajweedColour.Separated -> Ink(0xFFE37D0F, 0xFFFFAD52)
            TajweedColour.Natural -> Ink(0xFFAB8C00, 0xFFFAE661)
            TajweedColour.Nasal, TajweedColour.Merged, TajweedColour.Hidden, TajweedColour.Turned -> Ink(0xFF0D853D, 0xFF4CD478)
            TajweedColour.Qalqalah -> Ink(0xFF0091E0, 0xFF73CCFF)
            TajweedColour.Heavy -> Ink(0xFF1A3399, 0xFF7A8CFF)
            TajweedColour.MergedPlain, TajweedColour.Silent -> grey
        }
        // As Quran.com publishes them, a little darker where they were hard to read. It has none for heavy letters.
        Mushaf -> when (colour) {
            TajweedColour.Necessary -> Ink(0xFF000DBD, 0xFF5C73FF)
            TajweedColour.Joined -> Ink(0xFF2145C2, 0xFF6B99FF)
            TajweedColour.Separated -> Ink(0xFF404FFF, 0xFF8C99FF)
            TajweedColour.Natural -> Ink(0xFF5480FF, 0xFF99C2FF)
            TajweedColour.Nasal -> Ink(0xFFE66B0D, 0xFFFF943D)
            TajweedColour.Merged -> Ink(0xFF179100, 0xFF5CD147)
            TajweedColour.MergedPlain -> Ink(0xFF006B54, 0xFF3DBD9E)
            TajweedColour.Hidden -> Ink(0xFF9400A8, 0xFFDB80F5)
            TajweedColour.Turned -> Ink(0xFF0094B8, 0xFF3DD1F2)
            TajweedColour.Qalqalah -> Ink(0xFFDE0008, 0xFFFF5C57)
            TajweedColour.Heavy -> Ink(0xFF7A471A, 0xFFD1A370)
            TajweedColour.Silent -> grey
        }
        // Red, pink, blue and green are from the pages of Qamar Apps' 16-line Qur'an, which leaves the other rules plain. The madds are
        // in purples, which neither of the other profiles has for them, so that a page looks its own.
        Qamar -> when (colour) {
            TajweedColour.Necessary -> Ink(0xFF470552, 0xFF9E40AD)
            TajweedColour.Joined -> Ink(0xFF750F8A, 0xFFB869E6)
            TajweedColour.Separated -> Ink(0xFF9E42B8, 0xFFC78CFF)
            TajweedColour.Natural -> Ink(0xFFB278CC, 0xFFE0B5FF)
            TajweedColour.Nasal, TajweedColour.Merged -> Ink(0xFFE6141C, 0xFFFF615C)
            TajweedColour.MergedPlain -> Ink(0xFF8C571F, 0xFFDBA86B)
            TajweedColour.Hidden, TajweedColour.Turned -> Ink(0xFFCC218C, 0xFFFA85D1)
            TajweedColour.Qalqalah -> Ink(0xFF0382CF, 0xFF5CBDFF)
            TajweedColour.Heavy -> Ink(0xFF0A7A38, 0xFF4CD478)
            TajweedColour.Silent -> grey
        }
    }

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Tarteel }
}

/** How words are coloured: whose colours, and only one of them or (null) all. */
@Immutable
data class TajweedLook(val profile: TajweedProfile, val only: TajweedColour? = null) {
    fun shows(rule: TajweedRule) = only == null || only == rule.colour
}

/** A word of the Qur'an in one of the two fonts whose letters are known. */
class ColouredWord(val text: String, val rules: TajweedWord, val font: ArabicFont) {
    /** See [TajweedText]. */
    val features = if (font == ArabicFont.IndoPak) TajweedText.features(text) else null
    /** Without a pause mark, which stands after a space and has no rule. */
    val letters = text.indices.firstOrNull { at -> at > 0 && text[at] == '\u00A0' && (at..text.lastIndex).none { Character.getType(text[it]) == Character.OTHER_LETTER.toInt() } }?.let { text.substring(0, it) } ?: text
}

/** All that is needed to colour words. */
class TajweedLetters(private val quran: QuranText, private val madinah: MadinahWords, private val shapes: TajweedShapes, files: ContentFiles) {
    private val faces = mapOf(ArabicFont.IndoPak to files.typeface(ContentFiles.INDOPAK), ArabicFont.Madinah to files.typeface(ContentFiles.HAFS))
    private val outlines = LruCache<Pair<ArabicFont, String>, List<Path>>(4000)

    /** null outside the Qur'an, and for the phone's own font. */
    fun word(id: Int, font: ArabicFont): ColouredWord? = when (font) {
        ArabicFont.IndoPak -> shapes.indopak(id)?.let { ColouredWord(quran.word(id), it, font) }
        ArabicFont.Madinah -> shapes.hafs(id)?.let { ColouredWord(madinah.hafs(id), it, font) }
        ArabicFont.System -> null
    }

    /** The word's glyphs in pieces of one colour (null: plain), for a text size of [UNIT]. */
    fun pieces(word: ColouredWord, look: TajweedLook): List<Pair<TajweedColour?, Path>> {
        val lines = outline(word, word.text)
        val colours = arrayOfNulls<TajweedColour>(lines.size)
        // They are counted from the left of the letters. A pause mark is further left.
        val first = lines.size - word.rules.parts
        if (first >= 0 && isKnown(word)) for ((rule, places) in word.rules.runs) if (look.shows(rule)) for (at in places) colours[first + at] = rule.colour
        return lines.indices.groupBy { colours[it] }.map { (colour, places) -> colour to Path().apply { places.forEach { addPath(lines[it]) } } }
    }

    /** Whether this phone draws the letters with as many lines as the rules count. If not, the word stays plain. */
    fun isKnown(word: ColouredWord) = outline(word, word.letters).size == word.rules.parts

    /** Every closed line of the glyphs, from the left. */
    private fun outline(word: ColouredWord, text: String): List<Path> = outlines[word.font to text] ?: Path().let { whole ->
        val line = fromTheRight(text)
        paint(faces.getValue(word.font), word.features).getTextPath(line, 0, line.length, 0f, 0f, whole)
        val measure = PathMeasure(whole, true)
        buildList {
            do if (measure.length > 0f) add(Path().apply { measure.getSegment(0f, measure.length, this, true); close() }) while (measure.nextContour())
        }
    }.also { outlines.put(word.font to text, it) }

    private fun paint(face: Typeface, features: String?) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = face; textSize = UNIT; textLocale = Locale.forLanguageTag("ar"); fontFeatureSettings = features
    }

    companion object {
        const val UNIT = 200f
        fun covers(font: ArabicFont) = font != ArabicFont.System
    }
}

/**
 * Words with their letters coloured. Each word is measured as text and drawn from its outlines: text with a colour change
 * inside a word is shaped in pieces, which moves the marks off their letters. [current]: the word being recited, from 0;
 * the others are drawn back then. It is only drawn again, so the list never moves.
 */
@Composable
internal fun InkText(words: List<ColouredWord>, letters: TajweedLetters, look: TajweedLook, size: TextUnit, modifier: Modifier = Modifier, isWide: Boolean = true, gap: String = " ", factor: Float = 1f, read: ReadText? = null, current: () -> Int? = { null }) {
    if (words.isEmpty()) return
    val font = words.first().font
    val family = bundledFamily(font)
    val (ink, isDark) = Daura.colors.ink to Daura.colors.isDark
    val (text, starts) = remember(words, size, family) {
        val starts = IntArray(words.size)
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = family, fontSize = size)) {
                words.forEachIndexed { index, word ->
                    if (length > 0 && word.text.isNotEmpty()) append(gap)
                    starts[index] = length
                    if (word.features == null) append(word.text) else withStyle(SpanStyle(fontFeatureSettings = word.features)) { append(word.text) }
                }
            }
        } to starts
    }
    val pieces = remember(words, letters, look) { words.map { letters.pieces(it, look) } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val brush = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val mark = LocalReadingMark.current
    val isOwn = mark != null
    val gloss = if (mark != null) rememberReadGloss { current()?.takeIf { it in words.indices }?.let { layout?.takeIf { set -> set.layoutInput.text == text }?.let { set -> (it + mark.words - 1).coerceAtMost(words.lastIndex).let { last -> set.wordAt(starts[it] until starts[last] + words[last].text.length) } } } } else null
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BasicText(
            text,
            (if (isWide) modifier.fillMaxWidth() else modifier).drawWithContent {
                val now = layout?.takeIf { it.layoutInput.text == text } ?: return@drawWithContent
                val at = current()
                val scale = size.toPx() / TajweedLetters.UNIT
                if (gloss != null) with(gloss) { draw(isDark, mark?.glow ?: 1f) }
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    words.forEachIndexed { index, word ->
                        if (word.text.isEmpty()) return@forEachIndexed
                        val (start, end) = starts[index] to starts[index] + word.text.length
                        val saved = native.save()
                        native.translate(minOf(now.getHorizontalPosition(start, true), now.getHorizontalPosition(end, true)), now.getLineBaseline(now.getLineForOffset(start)))
                        native.scale(scale, scale)
                        for ((colour, path) in pieces[index]) {
                            val color = if (colour == null) ink else look.profile.color(colour, isDark)
                            brush.color = (if (at != null && at != index && !isOwn) color.copy(alpha = 0.35f) else color).toArgb()
                            native.drawPath(path, brush)
                        }
                        native.restoreToCount(saved)
                    }
                }
            },
            style = TextStyle(
                fontSize = size, lineHeight = (font.lineHeight() * factor).em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                platformStyle = PlatformTextStyle(includeFontPadding = true), textDirection = TextDirection.Rtl, localeList = LocaleList("ar"),
            ),
            onTextLayout = { layout = it; read?.layout = it; read?.words = words.indices.map { index -> starts[index] until starts[index] + words[index].text.length } },
        )
    }
}
